// SPDX-License-Identifier: GPL-2.0-only
#pragma once
#include "station_radio.h"
#include "mt7601_frames.h"
#include <atomic>
#include <chrono>
#include <thread>

namespace wifi_euy::mt7601 {
/**
 * Exclusive prepared station transport. Only receive() runs on the RX
 * worker; other methods run on its owner. A future USB implementation must
 * allow arm/send concurrently with bounded receives, with separate control
 * and packet endpoints; never install hardware encryption keys.
 * All receive calls must finish within their timeout, including detach.
 * prepare must open only a validated channel for the given addresses, with
 * receive ready and no host data TX until arm. close must restore/disable
 * the radio and drain/release all resources even after partial prepare.
 * No physical implementation or capability is supplied by this header.
 */
class StationPort {
public:
 enum class Read {timeout,data,disconnected};
 virtual ~StationPort()=default;
 virtual bool capable() const noexcept=0;
 virtual bool prepare(uint8_t channel,const Mac& own,const Mac& bssid)=0;
 virtual Read receive(Bytes& aggregate,unsigned timeout_ms)=0;
 virtual bool arm(const Mac& own,const Mac& bssid,uint8_t wcid)=0;
 virtual size_t send(const Bytes& packet,unsigned timeout_ms)=0;
 virtual bool close() noexcept=0;
};
class StationAdapter final:public wifi_euy::StationRadio {
 StationPort& port;
 const Mac own,ap;
 const uint8_t channel;
 const Fcs fcs;
 bool attempted=false,prepared=false,armed=false,closed=false,restored=false;
 std::atomic<bool> stop{false},entered{false},running{false},fault{false};
public:
 StationAdapter(StationPort& p,uint8_t ch,Mac address,Mac target,Fcs mode):
  port(p),own(address),ap(target),channel(ch),fcs(mode){}
 StationAdapter(const StationAdapter&)=delete;
 StationAdapter& operator=(const StationAdapter&)=delete;
 // Caller must join the RX worker before destruction.
 ~StationAdapter() override{stop_rx();if(!running.load())clear();}
 bool station_supported() override{
  return !attempted&&!closed&&channel>=1&&channel<=11&&identity_ok(own,ap)&&
    (fcs==Fcs::present||fcs==Fcs::absent)&&port.capable();
 }
 void prepare(uint8_t ch) override{
  if(ch!=channel||!station_supported()||stop.load())throw std::runtime_error("MT7601U preparation refused");
  attempted=true;
  try{
   if(!port.prepare(channel,own,ap))throw std::runtime_error("MT7601U port preparation failed");
   prepared=true;
  }catch(...){fault=true;clear();throw;}
 }
 bool permanent_mac(Mac& result) override{
  if(!prepared||closed||fault.load())return false;
  result=own;return true;
 }
 void start_rx(const Rx& rx) override{
  if(entered.exchange(true))throw std::runtime_error("MT7601U RX cannot restart");
  if(!prepared||closed||!rx)throw std::runtime_error("MT7601U RX not prepared");
  if(stop.load())return;
  running=true;
  struct Done{std::atomic<bool>& flag;~Done(){flag=false;}} done{running};
  unsigned malformed=0;
  try{
   while(!stop.load()){
    Bytes usb;
    auto state=port.receive(usb,100);
    if(stop.load())break;
    if(state==StationPort::Read::disconnected)throw std::runtime_error("MT7601U transport detached");
    if(state==StationPort::Read::timeout){
     if(!usb.empty())throw std::runtime_error("Unexpected data on RX timeout");
     // Prevent an immediately returning port from busy spinning.
     std::this_thread::sleep_for(std::chrono::milliseconds(1));continue;
    }
    if(state!=StationPort::Read::data)throw std::runtime_error("Unknown RX completion");
    RxResult parsed;
    try{
     if(usb.empty())throw std::invalid_argument("Empty RX completion");
     parsed=rx_packets(usb,own,ap,fcs);
    }catch(const std::invalid_argument&){
     if(++malformed>=3)throw std::runtime_error("Repeated malformed MT7601U USB RX aggregates");
     continue;
    }
    malformed=0;
    for(const auto& frame:parsed.frames){
     if(stop.load())break;
     rx(frame.data(),frame.size());
    }
   }
  }catch(...){fault=true;stop=true;throw;}
 }
 void stop_rx() override{stop.store(true);}
 bool arm(const Mac& address,const Mac& target) override{
  if(!prepared||closed||armed||fault.load()||stop.load()||address!=own||target!=ap)return false;
  try{
   if(!port.arm(own,ap,1)){fault=true;stop=true;return false;}
   armed=true;return true;
  }catch(...){fault=true;stop=true;return false;}
 }
 bool send_mpdu(const Bytes& frame) override{
  if(!prepared||closed||!armed||stop.load()||fault.load())return false;
  if(!outgoing(frame,own,ap))return false;
  try{
   const auto usb=tx_packet(frame,own,ap,1);
   return port.send(usb,500)==usb.size(); // only transport acceptance
  }catch(...){fault=true;stop=true;return false;}
 }
 bool clear() override{
  stop_rx();
  if(running.load())return false; // owner must join worker first
  if(closed)return restored;
  closed=true;armed=false;prepared=false;
  restored=!attempted||port.close();
  return restored;
 }
};
}
