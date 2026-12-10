// SPDX-License-Identifier: GPL-2.0-only
#pragma once
#include <algorithm>
#include <array>
#include <cstdint>
#include <cstring>
#include <optional>
#include <string>
#include <vector>
namespace wifi_euy::net {
using Bytes=std::vector<uint8_t>;
using Mac=std::array<uint8_t,6>;
constexpr Mac broadcast{255,255,255,255,255,255};
inline uint16_t u16(const uint8_t* p){return uint16_t(p[0])<<8|p[1];}
inline uint32_t u32(const uint8_t* p){return uint32_t(p[0])<<24|uint32_t(p[1])<<16|uint32_t(p[2])<<8|p[3];}
inline void w16(uint8_t* p,uint16_t x){p[0]=x>>8;p[1]=x;}
inline void w32(uint8_t* p,uint32_t x){p[0]=x>>24;p[1]=x>>16;p[2]=x>>8;p[3]=x;}
inline uint32_t sum(const uint8_t* p,size_t n,uint32_t s=0){while(n>=2){s+=u16(p);p+=2;n-=2;}if(n)s+=uint16_t(*p)<<8;return s;}
inline uint16_t finish(uint32_t s){while(s>>16)s=(s&65535)+(s>>16);return uint16_t(~s);}
inline uint16_t checksum(const uint8_t* p,size_t n){return finish(sum(p,n));}
inline bool eq(const uint8_t* p,const Mac& m){return std::equal(m.begin(),m.end(),p);}
inline bool valid_mac(const Mac& m){return !(m[0]&1)&&std::any_of(m.begin(),m.end(),[](uint8_t b){return b!=0;});}
inline bool ip_unicast(uint32_t a){const auto first=a>>24;return a&&first>0&&first<224&&first!=127;}
inline std::string ip(uint32_t a){return std::to_string(a>>24)+"."+std::to_string((a>>16)&255)+"."+std::to_string((a>>8)&255)+"."+std::to_string(a&255);}
inline std::string mac(const Mac& m){const char* h="0123456789abcdef";std::string s;for(auto b:m){if(!s.empty())s+=':';s+=h[b>>4];s+=h[b&15];}return s;}
inline Bytes ethernet(const Mac& dst,const Mac& src,uint16_t type,size_t body){
 Bytes f(14+body);std::copy(dst.begin(),dst.end(),f.begin());std::copy(src.begin(),src.end(),f.begin()+6);w16(f.data()+12,type);return f;
}
inline Bytes udp_frame(const Mac& dst,const Mac& src,uint32_t from,uint32_t to,uint16_t sp,uint16_t dp,const Bytes& data){
 if(data.size()>1472)return {};
 Bytes f=ethernet(dst,src,0x0800,28+data.size());auto* i=f.data()+14;auto* u=i+20;
 i[0]=0x45;w16(i+2,uint16_t(28+data.size()));i[8]=64;i[9]=17;w32(i+12,from);w32(i+16,to);w16(i+10,checksum(i,20));
 w16(u,sp);w16(u+2,dp);w16(u+4,uint16_t(8+data.size()));std::copy(data.begin(),data.end(),u+8);
 // IPv4 UDP checksum includes pseudo-header. A computed zero is encoded as all ones.
 uint16_t c=finish(sum(u,8+data.size(),sum(i+12,8)+17+8+data.size()));w16(u+6,c?c:0xffff);return f;
}
inline void option(Bytes& b,uint8_t t,uint32_t val){b.push_back(t);b.push_back(4);size_t n=b.size();b.resize(n+4);w32(b.data()+n,val);}
inline Bytes bootp(const Mac& own,uint32_t xid,uint8_t type,uint32_t address=0,uint32_t server=0){
 Bytes b(240);b[0]=1;b[1]=1;b[2]=6;w32(b.data()+4,xid);w16(b.data()+10,0x8000);std::copy(own.begin(),own.end(),b.begin()+28);w32(b.data()+236,0x63825363);
 b.insert(b.end(),{53,1,type,61,7,1});b.insert(b.end(),own.begin(),own.end());
 if(type==3){option(b,50,address);option(b,54,server);}
 b.insert(b.end(),{55,5,1,3,6,51,54,255});b.resize(std::max<size_t>(300,b.size()),0);return b;
}
inline Bytes request(const Mac& own,uint32_t xid,uint8_t type,uint32_t address=0,uint32_t server=0){
 return udp_frame(broadcast,own,0,0xffffffff,68,67,bootp(own,xid,type,address,server));
}
struct Offer {uint8_t type=0;uint32_t address=0,server=0,mask=0,router=0,dns=0,lease=0,t1=0,t2=0;};
inline std::optional<Offer> reply(const Bytes& f,const Mac& own,uint32_t xid,uint32_t offered=0){
 if(f.size()<14+20+8+240||(!eq(f.data(),own)&&!eq(f.data(),broadcast))||u16(f.data()+12)!=0x0800)return {};
 const auto* i=f.data()+14;if((i[0]>>4)!=4||i[9]!=17)return {};
 size_t ihl=(i[0]&15)*4,total=u16(i+2);if(ihl<20||total<ihl+8+240||total>f.size()-14||(u16(i+6)&0xbfff)||checksum(i,ihl)!=0)return {};
 uint32_t dst=u32(i+16);if(dst!=0xffffffff&&dst!=offered&&offered)return {};
 auto* u=i+ihl;size_t ul=u16(u+4);if(u16(u)!=67||u16(u+2)!=68||ul!=total-ihl)return {};
 if(u16(u+6)&&finish(sum(u,ul,sum(i+12,8)+17+ul))!=0)return {};
 auto* b=u+8;size_t n=ul-8;if(b[0]!=2||b[1]!=1||b[2]!=6||u32(b+4)!=xid||!eq(b+28,own)||u32(b+236)!=0x63825363)return {};
 Offer o;o.address=u32(b+16);bool ended=false,seen[256]{};
 for(size_t k=240;k<n;){
  uint8_t t=b[k++];if(t==0)continue;if(t==255){ended=true;break;}if(k>=n)return {};size_t l=b[k++];if(l>n-k)return {};
  if(t==52)return {}; // Option overload deliberately unsupported.
  if(t==53||t==54||t==1||t==3||t==6||t==51||t==58||t==59){
   if(seen[t])return {};seen[t]=true;
   if(t==53){if(l!=1)return {};o.type=b[k];}
   else {
    if((t==3||t==6)?(l<4||l%4!=0):(l!=4))return {};
    uint32_t v=u32(b+k);if(t==54)o.server=v;else if(t==1)o.mask=v;else if(t==3)o.router=v;else if(t==6)o.dns=v;else if(t==51)o.lease=v;else if(t==58)o.t1=v;else if(t==59)o.t2=v;
   }
  }
  k+=l;
 }
 if(!ended||!seen[53]||!seen[54]||!ip_unicast(o.server))return {};
 if(o.type!=2&&o.type!=5&&o.type!=6)return {};
 if(o.type!=6&&(!ip_unicast(o.address)||(dst!=0xffffffff&&dst!=o.address)))return {};
 return o;
}
inline bool valid_lease(const Offer& a){
 if(!ip_unicast(a.address)||!ip_unicast(a.router)||!a.mask||a.lease<30)return false;
 uint32_t inv=~a.mask;
 if((inv&(inv+1))||inv<3)return false; // contiguous /1 through /30 only
 return (a.address&a.mask)==(a.router&a.mask)&&a.address!=a.router&&
    (a.address&inv)!=0&&(a.address&inv)!=inv&&(a.router&inv)!=0&&(a.router&inv)!=inv;
}
inline Bytes arp_request(const Mac& own,uint32_t from,uint32_t target){
 auto f=ethernet(broadcast,own,0x0806,28);auto* a=f.data()+14;w16(a,1);w16(a+2,0x0800);a[4]=6;a[5]=4;w16(a+6,1);
 std::copy(own.begin(),own.end(),a+8);w32(a+14,from);w32(a+24,target);return f;
}
inline bool arp_valid(const Bytes& f){
 if(f.size()<42||u16(f.data()+12)!=0x0806)return false;
 auto* a=f.data()+14;if(u16(a)!=1||u16(a+2)!=0x0800||a[4]!=6||a[5]!=4||(u16(a+6)!=1&&u16(a+6)!=2))return false;
 Mac m{};std::copy_n(a+8,6,m.begin());return valid_mac(m)&&eq(f.data()+6,m);
}
inline bool conflict(const Bytes& f,const Mac& own,uint32_t address){
 if(!arp_valid(f))return false;
 auto* a=f.data()+14;if(eq(a+8,own))return false;
 return u32(a+14)==address||(u16(a+6)==1&&u32(a+14)==0&&u32(a+24)==address);
}
inline std::optional<Mac> gateway_reply(const Bytes& f,const Mac& own,uint32_t address,uint32_t gateway){
 if(!arp_valid(f)||!eq(f.data(),own))return {};
 auto* a=f.data()+14;if(u16(a+6)!=2||u32(a+14)!=gateway||u32(a+24)!=address||!eq(a+18,own))return {};
 Mac m{};std::copy_n(a+8,6,m.begin());return m;
}
class DhcpLab {
public:
 enum class State {Discover,Request,Probe,Gateway,Ready,Failed};
private:
 Mac own_;uint32_t xid_;State state_=State::Discover;Offer offer_{},lease_{};Mac gateway_{};
 uint32_t next_=0;unsigned sends_=0;std::string failure_;
 void transition(State s,uint32_t now){state_=s;next_=now;sends_=0;}
 void fail(const char* why){failure_=why;state_=State::Failed;}
public:
 DhcpLab(Mac own,uint32_t xid):own_(own),xid_(xid){}
 State state()const{return state_;} bool done()const{return state_==State::Ready||state_==State::Failed;}
 const Offer& lease()const{return lease_;}
 const Mac& gateway_mac()const{return gateway_;}
 void receive(const Bytes& f,uint32_t now){
  if(done())return;
  if(state_==State::Discover||state_==State::Request){
   auto a=reply(f,own_,xid_,state_==State::Request?offer_.address:0);if(!a)return;
   if(state_==State::Discover&&a->type==2){offer_=*a;transition(State::Request,now);}
   else if(state_==State::Request&&a->server==offer_.server){
    if(a->type==6){fail("DHCP NAK");return;}
    if(a->type==5&&a->address==offer_.address){if(!valid_lease(*a)){fail("Invalid/unsupported DHCP lease");return;}lease_=*a;transition(State::Probe,now);}
   }
  }else{
   if(conflict(f,own_,lease_.address)){fail("IPv4 address conflict");return;}
   if(state_==State::Gateway){auto m=gateway_reply(f,own_,lease_.address,lease_.router);if(m){gateway_=*m;state_=State::Ready;}}
  }
 }
 Bytes tick(uint32_t now){
  if(done()||now<next_)return {};
  if(state_==State::Probe&&sends_>=3){transition(State::Gateway,now);}
  if(sends_>=3){fail(state_==State::Discover?"DHCP offer timeout":state_==State::Request?"DHCP ACK timeout":"Gateway ARP timeout");return {};}
  ++sends_;next_=now+(state_==State::Probe?1000:1100);
  switch(state_){
   case State::Discover:return request(own_,xid_,1);
   case State::Request:return request(own_,xid_,3,offer_.address,offer_.server);
   case State::Probe:return arp_request(own_,0,lease_.address);
   case State::Gateway:return arp_request(own_,lease_.address,lease_.router);
   default:return {};
  }
 }
 std::string report()const{
  std::string s="DHCP/ARP: ";
  if(state_==State::Ready)s+="lease and gateway ARP reply received through USB radio";
  else if(state_==State::Failed)s+=failure_;
  else s+="incomplete";
  if(lease_.address){s+="\nIPv4: "+ip(lease_.address)+"\nMask: "+ip(lease_.mask)+"\nGateway: "+ip(lease_.router)+"\nDNS: "+(lease_.dns?ip(lease_.dns):"not provided")+"\nLease seconds: "+std::to_string(lease_.lease);}
  if(state_==State::Ready)s+="\nGateway MAC: "+mac(gateway_);
  return s;
 }
};
}
