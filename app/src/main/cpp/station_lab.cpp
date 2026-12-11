// SPDX-License-Identifier: GPL-2.0-only
// Bounded infrastructure WPA2, protected DHCP and gateway ARP experiment.
// Reuses Devourer's StationSm and BssTable, not its privileged Linux TAP.
#include "station_lab.h"
#include "mt7601_station_radio.h"
#include "protected_lab.h"
#include "ip_bridge.h"
#include "lease_maintenance.h"
#include "RxPacket.h"
#include "RadiotapBuilder.h"
#include "sta/BssTable.h"
#include "sta/StationSm.h"
#include <atomic>
#include <chrono>
#include <deque>
#include <exception>
#include <fcntl.h>
#include <mutex>
#include <stdexcept>
#include <thread>
#include <unistd.h>
#include <cerrno>
#include <time.h>
#include <limits>
namespace wifi_euy {
namespace {
using namespace devourer::sta;
// CLOCK_BOOTTIME includes Android suspend, unlike steady_clock/CLOCK_MONOTONIC.
uint64_t boot_ms(){
 timespec t{};if(clock_gettime(CLOCK_BOOTTIME,&t)!=0)throw std::runtime_error("Suspend-aware clock unavailable");
 return uint64_t(t.tv_sec)*1000+uint64_t(t.tv_nsec)/1000000;
}
using Frame=std::vector<uint8_t>;
template<size_t N> void random_nonce(Secret<N>& nonce){
 int fd=open("/dev/urandom",O_RDONLY|O_CLOEXEC);if(fd<0)throw std::runtime_error("OS entropy unavailable");
 size_t pos=0;while(pos<nonce.bytes.size()){
  ssize_t n=read(fd,nonce.bytes.data()+pos,nonce.bytes.size()-pos);
  if(n<0&&errno==EINTR)continue;if(n<=0){close(fd);throw std::runtime_error("OS entropy read failed");}
  pos+=static_cast<size_t>(n);
 }close(fd);
}
struct RxQueue {
 std::mutex mu;std::deque<Frame> frames;std::atomic<unsigned> drops{0};std::atomic<bool> ended{false},fault{false};
};
class RxWorker {
 StationRadio& r;RxQueue& q;std::thread thread;
public:
 RxWorker(StationRadio& radio,RxQueue& queue,const std::array<uint8_t,6>& target,const std::array<uint8_t,6>& own):r(radio),q(queue),thread([&,target,own]{
  try{r.start_rx([&](const uint8_t* f,size_t n){
    if(!f||n<24||n>2304)return;
    if(std::memcmp(f+10,target.data(),6)!=0)return;
    if(f[0]==kFcBeacon||f[0]==kFcProbeResp){if(n<36)return;}
    else {
      bool ours=std::memcmp(f+4,own.data(),6)==0;
      bool group=(f[4]&1)!=0;
      if(!ours&&!group)return;
      if(f[0]==kFcAuth||f[0]==kFcAssocResp||f[0]==kFcDeauth||f[0]==kFcDisassoc){if(!ours)return;}
      else {
       if(f[0]!=kFcData&&!is_qos_data(f[0]))return;
       if(!(f[1]&kFcProtected)){
        size_t h=data_hdr_len(f[0],f[1]);
        if(!ours||n<h+8||!is_ethertype_snap(f+h,n-h)||f[h+6]!=0x88||f[h+7]!=0x8e)return;
       }
      }
    }
    std::lock_guard<std::mutex> lock(q.mu);
    if(q.frames.size()<128)q.frames.emplace_back(f,f+n);else q.drops++;
   });}catch(...){q.fault=true;}q.ended=true;
 }){}
 void stop(){
  while(!q.ended.load()){
   try{r.stop_rx();}catch(...){q.fault=true;}
   std::this_thread::sleep_for(std::chrono::milliseconds(50));
  }
  if(thread.joinable())thread.join();
 }
 ~RxWorker(){stop();}
 RxWorker(const RxWorker&)=delete;
};
struct Identity {
 StationRadio& radio;bool attempted=false;
 bool clear(){if(!attempted)return true;attempted=false;try{return radio.clear();}catch(...){return false;}}
 ~Identity(){clear();}
};
/* Existing Devourer Realtek adapter: preserve RX status/FCS filtering,
 * radiotap rate and station identity behavior at the backend boundary. */
class RealtekStationRadio final:public StationRadio {
 IRadio& radio;Frame radiotap;
public:
 explicit RealtekStationRadio(IRadio& r):radio(r){}
 bool station_supported() override{return radio.GetAdapterCaps().station_mode_ok;}
 void prepare(uint8_t ch) override{
  radio.InitWrite(SelectedChannel{ch,0,CHANNEL_WIDTH_20});
  radiotap=devourer::build_stream_radiotap(devourer::parse_tx_mode_str("6M"),false);
 }
 bool permanent_mac(std::array<uint8_t,6>& own) override{return radio.GetPermanentMacAddress(own.data());}
 void start_rx(const Rx& rx) override{
  radio.StartRxLoop([&](const Packet& p){
   if(p.RxAtrib.crc_err||p.RxAtrib.icv_err||p.RxAtrib.pkt_rpt_type!=RX_PACKET_TYPE::NORMAL_RX)return;
   size_t n=p.Data.size();if(p.RxAtrib.fcs_present){if(n<4)return;n-=4;}
   if(n<24||n>2304)return;
   rx(p.Data.data(),n);
  });
 }
 void stop_rx() override{radio.StopRxLoop();}
 bool arm(const std::array<uint8_t,6>& own,const std::array<uint8_t,6>& ap) override{
  return radio.SetStationIdentity(devourer::MacAddr{own},devourer::MacAddr{ap});
 }
 bool clear() override{return radio.ClearStationIdentity();}
 bool send_mpdu(const Frame& mpdu) override{
  Frame air=radiotap;air.insert(air.end(),mpdu.begin(),mpdu.end());
  return radio.send_packet(air.data(),air.size());
 }
};
}
std::string join_station(StationRadio& radio,uint8_t channel,const std::string& ssid,
                      const std::array<uint8_t,6>& target,const char* password,TunPort* tun){
 if(channel<1||channel>11||!radio.station_supported())throw std::runtime_error("Station mode refused");
 radio.prepare(channel);
 std::array<uint8_t,6> own{};
 if(!radio.permanent_mac(own))throw std::runtime_error("Adapter MAC unavailable");
 StationCrypto crypto;StationSm sm;BssTable table;table.set_wanted(ssid);
 if(!sm.configure(crypto,ssid,password,own.data()))throw std::runtime_error("WPA2 configuration refused");
 Secret<32> nonce;random_nonce(nonce);
 Secret<4> txid;random_nonce(txid);net::DhcpLab dhcp(own,net::u32(txid.bytes.data()));ProtectedLab link(crypto,sm,own,target);
 SeqCounter seq;RxQueue queue;
 Identity arm{radio};RxWorker rx(radio,queue,target,own);
 const uint64_t start=boot_ms();auto now=[&](){return static_cast<uint32_t>(std::min<uint64_t>(boot_ms()-start,std::numeric_limits<uint32_t>::max()));};
 unsigned sent=0,send_fail=0,heard=0,tun_drops=0;bool joined=false,network_started=false,m4_submitted=false;
 std::optional<net::IpBridge> bridge;std::optional<net::LeaseMaintenance> lease_maintenance;
 std::optional<net::GatewayWatch> gateway_watch;uint32_t vpn_until=0;unsigned consecutive_send_fail=0;bool retryable_loss=false,vpn_opened=false;
 struct CloseTun {TunPort* port;~CloseTun(){if(port)port->close();}} close_tun{tun};
 auto send=[&](const Frame& mpdu){
  if(!radio.send_mpdu(mpdu)){++send_fail;return false;}++sent;return true;
 };
 auto drain=[&](){
  Frame mpdu;
  while(sm.pop_tx(&mpdu)){
   assign_seq(mpdu,seq.next());
   if(send(mpdu)&&sm.keyed())m4_submitted=true;
  }
 };
 auto protected_send=[&](const Frame& eth){
  if(tun&&tun->stopped())throw std::runtime_error("VPN stopped");
  if(lease_maintenance)lease_maintenance->ensure(now());
  auto mpdu=link.transmit(eth,seq.next());if(mpdu.empty())throw std::runtime_error("CCMP transmit refused");
  const bool ok=send(mpdu);if(ok)consecutive_send_fail=0;else if(++consecutive_send_fail>=12)throw net::TransportLoss("Repeated USB transmit failure");
  return ok;
 };
 std::string outcome="BSS not observed or unsupported WPA2 parameters";unsigned status=0,reason=0;
 try{
  uint32_t network_at=0;
  while((bridge?now()<vpn_until:now()<23000)&&!queue.ended.load()){
   if(tun&&tun->stopped()){outcome="VPN test stopped";break;}
   if(lease_maintenance)lease_maintenance->ensure(now());
   std::deque<Frame> batch;{std::lock_guard<std::mutex> lk(queue.mu);batch.swap(queue.frames);}
   for(auto& f:batch){
    if(f[0]==kFcBeacon||f[0]==kFcProbeResp){if(table.observe(f.data(),f.size(),-50,channel,now()))++heard;}
    if(joined){
     if(tun&&tun->stopped())throw std::runtime_error("VPN stopped");
     sm.on_rx(f.data(),f.size(),now());
     if(network_started){
      if(!sm.keyed())throw std::runtime_error("WPA2 association lost");
      link.keys();
      Frame rekey;auto eth=link.receive(f,now(),seq.next(),&rekey);
      if(!rekey.empty()&&!send(rekey))throw std::runtime_error("GTK acknowledgement USB TX failed");
      if(!eth.empty()){
       if(bridge){
        lease_maintenance->ensure(now());gateway_watch->receive(eth,now());
        if(lease_maintenance->receive(eth,now()))continue;
        auto result=bridge->receive(eth,now());
        if(!result.ip.empty()&&!tun->write(result.ip))++tun_drops;
        for(const auto& e:result.air)protected_send(e);
       }else dhcp.receive(eth,now()-network_at);
      }
     }
    }
   }
   if(!joined){
    const BssEntry* b=table.find(target.data());
    if(b&&b->info.ssid==ssid&&b->info.channel==channel&&bss_is_wpa2_psk(b->info)){
     arm.attempted=true;
     if(!radio.arm(own,target)){outcome="Station identity refused";break;}
     if(!sm.join(*b,nonce.bytes.data(),now())){outcome="Station join refused";break;}
     joined=true;
    }
   }
   if(joined){
    sm.tick(now());drain();

    if(sm.state()==StationSm::State::Failed){outcome="Station protocol failed";break;}
    if(sm.keyed()&&m4_submitted){
     if(!network_started){link.keys();network_started=true;network_at=now();}
     if(!bridge&&dhcp.done()){
      if(dhcp.state()!=net::DhcpLab::State::Ready){outcome="WPA2 key installed; DHCP/ARP test failed";break;}
      if(!tun){outcome="Encrypted DHCP and gateway ARP completed; internet not verified";break;}
      auto lease=dhcp.lease();if(!net::ip_unicast(lease.dns))throw std::runtime_error("No usable DHCP DNS; refusing VPN");
      uint32_t duration=tun->duration_ms();
      if(duration<5000||duration>1800000)throw std::runtime_error("Unsupported VPN duration");
      lease_maintenance.emplace(own,lease,network_at,[]{Secret<4> fresh;random_nonce(fresh);return net::u32(fresh.bytes.data());});
      lease_maintenance->ensure(now());
      gateway_watch.emplace(own,dhcp.gateway_mac(),lease.address,lease.router,now());
      bridge.emplace(own,lease,dhcp.gateway_mac());
      if(!tun->open(lease))throw std::runtime_error("Android VPN establishment refused");
      vpn_opened=true;
      vpn_until=now()+duration;
      outcome="VPN IPv4 lab session ended; external internet not verified";
     }
     if(bridge){
      if(auto r=lease_maintenance->tick(now())){
       if(r->broadcast)protected_send(r->frame);
       else{
        Frame packet(r->frame.begin()+14,r->frame.end());
        for(const auto& e:bridge->from_tun(std::move(packet),now()))protected_send(e);
       }
      }
      auto heartbeat=gateway_watch->tick(now());if(!heartbeat.empty())protected_send(heartbeat);
      for(unsigned i=0;i<8;++i){
       lease_maintenance->ensure(now());if(tun->stopped())throw std::runtime_error("VPN stopped");
       auto packet=tun->read();if(packet.empty())break;
       for(const auto& e:bridge->from_tun(std::move(packet),now()))protected_send(e);
      }
      for(const auto& e:bridge->tick(now()))protected_send(e);
     }else{
      auto eth=dhcp.tick(now()-network_at);
      if(!eth.empty())protected_send(eth);
      if(now()-network_at>=15000){outcome="DHCP/ARP deadline reached";break;}
      outcome="WPA2 key installed; DHCP/ARP incomplete";
     }
    }else if(now()>=8500){outcome="WPA2 test timed out";break;}
   }
   std::this_thread::sleep_for(std::chrono::milliseconds(5));
  }
  status=sm.status();reason=static_cast<unsigned>(sm.fail_reason());
  if(queue.fault.load())outcome="Radio RX error";
  else if(queue.ended.load())outcome="Radio RX ended";
 }catch(const net::TransportLoss& e){retryable_loss=vpn_opened;outcome=std::string("Transport lost: ")+e.what();}
 catch(const std::exception& e){outcome=std::string("Station test stopped: ")+e.what();}catch(...){outcome="Station test I/O or protocol error";}
 if(tun)tun->close();
 // Leave only the AP we explicitly joined. Close RX before clearing identity.
 bool leave_ok=true;
 if(joined)try{sm.leave();drain();}catch(...){leave_ok=false;}
 rx.stop();
 const bool restored=arm.clear();
 if(!restored||!leave_ok||queue.fault.load())outcome="Radio cleanup or RX fault; unplug adapter and retest";
 else if(retryable_loss&&tun&&!tun->stopped())tun->mark_retryable();
 return outcome+"\nAP beacons: "+std::to_string(heard)+"\nTX accepted: "+std::to_string(sent)+
   "\nTX rejected: "+std::to_string(send_fail)+"\nRX queue drops: "+std::to_string(queue.drops.load())+
   "\nProtocol status: "+std::to_string(status)+" / reason enum: "+std::to_string(reason)+
   "\nIdentity restored: "+(restored?"yes":"NO")+
   "\nCCMP RX accepted: "+std::to_string(link.rx_ok)+" / bad MIC: "+std::to_string(link.mic_fail)+" / replay rejected: "+std::to_string(link.replayed)+" / GTK updates: "+std::to_string(link.group_rekeys)+"\n"+dhcp.report()+(bridge?"\nIPv4 outbound: "+std::to_string(bridge->to_air)+" / inbound: "+std::to_string(bridge->to_tun)+" / dropped: "+std::to_string(bridge->dropped+tun_drops):"")+(lease_maintenance?"\nDHCP renewals: "+std::to_string(lease_maintenance->renewed)+" / renewal requests: "+std::to_string(lease_maintenance->requests)+" / rebind requests: "+std::to_string(lease_maintenance->rebinding_requests):"")+(gateway_watch?"\nGateway ARP checks: "+std::to_string(gateway_watch->checks)+" / replies: "+std::to_string(gateway_watch->confirmed):"")+"\nTest ended. VPN closed; no persistent association. Internet not verified. DHCP lease may remain until expiry.";
}
std::string join_mt7601(mt7601::StationPort& port,mt7601::Fcs fcs,uint8_t channel,
                        const std::array<uint8_t,6>& own,const std::string& ssid,
                        const std::array<uint8_t,6>& target,const char* password,TunPort* tun){
 mt7601::StationAdapter backend(port,channel,own,target,fcs);
 // Existing engine owns and joins the RX worker before it returns.
 // Explicit close is also needed on early exits before arm was attempted.
 try{
  auto report=join_station(backend,channel,ssid,target,password,tun);
  if(!backend.clear())report+="\nMT7601U cleanup failed; unplug adapter before retest";
  return report;
 }catch(...){if(tun)tun->close();backend.clear();throw;}
}
std::string join_test(IRadio& radio,uint8_t channel,const std::string& ssid,
                      const std::array<uint8_t,6>& target,const char* password,TunPort* tun){
 RealtekStationRadio backend(radio);
 return join_station(backend,channel,ssid,target,password,tun);
}
}
