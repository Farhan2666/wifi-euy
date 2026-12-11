// SPDX-License-Identifier: GPL-2.0-only
// Test the real UsbLink/UsbStationPort against a deterministic libusb ABI fake.
// No actual USB discovery, claim, firmware, RF, or network I/O occurs.
#include "mt7601_usb_link.h"
#include <unistd.h>
#include <fcntl.h>
#include <cstring>
#include <cstdio>
namespace mt=wifi_euy::mt7601;
using mt::Bytes;using mt::Mac;
struct libusb_context {};
struct libusb_device {};
struct libusb_device_handle {};
namespace {
libusb_context context;libusb_device device;libusb_device_handle handle;
libusb_endpoint_descriptor eps[8]{};
libusb_interface_descriptor alt{};
libusb_interface iface{};
libusb_config_descriptor config{};
int wrapFd=-1,claims=0,releases=0,closes=0,exits=0,bulkCalls=0,controlCalls=0;
int nextRc=0,nextN=0,lastLen=0,lastEp=0,lastTimeout=0;
int claimRc=0,releaseRc=0;
bool wrongId=false,wrongAsic=false,unstable=false,shortControl=false,wrongSpeed=false;
unsigned asicReads=0;
Bytes rxData,txData;
unsigned count=0;
void check(bool v,const char* label){if(!v)throw std::runtime_error(label);++count;std::printf("PASS %s\n",label);}
template<class F> void rejects(F f,const char* label){bool failed=false;try{f();}catch(const std::exception&){failed=true;}check(failed,label);}
void reset(){
 wrapFd=-1;claims=releases=closes=exits=bulkCalls=controlCalls=0;
 nextRc=nextN=lastLen=lastEp=lastTimeout=claimRc=releaseRc=0;
 wrongId=wrongAsic=unstable=shortControl=wrongSpeed=false;asicReads=0;rxData.clear();txData.clear();
 const uint8_t addrs[]={0x85,7,0x81,3,9,1,4,2};
 for(int i=0;i<8;i++){eps[i].bEndpointAddress=addrs[i];eps[i].bmAttributes=LIBUSB_TRANSFER_TYPE_BULK;eps[i].wMaxPacketSize=512;}
 alt.bInterfaceClass=LIBUSB_CLASS_VENDOR_SPEC;alt.bInterfaceNumber=0;alt.bAlternateSetting=0;alt.bNumEndpoints=8;alt.endpoint=eps;
 iface.altsetting=&alt;iface.num_altsetting=1;config.bNumInterfaces=1;config.interface=&iface;
}
void completion(int rc,int n,Bytes data={}){nextRc=rc;nextN=n;rxData=std::move(data);}
struct File {
 int fd=open("/dev/null",O_RDONLY|O_CLOEXEC);
 File(){if(fd<0)throw std::runtime_error("test fd unavailable");}
 ~File(){::close(fd);}
};
const Mac own{2,1,2,3,4,5},ap{2,6,7,8,9,10};
Bytes frame(){
 Bytes f(36,0);f[0]=8;f[1]=1;
 std::copy(ap.begin(),ap.end(),f.begin()+4);std::copy(own.begin(),own.end(),f.begin()+10);
 const uint8_t e[]={0xaa,0xaa,3,0,0,0,0x88,0x8e,2,0,0,0};std::copy(e,e+12,f.begin()+24);return f;
}
struct Controller final:mt::RadioControl {
 bool enabled=true,prepOk=true,armOk=true,stopOk=true;
 int prep=0,armed=0,stopped=0;
 bool bench_ready()const noexcept override{return enabled;}
 bool prepare(mt::UsbLink& l,uint8_t ch,const Mac& a,const Mac& b)override{
  ++prep;return l.pipes().be_out==9&&ch==6&&a==own&&b==ap&&prepOk;
 }
 bool arm(mt::UsbLink&,const Mac& a,const Mac& b,uint8_t wcid)override{++armed;return a==own&&b==ap&&wcid==1&&armOk;}
 bool stop(mt::UsbLink&)noexcept override{++stopped;return stopOk;}
};
}
extern "C" {
int LIBUSB_CALL libusb_init_context(libusb_context** out,const libusb_init_option* options,int n){
 if(n!=1||options[0].option!=LIBUSB_OPTION_NO_DEVICE_DISCOVERY||options[0].value.ival!=1)return LIBUSB_ERROR_INVALID_PARAM;
 *out=&context;return 0;
}
void LIBUSB_CALL libusb_exit(libusb_context*){++exits;}
int LIBUSB_CALL libusb_wrap_sys_device(libusb_context*,intptr_t fd,libusb_device_handle** out){
 wrapFd=int(fd);if(fcntl(wrapFd,F_GETFD)<0)return LIBUSB_ERROR_INVALID_PARAM;*out=&handle;return 0;
}
libusb_device* LIBUSB_CALL libusb_get_device(libusb_device_handle*){return &device;}
int LIBUSB_CALL libusb_get_device_descriptor(libusb_device*,libusb_device_descriptor* d){
 d->idVendor=0x148f;d->idProduct=wrongId?0x7610:0x7601;return 0;
}
int LIBUSB_CALL libusb_get_active_config_descriptor(libusb_device*,libusb_config_descriptor** out){*out=&config;return 0;}
void LIBUSB_CALL libusb_free_config_descriptor(libusb_config_descriptor*){}
int LIBUSB_CALL libusb_get_device_speed(libusb_device*){return wrongSpeed?LIBUSB_SPEED_FULL:LIBUSB_SPEED_HIGH;}
int LIBUSB_CALL libusb_claim_interface(libusb_device_handle*,int n){++claims;return n==0?claimRc:LIBUSB_ERROR_INVALID_PARAM;}
int LIBUSB_CALL libusb_release_interface(libusb_device_handle*,int n){++releases;return n==0?releaseRc:LIBUSB_ERROR_INVALID_PARAM;}
void LIBUSB_CALL libusb_close(libusb_device_handle*){++closes;}
const char* LIBUSB_CALL libusb_error_name(int){return "fake USB failure";}
int LIBUSB_CALL libusb_control_transfer(libusb_device_handle*,uint8_t t,uint8_t req,uint16_t value,uint16_t reg,
 unsigned char* data,uint16_t n,unsigned timeout){
 ++controlCalls;
 if(t!=0xc0||req!=7||value||n!=4||timeout!=300)return LIBUSB_ERROR_INVALID_PARAM;
 if(shortControl)return 2;
 if(reg==0){++asicReads;mt::w32(data,wrongAsic?0x76100001u:unstable&&asicReads>1?0x76010002u:0x76010001u);}
 else if(reg==0x1000)mt::w32(data,0x76010500u);
 else return LIBUSB_ERROR_INVALID_PARAM;
 return 4;
}
int LIBUSB_CALL libusb_bulk_transfer(libusb_device_handle*,unsigned char ep,unsigned char* data,int len,int* transferred,unsigned timeout){
 ++bulkCalls;lastEp=ep;lastLen=len;lastTimeout=timeout;
 *transferred=nextN;
 if(ep&128){size_t copy=std::min(rxData.size(),size_t(len));if(copy)std::memcpy(data,rxData.data(),copy);}
 else txData.assign(data,data+len);
 return nextRc;
}
}
int main(){try{
 File fd;reset();
 {
  mt::UsbLink link(fd.fd);
  check(wrapFd!=fd.fd&&claims==1&&controlCalls==4&&link.healthy(),"permission fd duplication and stable silicon");
  check((fcntl(wrapFd,F_GETFD)&FD_CLOEXEC)!=0,"duplicated fd close-on-exec");
  Bytes b;
  completion(LIBUSB_ERROR_TIMEOUT,0);
  check(link.receive_packet(b,100)==mt::StationPort::Read::timeout&&b.empty()&&link.healthy()&&lastEp==0x85&&lastLen==65536&&lastTimeout==100,"RX idle timeout distinct from fault");
  completion(0,4,{1,2,3,4});
  check(link.receive_packet(b,100)==mt::StationPort::Read::data&&b==Bytes{1,2,3,4},"RX actual completion length");
  completion(0,4);check(link.mcu_send(Bytes{1,2,3,4},500)==4&&lastEp==7&&lastTimeout==500,"MCU OUT distinct endpoint");
  completion(0,4,{5,6,7,8});check(link.mcu_receive(300)==Bytes{5,6,7,8}&&lastEp==0x81,"MCU response distinct endpoint");
  auto packet=mt::tx_packet(frame(),own,ap,1);
  completion(0,int(packet.size()));check(link.send_packet(packet,500)==packet.size()&&lastEp==9&&txData==packet,"AC_BE data TX endpoint");
  int before=bulkCalls;rejects([&]{link.send_packet(Bytes{1,2,3,4},500);},"reject nonstation packet");
  check(bulkCalls==before,"invalid packet does not reach USB");
  rejects([&]{link.receive_packet(b,101);},"bounded RX timeout");
  check(link.close()&&link.close()&&releases==1&&closes==1&&exits==1,"idempotent explicit release");
  check(fcntl(wrapFd,F_GETFD)<0&&fcntl(fd.fd,F_GETFD)>=0,"only duplicated fd closed");
 }
 reset();{mt::UsbLink l(fd.fd);Bytes b;completion(LIBUSB_ERROR_TIMEOUT,3,{1,2,3});
  rejects([&]{l.receive_packet(b,100);},"partial timeout faults entire aggregate");
  check(!l.healthy()&&b.empty(),"partial RX not delivered");}
 reset();{mt::UsbLink l(fd.fd);Bytes b;completion(LIBUSB_ERROR_NO_DEVICE,0);
  check(l.receive_packet(b,100)==mt::StationPort::Read::disconnected&&!l.healthy(),"detach classified as disconnected");}
 reset();{mt::UsbLink l(fd.fd);Bytes b;completion(0,65537);
  rejects([&]{l.receive_packet(b,100);},"invalid actual RX length");}
 reset();{mt::UsbLink l(fd.fd);auto packet=mt::tx_packet(frame(),own,ap,1);completion(0,int(packet.size()-1));
  rejects([&]{l.send_packet(packet,500);},"partial TX marks ambiguous");
  check(!l.healthy(),"ambiguous TX poisons link");}
 reset();wrongId=true;rejects([&]{mt::UsbLink l(fd.fd);},"wrong USB ID");
 check(claims==0&&controlCalls==0&&closes==1&&exits==1,"wrong ID no claim or device writes");
 reset();wrongSpeed=true;rejects([&]{mt::UsbLink l(fd.fd);},"speed mismatch");
 check(claims==0&&controlCalls==0,"speed mismatch before claim");
 reset();claimRc=LIBUSB_ERROR_BUSY;rejects([&]{mt::UsbLink l(fd.fd);},"no forced claim");
 check(releases==0&&closes==1&&controlCalls==0,"claim failure cleanup");
 reset();wrongAsic=true;rejects([&]{mt::UsbLink l(fd.fd);},"wrong ASIC");
 check(releases==1&&closes==1,"wrong silicon cleanup");
 reset();unstable=true;rejects([&]{mt::UsbLink l(fd.fd);},"unstable ASIC");
 reset();shortControl=true;rejects([&]{mt::UsbLink l(fd.fd);},"short identity read");
 reset();{
  Controller c;mt::UsbStationPort port(fd.fd,c);
  check(port.capable()&&port.prepare(6,own,ap)&&c.prep==1,"concrete station port prepare delegates controller");
  auto packet=mt::tx_packet(frame(),own,ap,1);check(port.send(packet,500)==0&&bulkCalls==0,"no data TX before arm");
  check(!port.arm(own,Mac{2,8,7,6,5,4},1)&&port.arm(own,ap,1)&&c.armed==1,"arm exact identity");
  completion(0,int(packet.size()));check(port.send(packet,500)==packet.size()&&lastEp==9,"armed port uses real bulk transport");
  check(port.close()&&port.close()&&c.stopped==1&&releases==1,"controller stopped before release");
 }
 reset();{Controller c;c.prepOk=false;mt::UsbStationPort p(fd.fd,c);
  check(!p.prepare(6,own,ap)&&p.close()&&c.stopped==1&&releases==1,"partial controller prep cleans up");}
 reset();{Controller c;c.stopOk=false;mt::UsbStationPort p(fd.fd,c);check(p.prepare(6,own,ap)&&!p.close()&&!p.close()&&releases==1,"failed stop still releases, reports failure");}
 reset();{Controller c;mt::UsbStationPort p(fd.fd,c);check(p.prepare(6,own,ap),"prepare release failure fixture");releaseRc=LIBUSB_ERROR_IO;
 check(!p.close()&&releases==1&&closes==1&&exits==1,"release error still frees resources");}
 std::printf("MT7601U actual transport ABI fake: %u checks passed\n",count);return 0;
}catch(const std::exception& e){std::fprintf(stderr,"MT7601U USB transfer FAIL: %s\n",e.what());return 1;}}
