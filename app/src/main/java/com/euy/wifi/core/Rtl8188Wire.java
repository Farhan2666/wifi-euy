// SPDX-License-Identifier: GPL-2.0-only
package com.euy.wifi.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;

/**
 * Offline USB RX descriptor codec for RTL8188EU and RTL8188FU.
 * Format reference: Linux v6.12 rtl8xxxu/{rtl8xxxu.h,core.c,8188e.c,8188f.c}.
 * Both descriptor structs are 24 bytes; alignment and report selection differ.
 * No device I/O, no data payload output and no radio capability assertion.
 */
public final class Rtl8188Wire {
 public enum Variant {EU, FU}
 public enum Fcs {ABSENT, PRESENT}
 public static final int MAX_AGGREGATE=65536;
 private static final int DESC=24;
 private Rtl8188Wire(){}
 private static long u32(byte[] b,int off){
  return (b[off]&255L)|((b[off+1]&255L)<<8)|((b[off+2]&255L)<<16)|((b[off+3]&255L)<<24);
 }
 private static int align(int len,int n){return (len+n-1)&-n;}
 private static boolean zero(byte[] b,int a,int z){for(int i=a;i<z;i++)if(b[i]!=0)return false;return true;}
 public static final class Result {
  public final ScanCatalog catalog;
  public final int segments,rejected,reports;
  private Result(List<byte[]> frames,int n,int bad,int rpt){
   catalog=ScanCatalog.parse(frames.toArray(new byte[0][]));segments=n;rejected=bad;reports=rpt;
  }
 }
 /**
  * Input must be one completed USB transfer, not a stream of arbitrary chunks.
  * FCS layout is an explicit future radio configuration choice; never guess
  * it from arbitrary trailing bytes. Synthetic vectors only until hardware.
  */
 public static Result decodeBeacons(byte[] transfer,Variant variant,Fcs fcs){
  if(transfer==null||variant==null||fcs==null||transfer.length>MAX_AGGREGATE)
   throw new IllegalArgumentException("Invalid RTL8188 RX transfer");
  if(transfer.length==0)return new Result(new ArrayList<>(),0,0,0);
  if(transfer.length<DESC)throw new IllegalArgumentException("Truncated RX descriptor");
  boolean eu=variant==Variant.EU;
  int alignment=eu?128:8;
  int expected=eu?(int)((u32(transfer,8)>>>16)&255):-1;
  if(eu&&expected==0)throw new IllegalArgumentException("Unconfirmed EU aggregate count");
  List<byte[]> frames=new ArrayList<>();int pos=0,count=0,bad=0,reports=0;
  while(pos<transfer.length){
   if(transfer.length-pos<DESC||count>=256)throw new IllegalArgumentException("RX descriptor truncated/too many");
   long d0=u32(transfer,pos),d1=u32(transfer,pos+4),d2=u32(transfer,pos+8),d3=u32(transfer,pos+12);
   int packetLen=(int)(d0&0x3fff);
   int drvInfo=(int)((d0>>>16)&15)*8;
   int shift=(int)((d0>>>24)&3);
   int begin=pos+DESC+drvInfo+shift;
   int end=begin+packetLen;
   if(packetLen==0||begin>transfer.length||end>transfer.length)
    throw new IllegalArgumentException("RTL8188 RX packet bounds");
   int report=eu?(int)((d3>>>14)&3):(int)((d2>>>28)&1);
   ++count;
   if(report!=0){++reports;++bad;}
   else{
    // Beacons have no encryption, QoS, A-MSDU or hardware decryption.
    int usable=packetLen-(fcs==Fcs.PRESENT?4:0);
    boolean ok=(d0&((3L<<14)|(15L<<20)))==0&&(d1&(1L<<13))==0&&
        usable>=36&&usable<=2304;
    if(ok){
     int fc=(transfer[begin]&255)|((transfer[begin+1]&255)<<8);
     ok=((fc&0xfc)==0x80||(fc&0xfc)==0x50)&&(fc&0xc703)==0;
    }
    if(ok&&fcs==Fcs.PRESENT){
     CRC32 crc=new CRC32();crc.update(transfer,begin,usable);
     ok=crc.getValue()==u32(transfer,begin+usable);
    }
    if(ok){
     byte[] frame=Arrays.copyOfRange(transfer,begin,begin+usable);
     try{BeaconParser.parse(frame);frames.add(frame);}catch(IllegalArgumentException e){++bad;}
    }else ++bad;
   }
   int next=pos+align(end-pos,alignment);
   boolean last=eu&&count==expected;
   if(last||next>=transfer.length){
    // Last packet may omit alignment padding, or have a bounded zero tail.
    if(transfer.length>next||!zero(transfer,end,transfer.length))
     throw new IllegalArgumentException("Unexpected aggregate tail");
    if(eu&&count!=expected)throw new IllegalArgumentException("EU aggregate count mismatch");
    break;
   }
   // Ignore inter-record hardware padding. Validate the next full descriptor
   // on the following iteration; never interpret padding as frame data.
   pos=next;
  }
  return new Result(frames,count,bad,reports);
 }
}
