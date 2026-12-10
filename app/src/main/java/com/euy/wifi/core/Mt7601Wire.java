// SPDX-License-Identifier: GPL-2.0-only
package com.euy.wifi.core;
import java.util.*;
/**
 * Offline MT7601U transport format port, not a live radio.
 * Layout reference: Linux v6.12 mt7601u/{dma.c,dma.h,mac.h,mcu.c,mcu.h}.
 * No USB write, firmware upload, TX, RF control or payload capture.
 */
public final class Mt7601Wire {
 private Mt7601Wire(){}
 public static final int MAX_FIRMWARE=1024*1024,MAX_AGGREGATE=65536;
 private static final int HEADER=32,IVB=64,RXWI=28;
 private static int u16(byte[] b,int off){return (b[off]&255)|((b[off+1]&255)<<8);}
 private static long u32(byte[] b,int off){return u16(b,off)|((long)u16(b,off+2)<<16);}
 public static final class FirmwareLayout {
  public final int ivbOffset,ilmOffset,ilmLength,dlmOffset,dlmLength,buildVersion,firmwareVersion;
  private FirmwareLayout(int ilm,int dlm,int build,int version){
   ivbOffset=HEADER;ilmOffset=HEADER+IVB;ilmLength=ilm-IVB;
   dlmOffset=HEADER+ilm;dlmLength=dlm;buildVersion=build;firmwareVersion=version;
  }
 }
 /** Structural validation only; never authorizes flashing or proves firmware authenticity. */
 public static FirmwareLayout firmware(byte[] b){
  if(b==null||b.length<HEADER+IVB+1||b.length>MAX_FIRMWARE)
   throw new IllegalArgumentException("Invalid firmware size");
  long ilm=u32(b,0),dlm=u32(b,4);
  if(ilm<=IVB||HEADER+ilm+dlm!=b.length)
   throw new IllegalArgumentException("Invalid MT7601U firmware section lengths");
  return new FirmwareLayout((int)ilm,(int)dlm,u16(b,8),u16(b,10));
 }
 public static final class Pipes {
  public final int packetIn,commandIn;
  private final int[] out;
  private Pipes(int[] in,int[] out){packetIn=in[0];commandIn=in[1];this.out=out.clone();}
  public int[] outputAddresses(){return out.clone();}
  public String describe(){return String.format(Locale.ROOT,"RX=0x%02x MCU IN=0x%02x MCU OUT=0x%02x; 2 IN / 6 OUT",packetIn,commandIn,out[0]);}
 }
 /** Bulk endpoint addresses in interface descriptor order, not sorted by address. */
 public static Pipes pipes(int[] addresses){
  if(addresses==null||addresses.length!=8)throw new IllegalArgumentException("Expected 2 bulk IN and 6 bulk OUT");
  int[] in=new int[2],out=new int[6];int ni=0,no=0;
  Set<Integer> seen=new HashSet<>();
  for(int a:addresses){
   if(a<0||a>255||(a&0x70)!=0||(a&15)==0||!seen.add(a))
    throw new IllegalArgumentException("Invalid/duplicate endpoint");
   if((a&128)!=0){if(ni>=2)throw new IllegalArgumentException("Too many IN endpoints");in[ni++]=a;}
   else{if(no>=6)throw new IllegalArgumentException("Too many OUT endpoints");out[no++]=a;}
  }
  if(ni!=2||no!=6)throw new IllegalArgumentException("Bulk endpoint count mismatch");
  return new Pipes(in,out);
 }
 public static final class RxResult {
  public final ScanCatalog catalog;public final int segments,rejected;
  private RxResult(List<byte[]> frames,int seg,int bad){
   catalog=ScanCatalog.parse(frames.toArray(new byte[0][]));segments=seg;rejected=bad;
  }
 }
 /**
  * Decode complete synthetic/bench USB RX aggregate into public beacon candidates.
  * Reject invalid outer framing wholesale; reject individual non-beacon/error frames.
  * No assumption of hardware-decrypted data, FCS stripping or received channel.
  */
 public static RxResult decodeBeacons(byte[] b){
  if(b==null||b.length>MAX_AGGREGATE)throw new IllegalArgumentException("RX aggregate size");
  List<byte[]> frames=new ArrayList<>();int pos=0,segments=0,rejected=0;
  while(pos<b.length){
   // The kernel treats a short tail as end. Accept only a zero-filled tail
   // up to one DMA word; malformed framing is otherwise a hard failure.
   int remain=b.length-pos;
   if(remain<=4){boolean zero=true;for(int k=pos;k<b.length;k++)zero&=b[k]==0;if(zero)break;}
   if(remain<40||segments>=256)throw new IllegalArgumentException("Truncated/oversized RX aggregate");
   int dma=u16(b,pos);
   if(dma<40||(dma&3)!=0||dma+8>remain)throw new IllegalArgumentException("Invalid RX segment length");
   int end=pos+dma+8;int frameStart=pos+4+RXWI;
   long info=u32(b,pos+4),ctl=u32(b,pos+8),fce=u32(b,end-4);
   int mpdu=(int)((ctl>>>16)&0xfff);
   boolean pad=(info&(1L<<14))!=0;
   int stored=mpdu+(pad?2:0);++segments;
   if(mpdu<36||mpdu>2304||stored>end-4-frameStart||
      (fce>>>30)!=0||(info&((7L<<8)|(1L<<11)|(1L<<16)))!=0){
    ++rejected;pos=end;continue;
   }
   int fc=u16(b,frameStart);
   if(((fc&0xfc)!=0x80&&(fc&0xfc)!=0x50)||(fc&0xc703)!=0){
    ++rejected;pos=end;continue;
   }
   byte[] frame=new byte[mpdu];
   if(pad){System.arraycopy(b,frameStart,frame,0,24);System.arraycopy(b,frameStart+26,frame,24,mpdu-24);}
   else System.arraycopy(b,frameStart,frame,0,mpdu);
   try{BeaconParser.parse(frame);frames.add(frame);}catch(IllegalArgumentException e){++rejected;}
   pos=end;
  }
  return new RxResult(frames,segments,rejected);
 }
}
