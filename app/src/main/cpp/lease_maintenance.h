// SPDX-License-Identifier: GPL-2.0-only
#pragma once
#include "net_lab.h"
#include <functional>
#include <stdexcept>
namespace wifi_euy::net {
struct TransportLoss : std::runtime_error {using std::runtime_error::runtime_error;};
inline Bytes renewal_frame(const Mac& own,const Offer& lease,uint32_t xid,bool rebind){
 // BOUND/RENEWING/REBINDING: ciaddr is set, neither Requested IP nor
 // Server Identifier is present. Unicast at T1, broadcast at T2.
 Bytes b(240);b[0]=1;b[1]=1;b[2]=6;
 w32(b.data()+4,xid);w32(b.data()+12,lease.address);
 std::copy(own.begin(),own.end(),b.begin()+28);w32(b.data()+236,0x63825363);
 b.insert(b.end(),{53,1,3,61,7,1});b.insert(b.end(),own.begin(),own.end());
 b.insert(b.end(),{55,7,1,3,6,51,54,58,59,255});
 b.resize(std::max<size_t>(300,b.size()),0);
 return udp_frame(broadcast,own,lease.address,rebind?0xffffffff:lease.server,68,67,b);
}
inline bool dhcp_server_packet(const Bytes& f){
 if(f.size()<42||u16(f.data()+12)!=0x0800)return false;
 const auto* i=f.data()+14;size_t h=(i[0]&15)*4;
 return (i[0]>>4)==4&&h>=20&&h+14+8<=f.size()&&i[9]==17&&
        (u16(i+6)&0x1fff)==0&&u16(i+h)==67&&u16(i+h+2)==68;
}
class LeaseMaintenance {
 Mac own_;Offer lease_;std::function<uint32_t()> random_;
 uint64_t renew_=0,rebind_=0,expire_=0,next_=0,started_=0;
 uint32_t xid_=0;bool pending_=false,broadcast_=false;
 void schedule(uint64_t at){
  uint64_t life=uint64_t(lease_.lease)*1000;
  uint64_t t1=lease_.t1?uint64_t(lease_.t1)*1000:life/2;
  uint64_t t2=lease_.t2?uint64_t(lease_.t2)*1000:life*7/8;
  if(!t1||t1>=t2||t2>=life){t1=life/2;t2=life*7/8;}
  renew_=at+t1;rebind_=at+t2;expire_=at+life;next_=renew_;pending_=false;broadcast_=false;
 }
public:
 struct Request {Bytes frame;bool broadcast;};
 unsigned renewed=0,requests=0,rebinding_requests=0;
 LeaseMaintenance(Mac own,Offer lease,uint64_t conservative_start,std::function<uint32_t()> rng):
  own_(own),lease_(lease),random_(std::move(rng)){
  if(!valid_lease(lease_)||!ip_unicast(lease_.server)||lease_.server==lease_.address||
     !ip_unicast(lease_.dns))throw std::runtime_error("Unsupported DHCP maintenance lease");
  schedule(conservative_start);
 }
 void ensure(uint64_t now)const{
  if(now>=expire_-1000)throw std::runtime_error("DHCP lease expired or too close to expiry");
 }
 std::optional<Request> tick(uint64_t now){
  ensure(now);
  if(!pending_&&now<renew_)return {};
  if(!pending_){xid_=random_();started_=now;pending_=true;next_=now;}
  if(now>=rebind_&&!broadcast_){broadcast_=true;next_=now;}
  if(now<next_)return {};
  next_=now+3000;++requests;if(broadcast_)++rebinding_requests;
  return Request{renewal_frame(own_,lease_,xid_,broadcast_),broadcast_};
 }
 // Returns true for DHCP control frames so they never enter app traffic.
 bool receive(const Bytes& f,uint64_t now){
  ensure(now);
  if(!dhcp_server_packet(f))return false;
  if(!pending_)return true;
  auto r=reply(f,own_,xid_,lease_.address);
  if(!r||(!broadcast_&&r->server!=lease_.server))return true;
  if(r->type==6)throw std::runtime_error("DHCP renewal NAK");
  if(r->type!=5)return true;
  // No live TUN reconfiguration: accept only a renewal of the same network.
  if(!valid_lease(*r)||r->address!=lease_.address||r->mask!=lease_.mask||
     r->router!=lease_.router||r->dns!=lease_.dns||r->server==r->address)
    throw std::runtime_error("DHCP lease parameters changed; reconnect required");
  lease_=*r;schedule(started_);ensure(now);++renewed;return true;
 }
};
class GatewayWatch {
 Mac own_,expected_;uint32_t ip_,gateway_;uint64_t next_;unsigned tries_=0;
public:
 unsigned checks=0,confirmed=0;
 GatewayWatch(Mac own,Mac expected,uint32_t ip,uint32_t gateway,uint64_t now):
  own_(own),expected_(expected),ip_(ip),gateway_(gateway),next_(now+20000){}
 Bytes tick(uint64_t now){
  if(now<next_)return {};
  if(tries_>=3)throw TransportLoss("Gateway ARP heartbeat timed out");
  ++tries_;++checks;next_=now+2000;
  return arp_request(own_,ip_,gateway_);
 }
 void receive(const Bytes& f,uint64_t now){
  if(!tries_)return;
  auto m=gateway_reply(f,own_,ip_,gateway_);
  if(!m)return;
  if(*m!=expected_)throw std::runtime_error("Gateway MAC changed; reconnect required");
  ++confirmed;tries_=0;next_=now+20000;
 }
};
}
