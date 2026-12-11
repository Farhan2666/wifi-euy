// SPDX-License-Identifier: GPL-2.0-only
#include "mt7601_usb_link.h"
#include <fcntl.h>
#include <unistd.h>
#include <limits>

namespace wifi_euy::mt7601 {
namespace {
void require(int rc,const char* stage){
 if(rc<0)throw std::runtime_error(std::string(stage)+": "+libusb_error_name(rc));
}
unsigned bound(unsigned requested,unsigned max){
 if(!requested||requested>max)throw std::invalid_argument("MT7601U USB timeout outside bound");
 return requested;
}
struct Config {
 libusb_config_descriptor* p=nullptr;
 ~Config(){if(p)libusb_free_config_descriptor(p);}
};
bool packet_header(const Bytes& data){
 // Data pipe accepts only the exact station codec framing, not MCU commands.
 if(data.size()<56||data.size()>2340||(data.size()&3))return false;
 uint32_t h=le32(data.data());size_t payload=h&65535;
 if((h&0xffff0000u)!=((1u<<19)|(1u<<24)|(2u<<25))||payload+8!=data.size()||
    le16(data.data()+6)!=0x4000||data[8]!=1||data[9]!=1||
    le32(data.data()+data.size()-4)!=0)return false;
 const size_t mpdu=le16(data.data()+10)&0xfff;
 if(mpdu<24||mpdu>2304||20+mpdu>payload)return false;
 size_t hdr=header_size(data.data()+24,mpdu);
 if(!hdr)return false;
 size_t pad=hdr%4?2:0;
 return ((20+mpdu+pad+3)&~size_t(3))==payload;
}
}
UsbPipes select_pipes(const libusb_config_descriptor& config){
 const libusb_interface_descriptor* selected=nullptr;
 if(!config.interface||!config.bNumInterfaces)throw std::runtime_error("Missing USB interface");
 for(unsigned i=0;i<config.bNumInterfaces;i++){
  const auto& it=config.interface[i];
  if(!it.altsetting||it.num_altsetting<1)continue;
  for(int j=0;j<it.num_altsetting;j++){
   const auto& alt=it.altsetting[j];
   if(alt.bInterfaceNumber!=0||alt.bAlternateSetting!=0)continue;
   if(selected)throw std::runtime_error("Ambiguous interface 0");
   selected=&alt;
  }
 }
 if(!selected||selected->bInterfaceClass!=LIBUSB_CLASS_VENDOR_SPEC||
    selected->bNumEndpoints!=8||!selected->endpoint)
  throw std::runtime_error("Unsupported MT7601U USB layout");
 std::array<uint8_t,2> in{};std::array<uint8_t,6> out{};
 std::array<bool,256> seen{};
 unsigned ni=0,no=0;uint16_t packet=0;
 for(unsigned i=0;i<8;i++){
  const auto& ep=selected->endpoint[i];uint8_t addr=ep.bEndpointAddress;
  if((ep.bmAttributes&LIBUSB_TRANSFER_TYPE_MASK)!=LIBUSB_TRANSFER_TYPE_BULK||
     (addr&0x70)||!(addr&15)||seen[addr]||
     (ep.wMaxPacketSize!=64&&ep.wMaxPacketSize!=512))
   throw std::runtime_error("Invalid bulk endpoint");
  seen[addr]=true;
  if(packet&&packet!=ep.wMaxPacketSize)throw std::runtime_error("Mixed USB bulk max packet sizes");
  packet=ep.wMaxPacketSize;
  if(addr&LIBUSB_ENDPOINT_IN){if(ni==in.size())throw std::runtime_error("Extra IN endpoint");in[ni++]=addr;}
  else{if(no==out.size())throw std::runtime_error("Extra OUT endpoint");out[no++]=addr;}
 }
 if(ni!=2||no!=6)throw std::runtime_error("Wrong MT7601U endpoint count");
 // USB enumeration order, not sorted endpoint number. OUT[2] is AC_BE.
 return {in[0],in[1],out[0],out[2],packet};
}
UsbLink::UsbLink(int permission_fd){
 try{
  if(permission_fd<0)throw std::invalid_argument("USB permission fd unavailable");
  fd_=fcntl(permission_fd,F_DUPFD_CLOEXEC,0);
  if(fd_<0)throw std::runtime_error("USB fd duplication failed");
  libusb_init_option option{};option.option=LIBUSB_OPTION_NO_DEVICE_DISCOVERY;option.value.ival=1;
  require(libusb_init_context(&ctx_,&option,1),"MT7601U libusb init");
  require(libusb_wrap_sys_device(ctx_,fd_,&handle_),"MT7601U permission fd wrap");
  auto* dev=libusb_get_device(handle_);
  libusb_device_descriptor desc{};
  require(libusb_get_device_descriptor(dev,&desc),"MT7601U USB descriptor");
  if(desc.idVendor!=0x148f||desc.idProduct!=0x7601)throw std::runtime_error("Exact MT7601U USB identity required");
  Config config;require(libusb_get_active_config_descriptor(dev,&config.p),"MT7601U active configuration");
  if(!config.p)throw std::runtime_error("USB configuration unavailable");
  pipes_=select_pipes(*config.p);
  int speed=libusb_get_device_speed(dev);
  if((speed!=LIBUSB_SPEED_FULL&&speed!=LIBUSB_SPEED_HIGH)||
    (speed==LIBUSB_SPEED_HIGH?512:64)!=pipes_.packet_size)
   throw std::runtime_error("USB speed/endpoint mismatch");
  // No detach, reset, set_configuration or competing Java claim.
  require(libusb_claim_interface(handle_,0),"MT7601U exclusive interface claim");
  claimed_=true;
  // Verify stable silicon before any output transfer.
  uint32_t a=read_register(0),m=read_register(0x1000);
  if((a>>16)!=0x7601||!m||m==0xffffffffu||read_register(0)!=a||read_register(0x1000)!=m)
   throw std::runtime_error("MT7601U ASIC/MAC identity mismatch");
 }catch(...){reset();throw;}
}
UsbLink::~UsbLink(){reset();}
void UsbLink::owner()const{
 if(std::this_thread::get_id()!=owner_||!handle_||!claimed_)
  throw std::runtime_error("MT7601U USB owner/session mismatch");
}
void UsbLink::reset()noexcept{
 if(handle_){if(claimed_)libusb_release_interface(handle_,0);libusb_close(handle_);}
 handle_=nullptr;claimed_=false;
 if(ctx_)libusb_exit(ctx_);ctx_=nullptr;
 if(fd_>=0)::close(fd_);fd_=-1;
}
bool UsbLink::close()noexcept{
 if(std::this_thread::get_id()!=owner_)return false;
 std::lock_guard<std::mutex> lock(rx_mu_);
 bool ok=true;
 if(handle_&&claimed_){ok=libusb_release_interface(handle_,0)==0;claimed_=false;}
 reset();return ok;
}
int UsbLink::control(uint8_t type,uint8_t request,uint16_t value,uint16_t index,Bytes& bytes,unsigned timeout_ms){
 owner();bound(timeout_ms,300);
 if(bytes.size()>64||(type!=0xc0&&type!=0x40))throw std::invalid_argument("MT7601U control request bound");
 // Controller cleanup may still try safe disable after an uncertain transfer.
 int n=libusb_control_transfer(handle_,type,request,value,index,bytes.data(),uint16_t(bytes.size()),timeout_ms);
 if(n!=static_cast<int>(bytes.size())){broken_=true;throw std::runtime_error("MT7601U short/failed control transfer");}
 return n;
}
uint32_t UsbLink::read_register(uint16_t reg){
 Bytes b(4);control(0xc0,7,0,reg,b,300);return le32(b.data());
}
size_t UsbLink::mcu_send(const Bytes& bytes,unsigned timeout_ms){
 owner();bound(timeout_ms,1000);
 if(!healthy()||bytes.empty()||bytes.size()>0x4000)throw std::invalid_argument("MT7601U MCU send refused");
 int n=0,rc=libusb_bulk_transfer(handle_,pipes_.mcu_out,const_cast<uint8_t*>(bytes.data()),int(bytes.size()),&n,timeout_ms);
 if(rc<0||n!=int(bytes.size())){broken_=true;throw std::runtime_error("MT7601U MCU bulk transfer failed");}
 return size_t(n);
}
Bytes UsbLink::mcu_receive(unsigned timeout_ms){
 owner();bound(timeout_ms,300);
 if(!healthy())throw std::runtime_error("MT7601U MCU session fault");
 Bytes data(1024);int n=0,rc=libusb_bulk_transfer(handle_,pipes_.mcu_in,data.data(),int(data.size()),&n,timeout_ms);
 if(rc==LIBUSB_ERROR_TIMEOUT&&n==0)return {};
 if(rc<0||n<0||n>int(data.size())){broken_=true;throw std::runtime_error("MT7601U MCU completion failed");}
 data.resize(size_t(n));return data;
}
StationPort::Read UsbLink::receive_packet(Bytes& data,unsigned timeout_ms){
 bound(timeout_ms,100);std::lock_guard<std::mutex> lock(rx_mu_);
 data.clear();
 if(!handle_||!claimed_||!healthy())return StationPort::Read::disconnected;
 // One bounded synchronous bulk completion. Do not parse a partial timeout:
 // the device can have split the aggregate at an unknown boundary.
 data.resize(65536);int n=0;
 int rc=libusb_bulk_transfer(handle_,pipes_.rx,data.data(),int(data.size()),&n,timeout_ms);
 if(rc==LIBUSB_ERROR_TIMEOUT&&n==0){data.clear();return StationPort::Read::timeout;}
 if(rc<0||n<0||n>int(data.size())){
  data.clear();broken_=true;
  if(rc==LIBUSB_ERROR_NO_DEVICE)return StationPort::Read::disconnected;
  throw std::runtime_error("MT7601U packet RX transfer failed or partial");
 }
 data.resize(size_t(n));
 if(data.empty())return StationPort::Read::timeout;
 return StationPort::Read::data;
}
size_t UsbLink::send_packet(const Bytes& data,unsigned timeout_ms){
 owner();bound(timeout_ms,500);
 if(!healthy()||!packet_header(data))throw std::invalid_argument("MT7601U packet TX refused");
 int n=0,rc=libusb_bulk_transfer(handle_,pipes_.be_out,const_cast<uint8_t*>(data.data()),int(data.size()),&n,timeout_ms);
 if(rc<0||n!=int(data.size())){
  broken_=true;throw std::runtime_error("MT7601U packet TX ambiguous or failed");
 }
 return size_t(n);
}
bool UsbStationPort::capable()const noexcept{return !attempted_&&!closed_&&fd_>=0&&control_.bench_ready();}
bool UsbStationPort::prepare(uint8_t channel,const Mac& own,const Mac& ap){
 if(!capable()||channel<1||channel>11||!identity_ok(own,ap))return false;
 attempted_=true;own_=own;ap_=ap;
 link_=std::make_unique<UsbLink>(fd_);
 control_attempted_=true;
 prepared_=control_.prepare(*link_,channel,own,ap)&&link_->healthy();
 return prepared_;
}
StationPort::Read UsbStationPort::receive(Bytes& data,unsigned ms){
 if(!prepared_||!link_)throw std::runtime_error("MT7601U USB station not prepared");
 return link_->receive_packet(data,ms);
}
bool UsbStationPort::arm(const Mac& own,const Mac& ap,uint8_t wcid){
 if(!prepared_||!link_||armed_||!link_->healthy()||own!=own_||ap!=ap_||wcid!=1)return false;
 armed_=control_.arm(*link_,own,ap,wcid)&&link_->healthy();
 return armed_;
}
size_t UsbStationPort::send(const Bytes& packet,unsigned ms){
 if(!prepared_||!armed_||!link_||!link_->healthy())return 0;
 if(!packet_header(packet))return 0;
 size_t n=le16(packet.data()+10)&0xfff,h=header_size(packet.data()+24,n),pad=h%4?2:0;
 Bytes f(packet.begin()+24,packet.begin()+24+h);
 f.insert(f.end(),packet.begin()+24+h+pad,packet.begin()+24+n+pad);
 if(!outgoing(f,own_,ap_))return 0;
 return link_->send_packet(packet,ms);
}
bool UsbStationPort::close()noexcept{
 if(closed_)return restored_;
 closed_=true;prepared_=false;armed_=false;bool ok=true;
 if(link_){
  if(control_attempted_)ok=control_.stop(*link_);
  bool released=link_->close();ok=ok&&released;link_.reset();
 }
 restored_=ok;return ok;
}
}
