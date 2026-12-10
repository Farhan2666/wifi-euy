// SPDX-License-Identifier: GPL-2.0-only
#pragma once
// MT7601U station-only USB framing, not a physical radio driver.
// Format reference: Linux v6.12 mt7601u/{dma.h,dma.c,mac.h,tx.c,mac.c}.
// Copyright references: Felix Fietkau and Jakub Kicinski.
#include <array>
#include <vector>
#include <cstdint>
#include <cstddef>
#include <algorithm>
#include <stdexcept>
namespace wifi_euy::mt7601 {
using Bytes=std::vector<uint8_t>;
using Mac=std::array<uint8_t,6>;
inline uint16_t le16(const uint8_t* p){return uint16_t(p[0])|(uint16_t(p[1])<<8);}
inline uint32_t le32(const uint8_t* p){return uint32_t(le16(p))|(uint32_t(le16(p+2))<<16);}
inline void w16(uint8_t* p,uint16_t n){p[0]=uint8_t(n);p[1]=uint8_t(n>>8);}
inline void w32(uint8_t* p,uint32_t n){w16(p,uint16_t(n));w16(p+2,uint16_t(n>>16));}
inline bool same(const uint8_t* p,const Mac& m){return std::equal(m.begin(),m.end(),p);}
inline bool unicast(const Mac& m){return !(m[0]&1)&&std::any_of(m.begin(),m.end(),[](auto b){return b!=0;});}
inline bool identity_ok(const Mac& own,const Mac& ap){return unicast(own)&&unicast(ap)&&own!=ap;}
inline size_t header_size(const uint8_t* f,size_t n){
 if(n<24||(f[0]&3)||(f[1]&0x84)||(f[22]&15))return 0;
 if((f[0]&0x0c)==0)return 24;
 if(f[0]==0x08)return 24;
 if(f[0]==0x88&&n>=26&&!(f[24]&0x80))return 26; // no A-MSDU
 return 0;
}
inline bool eapol(const uint8_t* f,size_t n,size_t h){
 constexpr uint8_t snap[]={0xaa,0xaa,3,0,0,0,0x88,0x8e};
 return n>=h+sizeof(snap)+4&&std::equal(snap,snap+sizeof(snap),f+h);
}
inline bool protected_payload(const uint8_t* f,size_t n,size_t h){
 return n>=h+16&&(f[h+3]&0x20)!=0; // CCMP header/MIC shape only; not authentication
}
inline bool outgoing(const Bytes& f,const Mac& own,const Mac& ap){
 if(!identity_ok(own,ap)||f.size()>2304)return false;
 size_t h=header_size(f.data(),f.size());
 if(!h||!same(f.data()+4,ap)||!same(f.data()+10,own))return false;
 if((f[0]&0x0c)==0)
  return (f[0]==0xb0||f[0]==0x00||f[0]==0xc0||f[0]==0xa0)&&
     !(f[1]&0x43)&&same(f.data()+16,ap)&&f.size()>=h+2;
 return (f[1]&3)==1&&((f[1]&0x40)?protected_payload(f.data(),f.size(),h):eapol(f.data(),f.size(),h));
}
inline bool incoming(const Bytes& f,const Mac& own,const Mac& ap){
 if(!identity_ok(own,ap)||f.size()>2304)return false;
 size_t h=header_size(f.data(),f.size());
 if(!h||!same(f.data()+10,ap))return false;
 const bool ours=same(f.data()+4,own),group=(f[4]&1)!=0;
 if((f[0]&0x0c)==0){
  if((f[1]&0x43)||!same(f.data()+16,ap))return false;
  if(f[0]==0x80||f[0]==0x50)return (ours||group)&&f.size()>=36;
  return ours&&(f[0]==0xb0||f[0]==0x10||f[0]==0xc0||f[0]==0xa0)&&f.size()>=h+2;
 }
 return (f[1]&3)==2&&(ours||group)&&((f[1]&0x40)?
     protected_payload(f.data(),f.size(),h):ours&&eapol(f.data(),f.size(),h));
}
/** Prepared single-WCID station with software CCMP only.
 * Output: TXINFO(4), TXWI(20), MPDU with L2 header padding, align4, zero tail.
 * Uses EDCA, 6 Mbps OFDM, ACK requested; does not request new sequence numbers.
 * Returns bytes only; no USB send, no hardware key installation or RF ACK claim.
 */
inline Bytes tx_packet(const Bytes& frame,const Mac& own,const Mac& ap,uint8_t wcid){
 if(wcid>=128||!outgoing(frame,own,ap))throw std::invalid_argument("MT7601U station TX frame refused");
 const size_t h=header_size(frame.data(),frame.size()),pad=h%4?2:0;
 const size_t payload=(20+frame.size()+pad+3)&~size_t(3);
 Bytes out(4+payload+4,0);
 w32(out.data(),uint32_t(payload)|(1u<<19)|(1u<<24)|(2u<<25)); // raw 802.11/WIV/EDCA
 w16(out.data()+6,0x4000); // 6M OFDM
 out[8]=1;out[9]=wcid; // ACK required, preserve host seq
 w16(out.data()+10,uint16_t(frame.size()|(1u<<12))); // len, rate-derived status ID 1
 std::copy_n(frame.begin(),h,out.begin()+24);
 std::copy(frame.begin()+h,frame.end(),out.begin()+24+h+pad);
 return out;
}
inline uint32_t crc32(const uint8_t* b,size_t n){
 uint32_t crc=~0u;
 for(size_t i=0;i<n;i++){crc^=b[i];for(unsigned k=0;k<8;k++)crc=(crc>>1)^((crc&1)?0xedb88320u:0);}
 return ~crc;
}
enum class Fcs {absent,present};
struct RxResult {std::vector<Bytes> frames;unsigned segments=0,rejected=0;};
/** One completed USB aggregate. Explicit FCS mode must be established on hardware.
 * No payload from other BSSIDs or stations, no decrypted/fragmented/aggregated
 * frames. Outer malformed framing rejects the whole aggregate.
 */
inline RxResult rx_packets(const Bytes& data,const Mac& own,const Mac& ap,Fcs fcs){
 if(!identity_ok(own,ap)||data.size()>65536)throw std::invalid_argument("MT7601U RX aggregate refused");
 RxResult out;
 for(size_t pos=0;pos<data.size();){
  size_t remain=data.size()-pos;
  if(remain<=4&&std::all_of(data.begin()+pos,data.end(),[](auto b){return b==0;}))break;
  if(remain<40||out.segments>=256)throw std::invalid_argument("Truncated MT7601U RX descriptor");
  size_t dma=le16(data.data()+pos);
  if(dma<40||(dma&3)||dma+8>remain)throw std::invalid_argument("Invalid MT7601U RX DMA length");
  size_t end=pos+dma+8,start=pos+32;
  uint32_t info=le32(data.data()+pos+4),ctl=le32(data.data()+pos+8),fce=le32(data.data()+end-4);
  size_t mpdu=(ctl>>16)&0xfff,pad=(info&(1u<<14))?2:0;
  ++out.segments;
  bool ok=mpdu>=24&&mpdu<=2308&&mpdu+pad<=end-4-start&&(fce>>30)==0&&
      !(info&((1u<<3)|(7u<<8)|(1u<<11)|(1u<<12)|(1u<<15)|(1u<<16)));
  Bytes f;
  if(ok){
   size_t h=header_size(data.data()+start,mpdu);
   ok=h!=0;
   if(ok){
    f.reserve(mpdu);
    f.insert(f.end(),data.begin()+start,data.begin()+start+h);
    f.insert(f.end(),data.begin()+start+h+pad,data.begin()+start+mpdu+pad);
    if(fcs==Fcs::present){
     ok=f.size()>=28&&crc32(f.data(),f.size()-4)==le32(f.data()+f.size()-4);
     if(ok)f.resize(f.size()-4);
    }
    if(ok)ok=incoming(f,own,ap);
   }
  }
  if(ok)out.frames.push_back(std::move(f));else ++out.rejected;
  pos=end;
 }
 return out;
}
struct TxStatus {bool valid=false,ack_requested=false,success=false,aggregated=false;uint8_t wcid=0,pktid=0;uint16_t rate=0;};
inline TxStatus tx_status(uint32_t word){
 if(word==0xffffffffu||!(word&1))return {};
 return {true,bool(word&(1u<<7)),bool(word&(1u<<5)),bool(word&(1u<<6)),
     uint8_t(word>>8),uint8_t((word>>1)&15),uint16_t(word>>16)};
}
}
