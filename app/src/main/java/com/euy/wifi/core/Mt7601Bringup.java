// SPDX-License-Identifier: GPL-2.0-only
package com.euy.wifi.core;

import java.io.IOException;
import java.security.MessageDigest;

/**
 * Cold MT7601U firmware bring-up transaction, synthetic transport only.
 * References: Linux v6.12 mt7601u/{init.c,mcu.c,regs.h,usb.c,usb.h}.
 * Copyright references: Ralink Technology, Felix Fietkau, Jakub Kicinski.
 * No Android USB implementation, no RF enable, channel selection or MPDU TX.
 */
public final class Mt7601Bringup {
 private static final int ASIC=0x0000,CLOCK=0x0020,WLAN=0x0080,MAC_REV=0x1000,
   MAC_CTRL=0x1004,MAC_STATUS=0x1200,PDMA=0x0208,USB_DMA=0x0238,BOOT=0x0730,
   FCE=0x0800,PBF=0x0404;
 private static final long BULK=0xc00000L,CLK_READY=0xc00000L;
 public enum Stage {VALIDATE,IDENTITY,POWER,CLOCK_READY,FCE_PREPARE,FIRMWARE,VERIFY}
 private Mt7601Bringup(){}
 public static final class Result {
  public final int blocks,payloadBytes;
  public final long asic,macRevision;
  private Result(Mt7601Mcu.UploadResult u,long a,long m){blocks=u.blocks;payloadBytes=u.payloadBytes;asic=a;macRevision=m;}
 }
 public static final class Failure extends IOException {
  public final Stage stage;
  public final boolean deviceMayHaveChanged;
  private Failure(Stage s,boolean changed,Exception e){
   super(s+": "+e.getMessage()+(changed?"; do not reuse this prepared session":"; no bring-up writes issued"),e);
   stage=s;deviceMayHaveChanged=changed;
  }
 }
 /**
  * Diagnostic snapshot only. Does not assert that the adapter is prepared,
  * that firmware is trusted, or that it is safe to run the boot transaction.
  * No output requests or bulk transfers.
  */
 public static String inspectReadiness(ProbeEngine.ControlPort port){
  int[] registers={ASIC,MAC_REV,WLAN,CLOCK,MAC_CTRL,MAC_STATUS,PDMA,USB_DMA,BOOT,0x24};
  String[] labels={"ASIC","MAC revision","WLAN","Clock/PLL","MAC control","MAC status","PDMA","USB DMA","MCU boot","eFuse control"};
  long[] values=new long[registers.length];
  boolean[] available=new boolean[registers.length];
  StringBuilder result=new StringBuilder("MT7601U hardware snapshot (read-only)");
  for(int i=0;i<registers.length;i++){
   byte[] b=new byte[4];
   if(port.read(0xc0,7,0,registers[i],b,1000)==4){
    long v=ProbeEngine.littleEndian32(b);
    if(v!=0xffffffffL){values[i]=v;available[i]=true;}
   }
   result.append("\n").append(labels[i]).append(": ").append(available[i]?
       String.format(java.util.Locale.ROOT,"0x%08x",values[i]):"unavailable");
   // Stop on wrong/unreadable silicon. No additional family-specific reads.
   if(i==0&&(!available[i]||(values[i]>>>16)!=0x7601))return result.append("\nASIC family not confirmed; stopped.").toString();
   if(i==1&&(!available[i]||values[i]==0))return result.append("\nMAC revision not confirmed; stopped.").toString();
  }
  for(boolean present:available)if(!present)return result.append("\nSnapshot incomplete; no readiness conclusion.").toString();
  result.append("\nWLAN/clock enabled: ").append((values[2]&3)==3?"yes":"no");
  result.append("; PLL/XTAL ready: ").append((values[3]&CLK_READY)==CLK_READY?"yes":"no");
  result.append("\nMAC idle: ").append((values[4]&15)==0&&(values[5]&3)==0?"reported yes":"no");
  result.append("; DMA idle: ").append((values[6]&0xa)==0&&(values[7]&0xc0000000L)==0?"reported yes":"no");
  result.append("\nMCU boot flag: ").append(values[8]==0?"cold":values[8]==1?"running":"unexpected");
  result.append("; eFuse selected/idle: ").append((values[9]&0xc0000000L)==0x80000000L?"reported yes":"no");
  return result.append("\nSnapshot only; registers may change. No power-up, firmware upload, RF or internet test.").toString();
 }
 private static final class Transaction {
  final Mt7601Mcu.PreparedPort p;
  Stage stage=Stage.VALIDATE;
  boolean changed;
  Transaction(Mt7601Mcu.PreparedPort p){this.p=p;}
  void check()throws IOException{if(p.cancelled())throw new IOException("Bring-up cancelled/deadline exceeded");}
  void transfer(int type,int req,int value,int index,byte[] bytes)throws IOException{
   check();if(type==0x40)changed=true;
   int n=p.control(type,req,value,index,bytes,300);check();
   if(n!=bytes.length)throw new IOException("Short control transfer at 0x"+Integer.toHexString(index));
  }
  long read(int reg)throws IOException{
   byte[] b=new byte[4];transfer(0xc0,7,0,reg,b);
   long v=ProbeEngine.littleEndian32(b);
   if(v==0xffffffffL)throw new IOException("All-ones register at 0x"+Integer.toHexString(reg));
   return v;
  }
  void write(int reg,long value)throws IOException{
   transfer(0x40,2,(int)(value&65535),reg,new byte[0]);
   transfer(0x40,2,(int)((value>>>16)&65535),reg+2,new byte[0]);
  }
  void pause(int ms)throws IOException{check();p.pause(ms);check();}
  void waitBits(int reg,long mask,long expected,int count,int delay)throws IOException{
   for(int i=0;i<count;i++){
    if((read(reg)&mask)==expected)return;
    if(i+1<count)pause(delay);
   }
   throw new IOException("Register timeout at 0x"+Integer.toHexString(reg));
  }
  void idleMac()throws IOException{
   if((read(MAC_CTRL)&0xf)!=0||(read(MAC_STATUS)&3)!=0)
    throw new IOException("MAC running or reset in progress");
  }
  void identity(long a,long m)throws IOException{
   if((a>>>16)!=0x7601||m==0||read(ASIC)!=a||read(MAC_REV)!=m)
    throw new IOException("MT7601U identity absent or unstable");
  }
 }
 /**
  * A future caller must exclusively own a verified USB adapter and supply an
  * independently reviewed firmware digest. Returns at the boot flag, not
  * radio readiness. Once any output was attempted, a failed transaction
  * requires a fresh device/session; no blind automatic reset or retry.
  * Still needs real device timing, reset behavior, cleanup and RF validation.
  */
 public static Result coldBoot(Mt7601Mcu.PreparedPort port,int vid,int pid,int[] endpoints,
      byte[] firmware,byte[] digest)throws Failure{
  Transaction t=new Transaction(port);
  try{
   if(port==null||vid!=0x148f||pid!=0x7601)throw new IllegalArgumentException("Exact MT7601U USB identity required");
   Mt7601Wire.pipes(endpoints);
   if(firmware==null||firmware.length>Mt7601Wire.MAX_FIRMWARE||digest==null||digest.length!=32)
    throw new IllegalArgumentException("Missing reviewed firmware/digest");
   byte[] image=firmware.clone(),expected=digest.clone();
   if(!MessageDigest.isEqual(Mt7601Mcu.sha256(image),expected))throw new IOException("Firmware digest mismatch");
   Mt7601Wire.FirmwareLayout layout=Mt7601Wire.firmware(image);
   if(64L+layout.ilmLength>0x80000L)throw new IOException("ILM overlaps DLM");
   t.stage=Stage.IDENTITY;
   long asic=t.read(ASIC),mac=t.read(MAC_REV);
   t.identity(asic,mac);
   t.idleMac();
   if((t.read(PDMA)&0xa)!=0||(t.read(USB_DMA)&0xc0000000L)!=0)
    throw new IOException("DMA busy");
   if(t.read(BOOT)!=0)throw new IOException("Only cold MCU state supported; no overwrite");
   long wlan=t.read(WLAN);
   if((wlan&0xc)!=0)throw new IOException("WLAN reset in progress");
   t.stage=Stage.POWER;
   // init.c set_wlan_state: enable WLAN and clock without RF/CSR reset.
   // Millisecond delays are deliberately conservative vs kernel microseconds.
   t.write(WLAN,wlan|3);
   t.pause(1);
   t.stage=Stage.CLOCK_READY;
   t.waitBits(CLOCK,CLK_READY,CLK_READY,200,1);
   t.waitBits(WLAN,3,3,10,1);
   t.identity(asic,mac);t.idleMac();
   t.stage=Stage.FCE_PREPARE;
   // mcu.c load_firmware: cold path only. No MAC enable or frame TX.
   t.write(USB_DMA,BULK);
   if(t.read(BOOT)!=0)throw new IOException("MCU changed state during preparation");
   t.write(0x94c,0);t.write(FCE,0);
   t.transfer(0x40,1,1,0,new byte[0]); // MT_VEND_DEV_MODE_RESET, volatile
   t.pause(5);
   t.identity(asic,mac);t.idleMac();
   t.write(0xa44,0);t.write(0x230,0x84210);t.write(0x400,0x80c00);
   t.write(FCE,1);
   t.write(PBF,t.read(PBF)|15);
   t.write(FCE,1);
   t.write(USB_DMA,BULK);
   long dma=t.read(USB_DMA);
   t.write(USB_DMA,dma|(1L<<19));
   t.write(USB_DMA,dma&~(1L<<19));
   t.write(0x9a0,0x400230);t.write(0x9a4,1);
   t.write(0x9c4,0x44);t.write(0xa6c,3);
   if(t.read(BOOT)!=0)throw new IOException("MCU state not cold after FCE preparation");
   t.stage=Stage.FIRMWARE;
   Mt7601Mcu.UploadResult upload=Mt7601Mcu.uploadPrepared(port,image,expected);
   if(upload.alreadyRunning)throw new IOException("Unexpected warm MCU during upload");
   t.stage=Stage.VERIFY;
   t.waitBits(PDMA,0xa,0,20,5);
   t.identity(asic,mac);
   t.idleMac();
   if(t.read(BOOT)!=1)throw new IOException("Firmware running flag lost");
   return new Result(upload,asic,mac);
  }catch(IOException|RuntimeException e){throw new Failure(t.stage,t.changed,e);}
 }
}
