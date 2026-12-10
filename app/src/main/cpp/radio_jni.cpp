#include <jni.h>
#include <libusb.h>
#include <unistd.h>
#include <fcntl.h>
#include <array>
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
namespace {
using Bytes = std::vector<uint8_t>;
std::mutex radio_session;
struct UsbSession {
 int fd=-1;libusb_context* ctx=nullptr;libusb_device_handle* handle=nullptr;bool claimed=false;
 ~UsbSession(){if(handle){if(claimed)libusb_release_interface(handle,0);libusb_close(handle);}if(ctx)libusb_exit(ctx);if(fd>=0)close(fd);}
};
void require_usb(int rc,const char* what){if(rc<0)throw std::runtime_error(std::string(what)+": "+libusb_error_name(rc));}
bool allowed(int vid,int pid){return (vid==0x2357&&(pid==0x0120||pid==0x012d))||(vid==0x0bda&&(pid==0xb812||pid==0xb82c));}
std::vector<Bytes> scan(int fd,int vid,int pid,int channel){
 std::unique_lock<std::mutex> one(radio_session,std::try_to_lock);
 if(!one.owns_lock())throw std::runtime_error("Another USB radio session is active");
 if(fd<0||!allowed(vid,pid)||channel<1||channel>11)throw std::runtime_error("Invalid adapter or channel");
 UsbSession usb;
 usb.fd=fcntl(fd,F_DUPFD_CLOEXEC,0);if(usb.fd<0)throw std::runtime_error("USB fd duplication failed");
 libusb_init_option option{};option.option=LIBUSB_OPTION_NO_DEVICE_DISCOVERY;option.value.ival=1;
 require_usb(libusb_init_context(&usb.ctx,&option,1),"libusb init");
 require_usb(libusb_wrap_sys_device(usb.ctx,usb.fd,&usb.handle),"USB permission fd wrap");
 libusb_device_descriptor desc{};
 require_usb(libusb_get_device_descriptor(libusb_get_device(usb.handle),&desc),"USB descriptor");
 if(desc.idVendor!=vid||desc.idProduct!=pid)throw std::runtime_error("USB identity mismatch");
 // No auto-detach or USB reset: fail safely if interface 0 is already in use.
 require_usb(libusb_claim_interface(usb.handle,0),"USB interface claim");usb.claimed=true;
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
