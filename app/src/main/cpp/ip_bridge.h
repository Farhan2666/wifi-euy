// SPDX-License-Identifier: GPL-2.0-only
#pragma once
#include "net_lab.h"
#include <deque>
#include <stdexcept>
namespace wifi_euy::net {
struct IpView {uint32_t src,dst;size_t length;};
inline std::optional<IpView> ipv4(const uint8_t* p,size_t n){
 if(n<20||(p[0]>>4)!=4)return {};
 size_t h=(p[0]&15)*4,t=u16(p+2);
 if(h<20||h>n||t<h||t>n||t>1500||(u16(p+6)&0x8000)||checksum(p,h)!=0)return {};
 uint32_t src=u32(p+12),dst=u32(p+16);
 if(!ip_unicast(src)||!ip_unicast(dst))return {};
 return IpView{src,dst,t};
}
inline Bytes ip_eth(const Mac& own,const Mac& to,const Bytes& ip){
 Bytes f=ethernet(to,own,0x0800,ip.size());std::copy(ip.begin(),ip.end(),f.begin()+14);return f;
}
inline Bytes arp_answer(const Mac& own,uint32_t address,const Mac& to,uint32_t target){
 Bytes f=ethernet(to,own,0x0806,28);auto* a=f.data()+14;
 w16(a,1);w16(a+2,0x0800);a[4]=6;a[5]=4;w16(a+6,2);
 std::copy(own.begin(),own.end(),a+8);w32(a+14,address);
 std::copy(to.begin(),to.end(),a+18);w32(a+24,target);return f;
}
struct BridgeRx {Bytes ip;std::vector<Bytes> air;};
// Single-owner, bounded IPv4/Ethernet bridge. Android already supplies TCP/IP.
class IpBridge {
 struct Neighbor{uint32_t ip;Mac mac{};bool valid=false;uint32_t next=0,seen=0;unsigned tries=0;std::deque<Bytes> pending;};
 Mac own_,gateway_;Offer lease_;std::vector<Neighbor> neighbors_;
 bool onlink(uint32_t ip)const{return (ip&lease_.mask)==(lease_.address&lease_.mask);}
 bool usable(uint32_t ip)const{
  if(!ip_unicast(ip)||ip==lease_.address)return false;
  if(onlink(ip)){auto host=ip&~lease_.mask;if(!host||host==~lease_.mask)return false;}
  return true;
 }
 Neighbor* find(uint32_t ip){for(auto& n:neighbors_)if(n.ip==ip)return &n;return nullptr;}
 size_t pending()const{size_t n=0;for(auto& x:neighbors_)n+=x.pending.size();return n;}
public:
 unsigned dropped=0,to_air=0,to_tun=0;
 IpBridge(Mac own,Offer lease,Mac gateway):own_(own),gateway_(gateway),lease_(lease){
  if(!valid_lease(lease)||!valid_mac(own)||!valid_mac(gateway))throw std::invalid_argument("Invalid bridge lease");
 }
 std::vector<Bytes> from_tun(Bytes packet,uint32_t now){
  std::vector<Bytes> out;auto v=ipv4(packet.data(),packet.size());
  if(!v||v->length!=packet.size()||packet.size()>1400||v->src!=lease_.address||!usable(v->dst)){++dropped;return out;}
  if(!onlink(v->dst)||v->dst==lease_.router){out.push_back(ip_eth(own_,gateway_,packet));++to_air;return out;}
  auto* n=find(v->dst);
  if(!n){if(neighbors_.size()>=16){++dropped;return out;}neighbors_.push_back(Neighbor{v->dst});n=&neighbors_.back();}
  if(n->valid&&now-n->seen<30000){out.push_back(ip_eth(own_,n->mac,packet));++to_air;return out;}
  if(n->valid){n->valid=false;n->tries=0;n->next=now;}
  if(n->pending.size()>=4||pending()>=32){++dropped;return out;}
  n->pending.push_back(std::move(packet));
  if(n->tries==0){n->tries=1;n->next=now+1000;out.push_back(arp_request(own_,lease_.address,n->ip));}
  return out;
 }
 std::vector<Bytes> tick(uint32_t now){
  std::vector<Bytes> out;
  for(auto it=neighbors_.begin();it!=neighbors_.end();){
   auto& n=*it;
   if(n.valid&&now-n.seen>=30000){it=neighbors_.erase(it);continue;}
   if(!n.valid&&!n.pending.empty()&&now>=n.next){
    if(n.tries>=3){dropped+=n.pending.size();it=neighbors_.erase(it);continue;}
    ++n.tries;n.next=now+1000;out.push_back(arp_request(own_,lease_.address,n.ip));
   }
   ++it;
  }
  return out;
 }
 BridgeRx receive(const Bytes& f,uint32_t now){
  BridgeRx out;
  if(f.size()<14)return out;
  if(u16(f.data()+12)==0x0806){
   if(!arp_valid(f))return out;
   if(conflict(f,own_,lease_.address))throw std::runtime_error("IPv4 address conflict during VPN");
   auto* a=f.data()+14;auto sender=u32(a+14);
   if(u16(a+6)==1&&u32(a+24)==lease_.address&&usable(sender)&&onlink(sender)&&(eq(f.data(),own_)||eq(f.data(),broadcast))){
    Mac who{};std::copy_n(a+8,6,who.begin());out.air.push_back(arp_answer(own_,lease_.address,who,sender));
   }
   auto* n=find(sender);
   if(n&&!n->valid&&!n->pending.empty()){
    auto m=gateway_reply(f,own_,lease_.address,sender);
    if(m){n->mac=*m;n->valid=true;n->seen=now;n->tries=0;
     for(auto& p:n->pending){out.air.push_back(ip_eth(own_,n->mac,p));++to_air;}n->pending.clear();}
   }
   return out;
  }
  if(u16(f.data()+12)!=0x0800||!eq(f.data(),own_))return out;
  auto v=ipv4(f.data()+14,f.size()-14);
  if(!v||v->dst!=lease_.address||v->src==lease_.address){++dropped;return out;}
  out.ip.assign(f.begin()+14,f.begin()+14+v->length);++to_tun;return out;
 }
};
}
