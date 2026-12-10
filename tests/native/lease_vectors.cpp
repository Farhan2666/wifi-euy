#include "lease_maintenance.h"
#include <cstdio>
using namespace wifi_euy::net;
const Mac own{2,1,2,3,4,5},gw{2,5,4,3,2,1},other{2,6,7,8,9,10};
constexpr uint32_t addr=0xc0a80164,router=0xc0a80101,server=0xc0a80102,xid=0x11223344;
void check(bool ok,const char* label){if(!ok)throw std::runtime_error(label);std::printf("PASS %s\n",label);}
template<class F>void rejects(F f,const char* label){bool caught=false;try{f();}catch(const std::runtime_error&){caught=true;}check(caught,label);}
Offer lease(){return Offer{5,addr,server,0xffffff00,router,router,80,10,60};}
Bytes ack(uint8_t type=5,uint32_t id=xid,uint32_t ip=addr,uint32_t srv=server,uint32_t dns=router){
 Bytes b(240);b[0]=2;b[1]=1;b[2]=6;w32(b.data()+4,id);w32(b.data()+16,ip);
 std::copy(own.begin(),own.end(),b.begin()+28);w32(b.data()+236,0x63825363);
 b.insert(b.end(),{53,1,type});option(b,54,srv);option(b,1,0xffffff00);option(b,3,router);option(b,6,dns);
 option(b,51,80);option(b,58,10);option(b,59,60);b.push_back(255);
 return udp_frame(broadcast,gw,srv,0xffffffff,67,68,b);
}
Bytes arp(const Mac& mac){
 Bytes f=ethernet(own,mac,0x0806,28);auto* a=f.data()+14;
 w16(a,1);w16(a+2,0x0800);a[4]=6;a[5]=4;w16(a+6,2);
 std::copy(mac.begin(),mac.end(),a+8);w32(a+14,router);
 std::copy(own.begin(),own.end(),a+18);w32(a+24,addr);return f;
}
int main(){
 auto l=lease();unsigned rnd=0;
 LeaseMaintenance m(own,l,0,[&]{++rnd;return xid;});
 check(!m.tick(9999),"before T1 no request");
 auto req=m.tick(10000);check(req&&!req->broadcast&&rnd==1,"renew at T1");
 auto& f=req->frame;
 check(u32(f.data()+26)==addr&&u32(f.data()+30)==server&&u32(f.data()+54)==addr,"renew uses ciaddr and unicast destination");
 check(u32(f.data()+46)==xid&&checksum(f.data()+14,20)==0,"renew XID and checksum");
 bool bad=false;for(size_t k=42+240;k<f.size();){uint8_t t=f[k++];if(t==255)break;if(!t)continue;if(t==50||t==54)bad=true;k+=1+f[k];}
 check(!bad,"no selecting-only DHCP options on renew");
 check(m.receive(ack(5,xid+1),10001)&&m.renewed==0,"wrong transaction consumed not accepted");
 check(m.receive(ack(5,xid,addr,server+1),10002)&&m.renewed==0,"wrong server ignored before rebind");
 check(m.receive(ack(),11000)&&m.renewed==1,"same lease renewed");
 check(!m.tick(19999)&&m.tick(20000).has_value()&&rnd==2,"renew resets deadline conservatively");
 LeaseMaintenance b(own,l,0,[]{return xid;});b.tick(10000);
 auto br=b.tick(60000);check(br&&br->broadcast&&u32(br->frame.data()+30)==0xffffffff,"rebind uses broadcast");
 check(b.receive(ack(5,xid,addr,server+1),61000)&&b.renewed==1,"same network rebound to alternate server");
 LeaseMaintenance c(own,l,0,[]{return xid;});c.tick(10000);
 rejects([&]{c.receive(ack(6,xid,0),11000);},"NAK fails closed");
 LeaseMaintenance d(own,l,0,[]{return xid;});d.tick(10000);
 rejects([&]{d.receive(ack(5,xid,addr,server,0x08080808),11000);},"changed DNS requires reconnect");
 LeaseMaintenance e(own,l,0,[]{return xid;});
 rejects([&]{e.tick(79000);},"expired lease cannot continue");
 auto parsed=reply(ack(),own,xid,addr);
 check(parsed&&parsed->t1==10&&parsed->t2==60,"parse T1 and T2 options");
 GatewayWatch g(own,gw,addr,router,0);
 check(g.tick(19999).empty()&&g.tick(20000).size()==42,"heartbeat scheduled");
 g.receive(arp(gw),20001);check(g.confirmed==1&&g.tick(40000).empty(),"expected gateway renews watchdog");
 g.tick(40001);rejects([&]{g.receive(arp(other),40002);},"gateway MAC change fails closed");
 GatewayWatch h(own,gw,addr,router,0);h.tick(20000);h.tick(22000);h.tick(24000);
 rejects([&]{h.tick(26000);},"three unanswered heartbeats stop link");
}
