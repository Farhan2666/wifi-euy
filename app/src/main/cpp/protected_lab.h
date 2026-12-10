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
 unsigned mic_fail=0,replayed=0,rx_ok=0,tx_ok=0,group_rekeys=0;
 ProtectedLab(StationCrypto& c,Sm& s,net::Mac own,net::Mac ap):crypto_(c),sm_(s),own_(own),ap_(ap){}
 void keys(){
  auto& k=sm_.supplicant();
  if(!sm_.keyed()||!k.ptk_valid())throw std::runtime_error("No active WPA2 keys");
  if(installed_){
   if(pgen_!=k.ptk_generation()||ggen_!=k.gtk_generation()||group_valid_!=k.gtk_valid())throw std::runtime_error("Unexpected key generation change; restart required");
   return;
  }
  std::memcpy(pair_.bytes.data(),k.tk(),16);pgen_=k.ptk_generation();
  ggen_=k.gtk_generation();group_valid_=k.gtk_valid();
  if(group_valid_){std::memcpy(group_.bytes.data(),k.gtk(),16);gid_=k.gtk_key_id();group_rx_.seed(k.gtk_rsc());}
  installed_=true;
 }
private:
 Bytes encrypt_msdu(const Bytes& body,const uint8_t da[6],uint16_t seq){
  using namespace devourer::sta;
  auto h=data_hdr_to_ds(ap_.data(),own_.data(),da,true,seq);
  if(txpn_>kCcmpPnMax)throw std::runtime_error("CCMP packet number exhausted");
  const uint64_t pn=txpn_++; // burn on every attempt; GTK must never reset this counter
  Bytes out(ccmp_encrypted_len(h.size(),body.size()));
  size_t wrote=ccmp_encrypt(crypto_,pair_.bytes.data(),h.data(),h.size(),own_.data(),pn,0,
                            body.data(),body.size(),out.data(),out.size());
  if(!wrote)return {};out.resize(wrote);++tx_ok;return out;
 }
 void update_group(){
  auto& k=sm_.supplicant();
  if(!sm_.keyed()||k.ptk_generation()!=pgen_)throw std::runtime_error("Pairwise rekey requires a new session");
  if(k.gtk_generation()==ggen_&&group_valid_==k.gtk_valid())return;
  if(!k.gtk_valid()||k.gtk_len()!=16)throw std::runtime_error("GTK unavailable after rekey");
  // Never reopen the replay window merely because an identical key's ID changed.
  if(group_valid_&&std::memcmp(group_.bytes.data(),k.gtk(),16)==0)
   throw std::runtime_error("GTK bytes unchanged on generation change");
  std::memcpy(group_.bytes.data(),k.gtk(),16);ggen_=k.gtk_generation();gid_=k.gtk_key_id();
  group_valid_=true;group_rx_.seed(k.gtk_rsc());++group_rekeys;
 }
public:
 Bytes transmit(const Bytes& eth,uint16_t seq){
  using namespace devourer::sta;
  keys();if(eth.size()<14||eth.size()>1514||!net::eq(eth.data()+6,own_))return {};
  uint16_t type=net::u16(eth.data()+12);if(type!=0x0800&&type!=0x0806)return {};
  Secret<1514> msdu;uint8_t da[6]{},sa[6]{};
  size_t n=eth_to_msdu(eth.data(),eth.size(),msdu.bytes.data(),msdu.bytes.size(),da,sa);
  if(!n)return {};
  Bytes body(msdu.bytes.begin(),msdu.bytes.begin()+n);
  struct Wipe {Bytes& b;~Wipe(){if(!b.empty())mbedtls_platform_zeroize(b.data(),b.size());}} wipe{body};
  return encrypt_msdu(body,da,seq);
 }
 Bytes receive(const Bytes& f,uint32_t now=0,uint16_t seq=0,Bytes* rekey_reply=nullptr){
  if(rekey_reply)rekey_reply->clear();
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
  Bytes plain(ccmp_decrypted_len(f.size(),h));
  struct Wipe {Bytes& b;~Wipe(){if(!b.empty())mbedtls_platform_zeroize(b.data(),b.size());}} wipe{plain};
  size_t n=0;uint64_t pn=0;
  if(!ccmp_decrypt(crypto_,key.data(),p,f.size(),h,p+10,plain.data(),plain.size(),&n,&pn)){++mic_fail;return {};}
  auto& win=pair?pair_rx_:group_rx_;int tid=pair&&is_qos_data(fc0)?p[24]&15:CcmpReplay::kNonQosTid;
  if(!win.accept(pn,tid)){++replayed;mbedtls_platform_zeroize(plain.data(),plain.size());return {};}
  ++rx_ok;Bytes eth;
  if(is_ethertype_snap(plain.data(),n)){
   uint16_t type=net::u16(plain.data()+6);
   if(type==0x888e){
    if(!ours||!pair)return {};
    EapolKey request{};
    if(!parse_eapol_key(plain.data()+kLlcSnapLen,n-kLlcSnapLen,&request))return {};
    // Pairwise rekey needs fresh SNonce support; refuse rather than reuse it.
    if(request.pairwise())throw std::runtime_error("Pairwise rekey requires a fresh association");
    if(!rekey_reply)throw std::runtime_error("Protected EAPOL reply port missing");
    Bytes reply;
    if(sm_.on_decrypted_msdu(plain.data(),n,now,&reply)){
     if(!reply.empty()){
      Bytes msdu;append_llc_snap(msdu,0x888e);msdu.insert(msdu.end(),reply.begin(),reply.end());
      *rekey_reply=encrypt_msdu(msdu,ap_.data(),seq);
      if(rekey_reply->empty())throw std::runtime_error("GTK reply encryption failed");
     }
     update_group();
    }
    return {};
   }
   if(type==0x0800||type==0x0806){
    eth.resize(n+6);size_t len=msdu_to_eth(data_da(p,fc1),data_sa(p,fc1),plain.data(),n,eth.data(),eth.size());
    eth.resize(len);
   }
  }
  mbedtls_platform_zeroize(plain.data(),plain.size());return eth;
 }
};
}
