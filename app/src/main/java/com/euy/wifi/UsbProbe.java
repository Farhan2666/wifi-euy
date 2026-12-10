package com.euy.wifi;
import android.hardware.usb.*;
import com.euy.wifi.core.*;
import java.util.Locale;
import java.util.ArrayList;
import java.io.IOException;
import android.os.SystemClock;
final class UsbProbe {
 private UsbProbe(){}
 static synchronized String inspect(UsbManager manager,UsbDevice device){
 if(Mt7601UsbPort.active())return "Sesi pengembangan MT7601U sedang aktif.";
 StringBuilder r=new StringBuilder();Chipset.Profile profile=Chipset.identify(device.getVendorId(),device.getProductId());
 r.append("USB ID: ").append(Chipset.id(device.getVendorId(),device.getProductId())).append('\n').append("Kandidat: ").append(profile.label).append('\n').append("Dukungan: ").append(profile.capability()).append('\n');
 if(!manager.hasPermission(device))return r.append("Izin USB belum diberikan.").toString();
 UsbDeviceConnection c=manager.openDevice(device);if(c==null)return r.append("OPEN FAILED").toString();UsbInterface claimed=null;
 try{
 byte[] raw=c.getRawDescriptors();r.append("USB terbuka; descriptor: ").append(raw==null?0:raw.length).append(" byte\n");
 boolean headerOk=false;
 try{UsbLayout.Header h=UsbLayout.header(raw);r.append(h.describe()).append('\n');headerOk=h.matches(device.getVendorId(),device.getProductId());if(!headerOk)r.append("USB ID descriptor berbeda. Probe diblokir.\n");}
 catch(IllegalArgumentException e){r.append(e.getMessage()).append('\n');}
 UsbInterface candidate=null;
 for(int i=0;i<device.getInterfaceCount();i++){UsbInterface it=device.getInterface(i);int in=0,out=0;r.append(String.format(Locale.ROOT,"Interface %d alt=%d class=%02x/%02x/%02x\n",it.getId(),it.getAlternateSetting(),it.getInterfaceClass(),it.getInterfaceSubclass(),it.getInterfaceProtocol()));
 for(int j=0;j<it.getEndpointCount();j++){UsbEndpoint ep=it.getEndpoint(j);boolean bulk=ep.getType()==UsbConstants.USB_ENDPOINT_XFER_BULK, incoming=ep.getDirection()==UsbConstants.USB_DIR_IN;if(bulk){if(incoming)in++;else out++;}r.append(String.format(Locale.ROOT,"  EP %02x %s type=%d max=%d\n",ep.getAddress(),incoming?"IN":"OUT",ep.getType(),ep.getMaxPacketSize()));}
 if(candidate==null&&UsbLayout.permits(profile,it.getId(),it.getAlternateSetting(),it.getInterfaceClass(),it.getInterfaceSubclass(),it.getInterfaceProtocol(),in,out))candidate=it;}
 if(!profile.registerProbe)return r.append("Descriptor saja; tidak menjalankan perintah vendor.").toString();
 if(!headerOk)return r.append("Identitas descriptor belum cocok; tidak menjalankan perintah vendor.").toString();
 if(candidate==null)return r.append("Tidak ada interface vendor bulk IN/OUT yang cocok.").toString();
 if(!c.claimInterface(candidate,false))return r.append("CLAIM FAILED; tidak memaksa pelepasan driver.").toString();
 claimed=candidate;r.append("Interface berhasil diklaim tanpa force.\n");
 if(profile==Chipset.Profile.MT7601_LAB){
  ArrayList<Integer> bulk=new ArrayList<>();
  for(int j=0;j<candidate.getEndpointCount();j++){
   UsbEndpoint ep=candidate.getEndpoint(j);
   if(ep.getType()==UsbConstants.USB_ENDPOINT_XFER_BULK)bulk.add(ep.getAddress());
  }
  int[] addresses=new int[bulk.size()];for(int j=0;j<addresses.length;j++)addresses[j]=bulk.get(j);
  try{r.append("MT7601U transport layout: ").append(Mt7601Wire.pipes(addresses).describe()).append('\n');}
  catch(IllegalArgumentException e){r.append("MT7601U endpoint layout mismatch: ").append(e.getMessage()).append('\n');}
 }
 ProbeEngine.Result result=ProbeEngine.probe(profile,(t,q,v,i,d,ms)->c.controlTransfer(t,q,v,i,d,d.length,ms));
 r.append(result.status).append(": ").append(result.detail);
 if(profile==Chipset.Profile.MT7601_LAB&&result.status==ProbeEngine.Status.READ_OK)
  r.append('\n').append(Mt7601Bringup.inspectReadiness((t,q,v,i,d,ms)->c.controlTransfer(t,q,v,i,d,d.length,ms)));
 return r.toString();
 }finally{try{if(claimed!=null)c.releaseInterface(claimed);}finally{c.close();}}
 }
 private static UsbDevice sameDevice(UsbManager m,UsbDevice expected){
  UsbDevice current=m.getDeviceList().get(expected.getDeviceName());
  return current!=null&&current.getDeviceId()==expected.getDeviceId()&&
    current.getVendorId()==expected.getVendorId()&&current.getProductId()==expected.getProductId()&&
    m.hasPermission(current)?current:null;
 }
 /**
  * Explicitly requested MT7601U lab only. No firmware, power-up, reset, RX/TX,
  * EEPROM programming or RF setup. Controller writes are limited to read mode.
  */
 static synchronized String readCalibration(UsbManager manager,UsbDevice expected){
  final String prefix="MT7601U EEPROM read lab\nUSB ID: "+Chipset.id(expected.getVendorId(),expected.getProductId())+"\n";
  if(Thread.currentThread().isInterrupted()||UsbVpnLab.active()||Mt7601UsbPort.active())return prefix+"Sesi lain aktif atau dibatalkan.";
  UsbDevice d=sameDevice(manager,expected);
  if(d==null||Chipset.identify(d.getVendorId(),d.getProductId())!=Chipset.Profile.MT7601_LAB)
   return prefix+"Hanya ID 148f:7601 dengan izin USB yang cocok.";
  UsbDeviceConnection c=manager.openDevice(d);
  if(c==null)return prefix+"OPEN FAILED";
  UsbInterface claimed=null;
  try{
   if(!UsbLayout.header(c.getRawDescriptors()).matches(d.getVendorId(),d.getProductId()))
    throw new IOException("Descriptor identity mismatch");
   UsbInterface candidate=null;
   for(int i=0;i<d.getInterfaceCount();i++){
    UsbInterface it=d.getInterface(i);
    if(it.getId()!=0||it.getAlternateSetting()!=0||it.getInterfaceClass()!=255)continue;
    if(it.getEndpointCount()!=8)continue;
    int[] eps=new int[8];boolean bulk=true;
    for(int j=0;j<8;j++){
     UsbEndpoint ep=it.getEndpoint(j);
     bulk&=ep.getType()==UsbConstants.USB_ENDPOINT_XFER_BULK&&ep.getMaxPacketSize()>0;
     eps[j]=ep.getAddress();
    }
    if(!bulk)continue;
    Mt7601Wire.pipes(eps); // exact 2 IN, 6 OUT, unique addresses
    if(candidate!=null)throw new IOException("Ambiguous USB interface");
    candidate=it;
   }
   if(candidate==null)throw new IOException("Expected MT7601U interface 0 with 2 IN/6 OUT");
   if(!c.claimInterface(candidate,false))throw new IOException("USB claim failed (no force)");
   claimed=candidate;
   final long deadline=SystemClock.elapsedRealtime()+20000;
   Mt7601Efuse.Port port=new Mt7601Efuse.Port(){
    private int mode=-1;
    public boolean cancelled(){
     return Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>=deadline||
      UsbVpnLab.active()||sameDevice(manager,d)==null;
    }
    public void pause(int ms)throws IOException{
     if(cancelled())throw new IOException("Cancelled");
     try{Thread.sleep(ms);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("Cancelled",e);}
    }
    public int control(int type,int request,int value,int index,byte[] data,int timeout)throws IOException{
     if(cancelled())throw new IOException("USB removed, permission revoked or deadline exceeded");
     boolean input=type==0xc0&&request==7&&value==0&&data.length==4&&
       (index==0||index==0x1000||index==0x20||index==0x80||index==0x24||
        index==0x28||index==0x2c||index==0x30||index==0x34||index==0x1004);
     boolean output=type==0x40&&request==2&&data.length==0&&(index==0x24||index==0x26);
     if(!input&&!output)throw new IOException("Unapproved eFuse transfer");
     if(output){
      if(value<0||value>65535)throw new IOException("Invalid control half-word");
      if(index==0x24){mode=(value>>>6)&3;if(mode>1)throw new IOException("Programming mode blocked");}
      else{
       int address=value&1023;
       if((value&0xc000)!=0xc000||mode<0||mode>1||(address&15)!=0||
          (mode==0&&address>240)||(mode==1&&address!=0x1e0&&address!=0x1f0))
        throw new IOException("Unapproved eFuse read kick");
       mode=-1;
      }
     }
     long remain=deadline-SystemClock.elapsedRealtime();
     if(remain<=0)throw new IOException("EEPROM deadline");
     return c.controlTransfer(type,request,value,index,data,data.length,(int)Math.max(1,Math.min(remain,Math.min(300,timeout))));
    }
   };
   ProbeEngine.Result identity=ProbeEngine.probe(Chipset.Profile.MT7601_LAB,(t,q,v,i,b,ms)->{
    try{return port.control(t,q,v,i,b,ms);}catch(IOException e){return -1;}
   });
   if(identity.status!=ProbeEngine.Status.READ_OK)throw new IOException("Stable ASIC/MAC prerequisite failed: "+identity.detail);
   // Avoid touching a dongle with MAC RX/TX enabled; no attempt to disable it.
   byte[] macState=new byte[4];
   if(port.control(0xc0,7,0,0x1004,macState,300)!=4)
    throw new IOException("MAC state unavailable");
   long state=ProbeEngine.littleEndian32(macState);
   if(state==0xffffffffL||(state&0xc)!=0)throw new IOException("MAC already active or unavailable; no read trigger");
   return prefix+Mt7601Efuse.readPrepared(port).report();
  }catch(IOException|RuntimeException e){
   return prefix+"Uji dihentikan: "+e.getMessage()+"\nTidak mencoba power-up, reset atau programming. Internet belum aktif.";
  }finally{try{if(claimed!=null)c.releaseInterface(claimed);}finally{c.close();}}
 }
}