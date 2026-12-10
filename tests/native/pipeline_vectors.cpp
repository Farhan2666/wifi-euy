// SPDX-License-Identifier: GPL-2.0-only
// Integration fixture: real protocol/crypto and synthetic AP; no hardware or Android TUN.
#define main upstream_station_sm_test_main
#include "station_sm_selftest.cpp"
#undef main
#include "protected_lab.h"
#include "ip_bridge.h"
#include "lease_maintenance.h"
#include "mt7601_frames.h"
#include <stdexcept>
using namespace devourer::sta;
namespace net=wifi_euy::net;
using net::Bytes;
using net::Mac;
namespace {
constexpr uint32_t kLeaseIp=0xc0a80164,kGateway=0xc0a80101,kRemote=0xcb007109,kXid=0x12345678,kRenewXid=0x87654321;
const Mac kRouter{2,9,8,7,6,5};
unsigned passed=0;
void require(bool ok,const char* label){
 if(!ok)throw std::runtime_error(label);
 ++passed;std::printf("PASS %s\n",label);
}
Bytes dhcp_reply(const Mac& own,uint8_t type,uint32_t xid){
 Bytes b(240);b[0]=2;b[1]=1;b[2]=6;
 net::w32(b.data()+4,xid);net::w32(b.data()+16,kLeaseIp);
 std::copy(own.begin(),own.end(),b.begin()+28);net::w32(b.data()+236,0x63825363);
 b.insert(b.end(),{53,1,type});
 net::option(b,54,kGateway);net::option(b,1,0xffffff00);net::option(b,3,kGateway);
 net::option(b,6,kGateway);net::option(b,51,60);net::option(b,58,10);net::option(b,59,50);b.push_back(255);
 return net::udp_frame(own,kRouter,kGateway,0xffffffff,67,68,b);
}
// Synthetic adapter: encode TXINFO/TXWI then recover exactly the on-air MPDU;
// encode AP RXWI/DMA then use the production station decoder. No USB or RF.
namespace mt=wifi_euy::mt7601;
Bytes mt_tx(const Bytes& f,const Mac& own,const Mac& ap){
 auto packet=mt::tx_packet(f,own,ap,1);
 size_t h=mt::header_size(f.data(),f.size()),pad=h%4?2:0;
 if((mt::le16(packet.data()+10)&0xfff)!=f.size())throw std::runtime_error("TXWI length");
 Bytes air(packet.begin()+24,packet.begin()+24+h);
 air.insert(air.end(),packet.begin()+24+h+pad,packet.begin()+24+f.size()+pad);
 if(air!=f)throw std::runtime_error("MT TX round trip");
 return air;
}
Bytes mt_rx(const Bytes& f,const Mac& own,const Mac& ap){
 size_t dma=(28+f.size()+3)&~size_t(3);Bytes usb(dma+8,0);
 mt::w16(usb.data(),uint16_t(dma));mt::w32(usb.data()+8,uint32_t(f.size())<<16);
 std::copy(f.begin(),f.end(),usb.begin()+32);
 auto decoded=mt::rx_packets(usb,own,ap,mt::Fcs::absent);
 if(decoded.frames.size()!=1||decoded.frames[0]!=f)throw std::runtime_error("MT RX round trip");
 return std::move(decoded.frames[0]);
}
void mt_pump(StationSm& sm,FixtureAp& ap,const Mac& own,const Mac& bssid){
 for(unsigned round=0;round<8;round++){
  Bytes f;bool moved=false;
  while(sm.pop_tx(&f)){
   moved=true;auto response=ap.respond(mt_tx(f,own,bssid));
   if(!response.empty()){auto rx=mt_rx(response,own,bssid);sm.on_rx(rx.data(),rx.size(),0);}
   if(f[0]==kFcAssocReq&&ap.assoc_status==0&&ap.sends_msg1){
    auto rx=mt_rx(ap.eapol_frame(ap.msg1()),own,bssid);sm.on_rx(rx.data(),rx.size(),0);
   }
  }
  if(!moved)break;
 }
}
struct AirFixture {
 wifi_euy::ProtectedLab& link;FixtureAp& ap;Mac own,bssid;
 uint16_t seq=1;
 uint64_t down_pn=0,last_up_pn=0;
 Bytes protect_down(const Bytes& eth){
  if(eth.size()<14)throw std::runtime_error("short synthetic downlink");
  Bytes body;append_llc_snap(body,net::u16(eth.data()+12));
  body.insert(body.end(),eth.begin()+14,eth.end());
  auto h=data_hdr_from_ds(eth.data(),kBssid,eth.data()+6,true,seq++);
  Bytes f(ccmp_encrypted_len(h.size(),body.size()));
  auto n=ccmp_encrypt(ap.crypto,ap.ptk+32,h.data(),h.size(),kBssid,++down_pn,0,
                      body.data(),body.size(),f.data(),f.size());
  if(!n)throw std::runtime_error("synthetic AP encrypt failed");
  f.resize(n);return mt_rx(f,own,bssid);
 }
 Bytes down(const Bytes& eth,uint32_t now){auto f=protect_down(eth);return link.receive(f,now,seq++);}
 Bytes up(const Bytes& eth){
  if(eth.empty())throw std::runtime_error("missing station outbound Ethernet");
  auto f=mt_tx(link.transmit(eth,seq++),own,bssid);
  if(f.size()<40||!(f[1]&kFcProtected)||!(f[1]&kFcToDs)||!net::eq(f.data()+10,own))
   throw std::runtime_error("bad protected station header");
  Bytes plain(ccmp_decrypted_len(f.size(),24));size_t len=0;uint64_t pn=0;
  if(!ccmp_decrypt(ap.crypto,ap.ptk+32,f.data(),f.size(),24,kOwn,plain.data(),plain.size(),&len,&pn))
   throw std::runtime_error("AP could not decrypt station packet");
  if(pn<=last_up_pn)throw std::runtime_error("station TX PN reused");
  last_up_pn=pn;
  Bytes restored(len+6);
  restored.resize(msdu_to_eth(data_da(f.data(),f[1]),data_sa(f.data(),f[1]),plain.data(),len,restored.data(),restored.size()));
  if(restored!=eth)throw std::runtime_error("outbound Ethernet roundtrip mismatch");
  return restored;
 }
};
void run_pipeline(){
 wifi_euy::StationCrypto crypto;StationSm sm;BssTable table;FixtureAp ap;
 uint8_t nonce[32];std::memset(nonce,0x27,32);
 auto* bss=discovered(table);
 require(bss&&sm.configure(crypto,kSsid,kPsk,kOwn)&&sm.join(*bss,nonce,0),"configure and join discovered BSS");
 Mac own{},bssid{};std::copy_n(kOwn,6,own.begin());std::copy_n(kBssid,6,bssid.begin());
 mt_pump(sm,ap,own,bssid);
 require(sm.keyed()&&ap.saw_auth&&ap.saw_assoc&&ap.saw_msg4&&
    std::memcmp(sm.supplicant().ptk(),ap.ptk,48)==0,"WPA2 station/AP establish same PTK");
 wifi_euy::ProtectedLab link(crypto,sm,own,bssid);link.keys();
 AirFixture air{link,ap,own,bssid};net::DhcpLab dhcp(own,kXid);
 auto d=air.up(dhcp.tick(0));
 require(net::u16(d.data()+12)==0x0800&&net::u32(d.data()+46)==kXid&&d[282]==53&&d[284]==1,
     "AP decrypts DHCP DISCOVER");
 auto wrong=air.down(dhcp_reply(own,2,kXid+1),50);dhcp.receive(wrong,50);
 require(dhcp.state()==net::DhcpLab::State::Discover,"protected but wrong DHCP XID ignored");
 auto offer=dhcp_reply(own,2,kXid);auto offer_air=air.protect_down(offer);
 auto broken=offer_air;broken.back()^=0x80;
 require(link.receive(broken,90,air.seq++).empty()&&link.mic_fail==1,"tampered offer rejected before DHCP");
 auto decrypted=link.receive(offer_air,100,air.seq++);
 require(decrypted==offer,"valid offer decrypts after failed MIC");
 dhcp.receive(decrypted,100);
 require(dhcp.state()==net::DhcpLab::State::Request,"offer advances DHCP state");
 require(link.receive(offer_air,101,air.seq++).empty()&&link.replayed==1,"offer replay discarded");
 auto request=air.up(dhcp.tick(100));
 require(net::u32(request.data()+46)==kXid&&request[282]==53&&request[284]==3,"AP decrypts DHCP REQUEST");
 auto ack=dhcp_reply(own,5,kXid);auto ack_plain=air.down(ack,300);
 require(ack_plain==ack,"protected DHCP ACK roundtrip");
 dhcp.receive(ack_plain,300);
 require(dhcp.state()==net::DhcpLab::State::Probe,"ACK triggers address conflict probe");
 for(uint32_t now:{300u,1300u,2300u}){
  auto frame=air.up(dhcp.tick(now));
  require(frame.size()==42&&net::u16(frame.data()+12)==0x0806&&
       net::u32(frame.data()+28)==0&&net::u32(frame.data()+38)==kLeaseIp,"AP decrypts ARP address probe");
 }
 auto arp=air.up(dhcp.tick(3300));
 require(net::u32(arp.data()+28)==kLeaseIp&&net::u32(arp.data()+38)==kGateway,"AP decrypts gateway ARP query");
 auto arp_response=net::arp_answer(kRouter,kGateway,own,kLeaseIp);
 dhcp.receive(air.down(arp_response,3400),3400);
 require(dhcp.state()==net::DhcpLab::State::Ready&&dhcp.gateway_mac()==kRouter&&dhcp.lease().address==kLeaseIp,
     "encrypted DHCP plus gateway ARP complete");
 net::IpBridge bridge(own,dhcp.lease(),dhcp.gateway_mac());
 auto out=net::udp_frame(kRouter,own,kLeaseIp,kRemote,40000,12345,Bytes{1,3,5,7});
 Bytes packet(out.begin()+14,out.end());
 auto tx=bridge.from_tun(packet,3500);
 require(tx.size()==1&&net::eq(tx[0].data(),kRouter)&&air.up(tx[0])==out,"TUN outbound reaches simulated router via CCMP");
 auto in=net::udp_frame(own,kRouter,kRemote,kLeaseIp,12345,40000,Bytes{2,4,6,8});
 auto encrypted=air.protect_down(in);
 auto received=bridge.receive(link.receive(encrypted,3600,air.seq++),3600);
 require(received.ip==Bytes(in.begin()+14,in.end()),"CCMP downlink reaches simulated TUN unchanged");
 require(link.receive(encrypted,3601,air.seq++).empty(),"inbound data replay rejected");
 auto wrong_ip=net::udp_frame(own,kRouter,kRemote,kLeaseIp+1,12345,40000,Bytes{9});
 require(bridge.receive(air.down(wrong_ip,3700),3700).ip.empty(),"authenticated wrong IP destination rejected");
 net::LeaseMaintenance maintenance(own,dhcp.lease(),0,[]{return kRenewXid;});
 require(!maintenance.tick(9999),"no early DHCP renewal");
 auto renew=maintenance.tick(10000);require(renew&&!renew->broadcast,"DHCP T1 renewal");
 auto renew_tx=bridge.from_tun(Bytes(renew->frame.begin()+14,renew->frame.end()),10000);
 require(renew_tx.size()==1,"renewal routed through same bridge");
 auto renew_plain=air.up(renew_tx[0]);
 require(net::u32(renew_plain.data()+46)==kRenewXid&&net::u32(renew_plain.data()+54)==kLeaseIp,
     "AP decrypts fresh transaction and ciaddr");
 auto renew_ack=air.down(dhcp_reply(own,5,kRenewXid),10100);
 require(maintenance.receive(renew_ack,10100)&&maintenance.renewed==1,"protected renewal ACK maintains lease");
 require(!maintenance.tick(19999),"renewal advances deadline");
 net::GatewayWatch gateway(own,kRouter,kLeaseIp,kGateway,0);
 auto heartbeat=air.up(gateway.tick(20000));
 require(net::u32(heartbeat.data()+38)==kGateway,"gateway heartbeat protected");
 gateway.receive(air.down(arp_response,20100),20100);
 require(gateway.confirmed==1&&gateway.tick(40099).empty(),"authenticated gateway heartbeat confirmed");
 require(bridge.to_tun==1&&link.mic_fail==1&&link.replayed==2,"inbound filtering and counters consistent");
}
}
int main(){
 try{run_pipeline();std::printf("WiFi Euy end-to-end simulation: %u checks passed\n",passed);return 0;}
 catch(const std::exception& e){std::fprintf(stderr,"Pipeline FAIL after %u checks: %s\n",passed,e.what());return 1;}
}
