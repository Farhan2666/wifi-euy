// SPDX-License-Identifier: GPL-2.0-only
#pragma once
#include "station_crypto.h"
#include "net_lab.h"
#include "sta/StationSm.h"
#include "sta/Ccmp.h"
#include <stdexcept>
namespace wifi_euy {
using net::Bytes;
class ProtectedLab {
 using Sm=devourer::sta::StationSm;
 StationCrypto& crypto_;Sm& sm_;net::Mac own_,ap_;
 Secret<16> pair_,group_;bool installed_=false,group_valid_=false;
 uint64_t pgen_=0,ggen_=0,txpn_=1;
 uint8_t gid_=0;devourer::sta::CcmpReplay pair_rx_,group_rx_;
public:
 unsigned mic_fail=0,replayed=0,rx_ok=0,tx_ok=0;
 ProtectedLab(StationCrypto& c,Sm& s,net::Mac own,net::Mac ap):crypto_(c),sm_(s),own_(own),ap_(ap){}
 void keys(){
  auto& k=sm_.supplicant();
  if(!sm_.keyed()||!k.ptk_valid())throw std::runtime_error("No active WPA2 keys");
  if(installed_){
   if(pgen_!=k.ptk_generation()||ggen_!=k.gtk_generation()||group_valid_!=k.gtk_valid())throw std::runtime_error("Rekey requires a new session");
   return;
  }
  std::memcpy(pair_.bytes.data(),k.tk(),16);pgen_=k.ptk_generation();
  ggen_=k.gtk_generation();group_valid_=k.gtk_valid();
  if(group_valid_){std::memcpy(group_.bytes.data(),k.gtk(),16);gid_=k.gtk_key_id();group_rx_.seed(k.gtk_rsc());}
  installed_=true;
 }
 Bytes transmit(const Bytes& eth,uint16_t seq){
  using namespace devourer::sta;
  keys();if(eth.size()<14||eth.size()>1514||!net::eq(eth.data()+6,own_))return {};
  uint16_t type=net::u16(eth.data()+12);if(type!=0x0800&&type!=0x0806)return {};
  uint8_t msdu[1514]{},da[6]{},sa[6]{};size_t n=eth_to_msdu(eth.data(),eth.size(),msdu,sizeof msdu,da,sa);
  if(!n)return {};
  auto h=data_hdr_to_ds(ap_.data(),own_.data(),da,true,seq);
  if(txpn_>kCcmpPnMax)throw std::runtime_error("CCMP packet number exhausted");
  const uint64_t pn=txpn_++; // never reuse a PN, even on a USB send failure
  Bytes out(ccmp_encrypted_len(h.size(),n));
  size_t wrote=ccmp_encrypt(crypto_,pair_.bytes.data(),h.data(),h.size(),own_.data(),pn,0,msdu,n,out.data(),out.size());
  mbedtls_platform_zeroize(msdu,sizeof msdu);
  if(!wrote)return {};out.resize(wrote);++tx_ok;return out;
 }
 Bytes receive(const Bytes& f){
  using namespace devourer::sta;
  keys();if(f.size()<24)return {};
  const auto* p=f.data();uint8_t fc0=p[0],fc1=p[1];
  if((fc0!=kFcData&&!is_qos_data(fc0))||(fc0&0x40)||!(fc1&kFcFromDs)||(fc1&kFcToDs)||
     !(fc1&kFcProtected)||(fc1&kFcMoreFrag)||(p[22]&15)||!net::eq(p+10,ap_))return {};
  bool ours=net::eq(p+4,own_),group=(p[4]&1)!=0;if(!ours&&!group)return {};
  size_t h=data_hdr_len(fc0,fc1);if(h<24||f.size()<h+17||(is_qos_data(fc0)&&(p[24]&0x80)))return {};
  uint8_t id=ccmp_key_id(p+h);bool pair=id==0;
  if((pair&&!ours)||(!pair&&(!group_valid_||id!=gid_)))return {};
  auto& key=pair?pair_.bytes:group_.bytes;
  Bytes plain(ccmp_decrypted_len(f.size(),h));size_t n=0;uint64_t pn=0;
  if(!ccmp_decrypt(crypto_,key.data(),p,f.size(),h,p+10,plain.data(),plain.size(),&n,&pn)){++mic_fail;return {};}
  auto& win=pair?pair_rx_:group_rx_;int tid=pair&&is_qos_data(fc0)?p[24]&15:CcmpReplay::kNonQosTid;
  if(!win.accept(pn,tid)){++replayed;mbedtls_platform_zeroize(plain.data(),plain.size());return {};}
  ++rx_ok;Bytes eth;
  if(is_ethertype_snap(plain.data(),n)){
   uint16_t type=net::u16(plain.data()+6);
   // This bounded experiment deliberately stops rather than attempt a rekey.
   if(type==0x888e&&ours&&pair){mbedtls_platform_zeroize(plain.data(),plain.size());throw std::runtime_error("AP requested protected EAPOL/rekey; restart required");}
   if(type==0x0800||type==0x0806){
    eth.resize(n+6);size_t len=msdu_to_eth(data_da(p,fc1),data_sa(p,fc1),plain.data(),n,eth.data(),eth.size());
    eth.resize(len);
   }
  }
  mbedtls_platform_zeroize(plain.data(),plain.size());return eth;
 }
};
}
