// Reuse the pinned upstream synthetic AP fixture. No radio, kernel TAP, or real AP.
#define main upstream_station_sm_test_main
#include "station_sm_selftest.cpp"
#undef main
#include "protected_lab.h"
#include <stdexcept>
using namespace devourer::sta;
using wifi_euy::net::Bytes;
using wifi_euy::net::Mac;
int main(){
 wifi_euy::StationCrypto crypto;
 StationSm sm;BssTable table;FixtureAp ap;
 uint8_t nonce[32];std::memset(nonce,0x19,32);
 if(!sm.configure(crypto,kSsid,kPsk,kOwn)||!sm.join(*discovered(table),nonce,0))return 1;
 pump(sm,ap,0);if(!sm.keyed()||!ap.saw_msg4)return 2;
 Mac own{},bssid{};std::copy_n(kOwn,6,own.begin());std::copy_n(kBssid,6,bssid.begin());
 wifi_euy::ProtectedLab link(crypto,sm,own,bssid);link.keys();
 auto eth=wifi_euy::net::arp_request(own,0xc0a80164,0xc0a80101);
 auto tx=link.transmit(eth,1);check(!tx.empty()&&ccmp_header_pn(tx.data()+24)==1,"first pairwise PN");
 auto incoming=[&](const uint8_t* da,const uint8_t* key,uint8_t id,uint64_t pn,const Bytes& body){
  auto h=data_hdr_from_ds(da,kBssid,kBssid,true,1);
  Bytes f(ccmp_encrypted_len(h.size(),body.size()));
  if(!ccmp_encrypt(ap.crypto,key,h.data(),h.size(),kBssid,pn,id,body.data(),body.size(),f.data(),f.size()))throw std::runtime_error("fixture encryption failed");
  return f;
 };
 auto group_body=[](){Bytes b;append_llc_snap(b,0x0800);b.insert(b.end(),20,0x45);return b;}();
 auto old_group=incoming(wifi_euy::net::broadcast.data(),ap.gtk,1,1,group_body);
 Bytes response;
 check(!link.receive(old_group,1,2,&response).empty(),"old GTK data received");
 check(link.receive(old_group,2,3,&response).empty()&&link.replayed==1,"old group PN replay rejected");
 uint8_t gtk2[16];std::memset(gtk2,0x62,16);
 auto msg=ap.group1(gtk2,2);Bytes g1;append_llc_snap(g1,0x888e);g1.insert(g1.end(),msg.begin(),msg.end());
 auto rekey=incoming(kOwn,ap.ptk+32,0,1,g1);
 auto corrupt=rekey;corrupt.back()^=1;
 check(link.receive(corrupt,3,4,&response).empty()&&response.empty()&&link.group_rekeys==0,"corrupt rekey MIC rejected");
 check(link.receive(rekey,4,5,&response).empty()&&!response.empty()&&link.group_rekeys==1,"group rekey response encrypted");
 if(response.empty())return 3;
 check(ccmp_header_pn(response.data()+24)==2,"GTK update preserves pairwise TX PN");
 Bytes plain(ccmp_decrypted_len(response.size(),24));size_t n=0;uint64_t pn=0;
 EapolKey reply;
 check(ccmp_decrypt(ap.crypto,ap.ptk+32,response.data(),response.size(),24,kOwn,plain.data(),plain.size(),&n,&pn)
      &&n>8&&is_ethertype_snap(plain.data(),n)&&parse_eapol_key(plain.data()+8,n-8,&reply)
      &&!reply.pairwise()&&eapol_mic_ok(ap.crypto,ap.ptk,reply)==MicCheck::Ok,"AP verifies encrypted group response");
 auto new_group=incoming(wifi_euy::net::broadcast.data(),gtk2,2,1,group_body);
 check(!link.receive(new_group,5,6,&response).empty(),"new GTK receives data");
 check(link.receive(old_group,6,7,&response).empty(),"old GTK refused");
 auto repeat=incoming(kOwn,ap.ptk+32,0,2,g1);
 check(link.receive(repeat,7,8,&response).empty()&&!response.empty()&&link.group_rekeys==1,"EAPOL retry does not reinstall GTK");
 check(link.receive(new_group,8,9,&response).empty(),"GTK retry preserves replay state");
 auto tx2=link.transmit(eth,10);check(!tx2.empty()&&ccmp_header_pn(tx2.data()+24)==4,"TX PN remains monotonic across rekey and retry");
 Bytes pair;append_llc_snap(pair,0x888e);auto m1=ap.msg1();pair.insert(pair.end(),m1.begin(),m1.end());
 bool refused=false;try{link.receive(incoming(kOwn,ap.ptk+32,0,3,pair),9,11,&response);}catch(const std::runtime_error&){refused=true;}
 check(refused,"pairwise rekey stops session");
 std::printf("WiFi Euy GTK bridge: %d failed\n",g_fail);return g_fail?1:0;
}
