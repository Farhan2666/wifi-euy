#include "net_lab.h"
#include <stdexcept>
#include <cstdio>
using namespace wifi_euy::net;
void check(bool p,const char* n){if(!p)throw std::runtime_error(n);std::printf("PASS %s\n",n);}
const Mac own{2,1,2,3,4,5},router{2,9,8,7,6,5},other{2,4,5,6,7,8};
constexpr uint32_t xid=0x12345678,addr=0xc0a80164,gw=0xc0a80101;
Bytes server(uint8_t type,uint32_t id=xid,uint32_t mask=0xffffff00,uint32_t address=addr){
 Bytes b(240);b[0]=2;b[1]=1;b[2]=6;w32(b.data()+4,id);w32(b.data()+16,address);std::copy(own.begin(),own.end(),b.begin()+28);w32(b.data()+236,0x63825363);
 b.insert(b.end(),{53,1,type});option(b,54,gw);option(b,1,mask);option(b,3,gw);option(b,6,0x08080808);option(b,51,3600);b.push_back(255);
 return udp_frame(broadcast,router,gw,0xffffffff,67,68,b);
}
Bytes arp(uint32_t from,uint32_t to,const Mac& src,const Mac& dest){
 auto f=ethernet(dest,src,0x0806,28);auto* a=f.data()+14;w16(a,1);w16(a+2,0x0800);a[4]=6;a[5]=4;w16(a+6,2);
 std::copy(src.begin(),src.end(),a+8);w32(a+14,from);std::copy(dest.begin(),dest.end(),a+18);w32(a+24,to);return f;
}
int main(){
 auto d=request(own,xid,1);
 check(u16(d.data()+12)==0x0800&&checksum(d.data()+14,20)==0&&u32(d.data()+46)==xid,"DHCP discover wire");
 auto f=server(2);check(reply(f,own,xid).has_value(),"parse DHCP offer");
 check(!reply(server(2,xid+1),own,xid),"reject wrong transaction");
 f.back()^=1;check(!reply(f,own,xid),"reject corrupt UDP checksum");
 f=server(2);f.resize(100);check(!reply(f,own,xid),"reject truncated reply");
 auto bad=reply(server(5,xid,0xff00ff00),own,xid);check(bad&&!valid_lease(*bad),"reject noncontiguous mask");
 DhcpLab lab(own,xid);check(!lab.tick(0).empty(),"discover scheduled");
 lab.receive(server(2),100);check(lab.state()==DhcpLab::State::Request&&!lab.tick(100).empty(),"request after offer");
 lab.receive(server(5,xid,0xffffff00,addr+1),200);check(lab.state()==DhcpLab::State::Request,"reject ACK for different address");
 lab.receive(server(5),300);check(lab.state()==DhcpLab::State::Probe,"accept valid lease");
 for(unsigned j=0;j<3;j++){auto a=lab.tick(300+j*1000);check(a.size()==42&&u32(a.data()+28)==0&&u32(a.data()+38)==addr,"ARP address conflict probe");}
 auto a=lab.tick(3300);check(a.size()==42&&u32(a.data()+28)==addr&&u32(a.data()+38)==gw,"ARP gateway resolution");
 lab.receive(arp(gw,addr,router,other),3400);check(lab.state()==DhcpLab::State::Gateway,"ignore wrong ARP recipient");
 lab.receive(arp(gw,addr,router,own),3500);check(lab.state()==DhcpLab::State::Ready&&lab.gateway_mac()==router,"gateway reachable via ARP");
 DhcpLab conflict_lab(own,xid);conflict_lab.receive(server(2),0);conflict_lab.receive(server(5),1);conflict_lab.receive(arp(addr,addr,other,own),2);check(conflict_lab.state()==DhcpLab::State::Failed,"address conflict stops lab");
 DhcpLab timeout(own,xid);for(unsigned t=0;t<=3300;t+=1100)timeout.tick(t);check(timeout.state()==DhcpLab::State::Failed,"bounded DHCP retries");
 DhcpLab nak(own,xid);nak.receive(server(2),0);nak.receive(server(6,xid,0,0),1);check(nak.state()==DhcpLab::State::Failed,"DHCP NAK stops lab");
}
