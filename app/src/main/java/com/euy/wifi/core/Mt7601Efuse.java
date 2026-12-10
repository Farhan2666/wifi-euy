// SPDX-License-Identifier: GPL-2.0-only
package com.euy.wifi.core;

import java.io.IOException;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * MT7601U eFuse READ sequence and EEPROM interpretation.
 * Reference: Linux v6.12 mt7601u/{eeprom.c,eeprom.h,regs.h,usb.c}.
 * Reference copyrights: Felix Fietkau and Jakub Kicinski.
 * Only logical/physical READ modes, no programming or erase path.
 */
public final class Mt7601Efuse {
 private static final int CTRL=0x24,DATA=0x28;
 private static final long AIN=0x03ff0000L,MODE=0xc0L,KICK=0x40000000L,SEL=0x80000000L;
 private static final int MAX_POLLS=20;
 private Mt7601Efuse(){}
 public interface Port {
  int control(int type,int request,int value,int index,byte[] data,int timeoutMs)throws IOException;
  void pause(int ms)throws IOException;
  boolean cancelled();
 }
 private static void check(Port p)throws IOException{
  if(p.cancelled())throw new IOException("eFuse read cancelled or deadline exceeded");
 }
 private static void transfer(Port p,int type,int req,int value,int index,byte[] data)throws IOException{
  check(p);
  int n=p.control(type,req,value,index,data,300);
  check(p);
  if(n!=data.length)throw new IOException("USB eFuse transfer failed at 0x"+Integer.toHexString(index));
 }
 private static long read(Port p,int address)throws IOException{
  byte[] b=new byte[4];transfer(p,0xc0,7,0,address,b);
  return ProbeEngine.littleEndian32(b);
 }
 private static long controlRead(Port p)throws IOException{
  long value=read(p,CTRL);
  if(value==0xffffffffL||(value&SEL)==0)throw new IOException("eFuse controller unavailable");
  return value;
 }
 /** Only writes volatile read-trigger control register, lower half before upper.
  * Mode bits must be 0 (logical read) or 1 (physical read).
  */
 private static void trigger(Port p,long value)throws IOException{
  int mode=(int)((value&MODE)>>>6);
  if(mode>1||(value&KICK)==0||(value&SEL)==0)throw new IOException("Unsafe eFuse mode refused");
  transfer(p,0x40,2,(int)(value&0xffff),CTRL,new byte[0]);
  transfer(p,0x40,2,(int)((value>>>16)&0xffff),CTRL+2,new byte[0]);
 }
 private static byte[] readBlock(Port p,int address,boolean physical)throws IOException{
  if((address&15)!=0||(!physical&&(address<0||address>240))||
     (physical&&address!=0x1e0&&address!=0x1f0))throw new IllegalArgumentException("eFuse address");
  long old=controlRead(p);
  if((old&KICK)!=0)throw new IOException("eFuse controller already busy");
  long command=(old&~(AIN|MODE))|((long)address<<16)|(physical?0x40L:0L)|KICK;
  trigger(p,command);
  long status=0;boolean ready=false;
  for(int i=0;i<MAX_POLLS;i++){
   status=controlRead(p);
   if((status&KICK)==0){ready=true;break;}
   if(i+1<MAX_POLLS){check(p);p.pause(1);}
  }
  if(!ready)throw new IOException("eFuse read timeout");
  byte[] b=new byte[16];
  if((status&63)==63){Arrays.fill(b,(byte)0xff);return b;}
  for(int w=0;w<4;w++){
   long value=read(p,DATA+w*4); // all-ones DATA is valid for unused EEPROM
   for(int k=0;k<4;k++)b[w*4+k]=(byte)(value>>>(8*k));
  }
  return b;
 }
 /** Require an already powered chip. This method never powers it up or resets it. */
 public static String powerStatus(Port p)throws IOException{
  long asic=read(p,0),mac=read(p,0x1000),clock=read(p,0x20),wlan=read(p,0x80);
  if((asic>>>16)!=0x7601||mac==0||mac==0xffffffffL||clock==0xffffffffL||wlan==0xffffffffL)
   throw new IOException("MT7601U identity/power registers unavailable");
  if((clock&0xc00000L)!=0xc00000L||(wlan&3)!=3)
   throw new IOException("Clock/PLL/WLAN not ready; power-up not attempted");
  if((controlRead(p)&KICK)!=0)throw new IOException("eFuse controller busy");
  return "ASIC, clock/PLL, WLAN and eFuse read prerequisites reported ready";
 }
 public static Profile readPrepared(Port p)throws IOException{
  powerStatus(p);
  // Linux checks the physical usage map before relying on the logical EEPROM.
  // Conservative lab check: require >=5 nonempty, non-erased entries out of 29.
  byte[] m1=readBlock(p,0x1e0,true),m2=readBlock(p,0x1f0,true);
  int used=0;
  for(int i=0;i<29;i++){
   int v=(i<16?m1[i]:m2[i-16])&255;
   if(v!=0&&v!=255)used++;
  }
  if(used<5)throw new IOException("eFuse map incomplete; default calibration file not supported");
  byte[] image=new byte[256];
  try{
   for(int pos=0;pos<image.length;pos+=16){
    byte[] block=readBlock(p,pos,false);
    System.arraycopy(block,0,image,pos,16);
    Arrays.fill(block,(byte)0);
   }
   return parse(image);
  }finally{Arrays.fill(image,(byte)0);}
 }
 private static int u8(byte[] b,int off){return b[off]&255;}
 private static int u16(byte[] b,int off){return u8(b,off)|(u8(b,off+1)<<8);}
 public static final class Profile {
  public final int chipId,eepromVersion,faeVersion,region,rxPaths,txPaths,frequencyTrim;
  public final boolean validMac,tssi,externalLna;
  final Mt7601RfPlan.Inputs rfInputs;
  private final int[] channels;
  private final List<String> warnings;
  private Profile(int id,int version,int fae,int reg,int rx,int tx,int freq,boolean mac,boolean tssi,boolean lna,int[] ch,List<String> w,Mt7601RfPlan.Inputs rf){
   rfInputs=rf;
   chipId=id;eepromVersion=version;faeVersion=fae;region=reg;rxPaths=rx;txPaths=tx;
   frequencyTrim=freq;validMac=mac;this.tssi=tssi;externalLna=lna;channels=ch.clone();warnings=java.util.Collections.unmodifiableList(new ArrayList<>(w));
  }
  public int[] candidateChannels(){return channels.clone();}
  public List<String> warnings(){return warnings;}
  public String report(){
   return String.format(Locale.ROOT,"EEPROM ID=%04x version=%02x FAE=%02x region=%02x\nRX/TX paths=%d/%d; MAC structure=%s; TSSI=%s; external LNA=%s\nFrequency trim=%d; candidate channel intersection=%s\n%s\nEEPROM inspection only. Not a regulatory approval, calibration result, or internet connection.",
    chipId,eepromVersion,faeVersion,region,rxPaths,txPaths,validMac?"valid":"invalid",tssi,externalLna,
    frequencyTrim,Arrays.toString(channels),warnings.isEmpty()?"No basic structural warning; hardware calibration still unverified.":String.join("; ",warnings));
  }
 }
 /** Pure parser: never exports the MAC, raw image or usable TX power settings. */
 public static Profile parse(byte[] image){
  if(image==null||image.length!=256)throw new IllegalArgumentException("Expected 256-byte EEPROM");
  int id=u16(image,0),fae=u8(image,2),version=u8(image,3),nic0=u16(image,0x34),nic1=u16(image,0x36);
  int region=u8(image,0x39),rx=nic0&15,tx=(nic0>>>4)&15;
  boolean zero=true,ff=true;
  for(int i=4;i<10;i++){zero&=image[i]==0;ff&=u8(image,i)==255;}
  boolean mac=!zero&&!ff&&(image[4]&1)==0;
  List<String> warnings=new ArrayList<>();
  if(id!=0x7601)warnings.add("EEPROM chip ID mismatch/unconfirmed");
  if(version>0x0d)warnings.add("EEPROM version unsupported");
  if(!mac)warnings.add("Invalid stored MAC");
  if(nic0==0xffff||rx!=1||tx!=1)warnings.add("Unconfirmed 1x1 antenna configuration");
  if(nic1==0xffff)warnings.add("NIC configuration missing");
  boolean hwRf=nic1!=0xffff&&(nic1&1)!=0;
  if(hwRf)warnings.add("Hardware RF control unsupported");
  boolean tssi=nic1!=0xffff&&(nic1&0x2000)!=0&&(nic1&2)==0;
  boolean lna=nic1!=0xffff&&(nic1&4)!=0;
  int rawFreq=u8(image,0x3a),comp=u8(image,0xdb);
  int freq=rawFreq==255?-1:rawFreq+(comp==255?0:(comp&128)!=0?-(comp&127):comp);
  if(freq<0||freq>255){freq=-1;warnings.add("Frequency trim missing/out of bounds");}
  int[][] ranges={{1,11},{1,13},{10,11},{10,13},{14,14},{1,14},{3,9},{5,13}};
  int start=0,end=-1;
  if(region<8){start=ranges[region][0];end=ranges[region][1];}
  else if(region==32){start=1;end=11;}
  else warnings.add("Unknown EEPROM region; no assumed channels");
  start=Math.max(1,start);end=Math.min(11,end);
  int[] ch=new int[Math.max(0,end-start+1)];for(int i=0;i<ch.length;i++)ch[i]=start+i;
  if(ch.length==0)warnings.add("No channels in current lab range 1-11");
  for(int i=0;i<2;i++)if(image[0x46+i]<-10||image[0x46+i]>10){warnings.add("RSSI offset out of range");break;}
  if(tssi){
   if(u8(image,0x6e)==255||u8(image,0xd0)==255||u8(image,0xd0)==0)
    warnings.add("TSSI calibration incomplete");
  }else{
   for(int i=0;i<14;i++)if(image[0x52+i]<0){warnings.add("Channel power calibration missing/out of range");break;}
  }
  return new Profile(id,version,fae,region,rx,tx,freq,mac,tssi,lna,ch,warnings,new Mt7601RfPlan.Inputs(image));
 }
}
