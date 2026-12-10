package com.euy.wifi;
import android.hardware.usb.*;
import com.euy.wifi.core.Chipset;
import com.euy.wifi.core.UsbLayout;
import com.euy.wifi.core.ScanSummary;
import com.euy.wifi.core.ScanCatalog;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
/** Native radio lab. This class does not use Android's internal Wi-Fi stack. */
final class NativeRadio {
 private static final boolean AVAILABLE;
 static {boolean loaded;try{System.loadLibrary("wifi_radio");loaded=true;}catch(LinkageError|SecurityException e){loaded=false;}AVAILABLE=loaded;}
 private NativeRadio(){}
 static boolean available(){return AVAILABLE;}
 static boolean supports(UsbDevice d){
  Chipset.Profile profile=Chipset.identify(d.getVendorId(),d.getProductId());
  if(profile.backend!=Chipset.Backend.RTL8822B_LAB)return false;
  for(int i=0;i<d.getInterfaceCount();i++){
   UsbInterface it=d.getInterface(i);int in=0,out=0;
   for(int j=0;j<it.getEndpointCount();j++){
    UsbEndpoint ep=it.getEndpoint(j);
    if(ep.getType()==UsbConstants.USB_ENDPOINT_XFER_BULK){if(ep.getDirection()==UsbConstants.USB_DIR_IN)in++;else out++;}
   }
   if(UsbLayout.permits(profile,it.getId(),it.getAlternateSetting(),it.getInterfaceClass(),it.getInterfaceSubclass(),it.getInterfaceProtocol(),in,out))return true;
  }
  return false;
 }
 static String scan(UsbManager manager,UsbDevice d,int channel){
  if(!AVAILABLE)throw new IllegalStateException("Radio lab not built");
  if(!supports(d)||channel<1||channel>11)throw new IllegalArgumentException("Unsupported adapter/channel");
  if(!manager.hasPermission(d))throw new SecurityException("USB permission missing");
  UsbDeviceConnection connection=manager.openDevice(d);
  if(connection==null)throw new IllegalStateException("Cannot open USB device");
  try{
   // Native duplicates this fd before wrapping it; Java retains its original
   // handle until native has destroyed the driver and released the interface.
   byte[][] result=nativeScan(connection.getFileDescriptor(),d.getVendorId(),d.getProductId(),channel);
   if(result==null||result.length==0)throw new IllegalStateException("No radio result");
   String metadata=new String(result[0],StandardCharsets.UTF_8);
   return metadata+"\n"+ScanSummary.render(Arrays.copyOfRange(result,1,result.length),channel);
  }finally{connection.close();}
 }
 static final class Sweep {
  final String metadata;
  final ScanCatalog catalog;
  Sweep(String m,ScanCatalog c){metadata=m;catalog=c;}
  String report(){return metadata+"\n"+catalog.report();}
 }
 static Sweep sweep(UsbManager manager,UsbDevice d){
  if(!AVAILABLE||!supports(d))throw new IllegalStateException("USB radio unavailable");
  if(!manager.hasPermission(d))throw new SecurityException("USB permission missing");
  UsbDeviceConnection c=manager.openDevice(d);
  if(c==null)throw new IllegalStateException("Cannot open USB device");
  try{
   byte[][] result=nativeScan(c.getFileDescriptor(),d.getVendorId(),d.getProductId(),0);
   if(result==null||result.length==0)throw new IllegalStateException("No radio result");
   return new Sweep(new String(result[0],StandardCharsets.UTF_8),
       ScanCatalog.parse(Arrays.copyOfRange(result,1,result.length)));
  }finally{c.close();}
 }
 private static native byte[][] nativeScan(int fd,int vid,int pid,int channel);

 static String join(UsbManager manager,UsbDevice d,int channel,byte[] ssid,byte[] bssid,byte[] password){
  return join(manager,d,channel,ssid,bssid,password,null);
 }
 static String join(UsbManager manager,UsbDevice d,int channel,byte[] ssid,byte[] bssid,byte[] password,UsbVpnLab tunnel){
  if(!AVAILABLE||!supports(d)||channel<1||channel>11)throw new IllegalStateException("Unsupported adapter or radio lab");
  if(!manager.hasPermission(d))throw new SecurityException("USB permission missing");
  UsbDeviceConnection c=manager.openDevice(d);
  if(c==null)throw new IllegalStateException("Cannot open USB device");
  try{return nativeJoin(c.getFileDescriptor(),d.getVendorId(),d.getProductId(),channel,ssid,bssid,password,tunnel);}
  finally{c.close();}
 }
 private static native String nativeJoin(int fd,int vid,int pid,int channel,byte[] ssid,byte[] bssid,byte[] password,UsbVpnLab tunnel);
}
