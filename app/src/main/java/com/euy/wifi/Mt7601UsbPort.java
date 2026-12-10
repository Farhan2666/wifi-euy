// SPDX-License-Identifier: GPL-2.0-only
package com.euy.wifi;

import android.hardware.usb.*;
import android.os.Build;
import android.os.SystemClock;
import androidx.annotation.RequiresApi;
import com.euy.wifi.core.*;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.TimeoutException;

/**
 * Android implementation of the MT7601U cold-firmware/post-boot ports.
 * NOT called by any Activity, Service, native backend or default diagnostic.
 * Future explicit bench caller must supply independently reviewed firmware
 * digest, ensure exclusive session, and establish RF/cleanup prerequisites.
 * No RF/TX/data-plane operations. This is untested on physical hardware.
 */
final class Mt7601UsbPort implements Mt7601PostBoot.Port,AutoCloseable {
 private static boolean active;
 private final UsbManager manager;
 private final UsbDevice device;
 private final UsbDeviceConnection connection;
 private final UsbInterface intf;
 private final UsbEndpoint commandIn,commandOut;
 private final int[] endpoints;
 private final int inPacketSize;
 private final Thread owner=Thread.currentThread();
 private final long deadline;
 private UsbRequest response;
 private ByteBuffer responseBuffer;
 private boolean queued,closed,failed;
 private Mt7601UsbPort(UsbManager manager,UsbDevice device,UsbDeviceConnection connection,
      UsbInterface intf,UsbEndpoint in,UsbEndpoint out,int[] endpoints,int packetSize){
  this.manager=manager;this.device=device;this.connection=connection;this.intf=intf;
  commandIn=in;commandOut=out;this.endpoints=endpoints.clone();inPacketSize=packetSize;
  deadline=SystemClock.elapsedRealtime()+120000;
 }
 static boolean active(){synchronized(UsbProbe.class){return active;}}
 private static UsbDevice matching(UsbManager m,UsbDevice d){
  UsbDevice now=m.getDeviceList().get(d.getDeviceName());
  return now!=null&&now.getDeviceId()==d.getDeviceId()&&now.getVendorId()==d.getVendorId()&&
      now.getProductId()==d.getProductId()&&m.hasPermission(now)?now:null;
 }
 private static Mt7601UsbPort open(UsbManager manager,UsbDevice requested)throws IOException{
  if(Build.VERSION.SDK_INT<26)throw new IOException("Async USB bench requires Android 8+");
  synchronized(UsbProbe.class){
   if(active||UsbVpnLab.active()||Thread.currentThread().isInterrupted())throw new IOException("Another USB/VPN session active");
   UsbDevice d=matching(manager,requested);
   if(d==null||d.getVendorId()!=0x148f||d.getProductId()!=0x7601)throw new IOException("Exact permitted MT7601U required");
   UsbDeviceConnection c=manager.openDevice(d);
   if(c==null)throw new IOException("Open USB failed");
   UsbInterface claimed=null;boolean success=false;
   try{
    if(!UsbLayout.header(c.getRawDescriptors()).matches(0x148f,0x7601))throw new IOException("Descriptor mismatch");
    UsbInterface candidate=null;UsbEndpoint in=null,out=null;int[] addresses=null;int packet=0;
    for(int i=0;i<d.getInterfaceCount();i++){
     UsbInterface it=d.getInterface(i);
     if(it.getId()!=0||it.getAlternateSetting()!=0||it.getInterfaceClass()!=255||it.getEndpointCount()!=8)continue;
     int[] eps=new int[8];boolean bulk=true;
     for(int j=0;j<8;j++){
      UsbEndpoint ep=it.getEndpoint(j);eps[j]=ep.getAddress();
      bulk&=ep.getType()==UsbConstants.USB_ENDPOINT_XFER_BULK&&
         (ep.getMaxPacketSize()==64||ep.getMaxPacketSize()==512);
     }
     if(!bulk)continue;
     Mt7601Wire.Pipes pipes=Mt7601Wire.pipes(eps);
     if(candidate!=null)throw new IOException("Ambiguous MT7601U interface");
     candidate=it;addresses=eps;
     for(int j=0;j<8;j++){
      UsbEndpoint ep=it.getEndpoint(j);
      if(ep.getAddress()==pipes.commandIn)in=ep;
      if(ep.getAddress()==pipes.outputAddresses()[0])out=ep;
      if(ep.getAddress()==pipes.packetIn)packet=ep.getMaxPacketSize();
     }
    }
    if(candidate==null||in==null||out==null||(packet!=64&&packet!=512))throw new IOException("MT7601U endpoint layout mismatch");
    if(!c.claimInterface(candidate,false))throw new IOException("USB claim failed (no force)");
    claimed=candidate;
    Mt7601UsbPort port=new Mt7601UsbPort(manager,d,c,candidate,in,out,addresses,packet);
    active=true;success=true;return port;
   }finally{
    if(!success){try{if(claimed!=null)c.releaseInterface(claimed);}finally{c.close();}}
   }
  }
 }
 static final class Prepared implements AutoCloseable {
  final Mt7601UsbPort port;
  final Mt7601Bringup.Result boot;
  final Mt7601PostBoot.Result mac;
  Prepared(Mt7601UsbPort p,Mt7601Bringup.Result b,Mt7601PostBoot.Result m){port=p;boot=b;mac=m;}
  @Override public void close(){port.close();}
 }
 /**
  * Internal integration seam, intentionally has no current caller.
  * All validation and exclusive claim precede volatile firmware operations.
  * No fallback firmware, no automatic retry, no claims of calibrated radio.
  */
 static Prepared prepareForBench(UsbManager manager,UsbDevice d,byte[] firmware,byte[] reviewedDigest)throws IOException{
  Mt7601UsbPort p=open(manager,d);boolean success=false;
  try{
   Mt7601Bringup.Result b=Mt7601Bringup.coldBoot(p,d.getVendorId(),d.getProductId(),p.endpoints,firmware,reviewedDigest);
   Mt7601PostBoot.Result m=Mt7601PostBoot.initialize(p,b.asic,b.macRevision,p.inPacketSize);
   success=true;return new Prepared(p,b,m);
  }finally{if(!success)p.close();}
 }
 @Override public boolean cancelled(){
  if(closed||failed||Thread.currentThread()!=owner||owner.isInterrupted()||
      SystemClock.elapsedRealtime()>=deadline||UsbVpnLab.active())return true;
  try{return matching(manager,device)==null;}catch(RuntimeException e){return true;}
 }
 private int timeout(int wanted,int max)throws IOException{
  if(cancelled())throw new IOException("USB session stopped, detached or expired");
  long left=deadline-SystemClock.elapsedRealtime();
  if(left<=0||wanted<1)throw new IOException("USB deadline exceeded");
  return (int)Math.max(1,Math.min(left,Math.min(wanted,max)));
 }
 @Override public void pause(int ms)throws IOException{
  timeout(1,1);
  if(ms<0||ms>1000)throw new IOException("Invalid delay");
  try{Thread.sleep(ms);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("Interrupted",e);}
  timeout(1,1);
 }
 private static boolean readRegister(int i){
  switch(i){
   case 0:case 0x1000:case 0x20:case 0x80:case 0x1004:case 0x1200:
   case 0x208:case 0x238:case 0x730:case 0x734:case 0x404:case 0x9a8:
   case 0x101c:case 0x1114:return true;
   default:return false;
  }
 }
 private static boolean writeRegister(int i,int v){
  if((i&1)!=0||v<0||v>65535)return false;
  int base=i&~3;
  switch(base){
   case 0x1004:return i==base?(v==0||v==3):v==0; // never enable MAC
   case 0x80:return i!=base||(v&0xc)==0;
   case 0x238:case 0x94c:case 0x800:case 0xa44:case 0x230:case 0x400:case 0x404:
   case 0x9a0:case 0x9a4:case 0x9c4:case 0xa6c:case 0x9a8:
   case 0x41c:case 0x420:case 0x424:case 0x428:case 0x120c:
   case 0x101c:case 0x1114:return true;
   default:return false;
  }
 }
 @Override public int control(int type,int request,int value,int index,byte[] data,int ms)throws IOException{
  int wait=timeout(ms,300);
  boolean input=type==0xc0&&request==7&&value==0&&data!=null&&data.length==4&&readRegister(index);
  boolean output=type==0x40&&data!=null&&
     ((request==2&&data.length==0&&writeRegister(index,value))||
      (request==0x42&&data.length==0&&(index==0x230||index==0x232||index==0x234||index==0x236)&&value>=0&&value<=65535)||
      (request==1&&index==0&&((value==1&&data.length==0)||(value==0x12&&data.length==64))));
  if(!input&&!output){failed=true;throw new IOException("Unapproved MT7601U initialization control transfer");}
  try{
   int n=connection.controlTransfer(type,request,value,index,data,data.length,wait);
   if(n!=data.length){failed=true;throw new IOException("Short initialization control transfer");}
   timeout(1,1);return n;
  }catch(RuntimeException|IOException e){failed=true;throw e;}
 }
 private static long u32(byte[] b,int i){
  return (b[i]&255L)|((b[i+1]&255L)<<8)|((b[i+2]&255L)<<16)|((b[i+3]&255L)<<24);
 }
 private static boolean zeros(byte[] b,int from){for(int i=from;i<b.length;i++)if(b[i]!=0)return false;return true;}
 private int bulk(byte[] data,int ms,int cap)throws IOException{
  int wait=timeout(ms,cap);
  try{
   int n=connection.bulkTransfer(commandOut,data,data.length,wait);
   if(n!=data.length){failed=true;throw new IOException("Short MCU bulk transfer");}
   timeout(1,1);return n;
  }catch(RuntimeException|IOException e){failed=true;throw e;}
 }
 @Override public int bulkCommandOut(byte[] data,int ms)throws IOException{
  if(data==null||data.length<12||queued||response!=null)throw new IOException("Invalid firmware DMA state");
  long h=u32(data,0);int n=(int)(h&65535);
  if((h&0xffff0000L)!=0x10000000L||n<=0||n>Mt7601Mcu.MAX_CHUNK||
      data.length!=8+((n+3)&~3)||!zeros(data,4+n)){
   failed=true;throw new IOException("Invalid firmware DMA packet");
  }
  return bulk(data,ms,1000);
 }
 @Override public int send(byte[] data,int ms)throws IOException{
  if(data==null||data.length<8||data.length>200){failed=true;throw new IOException("Invalid MCU command length");}
  long h=u32(data,0);int n=(int)(h&65535),cmd=(int)((h>>>20)&127),seq=(int)((h>>>16)&15);
  if((h&0xf8000000L)!=0x50000000L||n+8!=data.length||(n&3)!=0||!zeros(data,4+n)||
      !Mt7601PostBoot.permitsCommand(cmd,Arrays.copyOfRange(data,4,4+n))||
      (cmd==1?(seq!=0||response!=null):!queued)){
   failed=true;throw new IOException("Unapproved initialization MCU command");
  }
  return bulk(data,ms,500);
 }
 @Override public void armResponses()throws IOException{
  timeout(1,1);
  if(Build.VERSION.SDK_INT<26||response!=null)throw new IOException("Response endpoint unavailable");
  response=new UsbRequest();
  if(!response.initialize(connection,commandIn)){failed=true;throw new IOException("USB response initialization failed");}
  responseBuffer=ByteBuffer.allocateDirect(1024);
  queueResponse();
 }
 @RequiresApi(26)
 private void queueResponse()throws IOException{
  timeout(1,1);
  responseBuffer.clear();
  if(!response.queue(responseBuffer)){failed=true;throw new IOException("USB response queue failed");}
  queued=true;
 }
 @Override public byte[] receive(int ms)throws IOException{
  if(Build.VERSION.SDK_INT<26||!queued||response==null)throw new IOException("No armed response endpoint");
  int wait=timeout(ms,300);
  try{
   UsbRequest done=connection.requestWait(wait);
   if(done!=response){failed=true;throw new IOException("Unexpected USB response request");}
   queued=false;
   int n=responseBuffer.position();
   if(n<0||n>1024){failed=true;throw new IOException("Response length invalid");}
   byte[] data=new byte[n];responseBuffer.flip();responseBuffer.get(data);
   queueResponse();return data;
  }catch(TimeoutException e){timeout(1,1);return null;}
   catch(RuntimeException|IOException e){failed=true;throw e;}
 }
 @Override public void close(){
  if(Thread.currentThread()!=owner)throw new IllegalStateException("USB session must be closed by owner");
  if(closed)return;closed=true;
  // No speculative register writes after failure; physical replug is needed
  // before another bench attempt. Full radio power-down is not implemented.
  try{
   if(response!=null){try{if(queued)response.cancel();}finally{response.close();}}
  }finally{
   try{try{connection.releaseInterface(intf);}finally{connection.close();}}
   finally{synchronized(UsbProbe.class){active=false;}}
  }
 }
}
