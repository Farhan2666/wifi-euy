// SPDX-License-Identifier: GPL-2.0-only
package com.euy.wifi.core;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/**
 * MT7601U firmware DMA and MCU transport foundation.
 * Ported from Linux v6.12 mt7601u/{mcu.c,mcu.h,dma.h,usb.c,regs.h}.
 * Reference copyrights: Ralink Technology, Felix Fietkau, Jakub Kicinski.
 * Not wired to an Android USB device. Only a synthetic transport uses uploadPrepared.
 */
public final class Mt7601Mcu {
 private Mt7601Mcu(){}
 public static final int MAX_CHUNK=0x3800,MAX_COMMAND=192;
 private static final int FCE_ADDR=0x230,FCE_LEN=0x234,CPU_INDEX=0x9a8,MCU_BOOT=0x730,MCU_READY=0x734;
 private static final long CPU_PORT=2L<<27;
 private static int align4(int n){return (n+3)&~3;}
 private static long u32(byte[] b,int o){
  return (b[o]&255L)|((b[o+1]&255L)<<8)|((b[o+2]&255L)<<16)|((b[o+3]&255L)<<24);
 }
 private static void put32(byte[] b,int o,long v){for(int i=0;i<4;i++)b[o+i]=(byte)(v>>>(i*8));}
 public static byte[] sha256(byte[] b){
  try{return MessageDigest.getInstance("SHA-256").digest(b);}
  catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
 }
 /** Each firmware block retains raw length in TXINFO but pads the transfer to four bytes. */
 public static byte[] firmwarePacket(byte[] image,int offset,int count){
  if(image==null||offset<0||count<=0||count>MAX_CHUNK||offset>image.length-count)
   throw new IllegalArgumentException("Invalid firmware chunk");
  byte[] packet=new byte[8+align4(count)];
  put32(packet,0,CPU_PORT|count);
  System.arraycopy(image,offset,packet,4,count);
  return packet;
 }
 /** MCU command frame: single outstanding command, aligned payload, 4-byte zero tail. */
 public static byte[] commandPacket(int command,int sequence,byte[] data){
  if(command<0||command>127||sequence<0||sequence>15||data==null||
     data.length>MAX_COMMAND||(data.length&3)!=0)
   throw new IllegalArgumentException("Invalid MCU command");
  byte[] frame=new byte[8+data.length];
  put32(frame,0,(1L<<30)|CPU_PORT|((long)command<<20)|((long)sequence<<16)|data.length);
  System.arraycopy(data,0,frame,4,data.length);
  return frame;
 }
 public static final class Sequence {
  private int last;
  public int next(){last=last%15+1;return last;}
 }
 public enum Ack {DONE,ERROR,RETRY,IGNORE}
 /** Conservative response interpretation; real response format still requires bench verification. */
 public static Ack acknowledgement(byte[] response,int expected){
  if(expected<1||expected>15)throw new IllegalArgumentException("Invalid expected sequence");
  if(response==null||response.length<4||response.length>1024)return Ack.IGNORE;
  long info=u32(response,0);
  if((info>>>30)!=1||(info&(1L<<15))!=0||((info>>>16)&15)!=expected)return Ack.IGNORE;
  int event=(int)((info>>>20)&15);
  return event==0?Ack.DONE:event==1?Ack.ERROR:event==2?Ack.RETRY:Ack.IGNORE;
 }
 /**
  * Serialized command-response channel for a prepared MCU, currently synthetic only.
  * A port must start with its response endpoint drained, have exclusive ownership,
  * and enforce every transfer timeout. A failed transaction poisons the channel:
  * it cannot be reused until a separately prepared USB/MCU session is established.
  */
 public interface CommandPort {
  int send(byte[] packet,int timeoutMs)throws IOException;
  byte[] receive(int timeoutMs)throws IOException;
  boolean cancelled();
 }
 public static final class CommandSession {
  private final CommandPort port;
  private final Sequence sequence=new Sequence();
  private boolean failed;
  public CommandSession(CommandPort p){
   if(p==null)throw new IllegalArgumentException("Missing MCU command port");
   port=p;
  }
  public synchronized boolean failed(){return failed;}
  private void ensureActive()throws IOException{
   if(failed)throw new IOException("MCU command channel requires fresh preparation");
   if(port.cancelled())throw new IOException("MCU command cancelled");
  }
  // Queue select has sequence zero and no reply in the pinned driver.
  synchronized void selectQueue()throws IOException{
   sendNoReply(1,new byte[]{1,0,0,0,1,0,0,0});
  }
  private void sendNoReply(int command,byte[] data)throws IOException{
   try{
    ensureActive();byte[] frame=commandPacket(command,0,data);
    if(port.send(frame,500)!=frame.length)throw new IOException("Short MCU command transfer");
    ensureActive();
   }catch(IOException|RuntimeException e){failed=true;throw e;}
  }
  // Pinned Linux convention: only final packet requests a response.
  // The whole batch is serialized; never replay a partial table.
  synchronized void executeBatch(int command,byte[][] payloads)throws IOException{
   if((command!=8&&command!=12)||payloads==null||payloads.length<1||payloads.length>64)
    throw new IllegalArgumentException("Invalid register batch");
   for(byte[] data:payloads)commandPacket(command,0,data);
   for(int i=0;i<payloads.length-1;i++)sendNoReply(command,payloads[i]);
   execute(command,payloads[payloads.length-1]);
  }
  /** An ACK timeout, explicit error/retry, short send or cancellation aborts.
   * Never resubmit a possibly executed command. A sequence is nonzero even
   * after wrap; the caller must verify physical response ordering on hardware.
   */
  public synchronized void execute(int command,byte[] data)throws IOException{
   // Validate before consuming a sequence or touching USB.
   commandPacket(command,0,data);
   try{
    ensureActive();
    int seq=sequence.next();
    byte[] frame=commandPacket(command,seq,data);
    if(port.send(frame,500)!=frame.length)throw new IOException("Short MCU command transfer");
    ensureActive();
    for(int i=0;i<5;i++){
     byte[] response=port.receive(300);
     ensureActive();
     Ack result=acknowledgement(response,seq);
     if(result==Ack.DONE)return;
     if(result==Ack.ERROR||result==Ack.RETRY)
      throw new IOException("MCU returned "+result+"; no automatic resend");
    }
    throw new IOException("MCU acknowledgement timeout");
   }catch(IOException|RuntimeException e){failed=true;throw e;}
  }
 }
 /** Abstract transport for a future exclusive USB session; no live adapter implementation yet.
  * Implementations must enforce transfer timeouts; cancellation is checked between transfers.
  * control follows Android/libusb transfer lengths, including zero-length control writes.
  */
 public interface PreparedPort {
  int control(int requestType,int request,int value,int index,byte[] data,int timeoutMs) throws IOException;
  int bulkCommandOut(byte[] data,int timeoutMs) throws IOException;
  void pause(int milliseconds) throws IOException;
  boolean cancelled();
 }
 public static final class UploadResult {
  public final int blocks,payloadBytes;
  public final boolean alreadyRunning;
  UploadResult(int n,int bytes,boolean running){blocks=n;payloadBytes=bytes;alreadyRunning=running;}
 }
 private static void check(PreparedPort p)throws IOException{
  if(p.cancelled())throw new IOException("Firmware transfer cancelled");
 }
 private static int control(PreparedPort p,int type,int req,int value,int index,byte[] data,int timeout)throws IOException{
  check(p);int n=p.control(type,req,value,index,data,timeout);check(p);
  if(n!=data.length)throw new IOException("Short/failed control transfer at register 0x"+Integer.toHexString(index));
  return n;
 }
 private static long read(PreparedPort p,int reg)throws IOException{
  byte[] b=new byte[4];control(p,0xc0,7,0,reg,b,300);
  long value=u32(b,0);
  if(value==0xffffffffL)throw new IOException("Suspicious register read at 0x"+Integer.toHexString(reg));
  return value;
 }
 private static void write(PreparedPort p,int req,int reg,long value)throws IOException{
  byte[] empty=new byte[0];control(p,0x40,req,(int)(value&65535),reg,empty,300);
  control(p,0x40,req,(int)((value>>>16)&65535),reg+2,empty,300);
 }
 private static void waitReg(PreparedPort p,int reg,long mask,long expect,int attempts)throws IOException{
  for(int i=0;i<attempts;i++){
   if((read(p,reg)&mask)==expect)return;
   if(i+1<attempts){check(p);p.pause(10);}
  }
  throw new IOException("MCU ready timeout at register 0x"+Integer.toHexString(reg));
 }
 private static int section(PreparedPort p,byte[] image,int offset,int length,int target)throws IOException{
  int blocks=0;
  for(int pos=0;pos<length;){
   check(p);
   int n=Math.min(MAX_CHUNK,length-pos);
   byte[] packet=firmwarePacket(image,offset+pos,n);
   write(p,0x42,FCE_ADDR,(long)target+pos);
   write(p,0x42,FCE_LEN,(long)align4(n)<<16);
   check(p);int sent=p.bulkCommandOut(packet,1000);check(p);
   if(sent!=packet.length)throw new IOException("Short firmware bulk transfer");
   long idx=read(p,CPU_INDEX);
   // Do not increment to the reserved all-ones/suspicious value.
   if(idx>=0xfffffffeL)throw new IOException("Invalid FCE descriptor index");
   write(p,2,CPU_INDEX,idx+1);
   waitReg(p,MCU_READY,0x80000000L,0x80000000L,50);
   ++blocks;pos+=n;
  }
  return blocks;
 }
 /**
  * Execute only the post-initialization DMA transfer sequence against a prepared port.
  * DOES NOT initialize power, reset, configure FCE, validate RF calibration, or provide a live driver.
  * The image must match the externally reviewed expected digest. A digest match alone is not authenticity.
  * On any failure abort immediately; no blind retries or automatic reset.
  */
 public static UploadResult uploadPrepared(PreparedPort p,byte[] input,byte[] expectedDigest)throws IOException{
  if(p==null||input==null||input.length>Mt7601Wire.MAX_FIRMWARE||
     expectedDigest==null||expectedDigest.length!=32)throw new IllegalArgumentException("Missing prepared port/image/digest");
  byte[] image=input.clone();
  if(!MessageDigest.isEqual(sha256(image),expectedDigest))throw new IOException("Firmware digest mismatch");
  Mt7601Wire.FirmwareLayout layout=Mt7601Wire.firmware(image);
  // Local conservative cap: ILM must not overlap the separate DLM address region.
  if((long)64+layout.ilmLength>0x80000L)throw new IOException("ILM overlaps DLM address range");
  if(read(p,MCU_BOOT)==1)return new UploadResult(0,0,true);
  int blocks=section(p,image,layout.ilmOffset,layout.ilmLength,64);
  blocks+=section(p,image,layout.dlmOffset,layout.dlmLength,0x80000);
  control(p,0x40,1,0x12,0,Arrays.copyOfRange(image,layout.ivbOffset,layout.ivbOffset+64),300);
  waitReg(p,MCU_BOOT,0xffffffffL,1,100);
  return new UploadResult(blocks,layout.ilmLength+layout.dlmLength,false);
 }
 /** Live-safe diagnostics only: no output control or bulk transfer. */
 public static String inspectBoot(ProbeEngine.ControlPort port){
  byte[] b=new byte[4],d=new byte[4];
  if(port.read(0xc0,7,0,MCU_BOOT,b,1000)!=4||
     port.read(0xc0,7,0,0x238,d,1000)!=4)return "MCU/DMA status unavailable";
  long boot=u32(b,0),dma=u32(d,0);
  if(boot==0xffffffffL||dma==0xffffffffL)return "MCU/DMA status suspicious (all ones)";
  return "MCU running flag: "+(boot==1?"reported yes":"not reported")+
     "; USB bulk RX: "+((dma&(1L<<22))!=0?"enabled":"disabled")+
     "; USB bulk TX: "+((dma&(1L<<23))!=0?"enabled":"disabled")+
     " (read-only, not proof of radio readiness)";
 }
}
