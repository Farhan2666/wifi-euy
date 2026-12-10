#include "ip_bridge.h"
#include <cstdio>
#include <stdexcept>
using namespace wifi_euy::net;
void check(bool p,const char* s){if(!p)throw std::runtime_error(s);std::printf("PASS %s\n",s);}
const Mac own{2,1,2,3,4,5},gw{2,5,4,3,2,1},peer{2,6,7,8,9,10};
constexpr uint32_t addr=0xc0a80164,router=0xc0a80101,local=0xc0a8010a,remote=0x08080808;
Bytes ip(uint32_t from,uint32_t to){
 auto f=udp_frame(gw,own,from,to,1234,53,Bytes{1,2,3});return Bytes(f.begin()+14,f.end());
}
int main(){
 Offer lease{5,addr,router,0xffffff00,router,remote,3600};IpBridge b(own,lease,gw);
 auto x=b.from_tun(ip(addr,remote),0);check(x.size()==1&&eq(x[0].data(),gw)&&u16(x[0].data()+12)==0x0800,"default gateway route");
 check(b.from_tun(ip(local,remote),0).empty(),"reject spoofed source");
 auto bad=ip(addr,remote);bad[8]^=1;check(b.from_tun(bad,0).empty(),"reject invalid checksum");
 check(b.from_tun(ip(addr,0xc0a801ff),0).empty(),"reject subnet broadcast");
 x=b.from_tun(ip(addr,local),0);check(x.size()==1&&u16(x[0].data()+12)==0x0806,"ARP local destination");
 check(b.from_tun(ip(addr,local),10).empty(),"queue unresolved neighbor");
 auto rx=b.receive(arp_answer(peer,local,own,addr),20);check(rx.air.size()==2&&eq(rx.air[0].data(),peer),"resolve and flush neighbor");
 x=b.from_tun(ip(addr,local),21);check(x.size()==1&&eq(x[0].data(),peer),"cache neighbor");
 auto f=ip_eth(gw,own,ip(remote,addr));rx=b.receive(f,22);check(rx.ip.size()==31,"forward incoming IP to TUN");
 check(b.receive(ip_eth(gw,peer,ip(remote,addr)),23).ip.empty(),"reject wrong ethernet destination");
 check(b.receive(ip_eth(gw,own,ip(remote,local)),24).ip.empty(),"reject wrong IPv4 destination");
 rx=b.receive(arp_request(peer,local,addr),25);check(rx.air.size()==1&&u16(rx.air[0].data()+20)==2,"answer local ARP");
 try{b.receive(arp_answer(peer,addr,own,addr),26);throw std::logic_error("conflict accepted");}catch(const std::runtime_error&){check(true,"stop on IP conflict");}
 IpBridge t(own,lease,gw);t.from_tun(ip(addr,local),0);check(t.tick(1000).size()==1&&t.tick(2000).size()==1&&t.tick(3000).empty()&&t.dropped==1,"bounded ARP retries");
}
