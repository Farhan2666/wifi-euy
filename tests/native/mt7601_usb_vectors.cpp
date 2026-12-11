// SPDX-License-Identifier: GPL-2.0-only
#include "mt7601_usb_link.h"
#include <cstdio>
namespace mt=wifi_euy::mt7601;
unsigned checks=0;
void check(bool ok,const char* label){if(!ok)throw std::runtime_error(label);++checks;std::printf("PASS %s\n",label);}
struct Layout {
 std::array<libusb_endpoint_descriptor,8> eps{};
 libusb_interface_descriptor alt{};
 libusb_interface it{};
 libusb_config_descriptor conf{};
 Layout(){
  // Deliberately unsorted and interleaved addresses.
  const uint8_t addresses[]={0x85,7,0x81,3,9,1,4,2};
  for(unsigned i=0;i<8;i++){eps[i].bEndpointAddress=addresses[i];eps[i].bmAttributes=LIBUSB_TRANSFER_TYPE_BULK;eps[i].wMaxPacketSize=512;}
  alt.bInterfaceNumber=0;alt.bAlternateSetting=0;alt.bInterfaceClass=LIBUSB_CLASS_VENDOR_SPEC;
  alt.bNumEndpoints=8;alt.endpoint=eps.data();
  it.num_altsetting=1;it.altsetting=&alt;conf.bNumInterfaces=1;conf.interface=&it;
 }
};
template<class F> void rejects(F f,const char* label){bool refused=false;try{f();}catch(const std::exception&){refused=true;}check(refused,label);}
struct Disabled final:mt::RadioControl {
 unsigned writes=0;
 bool bench_ready()const noexcept override{return false;}
 bool prepare(mt::UsbLink&,uint8_t,const mt::Mac&,const mt::Mac&)override{++writes;return false;}
 bool arm(mt::UsbLink&,const mt::Mac&,const mt::Mac&,uint8_t)override{++writes;return false;}
 bool stop(mt::UsbLink&)noexcept override{++writes;return false;}
};
int main(){try{
 Layout a;auto p=mt::select_pipes(a.conf);
 check(p.rx==0x85&&p.mcu_in==0x81&&p.mcu_out==7&&p.be_out==9&&p.packet_size==512,"descriptor order AC_BE and separate MCU");
 for(auto& ep:a.eps)ep.wMaxPacketSize=64;
 check(mt::select_pipes(a.conf).packet_size==64,"full-speed layout");
 Layout b;b.eps[3].bEndpointAddress=b.eps[1].bEndpointAddress;
 rejects([&]{mt::select_pipes(b.conf);},"duplicate endpoint");
 Layout c;c.eps[0].bmAttributes=LIBUSB_TRANSFER_TYPE_INTERRUPT;
 rejects([&]{mt::select_pipes(c.conf);},"nonbulk endpoint");
 Layout d;d.eps[0].wMaxPacketSize=64;
 rejects([&]{mt::select_pipes(d.conf);},"mixed packet size");
 Layout e;e.alt.bInterfaceClass=0;
 rejects([&]{mt::select_pipes(e.conf);},"nonvendor interface");
 Layout f;f.alt.bAlternateSetting=1;
 rejects([&]{mt::select_pipes(f.conf);},"nonzero alternate");
 Layout g;g.eps[1].bEndpointAddress=0x82;
 rejects([&]{mt::select_pipes(g.conf);},"too many IN");
 Layout h;h.alt.bNumEndpoints=7;
 rejects([&]{mt::select_pipes(h.conf);},"wrong endpoint count");
 Layout i;i.eps[3].bEndpointAddress=0x13;
 rejects([&]{mt::select_pipes(i.conf);},"reserved endpoint bits");
 Layout j;std::array<libusb_interface,2> twice{j.it,j.it};j.conf.bNumInterfaces=2;j.conf.interface=twice.data();
 rejects([&]{mt::select_pipes(j.conf);},"ambiguous interface");
 rejects([]{mt::UsbLink link(-1);},"invalid permission fd");
 Disabled disabled;mt::UsbStationPort port(99,disabled);
 check(!port.capable()&&!port.prepare(6,mt::Mac{2,1,2,3,4,5},mt::Mac{2,6,7,8,9,10})&&port.close()&&disabled.writes==0,"no USB open or control before bench gate");
 std::printf("MT7601U USB layout and gate: %u checks passed\n",checks);return 0;
}catch(const std::exception& e){std::fprintf(stderr,"MT7601U USB link FAIL: %s\n",e.what());return 1;}}
