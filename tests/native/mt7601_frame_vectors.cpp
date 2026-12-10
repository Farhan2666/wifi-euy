// SPDX-License-Identifier: GPL-2.0-only
#include "mt7601_frames.h"
#include <cstdio>
namespace mt=wifi_euy::mt7601;
using mt::Bytes;
const mt::Mac own{2,1,2,3,4,5},ap{2,6,7,8,9,10},other{2,11,12,13,14,15};
unsigned count=0;
void check(bool ok,const char* label){if(!ok)throw std::runtime_error(label);++count;std::printf("PASS %s\n",label);}
template<class F> void reject(F f,const char* label){bool refused=false;try{f();}catch(const std::invalid_argument&){refused=true;}check(refused,label);}
Bytes mpdu(bool tx,bool qos=false,bool protect=true){
 size_t h=qos?26:24;Bytes f(h+(protect?25:12),0);
 f[0]=qos?0x88:8;f[1]=(tx?1:2)|(protect?0x40:0);
 auto a1=tx?ap:own,a2=tx?own:ap;
 std::copy(a1.begin(),a1.end(),f.begin()+4);std::copy(a2.begin(),a2.end(),f.begin()+10);
 std::copy(other.begin(),other.end(),f.begin()+16);
 if(protect){f[h]=1;f[h+3]=0x20;}else{
  const uint8_t e[]={0xaa,0xaa,3,0,0,0,0x88,0x8e,2,0,0,0};std::copy(e,e+12,f.begin()+h);
 }
 return f;
}
Bytes rx(Bytes f,uint32_t flags=0,uint32_t type=0,bool pad=false,bool fcs=false){
 size_t h=mt::header_size(f.data(),f.size());
 if(fcs){uint32_t crc=mt::crc32(f.data(),f.size());size_t n=f.size();f.resize(n+4);mt::w32(f.data()+n,crc);}
 size_t dma=(28+f.size()+(pad?2:0)+3)&~size_t(3);Bytes b(dma+8,0);
 mt::w16(b.data(),uint16_t(dma));mt::w32(b.data()+4,flags|(pad?1u<<14:0));mt::w32(b.data()+8,uint32_t(f.size())<<16);
 mt::w32(b.data()+b.size()-4,type<<30);
 if(pad){std::copy_n(f.begin(),h,b.begin()+32);std::copy(f.begin()+h,f.end(),b.begin()+34+h);}
 else std::copy(f.begin(),f.end(),b.begin()+32);
 return b;
}
int main(){try{
 auto up=mpdu(true),q=mpdu(true,true),down=mpdu(false),dq=mpdu(false,true);
 auto t=mt::tx_packet(up,own,ap,1);
 check(mt::le32(t.data())==((1u<<19)|(1u<<24)|(2u<<25)|((20+up.size()+3)&~size_t(3))),"TXINFO flags and alignment");
 check(mt::le16(t.data()+6)==0x4000&&t[8]==1&&t[9]==1&&mt::le16(t.data()+10)==(0x1000|up.size()),"TXWI rate ACK WCID and unpadded length");
 check(std::equal(up.begin(),up.end(),t.begin()+24)&&mt::le32(t.data()+t.size()-4)==0,"TX MPDU preserved and tail zero");
 auto qt=mt::tx_packet(q,own,ap,2);
 check(qt[50]==0&&qt[51]==0&&std::equal(q.begin()+26,q.end(),qt.begin()+52),"QoS L2 padding");
 check(!mt::tx_packet(mpdu(true,false,false),own,ap,1).empty(),"EAPOL allowed");
 auto plain=mpdu(true,false,false);plain[30]=8;plain[31]=0;
 reject([&]{mt::tx_packet(plain,own,ap,1);},"ordinary unencrypted data refused");
 reject([&]{mt::tx_packet(up,other,ap,1);},"wrong station TX refused");
 reject([&]{mt::tx_packet(up,own,ap,128);},"invalid WCID refused");
 auto a=rx(down),b=rx(dq,0,0,true);a.insert(a.end(),b.begin(),b.end());a.resize(a.size()+4);
 auto out=mt::rx_packets(a,own,ap,mt::Fcs::absent);
 check(out.segments==2&&out.rejected==0&&out.frames==std::vector<Bytes>{down,dq},"aggregate and QoS padding decode");
 check(mt::rx_packets(rx(down,1u<<16),own,ap,mt::Fcs::absent).frames.empty(),"hardware decrypted frame refused");
 check(mt::rx_packets(rx(down,1u<<8),own,ap,mt::Fcs::absent).rejected==1,"CRC error refused");
 check(mt::rx_packets(rx(down,0,1),own,ap,mt::Fcs::absent).rejected==1,"MCU report refused");
 check(mt::rx_packets(rx(down),other,ap,mt::Fcs::absent).frames.empty(),"other station data refused");
 check(mt::rx_packets(rx(down),own,other,mt::Fcs::absent).frames.empty(),"other AP data refused");
 auto fcs=rx(down,0,0,false,true);
 check(mt::rx_packets(fcs,own,ap,mt::Fcs::present).frames==std::vector<Bytes>{down},"explicit FCS validation");
 fcs[40]^=1;check(mt::rx_packets(fcs,own,ap,mt::Fcs::present).rejected==1,"bad FCS refused");
 auto shortRx=rx(down);shortRx.pop_back();
 reject([&]{mt::rx_packets(shortRx,own,ap,mt::Fcs::absent);},"truncated aggregate refused");
 auto over=rx(down);mt::w32(over.data()+8,0xfff0000);
 check(mt::rx_packets(over,own,ap,mt::Fcs::absent).rejected==1,"MPDU length overrun refused");
 auto s=mt::tx_status(0x400001a3);check(s.valid&&s.ack_requested&&s.success&&s.wcid==1&&s.pktid==1&&s.rate==0x4000,"TX status fields");
 check(!mt::tx_status(0xffffffff).valid&&!mt::tx_status(0).valid,"invalid TX status not an ACK");
 std::printf("MT7601U frame codec: %u checks passed\n",count);return 0;
}catch(const std::exception& e){std::fprintf(stderr,"MT7601U frame codec FAIL: %s\n",e.what());return 1;}}
