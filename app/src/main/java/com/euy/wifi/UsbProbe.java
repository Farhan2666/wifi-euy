package com.euy.wifi;
import android.hardware.usb.*;
import com.euy.wifi.core.*;
import java.util.Locale;
import java.util.ArrayList;
final class UsbProbe {
 private UsbProbe(){}
 static String inspect(UsbManager manager,UsbDevice device){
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
  r.append('\n').append(Mt7601Mcu.inspectBoot((t,q,v,i,d,ms)->c.controlTransfer(t,q,v,i,d,d.length,ms)));
 return r.toString();
 }finally{try{if(claimed!=null)c.releaseInterface(claimed);}finally{c.close();}}
 }
}