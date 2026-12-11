// SPDX-License-Identifier: GPL-2.0-only
#include "mt7601_station_radio.h"
#include <condition_variable>
#include <deque>
#include <mutex>
#include <cstdio>
namespace mt=wifi_euy::mt7601;
using mt::Bytes;using mt::Mac;
const Mac own{2,1,2,3,4,5},ap{2,6,7,8,9,10},other{2,11,12,13,14,15};
unsigned checks=0;
void check(bool ok,const char* label){if(!ok)throw std::runtime_error(label);++checks;std::printf("PASS %s\n",label);}
struct Fake final:mt::StationPort{
 std::mutex mu;std::condition_variable cv;std::deque<Bytes> pending;
 std::atomic<unsigned> reads{0};unsigned prepares=0,arms=0,sends=0,closes=0;
 bool supported=true,prepOk=true,armOk=true,closeOk=true,shortSend=false,detached=false;
 Bytes last;
 bool capable()const noexcept override{return supported;}
 bool prepare(uint8_t ch,const Mac& a,const Mac& b)override{++prepares;if(ch!=6||a!=own||b!=ap)throw std::runtime_error("prepare identity");return prepOk;}
 Read receive(Bytes& out,unsigned ms)override{
  if(ms!=100)throw std::runtime_error("RX timeout");
  std::unique_lock<std::mutex> lk(mu);++reads;
  cv.wait_for(lk,std::chrono::milliseconds(5),[&]{return detached||!pending.empty();});
  if(detached)return Read::disconnected;
  if(pending.empty())return Read::timeout;
  out=std::move(pending.front());pending.pop_front();return Read::data;
 }
 bool arm(const Mac& a,const Mac& b,uint8_t wcid)override{++arms;if(a!=own||b!=ap||wcid!=1)throw std::runtime_error("arm identity");return armOk;}
 size_t send(const Bytes& b,unsigned ms)override{++sends;last=b;if(ms!=500)throw std::runtime_error("TX timeout");return shortSend?b.size()-1:b.size();}
 bool close()noexcept override{++closes;return closeOk;}
 void push(Bytes b){std::lock_guard<std::mutex> lk(mu);pending.push_back(std::move(b));cv.notify_all();}
};
Bytes frame(bool tx,bool beacon=false,const Mac& peer=ap){
 Bytes f(beacon?36:36,0);
 f[0]=beacon?0x80:8;f[1]=beacon?0:tx?1:2;
 auto a1=tx?peer:own,a2=tx?own:peer;
 if(beacon)a1.fill(255);
 std::copy(a1.begin(),a1.end(),f.begin()+4);std::copy(a2.begin(),a2.end(),f.begin()+10);
 std::copy(peer.begin(),peer.end(),f.begin()+16);
 if(!beacon){const uint8_t e[]={0xaa,0xaa,3,0,0,0,0x88,0x8e,2,0,0,0};std::copy(e,e+12,f.begin()+24);}
 return f;
}
Bytes aggregate(const Bytes& f){
 size_t dma=(28+f.size()+3)&~size_t(3);Bytes b(dma+8,0);mt::w16(b.data(),uint16_t(dma));mt::w32(b.data()+8,uint32_t(f.size())<<16);
 std::copy(f.begin(),f.end(),b.begin()+32);return b;
}
int main(){try{
 Fake f;mt::StationAdapter a(f,6,own,ap,mt::Fcs::absent);
 check(a.station_supported(),"valid adapter capability");
 a.prepare(6);Mac mac{};check(a.permanent_mac(mac)&&mac==own,"permanent MAC propagated");
 check(!a.send_mpdu(frame(true))&&f.sends==0,"no TX before arm");
 std::vector<Bytes> received;std::mutex m;std::condition_variable cv;std::atomic<bool> fault{false};
 auto beacon=frame(false,true),eapol=frame(false);
 f.push(aggregate(frame(false,true,other)));f.push(aggregate(beacon));f.push(aggregate(eapol));
 std::thread rx([&]{try{a.start_rx([&](const uint8_t* p,size_t n){std::lock_guard<std::mutex> l(m);received.emplace_back(p,p+n);cv.notify_all();});}catch(...){fault=true;cv.notify_all();}});
 bool got=false;
 {std::unique_lock<std::mutex> l(m);got=cv.wait_for(l,std::chrono::seconds(2),[&]{return received.size()>=2||fault.load();});}
 // Ensure the worker is joined even if an assertion is about to fail.
 const bool wrong=!a.arm(own,other),armed=a.arm(own,ap);
 auto outgoing=frame(true);const bool sent=a.send_mpdu(outgoing);
 const bool foreign=!a.send_mpdu(frame(true,false,other));
 f.shortSend=true;const bool partial=!a.send_mpdu(outgoing);
 a.stop_rx();rx.join();
 check(got&&!fault&&received==std::vector<Bytes>{beacon,eapol},"bounded RX, selected BSSID and EAPOL");
 check(wrong&&armed&&f.arms==1&&sent&&foreign&&partial&&f.sends==2,"bound TX and short transfer refusal");
 check(f.last==mt::tx_packet(outgoing,own,ap,1),"actual MT7601U codec in StationRadio TX");
 check(!a.send_mpdu(outgoing)&&a.clear()&&a.clear()&&f.closes==1,"stop and idempotent close");
 Fake noJoin;mt::StationAdapter b(noJoin,6,own,ap,mt::Fcs::absent);b.prepare(6);b.stop_rx();
 b.start_rx([](const uint8_t*,size_t){throw std::runtime_error("late RX");});
 check(noJoin.reads==0&&b.clear()&&noJoin.closes==1,"stop before RX entry and cleanup before association");
 Fake failure;failure.prepOk=false;mt::StationAdapter c(failure,6,own,ap,mt::Fcs::absent);
 bool rejected=false;try{c.prepare(6);}catch(...){rejected=true;}
 check(rejected&&failure.closes==1&&!c.permanent_mac(mac),"partial prepare cleanup");
 Fake mismatch;mt::StationAdapter d(mismatch,6,own,ap,mt::Fcs::absent);rejected=false;try{d.prepare(11);}catch(...){rejected=true;}
 check(rejected&&mismatch.prepares==0,"channel mismatch no port I/O");
 Fake malformed;mt::StationAdapter e(malformed,6,own,ap,mt::Fcs::absent);e.prepare(6);
 for(int i=0;i<3;i++)malformed.push(Bytes{1,2,3,4,5});
 rejected=false;try{e.start_rx([](const uint8_t*,size_t){});}catch(...){rejected=true;}
 check(rejected&&malformed.reads==3&&!e.arm(own,ap)&&e.clear(),"malformed RX fault terminates session");
 Fake gone;gone.detached=true;mt::StationAdapter g(gone,6,own,ap,mt::Fcs::absent);g.prepare(6);
 rejected=false;try{g.start_rx([](const uint8_t*,size_t){});}catch(...){rejected=true;}
 check(rejected&&!g.send_mpdu(outgoing)&&g.clear(),"detached transport closes");
 Fake failedArm;failedArm.armOk=false;mt::StationAdapter k(failedArm,6,own,ap,mt::Fcs::absent);k.prepare(6);
 check(!k.arm(own,ap)&&!k.send_mpdu(outgoing)&&k.clear(),"failed identity arm refuses TX");
 Fake cleanup;cleanup.closeOk=false;mt::StationAdapter j(cleanup,6,own,ap,mt::Fcs::absent);j.prepare(6);
 check(!j.clear()&&!j.clear()&&cleanup.closes==1,"cleanup failure stays visible, no blind retry");
 std::printf("MT7601U station adapter: %u checks passed\n",checks);return 0;
}catch(const std::exception& e){std::fprintf(stderr,"MT7601U station adapter FAIL: %s\n",e.what());return 1;}}
