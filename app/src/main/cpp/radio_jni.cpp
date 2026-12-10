#include <jni.h>
#include <libusb.h>
#include <unistd.h>
#include <fcntl.h>
#include <array>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <cstring>
#include <exception>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <vector>
#include "WiFiDriver.h"
#include "RxPacket.h"
#include "SelectedChannel.h"
#include "station_lab.h"
namespace {
using Bytes = std::vector<uint8_t>;
// The Java service owns the TUN descriptor and can close it on revoke/stop.
// All JNI calls below execute on the same attached Java worker thread.
class JavaTun final : public wifi_euy::TunPort {
 JNIEnv* e_;jobject obj_;jmethodID open_,read_,write_,stop_,close_,duration_;
 void check(){if(e_->ExceptionCheck()){e_->ExceptionClear();throw std::runtime_error("Android TUN I/O failed");}}
public:
 JavaTun(JNIEnv* e,jobject obj):e_(e),obj_(obj){
  jclass c=e_->GetObjectClass(obj_);check();
  duration_=e_->GetMethodID(c,"durationMs","()I");check();
  open_=e_->GetMethodID(c,"openTun","(Ljava/lang/String;ILjava/lang/String;)Z");check();
  read_=e_->GetMethodID(c,"readTun","()[B");check();
  write_=e_->GetMethodID(c,"writeTun","([B)Z");check();
  stop_=e_->GetMethodID(c,"stopped","()Z");check();
  close_=e_->GetMethodID(c,"closeTun","()V");check();e_->DeleteLocalRef(c);
 }
 uint32_t duration_ms() override{jint n=e_->CallIntMethod(obj_,duration_);check();return static_cast<uint32_t>(n);}
 bool open(const wifi_euy::net::Offer& a) override{
  int prefix=0;for(uint32_t m=a.mask;m&0x80000000u;m<<=1)++prefix;
  auto ip=e_->NewStringUTF(wifi_euy::net::ip(a.address).c_str());check();
  auto dns=e_->NewStringUTF(wifi_euy::net::ip(a.dns).c_str());check();
  bool ok=e_->CallBooleanMethod(obj_,open_,ip,prefix,dns);e_->DeleteLocalRef(ip);e_->DeleteLocalRef(dns);check();return ok;
 }
 wifi_euy::net::Bytes read() override{
  auto b=static_cast<jbyteArray>(e_->CallObjectMethod(obj_,read_));check();if(!b)return {};
  jsize n=e_->GetArrayLength(b);if(n<0||n>1500){e_->DeleteLocalRef(b);throw std::runtime_error("Invalid TUN packet");}
  wifi_euy::net::Bytes v(n);if(n)e_->GetByteArrayRegion(b,0,n,reinterpret_cast<jbyte*>(v.data()));
  e_->DeleteLocalRef(b);check();return v;
 }
 bool write(const wifi_euy::net::Bytes& p) override{
  auto b=e_->NewByteArray(static_cast<jsize>(p.size()));check();
  if(!b)throw std::runtime_error("TUN allocation failed");
  e_->SetByteArrayRegion(b,0,static_cast<jsize>(p.size()),reinterpret_cast<const jbyte*>(p.data()));check();
  bool ok=e_->CallBooleanMethod(obj_,write_,b);e_->DeleteLocalRef(b);check();return ok;
 }
 bool stopped() override{bool x=e_->CallBooleanMethod(obj_,stop_);check();return x;}
 void close() noexcept override{e_->CallVoidMethod(obj_,close_);if(e_->ExceptionCheck())e_->ExceptionClear();}
};

std::mutex radio_session;
struct UsbSession {
 int fd=-1;libusb_context* ctx=nullptr;libusb_device_handle* handle=nullptr;bool claimed=false;
 ~UsbSession(){if(handle){if(claimed)libusb_release_interface(handle,0);libusb_close(handle);}if(ctx)libusb_exit(ctx);if(fd>=0)close(fd);}
};
void require_usb(int rc,const char* what){if(rc<0)throw std::runtime_error(std::string(what)+": "+libusb_error_name(rc));}
bool allowed(int vid,int pid){return (vid==0x2357&&pid==0x012d)||(vid==0x0bda&&(pid==0xb812||pid==0xb82c));}
void open_usb(UsbSession& usb,int fd,int vid,int pid){
 usb.fd=fcntl(fd,F_DUPFD_CLOEXEC,0);if(usb.fd<0)throw std::runtime_error("USB fd duplication failed");
 libusb_init_option option{};option.option=LIBUSB_OPTION_NO_DEVICE_DISCOVERY;option.value.ival=1;
 require_usb(libusb_init_context(&usb.ctx,&option,1),"libusb init");
 require_usb(libusb_wrap_sys_device(usb.ctx,usb.fd,&usb.handle),"USB permission fd wrap");
 libusb_device_descriptor desc{};
 require_usb(libusb_get_device_descriptor(libusb_get_device(usb.handle),&desc),"USB descriptor");
 if(desc.idVendor!=vid||desc.idProduct!=pid)throw std::runtime_error("USB identity mismatch");
 // No auto-detach or USB reset: fail safely if interface 0 is already in use.
 require_usb(libusb_claim_interface(usb.handle,0),"USB interface claim");usb.claimed=true;
}
std::vector<Bytes> scan(int fd,int vid,int pid,int channel){
 std::unique_lock<std::mutex> one(radio_session,std::try_to_lock);
 if(!one.owns_lock())throw std::runtime_error("Another USB radio session is active");
 if(fd<0||!allowed(vid,pid)||channel<1||channel>11)throw std::runtime_error("Invalid adapter or channel");
 UsbSession usb;
 open_usb(usb,fd,vid,pid);
 auto logger=std::make_shared<Logger>();WiFiDriver driver(logger);
 auto radio=driver.CreateRadio(usb.handle,usb.ctx);
 if(!radio)throw std::runtime_error("Devourer rejected the adapter");
 auto caps=radio->GetAdapterCaps();
 std::string metadata=std::string("Driver: ")+(caps.chip_name?caps.chip_name:"unknown")+"\nUpstream station capability: "+(caps.station_mode_ok?"reported yes (not tested on Android)":"not reported");
 std::vector<Bytes> frames;frames.reserve(128);std::mutex frames_mu;
 // Only public management beacons/probe responses, no payload capture.
 auto on_rx=[&](const Packet& p){
   if(p.RxAtrib.crc_err||p.RxAtrib.icv_err||p.RxAtrib.pkt_rpt_type!=RX_PACKET_TYPE::NORMAL_RX)return;
   size_t n=p.Data.size();if(p.RxAtrib.fcs_present){if(n<4)return;n-=4;}
   if(n<36||n>2304||((p.Data[0]&0xfc)!=0x80&&(p.Data[0]&0xfc)!=0x50))return;
   const auto* b=p.Data.data();
   std::lock_guard<std::mutex> guard(frames_mu);
   for(auto& old:frames){
     if(std::memcmp(old.data()+16,b+16,6)==0){
       if(old.size()>37&&old[36]==0&&old[37]==0&&n>37&&b[36]==0&&b[37]>0)old.assign(b,b+n);
       return;
     }
   }
   if(frames.size()<128)frames.emplace_back(b,b+n);
 };
 std::mutex stop_mu;std::condition_variable stop_cv;bool finished=false;
 // Init() owns bring-up plus a blocking RX loop. StopRxLoop is explicitly
 // callable from another thread. Reissue to cover start/stop races.
 std::thread timer([&]{
   std::unique_lock<std::mutex> lk(stop_mu);
   if(stop_cv.wait_for(lk,std::chrono::seconds(12),[&]{return finished;}))return;
   while(!finished){
     lk.unlock();try{radio->StopRxLoop();}catch(...){/* caller still owns teardown */}lk.lock();
     stop_cv.wait_for(lk,std::chrono::milliseconds(200),[&]{return finished;});
   }
 });
 std::exception_ptr failure;
 try{radio->Init(on_rx,SelectedChannel{static_cast<uint8_t>(channel),0,CHANNEL_WIDTH_20});}
 catch(...){failure=std::current_exception();}
 {std::lock_guard<std::mutex> lk(stop_mu);finished=true;}stop_cv.notify_one();timer.join();
 if(failure)std::rethrow_exception(failure);
 // Radio destructor precedes libusb release/close and Java fd close.
 radio.reset();
 std::vector<Bytes> result;result.reserve(frames.size()+1);
 result.emplace_back(metadata.begin(),metadata.end());
 for(auto& frame:frames)result.push_back(std::move(frame));
 return result;
}
}
extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_euy_wifi_NativeRadio_nativeScan(JNIEnv* env,jclass,jint fd,jint vid,jint pid,jint channel){
 try{
   auto frames=scan(fd,vid,pid,channel);jclass byteArray=env->FindClass("[B");if(!byteArray)return nullptr;
   auto result=env->NewObjectArray(static_cast<jsize>(frames.size()),byteArray,nullptr);
   env->DeleteLocalRef(byteArray);if(!result)return nullptr;
   for(jsize i=0;i<static_cast<jsize>(frames.size());++i){
     const auto& f=frames[i];jbyteArray bytes=env->NewByteArray(static_cast<jsize>(f.size()));if(!bytes)return nullptr;
     env->SetByteArrayRegion(bytes,0,static_cast<jsize>(f.size()),reinterpret_cast<const jbyte*>(f.data()));
     env->SetObjectArrayElement(result,i,bytes);env->DeleteLocalRef(bytes);if(env->ExceptionCheck())return nullptr;
   }
   return result;
 }catch(const std::exception& e){
   std::string message=e.what();for(char& c:message)if(static_cast<unsigned char>(c)>127)c='?';
   jclass ex=env->FindClass("java/lang/IllegalStateException");if(ex)env->ThrowNew(ex,message.c_str());
 }catch(...){jclass ex=env->FindClass("java/lang/IllegalStateException");if(ex)env->ThrowNew(ex,"Native radio failed");}
 return nullptr;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_euy_wifi_NativeRadio_nativeJoin(JNIEnv* env,jclass,jint fd,jint vid,jint pid,jint channel,
                                       jbyteArray ssid,jbyteArray bssid,jbyteArray password,jobject tunnel){
 try{
   std::unique_lock<std::mutex> one(radio_session,std::try_to_lock);
   if(!one.owns_lock())throw std::runtime_error("Another USB radio session is active");
   if(fd<0||!allowed(vid,pid)||channel<1||channel>11)throw std::runtime_error("Invalid adapter or channel");
   if(!ssid||!bssid||!password)throw std::runtime_error("Missing station parameters");
   jsize sl=env->GetArrayLength(ssid),bl=env->GetArrayLength(bssid),pl=env->GetArrayLength(password);
   if(sl<1||sl>32||bl!=6||pl<8||pl>63)throw std::runtime_error("Invalid station parameters");
   wifi_euy::Secret<64> pass; std::array<uint8_t,6> mac{};std::string name(sl,'\0');
   env->GetByteArrayRegion(ssid,0,sl,reinterpret_cast<jbyte*>(name.data()));
   env->GetByteArrayRegion(bssid,0,6,reinterpret_cast<jbyte*>(mac.data()));
   env->GetByteArrayRegion(password,0,pl,reinterpret_cast<jbyte*>(pass.bytes.data()));
   if(env->ExceptionCheck())return nullptr;
   if(name.find('\0')!=std::string::npos||(mac[0]&1)!=0||
      std::all_of(mac.begin(),mac.end(),[](uint8_t x){return x==0;}))throw std::runtime_error("Invalid SSID or BSSID");
   for(int i=0;i<pl;++i)if(pass.bytes[i]<32||pass.bytes[i]>126)throw std::runtime_error("WPA2 passphrase must be printable ASCII");
   UsbSession usb;open_usb(usb,fd,vid,pid);
   auto logger=std::make_shared<Logger>();WiFiDriver driver(logger);
   devourer::DeviceConfig cfg;cfg.rx.enable_with_tx=true;cfg.tx.retry_limit=7;
   auto radio=driver.CreateRadio(usb.handle,usb.ctx,nullptr,cfg);
   if(!radio)throw std::runtime_error("Driver rejected adapter");
   if(!radio->GetAdapterCaps().station_mode_ok)throw std::runtime_error("Station capability not reported; refusing to transmit");
   std::unique_ptr<JavaTun> tun;
   if(tunnel)tun=std::make_unique<JavaTun>(env,tunnel);
   auto result=wifi_euy::join_test(*radio,static_cast<uint8_t>(channel),name,mac,
                      reinterpret_cast<const char*>(pass.bytes.data()),tun.get());
   return env->NewStringUTF(result.c_str());
 }catch(const std::exception& e){
   std::string message=e.what();for(char& c:message)if(static_cast<unsigned char>(c)>127)c='?';
   jclass ex=env->FindClass("java/lang/IllegalStateException");if(ex)env->ThrowNew(ex,message.c_str());
 }catch(...){jclass ex=env->FindClass("java/lang/IllegalStateException");if(ex)env->ThrowNew(ex,"Native station test failed");}
 return nullptr;
}
