// SPDX-License-Identifier: GPL-2.0-only
package com.euy.wifi.core;
import java.io.IOException;

/**
 * Fixed-point TSSI and thermal plan from Linux v6.12 mt7601u/phy.c,
 * eeprom.h and initvals_phy.h. Copyright references Ralink Technology,
 * Felix Fietkau and Jakub Kicinski. No physical USB access or RF approval.
 */
public final class Mt7601Thermal {
 private Mt7601Thermal(){}
 public enum Mode {NORMAL,HIGH,LOW}
 public static Mode mode(int delta,boolean initial){
  int hi=initial?350:400,lo=initial?-250:-200;
  return delta>hi?Mode.HIGH:delta>lo?Mode.NORMAL:Mode.LOW;
 }
 public static boolean pllProtection(int delta,boolean previous){
  return delta< -50||previous&&delta<=50;
 }
 public static boolean recalibrateDpd(int delta,int previous){
  return Math.abs((long)delta-previous)>450;
 }
 /** Vendor fixed-point log approximation. Reject nonpositive readings. */
 public static int linearToDb(int linear)throws IOException{
  if(linear<1||linear>65535)throw new IOException("Invalid TSSI linear difference");
  int exp=32-Integer.numberOfLeadingZeros(linear)-16;
  int m=linear<<(-exp);
  int app=m<=0xb800?m+(m>>3)+(m>>4)-0x9600:m-(m>>3)-(m>>6)-0x5a00;
  int db=((15+exp)<<15)+Math.max(0,app);
  return ((db<<2)+(db<<1)+(db>>6)+(db>>7))>>10;
 }
 public static final class Tssi {
  public final int baseline,highBaseline,normalDb,highDb,highOffsetDb,initialOffset;
  private Tssi(int b,int h,int n,int hd,int off){baseline=b;highBaseline=h;normalDb=n;highDb=hd;highOffsetDb=hd-n;initialOffset=off;}
 }
 public static Tssi tssi(int[] samples,int slope,int groupOffset)throws IOException{
  if(samples==null||samples.length!=4||slope<1||slope>254||groupOffset<0||groupOffset>254)
   throw new IOException("Invalid TSSI calibration inputs");
  for(int v:samples)if(v< -128||v>127)throw new IOException("Expected signed TSSI sample");
  int db=linearToDb(samples[1]-samples[0]),high=linearToDb((samples[3]-samples[2])*4);
  int off=-((db*slope+groupOffset)/4096)+10;
  return new Tssi(samples[0],samples[2],db,high,Math.max(-32,Math.min(31,off)));
 }
 // Pinned 20 MHz common + bandwidth tables; preserve indexed BBP order.
 private static final int[] NORMAL={75,0x60,92,2,178,0xff,195,0x88,196,0x60};
 private static final int[] NORMAL20={69,0x12,91,7,195,0x23,196,0x17,195,0x24,196,6,195,0x81,196,0x12,195,0x83,196,0x17};
 private static final int[] LOW={178,0xff};
 private static final int[] LOW20={69,0x12,75,0x5e,91,7,92,2,195,0x23,196,0x17,195,0x24,196,6,195,0x81,196,0x12,195,0x83,196,0x17,195,0x88,196,0x5e};
 static byte[][][] tables(Mode m){
  if(m==null)throw new IllegalArgumentException("Temperature mode");
  // High and normal 20MHz tables are identical in the pinned source.
  return new byte[][][]{Mt7601PostBoot.randomBatches(0x40000000,m==Mode.LOW?LOW:NORMAL),
   Mt7601PostBoot.randomBatches(0x40000000,m==Mode.LOW?LOW20:NORMAL20)};
 }
}
