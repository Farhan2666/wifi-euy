// SPDX-License-Identifier: GPL-2.0-only
package com.euy.wifi.core;
import java.io.IOException;
import java.util.Arrays;

/**
 * MT7601U RF initialization tables and strict 20 MHz channel plan.
 * Tables from Linux v6.12 mt7601u/initvals_phy.h and phy.c.
 * (c) Copyright 2002-2010, Ralink Technology, Inc.
 * Copyright (C) 2015 Jakub Kicinski <kubakici@wp.pl>
 * EEPROM interpretation references eeprom.c/eeprom.h, Felix Fietkau.
 * No device I/O here. Not a complete RF calibration or authorization to transmit.
 */
public final class Mt7601RfPlan {
 private static final int[] RF_CENTRAL={
  0x80000000,0x2,
  0x80000001,0x1,
  0x80000002,0x11,
  0x80000003,0xff,
  0x80000004,0xa,
  0x80000005,0x20,
  0x80000006,0x0,
  0x80000007,0x0,
  0x80000008,0x0,
  0x80000009,0x0,
  0x8000000a,0x0,
  0x8000000b,0x21,
  0x8000000d,0x0,
  0x8000000e,0x7c,
  0x8000000f,0x22,
  0x80000010,0x80,
  0x80000011,0x99,
  0x80000012,0x99,
  0x80000013,0x9,
  0x80000014,0x50,
  0x80000015,0xb0,
  0x80000016,0x0,
  0x80000017,0xc5,
  0x80000018,0xfc,
  0x80000019,0x40,
  0x8000001a,0x4d,
  0x8000001b,0x2,
  0x8000001c,0x72,
  0x8000001d,0x1,
  0x8000001e,0x0,
  0x8000001f,0x0,
  0x80000020,0x0,
  0x80000021,0x0,
  0x80000022,0x23,
  0x80000023,0x1,
  0x80000024,0x0,
  0x80000025,0x0,
  0x80000026,0x0,
  0x80000027,0x20,
  0x80000028,0x0,
  0x80000029,0xd0,
  0x8000002a,0x1b,
  0x8000002b,0x2,
  0x8000002c,0x0,
 };
 private static final int[] RF_CHANNEL={
  0x80040000,0x1,
  0x80040001,0x0,
  0x80040002,0x0,
  0x80040003,0x0,
  0x80040004,0x0,
  0x80040005,0x8,
  0x80040006,0x0,
  0x80040007,0x5b,
  0x80040008,0x52,
  0x80040009,0xb6,
  0x8004000a,0x57,
  0x8004000b,0x33,
  0x8004000c,0x22,
  0x8004000d,0x3d,
  0x8004000e,0x3e,
  0x8004000f,0x13,
  0x80040010,0x22,
  0x80040011,0x23,
  0x80040012,0x2,
  0x80040013,0xa4,
  0x80040014,0x1,
  0x80040015,0x12,
  0x80040016,0x80,
  0x80040017,0xb3,
  0x80040018,0x0,
  0x80040019,0x0,
  0x8004001a,0x0,
  0x8004001b,0x0,
  0x8004001c,0x18,
  0x8004001d,0xee,
  0x8004001e,0x6b,
  0x8004001f,0x31,
  0x80040020,0x5d,
  0x80040021,0x0,
  0x80040022,0x96,
  0x80040023,0x55,
  0x80040024,0x8,
  0x80040025,0xbb,
  0x80040026,0xb3,
  0x80040027,0xb3,
  0x80040028,0x3,
  0x80040029,0x0,
  0x8004002a,0x0,
  0x8004002b,0xc5,
  0x8004002c,0xc5,
  0x8004002d,0xc5,
  0x8004002e,0x7,
  0x8004002f,0xa8,
  0x80040030,0xef,
  0x80040031,0x1a,
  0x80040036,0x7,
  0x80040037,0xa7,
  0x80040038,0xcc,
  0x80040039,0x14,
  0x8004003a,0x7,
  0x8004003b,0xa8,
  0x8004003c,0xd7,
  0x8004003d,0x10,
  0x8004003e,0x1c,
  0x8004003f,0x0,
 };
 private static final int[] RF_VGA={
  0x80050000,0x47,
  0x80050001,0x0,
  0x80050002,0x0,
  0x80050003,0x8,
  0x80050004,0x4,
  0x80050005,0x20,
  0x80050006,0x3a,
  0x80050007,0x3a,
  0x80050008,0x0,
  0x80050009,0x0,
  0x8005000a,0x10,
  0x8005000b,0x10,
  0x8005000c,0x10,
  0x8005000d,0x10,
  0x8005000e,0x10,
  0x8005000f,0x20,
  0x80050010,0x22,
  0x80050011,0x7c,
  0x80050012,0x0,
  0x80050013,0x0,
  0x80050014,0x0,
  0x80050015,0xf1,
  0x80050016,0x11,
  0x80050017,0x2,
  0x80050018,0x41,
  0x80050019,0x20,
  0x8005001a,0x0,
  0x8005001b,0xd7,
  0x8005001c,0xa2,
  0x8005001d,0x20,
  0x8005001e,0x49,
  0x8005001f,0x20,
  0x80050020,0x4,
  0x80050021,0xf1,
  0x80050022,0xa1,
  0x80050023,0x1,
  0x80050029,0x0,
  0x8005002a,0x0,
  0x8005002b,0x0,
  0x8005002c,0x0,
  0x8005002d,0x0,
  0x8005002e,0x0,
  0x8005002f,0x0,
  0x80050030,0x0,
  0x80050031,0x0,
  0x80050032,0x0,
  0x80050033,0x0,
  0x80050034,0x0,
  0x80050035,0x0,
  0x80050036,0x0,
  0x80050037,0x0,
  0x80050038,0x0,
  0x80050039,0x0,
  0x8005003a,0x31,
  0x8005003b,0x31,
  0x8005003c,0xa,
  0x8005003d,0x2,
  0x8005003e,0x0,
  0x8005003f,0x0,
 };
 private static final int[][] FREQ={
  {0x99,0x99,0x09,0x50},
  {0x46,0x44,0x0a,0x50},
  {0xec,0xee,0x0a,0x50},
  {0x99,0x99,0x0b,0x50},
  {0x46,0x44,0x08,0x51},
  {0xec,0xee,0x08,0x51},
  {0x99,0x99,0x09,0x51},
  {0x46,0x44,0x0a,0x51},
  {0xec,0xee,0x0a,0x51},
  {0x99,0x99,0x0b,0x51},
  {0x46,0x44,0x08,0x52},
 };
 private Mt7601RfPlan(){}
 /** Only retain calibration fields, not the EEPROM image or permanent MAC. */
 static final class Inputs {
  final int lna,refTemp,conf1,conf2,slope,target,txOffset;
  final int[] perChannel=new int[14],rate=new int[20],group=new int[3];
  Inputs(byte[] b){
   lna=b[0x44];refTemp=b[0xd1];conf1=u8(b,0x36)|(u8(b,0x37)<<8);
   conf2=u8(b,0x42)|(u8(b,0x43)<<8);
   slope=u8(b,0x6e);target=u8(b,0xd0);txOffset=u8(b,0x76);
   for(int i=0;i<14;i++)perChannel[i]=u8(b,0x52+i);
   for(int i=0;i<rate.length;i++)rate[i]=u8(b,0xde+i);
   for(int i=0;i<3;i++)group[i]=u8(b,0x6f+i);
  }
  private static int u8(byte[] b,int i){return b[i]&255;}
 }
 public static final class Plan {
  public final int channel,frequencyMHz,initialTablePairs,frequencyTrim,lnaGain,channelPowerIndex;
  private final int referenceTemp,tssiSlope,tssiGroupOffset;
  final boolean usesTssi;
  private final int[] rateOffsets;
  private final long[] powerWords;
  private final int alcLimit;
  private Plan(int ch,Mt7601Efuse.Profile p,int power,int[] rates,int limit){
   alcLimit=limit;powerWords=new long[5];
   for(int i=0;i<20;i++)powerWords[i/4]|=(long)p.rfInputs.rate[i]<<(8*(i%4));
   channel=ch;frequencyMHz=2407+5*ch;initialTablePairs=163;frequencyTrim=p.frequencyTrim;
   lnaGain=p.rfInputs.lna;channelPowerIndex=power;referenceTemp=p.rfInputs.refTemp;rateOffsets=rates.clone();usesTssi=p.tssi;tssiSlope=p.rfInputs.slope;tssiGroupOffset=p.rfInputs.group[1];
  }
  Mt7601Thermal.Tssi tssi(int[] samples)throws IOException{
   if(!usesTssi)throw new IOException("TSSI feedback not enabled in EEPROM");
   return Mt7601Thermal.tssi(samples,tssiSlope,tssiGroupOffset);
  }
  public int[] rateOffsets(){return rateOffsets.clone();}
  long[] powerWords(){return powerWords.clone();}
  void checkAlc(long current)throws IOException{
   if(current<0||current>0xffffffffL||current==0xffffffffL||((current>>>16)&63)!=alcLimit)
    throw new IOException("Hardware ALC limit changed after RF preparation");
  }
  int defaultAgc(){return (lnaGain-8)*2+0x34;}
  long powerExtra7(){return ((powerWords[1]>>>8)&255)|((powerWords[2]&0xff00)<<8);}
  long powerExtra9(){return (powerWords[4]>>>8)&255;}
  public int[] frequencyRegisters(){return FREQ[channel-1].clone();}
  // Temperature units follow the pinned driver's fixed-point slope, not Celsius.
  public int temperatureDelta(int rawSigned){
   if(rawSigned< -128||rawSigned>127)throw new IllegalArgumentException("Expected signed temperature sample");
   return (rawSigned-referenceTemp)*39;
  }
  byte[][][] initialBatches(){
   return new byte[][][]{
    Mt7601PostBoot.randomBatches(0,RF_CENTRAL),
    Mt7601PostBoot.randomBatches(0,RF_CHANNEL),
    Mt7601PostBoot.randomBatches(0,RF_VGA)
   };
  }
  /** Future post-calibration channel step only. Do not apply before calibration. */
  byte[][] channelBatches(){
   int[] pair=new int[8];
   for(int i=0;i<4;i++){pair[2*i]=17+i;pair[2*i+1]=FREQ[channel-1][i];}
   return Mt7601PostBoot.randomBatches(0x80000000,pair);
  }
 }
 /**
  * Conservative prerequisites: verified 40 MHz board reference, explicit local
  * channel allow-mask (bits 0..10 = channels 1..11), valid EEPROM and known
  * hardware ALC limit. A plan is NOT permission to operate RF. No defaults.
  */
 public static Plan create(Mt7601Efuse.Profile p,int ch,int localMask,boolean reference40MHz,long alc)throws IOException{
  if(p==null||!reference40MHz||ch<1||ch>11||localMask<=0||(localMask&~0x7ff)!=0||
     (localMask&(1<<(ch-1)))==0)throw new IOException("Unverified board or local channel restriction");
  if(!p.warnings().isEmpty()||!p.validMac||p.chipId!=0x7601||p.frequencyTrim<0)
   throw new IOException("EEPROM structural warnings; no fallback calibration");
  boolean listed=false;for(int c:p.candidateChannels())if(c==ch)listed=true;
  if(!listed)throw new IOException("Channel excluded by EEPROM");
  Inputs in=p.rfInputs;
  if(in.lna<0||in.lna>55||in.refTemp==-1||in.conf2==0xffff||(in.conf2&0x800)!=0)
   throw new IOException("LNA/temperature calibration unavailable");
  if(alc<0||alc>0xffffffffL||alc==0xffffffffL)throw new IOException("Unknown hardware ALC limit");
  int limit=(int)((alc>>>16)&63);
  if(limit==0)throw new IOException("Hardware ALC limit not established");
  boolean hasTssi=(in.conf1&0x2000)!=0;
  if(hasTssi&&!p.tssi)throw new IOException("Temperature TX ALC variant not supported");
  int power=hasTssi?in.target:in.perChannel[ch-1];
  if(power<=0||power>limit)throw new IOException("Channel power index absent or exceeds hardware limit");
  if(hasTssi&&(in.slope==0||in.slope==255||in.txOffset==255||Arrays.stream(in.group).anyMatch(v->v==255)))
   throw new IOException("Incomplete TSSI calibration");
  int[] offsets=new int[10];
  for(int i=0;i<offsets.length;i++){
   int v=in.rate[i];if(v>63)throw new IOException("Rate power calibration absent or invalid");
   offsets[i]=v>=32?v-64:v;
  }
  // Narrow lab preflight: do not write the remaining raw rate-table slots
  // unless all five EEPROM words contain only valid bounded s6 indices.
  // Some real boards have reserved/erased slots; refuse those for now.
  for(int i=10;i<in.rate.length;i++){
   int v=in.rate[i];if(v>63||power+(v>=32?v-64:v)>limit)
    throw new IOException("Additional rate power word absent or out of bounds");
  }
  // Do not accept a positive rate offset which would exceed the hardware
  // index bound; this is only a conservative internal sanity check, not dBm.
  for(int v:offsets)if(power+v>limit)throw new IOException("Rate power exceeds hardware bound");
  return new Plan(ch,p,power,offsets,limit);
 }
}
