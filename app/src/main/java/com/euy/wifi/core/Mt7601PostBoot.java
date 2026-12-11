// SPDX-License-Identifier: GPL-2.0-only
package com.euy.wifi.core;

import java.io.IOException;

/**
 * Synthetic post-firmware MAC/BBP initialization stage.
 * Table data from Linux v6.12 mt7601u/initvals.h; numeric addresses from regs.h.
 * (c) Copyright 2002-2010, Ralink Technology, Inc.
 * Copyright (C) 2015 Jakub Kicinski <kubakici@wp.pl>
 * Sequence reference: init.c, phy.c, mcu.c, mcu.h.
 * No live USB implementation, no RF calibration, no MAC TX/RX start.
 */
public final class Mt7601PostBoot {
 private static final int WLAN_BASE=0x00410000,BBP_BASE=0x40000000;
 private static final int MAC_CTRL=0x1004,MAC_STATUS=0x1200,USB_DMA=0x238,BBP_CSR=0x101c;
 private static final int[] BBP_COMMON_VALS={
  0x41,0x2c,
  0x42,0x38,
  0x44,0xb,
  0x45,0x12,
  0x46,0xa,
  0x49,0x10,
  0x51,0x37,
  0x52,0x62,
  0x53,0x6a,
  0x54,0x99,
  0x56,0x0,
  0x5b,0x4,
  0x5c,0x0,
  0x67,0x0,
  0x69,0x5,
  0x6a,0x35,
 };
 private static final int[] BBP_CHIP_VALS={
  0x1,0x4,
  0x4,0x40,
  0x14,0x6,
  0x1f,0x8,
  0xb2,0xff,
  0x42,0x14,
  0x44,0x8b,
  0x45,0x12,
  0x46,0x9,
  0x49,0x11,
  0x4b,0x60,
  0x4c,0x44,
  0x54,0x9a,
  0x56,0x38,
  0x5b,0x7,
  0x5c,0x2,
  0x63,0x50,
  0x65,0x0,
  0x67,0xc0,
  0x68,0x92,
  0x69,0x3c,
  0x6a,0x3,
  0x80,0x12,
  0x8e,0x4,
  0x8f,0x37,
  0x8e,0x3,
  0x8f,0x99,
  0xa0,0xeb,
  0xa1,0xc4,
  0xa2,0x77,
  0xa3,0xf9,
  0xa4,0x88,
  0xa5,0x80,
  0xa6,0xff,
  0xa7,0xe4,
  0xc3,0x0,
  0xc4,0x0,
  0xc3,0x1,
  0xc4,0x4,
  0xc3,0x2,
  0xc4,0x20,
  0xc3,0x3,
  0xc4,0xa,
  0xc3,0x6,
  0xc4,0x16,
  0xc3,0x7,
  0xc4,0x5,
  0xc3,0x8,
  0xc4,0x37,
  0xc3,0xa,
  0xc4,0x15,
  0xc3,0xb,
  0xc4,0x17,
  0xc3,0xc,
  0xc4,0x6,
  0xc3,0xd,
  0xc4,0x9,
  0xc3,0xe,
  0xc4,0x5,
  0xc3,0xf,
  0xc4,0x9,
  0xc3,0x10,
  0xc4,0x20,
  0xc3,0x20,
  0xc4,0x17,
  0xc3,0x21,
  0xc4,0x6,
  0xc3,0x22,
  0xc4,0x9,
  0xc3,0x23,
  0xc4,0x17,
  0xc3,0x24,
  0xc4,0x6,
  0xc3,0x25,
  0xc4,0x9,
  0xc3,0x26,
  0xc4,0x17,
  0xc3,0x27,
  0xc4,0x6,
  0xc3,0x28,
  0xc4,0x9,
  0xc3,0x29,
  0xc4,0x5,
  0xc3,0x2a,
  0xc4,0x9,
  0xc3,0x80,
  0xc4,0x8b,
  0xc3,0x81,
  0xc4,0x12,
  0xc3,0x82,
  0xc4,0x9,
  0xc3,0x83,
  0xc4,0x17,
  0xc3,0x84,
  0xc4,0x11,
  0xc3,0x85,
  0xc4,0x0,
  0xc3,0x86,
  0xc4,0x0,
  0xc3,0x87,
  0xc4,0x18,
  0xc3,0x88,
  0xc4,0x60,
  0xc3,0x89,
  0xc4,0x44,
  0xc3,0x8a,
  0xc4,0x8b,
  0xc3,0x8b,
  0xc4,0x8b,
  0xc3,0x8c,
  0xc4,0x8b,
  0xc3,0x8d,
  0xc4,0x8b,
  0xc3,0x8e,
  0xc4,0x9,
  0xc3,0x8f,
  0xc4,0x9,
  0xc3,0x90,
  0xc4,0x9,
  0xc3,0x91,
  0xc4,0x9,
  0xc3,0x92,
  0xc4,0x11,
  0xc3,0x93,
  0xc4,0x11,
  0xc3,0x94,
  0xc4,0x11,
  0xc3,0x95,
  0xc4,0x11,
  0x2f,0x80,
  0x3c,0x80,
  0x96,0xd2,
  0x97,0x32,
  0x98,0x23,
  0x99,0x41,
  0x9a,0x0,
  0x9b,0x4f,
  0xfd,0x7e,
  0xc3,0x30,
  0xc4,0x32,
  0xc3,0x31,
  0xc4,0x23,
  0xc3,0x32,
  0xc4,0x45,
  0xc3,0x35,
  0xc4,0x4a,
  0xc3,0x36,
  0xc4,0x5a,
  0xc3,0x37,
  0xc4,0x5a,
 };
 private static final int[] MAC_COMMON_VALS={
  0x1408,0x13f,
  0x140c,0x8003,
  0x1004,0x0,
  0x1400,0x17f97,
  0x1104,0x209,
  0x1330,0x0,
  0x1334,0x80606,
  0x1350,0x1020,
  0x1348,0xa2090,
  0x1018,0x3fff,
  0x408,0x1fbf1f1f,
  0x40c,0x9f,
  0x134c,0x47d01f0f,
  0x1404,0x13,
  0x1364,0x5740003,
  0x1368,0x5740003,
  0x1370,0x3f44084,
  0x1374,0x1744004,
  0x1378,0x3f44084,
  0x136c,0x1744004,
  0x1340,0x583f,
  0x1344,0x1092b20,
  0x1380,0x2400ca,
  0x1608,0x2,
  0x1100,0x33a41010,
  0x1204,0x0,
  0x150c,0x1,
 };
 private static final int[] MAC_CHIP_VALS={
  0x250,0x6050,
  0x41c,0x18100800,
  0x420,0x38302820,
  0x400,0x80c00,
  0x404,0x7f723c1f,
  0x800,0x1,
  0xa38,0x0,
  0x13a0,0x3b0005,
  0x13a8,0x6900,
  0x13c0,0x400,
  0x13c8,0x60006,
  0x1330,0x402,
  0x1334,0x0,
  0x1338,0x0,
  0x260,0x0,
  0x808,0x30f,
  0x804,0x256f0f,
 };
 private Mt7601PostBoot(){}
 public interface Port extends Mt7601Mcu.PreparedPort,Mt7601Mcu.CommandPort {
  /** Arm a fresh, exclusively owned response endpoint after Q_SELECT. */
  void armResponses()throws IOException;
 }
 public enum Stage {IDENTITY,RESET,DMA,COMMAND_QUEUE,MAC,BBP,WCID,VERIFY,RF_TABLES,RF_INITIAL_CALIBRATION,RF_IQ_CALIBRATION,RF_THERMAL,RF_CHANNEL,STATION_IDENTITY,STATION_CLEAR}
 public static final class Failure extends IOException {
  public final Stage stage;public final boolean deviceMayHaveChanged;
  Failure(Stage s,boolean changed,Exception cause){super(s+": "+cause.getMessage()+"; no automatic retry",cause);stage=s;deviceMayHaveChanged=changed;}
 }
 public static final class Result {
  public final int macPairs,bbpPairs,bbpVersion;
  private final Session session;
  private final Mt7601Mcu.CommandSession commands;
  private final long asic,revision;
  private boolean attemptedRf,attemptedInitialCal,attemptedIqCal,attemptedThermal,attemptedChannel;
  private ThermalCalibration thermalCalibration;
  private ChannelCalibration tuned;
  private boolean attemptedStation,attemptedClear;
  private long[] stationRestore;
  private StationIdentity station;
  private IqCalibration iqCalibration;
  private InitialCalibration initialCalibration;
  private Mt7601RfPlan.Plan rfPlan;
  Result(int m,int b,int v,Session s,Mt7601Mcu.CommandSession c,long a,long rev){
   macPairs=m;bbpPairs=b;bbpVersion=v;session=s;commands=c;asic=a;revision=rev;
  }
  /**
   * Synthetic continuation using the same armed MCU command session.
   * The Android bench port still rejects RF CSR and RF commands.
   * No current app caller. Does not enable MAC, set channel power, calibrate
   * or select an operating channel; it stops before the calibration stage.
   */
  public synchronized Mt7601RfPlan.Plan prepareRfTables(Mt7601Efuse.Profile ee,int channel,int localMask,boolean reference40MHz)throws Failure{
   Session s=session;s.stage=Stage.RF_TABLES;s.changed=false;
   try{
    if(attemptedRf||commands.failed())throw new IOException("RF preparation requires a fresh prepared session");
    attemptedRf=true;
    s.identity(asic,revision);
    Mt7601RfPlan.Plan plan=Mt7601RfPlan.create(ee,channel,localMask,reference40MHz,s.read(0x13b0));
    // phy.c: RF bank 0 reg 12 receives EEPROM oscillator trim first.
    s.waitBits(0x500,0x80000000L,0,20);
    s.write(0x500,0xc0000c00L|plan.frequencyTrim);
    s.waitBits(0x500,0x80000000L,0,20);
    // The three pinned RF banks follow in order; no automatic retries.
    for(byte[][] table:plan.initialBatches())commands.executeBatch(12,table);
    s.identity(asic,revision);
    rfPlan=plan;return plan;
   }catch(IOException|RuntimeException e){throw new Failure(s.stage,s.changed,e);}
  }
  /**
   * First oscillator/DC calibration segment, synthetic transport only.
   * Continues the same MCU sequence after RF tables. No channel tuning,
   * MAC RX/TX enable or claim of completed calibration. A physical bench
   * still needs RXDC, bandwidth/LOFT/IQ/DPD/TSSI and thermal control.
   */
  public synchronized InitialCalibration calibrateOscillator()throws Failure{
   Session s=session;s.stage=Stage.RF_INITIAL_CALIBRATION;s.changed=false;
   try{
    if(rfPlan==null||attemptedInitialCal||commands.failed())
     throw new IOException("Fresh successful RF table preparation required");
    attemptedInitialCal=true;
    s.identity(asic,revision);
    int raw=s.bootTemperature();
    int delta=rfPlan.temperatureDelta(raw);
    // Linux phy.c mt7601u_init_cal: R then VCO then TXDCOC.
    calibrate(1,0);
    int v=s.rfRead(0,4);
    s.rfWrite(0,4,v|0x80);s.pause(2);
    calibrate(9,0);
    s.identity(asic,revision);
    initialCalibration=new InitialCalibration(raw,delta);return initialCalibration;
   }catch(IOException|RuntimeException e){throw new Failure(s.stage,s.changed,e);}
  }
  /**
   * Second segment of Linux v6.12 phy.c mt7601u_init_cal.
   * Synthetic only. RXDC briefly enables RX (never MAC TX) and then
   * disables it, before any further calibration. TSSI/temperature
   * compensation and verified channel setup remain mandatory.
   */
  public synchronized IqCalibration calibrateIq()throws Failure{
   Session s=session;s.stage=Stage.RF_IQ_CALIBRATION;s.changed=false;
   try{
    if(initialCalibration==null||attemptedIqCal||commands.failed())
     throw new IOException("Fresh successful oscillator calibration required");
    attemptedIqCal=true;
    s.identity(asic,revision);
    rxdc();
    // 20 MHz TX and RX bandwidth filters, then LOFT, TXIQ, RXIQ, DPD.
    calibrate(6,1);calibrate(6,0);
    calibrate(4,0);calibrate(5,0);calibrate(8,0);
    calibrate(7,initialCalibration.temperatureDelta);
    rxdc();
    s.identity(asic,revision);
    iqCalibration=new IqCalibration(initialCalibration.temperatureDelta,2,6);return iqCalibration;
   }catch(IOException|RuntimeException e){throw new Failure(s.stage,s.changed,e);}
  }
  /**
   * Third synthetic calibration segment: TSSI DC/gain and initial thermal
   * tables. This remains unreachable from the Android bench allowlist.
   * Internal calibration may generate RF stimulus; not an RF safety proof.
   * No periodic live thermal loop, channel selection or station enable.
   */
  public synchronized ThermalCalibration calibrateThermal()throws Failure{
   Session s=session;s.stage=Stage.RF_THERMAL;s.changed=false;
   try{
    if(iqCalibration==null||attemptedThermal||commands.failed())
     throw new IOException("Fresh successful IQ calibration required");
    attemptedThermal=true;s.identity(asic,revision);
    Mt7601Thermal.Tssi tssi=null;
    // Lab variant deliberately omits TSSI feedback on boards whose EEPROM
    // disables it; this is narrower than the upstream unconditional routine.
    if(rfPlan.usesTssi){
     tssi=rfPlan.tssi(s.tssiSamples());
     long alc=s.read(0x13b4);
     s.write(0x13b4,(alc&~63L)|(tssi.initialOffset&63));
    }
    int delta=initialCalibration.temperatureDelta;
    boolean protect=Mt7601Thermal.pllProtection(delta,false);
    if(protect){s.rfWrite(4,4,6);s.rfWrite(4,10,s.rfRead(4,10)&~0x30);}
    Mt7601Thermal.Mode mode=Mt7601Thermal.mode(delta,true);
    // Explicit common and 20MHz baseline, even for NORMAL mode.
    s.changed=true;
    for(byte[][] table:Mt7601Thermal.tables(mode))commands.executeBatch(12,table);
    s.identity(asic,revision);
    thermalCalibration=new ThermalCalibration(mode,protect,tssi);return thermalCalibration;
   }catch(IOException|RuntimeException e){throw new Failure(s.stage,s.changed,e);}
  }
  /**
   * Single channel, 20 MHz, synthetic-only continuation of the pinned
   * Linux phy.c channel routine and EEPROM TX_PWR_CFG initialization.
   * Requires every preceding stage to have completed in this session.
   * No retuning/retry, MAC TX/RX enable, or physical safety assertion.
   */
  public synchronized ChannelCalibration tuneChannel()throws Failure{
   Session s=session;s.stage=Stage.RF_CHANNEL;s.changed=false;
   try{
    if(thermalCalibration==null||attemptedChannel||commands.failed())
     throw new IOException("Fresh successful thermal calibration required");
    attemptedChannel=true;s.identity(asic,revision);
    long alc=s.read(0x13b0);rfPlan.checkAlc(alc);
    // Explicit 20 MHz, no extension channel. Keep other band bits.
    long band=s.read(0x132c);
    s.bbpWrite(3,s.bbpRead(3)&~0x20);
    s.bbpWrite(4,s.bbpRead(4)&~0x18);
    s.write(0x132c,band&~1L);
    // RF frequency plan and EEPROM-derived gain/power. No default values.
    s.changed=true;commands.executeBatch(12,rfPlan.channelBatches());
    s.write(0x13b0,(alc&~0x3f3fL)|rfPlan.channelPowerIndex);
    int gain=0x37-rfPlan.lnaGain;
    commands.executeBatch(12,randomBatches(BBP_BASE,new int[]{62,gain,63,gain,64,gain}));
    // Linux VCO routine, followed by the stored 20MHz filter selection.
    s.rfWrite(0,4,0x0a);s.rfWrite(0,5,0x20);
    s.rfWrite(0,4,s.rfRead(0,4)|0x80);s.pause(2);
    s.bbpWrite(4,s.bbpRead(4)&~0x18);
    calibrate(6,0x10001);calibrate(6,0x10000);
    // Non-channel-14 CCK fixup; band and thermal tables remain 20MHz.
    s.bbpWrite(4,s.bbpRead(4)&~0x20);s.bbpWrite(178,0xff);
    long[] power=rfPlan.powerWords();
    for(int i=0;i<power.length;i++)s.write(0x1314+4*i,power[i]);
    s.write(0x13d4,rfPlan.powerExtra7());s.write(0x13dc,rfPlan.powerExtra9());
    s.bbpWrite(66,rfPlan.defaultAgc());
    // Read back the programmed state on the synthetic port. Register
    // agreement is not a physical frequency/power measurement.
    int[] freq=rfPlan.frequencyRegisters();
    for(int i=0;i<freq.length;i++)if(s.rfRead(0,17+i)!=freq[i])
     throw new IOException("RF frequency register mismatch");
    if((s.bbpRead(3)&0x20)!=0||(s.bbpRead(4)&0x38)!=0||
       (s.read(0x132c)&1)!=0||(s.read(0x13b0)&0x3f3fL)!=rfPlan.channelPowerIndex)
     throw new IOException("Channel control readback mismatch");
    rfPlan.checkAlc(s.read(0x13b0));
    for(int i=0;i<power.length;i++)if(s.read(0x1314+4*i)!=power[i])
     throw new IOException("Rate power register mismatch");
    if(s.read(0x13d4)!=rfPlan.powerExtra7()||s.read(0x13dc)!=rfPlan.powerExtra9())
     throw new IOException("Extra power register mismatch");
    s.identity(asic,revision);
    tuned=new ChannelCalibration(rfPlan.channel,rfPlan.frequencyMHz,rfPlan.defaultAgc());return tuned;
   }catch(IOException|RuntimeException e){throw new Failure(s.stage,s.changed,e);}
  }
  // Linux v6.12 mac.c set_macaddr/mac_wcid_setup, usb.c addr_wr and
  // main.c BSS_CHANGED_BSSID/sta_add. Single station (WCID 1) only.
  private static final int[] STATION_REGS={0x1008,0x100c,0x1010,0x1014,0xa804,0x1808,0x180c,0x106c,0x1400,0x1114};
  /**
   * Idle-MAC station identity staging on synthetic transport. The future
   * caller must use the same validated adapter MAC for StationRadio.
   * No key installation, MAC enable, RF output or actual association.
   * Not called by Android. A failed transaction requires a fresh session.
   */
  public synchronized StationIdentity prepareStation(byte[] own,byte[] bssid)throws Failure{
   Session s=session;s.stage=Stage.STATION_IDENTITY;s.changed=false;
   try{
    if(tuned==null||attemptedStation||commands.failed())
     throw new IOException("Fresh successful channel tuning required");
    attemptedStation=true;
    if(own==null||bssid==null||own.length!=6||bssid.length!=6)
     throw new IOException("Invalid station address length");
    byte[] a=own.clone(),b=bssid.clone();
    if(!unicast(a)||!unicast(b)||java.util.Arrays.equals(a,b))
     throw new IOException("Invalid station or selected BSSID");
    s.identity(asic,revision);rfPlan.checkAlc(s.read(0x13b0));
    // Require empty cipher configuration and no autonomous beacon.
    for(int i=0;i<4;i++)if(s.read(0xb000+i*4)!=0)
     throw new IOException("Shared key cipher mode is not empty");
    for(int i=0;i<128;i++)if((s.read(0xa800+i*4)&0x40e)!=0)
     throw new IOException("Hardware pairwise cipher mode is not empty");
    if((s.read(0x1114)&0x1f0000L)!=0)
     throw new IOException("Autonomous beacon or TSF mode active");
    long[] old=new long[STATION_REGS.length];
    for(int i=0;i<old.length;i++){
     // Erased WCID addresses and all-drop bitmap legitimately allow all ones.
     int reg=STATION_REGS[i];
     old[i]=(reg==0x1808||reg==0x180c||reg==0x106c)?s.readWord(reg):s.read(reg);
    }
    long[] expected={macLow(a),macHigh(a)|0xff0000L,macLow(b),macHigh(b),0,macLow(b),macHigh(b),
      old[7]&~2L,0x17f9fL,old[9]&~0x1f0000L};
    for(int i=0;i<expected.length;i++)s.write(STATION_REGS[i],expected[i]);
    for(int i=0;i<expected.length;i++)if(s.readWord(STATION_REGS[i])!=expected[i])
     throw new IOException("Station identity readback mismatch");
    s.identity(asic,revision);
    stationRestore=old;station=new StationIdentity(a,b,tuned.channel);return station;
   }catch(IOException|RuntimeException e){throw new Failure(s.stage,s.changed,e);}
  }
  /**
   * Restore saved idle register state once. No retry after uncertain
   * transport or state; no key material is read or stored.
   */
  public synchronized void clearPreparedStation()throws Failure{
   Session s=session;s.stage=Stage.STATION_CLEAR;s.changed=false;
   try{
    if(station==null||stationRestore==null||attemptedClear||commands.failed())
     throw new IOException("No restorable station identity");
    attemptedClear=true;s.identity(asic,revision);
    for(int i=0;i<STATION_REGS.length;i++)s.write(STATION_REGS[i],stationRestore[i]);
    for(int i=0;i<STATION_REGS.length;i++)if(s.readWord(STATION_REGS[i])!=stationRestore[i])
     throw new IOException("Station identity restoration mismatch");
    s.identity(asic,revision);
    station=null;stationRestore=null;
   }catch(IOException|RuntimeException e){throw new Failure(s.stage,s.changed,e);}
  }
  private static boolean unicast(byte[] a){
   if((a[0]&1)!=0)return false;for(byte v:a)if(v!=0)return true;return false;
  }
  private static long macLow(byte[] a){return (a[0]&255L)|((a[1]&255L)<<8)|((a[2]&255L)<<16)|((a[3]&255L)<<24);}
  private static long macHigh(byte[] a){return (a[4]&255L)|((a[5]&255L)<<8);}
  private void rxdc()throws IOException{
   Session s=session;s.idle();
   Exception primary=null;
   boolean attempted=false;
   try{
    attempted=true;
    // Only the pinned calibration routine uses temporary MAC RX.
    s.write(MAC_CTRL,8);
    commands.executeBatch(12,randomBatches(BBP_BASE,new int[]{158,0x8d,159,0xfc,158,0x8c,159,0x4c}));
    boolean ready=false;
    for(int i=0;i<20;i++){
     s.pause(1);s.bbpWrite(158,0x8c);
     if(s.bbpRead(159)==0x0c){ready=true;break;}
    }
    if(!ready)throw new IOException("RXDC calibration timeout");
   }catch(IOException|RuntimeException e){primary=e;throw e;}
   finally{
    // Even if an MCU command or poll failed, try the narrowly scoped
    // MAC disable if the port is still usable. Never resume RX or TX.
    if(attempted){
     try{s.write(MAC_CTRL,0);s.waitBits(MAC_STATUS,3,0,20);}
     catch(IOException|RuntimeException cleanup){
      if(primary!=null)primary.addSuppressed(cleanup);else throw cleanup;
     }
    }
   }
   commands.executeBatch(12,randomBatches(BBP_BASE,new int[]{158,0x8d,159,0xe0}));
   s.idle();
  }
  private void calibrate(int id,int value)throws IOException{
   session.changed=true;byte[] b=new byte[8];put(b,0,id);put(b,4,value);commands.execute(31,b);
  }
 }
 public static final class InitialCalibration {
  public final int rawTemperature,temperatureDelta;
  InitialCalibration(int raw,int delta){rawTemperature=raw;temperatureDelta=delta;}
 }
 public static final class IqCalibration {
  public final int temperatureDelta,rxdcPasses,mcuCalibrations;
  IqCalibration(int delta,int passes,int count){temperatureDelta=delta;rxdcPasses=passes;mcuCalibrations=count;}
 }
 public static final class ThermalCalibration {
  public final Mt7601Thermal.Mode mode;
  public final boolean pllProtected;
  public final Mt7601Thermal.Tssi tssi;
  ThermalCalibration(Mt7601Thermal.Mode mode,boolean protect,Mt7601Thermal.Tssi tssi){
   this.mode=mode;pllProtected=protect;this.tssi=tssi;
  }
 }
 public static final class ChannelCalibration {
  public final int channel,frequencyMHz,agc;
  ChannelCalibration(int channel,int frequency,int agc){this.channel=channel;frequencyMHz=frequency;this.agc=agc;}
 }
 public static final class StationIdentity {
  private final byte[] own,bssid;
  public final int channel,wcid=1;
  StationIdentity(byte[] own,byte[] bssid,int ch){this.own=own.clone();this.bssid=bssid.clone();channel=ch;}
  public byte[] own(){return own.clone();}
  public byte[] bssid(){return bssid.clone();}
 }
 private static void put(byte[] b,int i,int v){for(int k=0;k<4;k++)b[i+k]=(byte)(v>>>(k*8));}
 // Keep duplicate register writes and indexed BBP ordering intact.
 static byte[][] randomBatches(int base,int[] pairs){
  if(pairs.length==0||(pairs.length&1)!=0||pairs.length>2048)throw new IllegalArgumentException("Register pairs");
  int n=pairs.length/2;byte[][] out=new byte[(n+23)/24][];
  for(int i=0;i<out.length;i++){
   int count=Math.min(24,n-24*i);byte[] b=new byte[count*8];
   for(int j=0;j<count;j++){int k=(i*24+j)*2;put(b,j*8,base+pairs[k]);put(b,j*8+4,pairs[k+1]);}
   out[i]=b;
  }
  return out;
 }
 static byte[][] burstBatches(int offset,int[] words){
  if(words.length==0||words.length>1024||offset<0||(offset&3)!=0||(long)offset+4L*words.length>65536)
   throw new IllegalArgumentException("Register burst");
  byte[][] out=new byte[(words.length+46)/47][];
  for(int i=0;i<out.length;i++){
   int start=i*47,count=Math.min(47,words.length-start);byte[] b=new byte[4+count*4];
   put(b,0,WLAN_BASE+offset+4*start);
   for(int j=0;j<count;j++)put(b,4+4*j,words[start+j]);
   out[i]=b;
  }
  return out;
 }
 /**
  * Exact command payload guard for the Android bench port. It is deliberately
  * narrower than the MCU protocol: no arbitrary registers, RF, or calibration.
  */
 public static boolean permitsCommand(int command,byte[] data){
  if(data==null)return false;
  if(command==1)return java.util.Arrays.equals(data,new byte[]{1,0,0,0,1,0,0,0});
  if(command==12){
   for(int[] t:new int[][]{MAC_COMMON_VALS,MAC_CHIP_VALS})
    for(byte[] b:randomBatches(WLAN_BASE,t))if(java.util.Arrays.equals(b,data))return true;
   for(int[] t:new int[][]{BBP_COMMON_VALS,BBP_CHIP_VALS})
    for(byte[] b:randomBatches(BBP_BASE,t))if(java.util.Arrays.equals(b,data))return true;
  }else if(command==8){
   int[] addresses=new int[256],attributes=new int[256];
   for(int i=0;i<128;i++){addresses[i*2]=0xffffffff;addresses[i*2+1]=0x00ffffff;}
   java.util.Arrays.fill(attributes,1);
   for(byte[][] chunks:new byte[][][]{burstBatches(0x1800,addresses),burstBatches(0xb000,new int[4]),burstBatches(0xa800,attributes)})
    for(byte[] b:chunks)if(java.util.Arrays.equals(b,data))return true;
  }
  return false;
 }
 private static final class Session {
  final Port p;Stage stage=Stage.IDENTITY;boolean changed;
  Session(Port p){this.p=p;}
  void check()throws IOException{if(p.cancelled())throw new IOException("Cancelled or deadline exceeded");}
  void transfer(int type,int req,int value,int idx,byte[] b)throws IOException{
   check();if(type==0x40)changed=true;
   int n=p.control(type,req,value,idx,b,300);check();
   if(n!=b.length)throw new IOException("Short transfer at register 0x"+Integer.toHexString(idx));
  }
  long readWord(int reg)throws IOException{
   byte[] b=new byte[4];transfer(0xc0,7,0,reg,b);return ProbeEngine.littleEndian32(b);
  }
  long read(int reg)throws IOException{
   long v=readWord(reg);
   if(v==0xffffffffL)throw new IOException("Unavailable register 0x"+Integer.toHexString(reg));
   return v;
  }
  void write(int reg,long value)throws IOException{
   transfer(0x40,2,(int)(value&65535),reg,new byte[0]);
   transfer(0x40,2,(int)((value>>>16)&65535),reg+2,new byte[0]);
  }
  void pause(int ms)throws IOException{check();p.pause(ms);check();}
  void waitBits(int reg,long mask,long expected,int count)throws IOException{
   for(int i=0;i<count;i++){if((read(reg)&mask)==expected)return;if(i+1<count)pause(1);}
   throw new IOException("Register timeout at 0x"+Integer.toHexString(reg));
  }
  void identity(long asic,long mac)throws IOException{
   if((asic>>>16)!=0x7601||mac==0||mac==0xffffffffL||read(0)!=asic||read(0x1000)!=mac||read(0x730)!=1)
    throw new IOException("Expected booted MT7601U identity unavailable");
   if((read(0x80)&3)!=3||(read(0x20)&0xc00000L)!=0xc00000L)
    throw new IOException("WLAN clock/PLL not ready");
   idle();
  }
  void idle()throws IOException{
   if((read(MAC_CTRL)&15)!=0||(read(MAC_STATUS)&3)!=0||(read(0x208)&10)!=0)
    throw new IOException("MAC/PDMA is not idle");
  }
  int bbpRead(int reg)throws IOException{
   if(reg<0||reg>255)throw new IOException("Invalid BBP register");
   waitBits(BBP_CSR,1L<<17,0,20);
   write(BBP_CSR,(long)reg<<8|0xb0000L);
   waitBits(BBP_CSR,1L<<17,0,20);
   long result=read(BBP_CSR);
   if(((result>>>8)&255)!=reg)throw new IOException("BBP response register mismatch");
   return (int)(result&255);
  }
  void bbpWrite(int reg,int val)throws IOException{
   if(reg<0||reg>255||val<0||val>255)throw new IOException("Invalid BBP value");
   waitBits(BBP_CSR,1L<<17,0,20);
   write(BBP_CSR,(long)reg<<8|0xa0000L|val);
   waitBits(BBP_CSR,1L<<17,0,20);
  }
  int rfRead(int bank,int reg)throws IOException{
   if(bank<0||bank>15||reg<0||reg>63)throw new IOException("Invalid RF register");
   long address=(long)bank<<14|(long)reg<<8;
   waitBits(0x500,0x80000000L,0,20);
   write(0x500,0x80000000L|address);
   waitBits(0x500,0x80000000L,0,20);
   long result=read(0x500);
   if((result&0x3ff00L)!=address)throw new IOException("RF response register mismatch");
   return (int)(result&255);
  }
  void rfWrite(int bank,int reg,int value)throws IOException{
   if(bank<0||bank>15||reg<0||reg>63||value<0||value>255)throw new IOException("Invalid RF value");
   waitBits(0x500,0x80000000L,0,20);
   write(0x500,0xc0000000L|((long)bank<<14)|((long)reg<<8)|value);
   waitBits(0x500,0x80000000L,0,20);
  }
  /**
   * Linux phy.c bootup temperature read (BBP R47/R49 and RF bypass).
   * A stuck measurement fails closed. Restoration on the successful path
   * is verified; on uncertain I/O failure the whole lab session is invalid.
   * Do not call on hardware before a validated reset/cleanup implementation.
   */
  int bootTemperature()throws IOException{
   long setting=read(0x50c),bypass=read(0x504);
   write(0x504,0);write(0x50c,0x10);write(0x504,0x10);
   bbpWrite(47,bbpRead(47)|0x10);
   bbpWrite(22,0x40);
   int flag=0;boolean ready=false;
   for(int i=0;i<100;i++){
    flag=bbpRead(47);
    if((flag&0x10)==0){ready=true;break;}
    if(i<99)pause(1);
   }
   if(!ready)throw new IOException("Boot temperature measurement timeout");
   bbpWrite(47,(flag&~7)|4);pause(1);
   int temp=(byte)bbpRead(49);
   bbpWrite(22,0);int reset=bbpRead(21);
   bbpWrite(21,reset|2);bbpWrite(21,reset&~2);
   write(0x504,0);write(0x50c,setting);write(0x504,bypass);
   if(read(0x50c)!=setting||read(0x504)!=bypass)throw new IOException("RF bypass restoration mismatch");
   return temp;
  }
  /** Four signed samples, restoring temporary registers before returning.
   * No cleanup guarantee if USB is lost; any such session must be discarded.
   */
  int[] tssiSamples()throws IOException{
   idle();
   long setting=read(0x50c),bypass=read(0x504);
   int vga=rfRead(5,3),mixer=rfRead(4,39),r47=bbpRead(47);
   int r23=bbpRead(23),r58=bbpRead(58),r241=bbpRead(241);
   if(bbpRead(22)!=0||bbpRead(244)!=0||bbpRead(21)!=0)
    throw new IOException("TSSI trigger or reset already active");
   int[] samples=new int[4];Exception primary=null;
   try{
    write(0x50c,0x30);write(0x504,0xc0030);write(MAC_CTRL,0);
    bbpWrite(58,0);bbpWrite(241,2);bbpWrite(23,8);
    rfWrite(5,3,8);rfWrite(4,39,0);
    for(int i=0;i<4;i++){
     rfWrite(4,39,(i&1)!=0?mixer:0);
     bbpWrite(23,i<2?8:2);rfWrite(5,3,i<2?8:0x11);
     bbpWrite(22,0);bbpWrite(244,0);bbpWrite(21,1);pause(1);bbpWrite(21,0);
     bbpWrite(47,0x50);bbpWrite((i&1)!=0?244:22,(i&1)!=0?0x31:0x40);
     boolean ready=false;
     for(int j=0;j<20;j++){
      if((bbpRead(47)&0x10)==0){ready=true;break;}
      if(j<19)pause(1);
     }
     if(!ready)throw new IOException("TSSI measurement timeout");
     bbpWrite(47,0x40);samples[i]=(byte)bbpRead(49);
    }
   }catch(IOException|RuntimeException e){primary=e;throw e;}
   finally{
    try{
     bbpWrite(22,0);bbpWrite(244,0);bbpWrite(21,1);pause(1);bbpWrite(21,0);
     write(0x504,0);write(0x50c,setting);write(0x504,bypass);
     rfWrite(5,3,vga);rfWrite(4,39,mixer);bbpWrite(47,r47);
     bbpWrite(23,r23);bbpWrite(58,r58);bbpWrite(241,r241);
     if(read(0x504)!=bypass||read(0x50c)!=setting||rfRead(5,3)!=vga||rfRead(4,39)!=mixer)
      throw new IOException("TSSI restoration mismatch");
     idle();
    }catch(IOException|RuntimeException cleanup){
     if(primary!=null)primary.addSuppressed(cleanup);else throw cleanup;
    }
   }
   return samples;
  }
  int bbpVersion()throws IOException{
   for(int i=0;i<20;i++){
    waitBits(BBP_CSR,1L<<17,0,20);
    // BBP register zero, READ + BUSY + RW_MODE, no write to BBP itself.
    write(BBP_CSR,(1L<<16)|(1L<<17)|(1L<<19));
    waitBits(BBP_CSR,1L<<17,0,20);
    long v=read(BBP_CSR);
    if(((v>>>8)&255)==0&&(v&255)!=0&&(v&255)!=255)return (int)(v&255);
    if(i<19)pause(1);
   }
   throw new IOException("BBP version not ready");
  }
 }
 /**
  * Requires an exclusive previously booted device and known bulk IN size.
  * A successful return only means that initialization commands were accepted
  * by the abstract port. RF, EEPROM calibration, station MAC/BSSID/WCID and
  * RX/TX configuration are separate mandatory stages before live internet.
  */
 public static Result initialize(Port port,long asic,long macRevision,int inPacketSize)throws Failure{
  Session s=new Session(port);
  try{
   if(port==null||(inPacketSize!=64&&inPacketSize!=512))throw new IllegalArgumentException("Unsupported USB packet size");
   s.identity(asic,macRevision);
   s.stage=Stage.RESET;
   s.write(MAC_CTRL,3);s.write(USB_DMA,0);s.pause(1);s.write(MAC_CTRL,0);
   s.stage=Stage.DMA;
   long dma=0xc01c80L|(inPacketSize==512?1L<<21:0);
   s.write(USB_DMA,dma);s.write(USB_DMA,dma|(1L<<25));s.write(USB_DMA,dma);
   s.stage=Stage.COMMAND_QUEUE;
   Mt7601Mcu.CommandSession commands=new Mt7601Mcu.CommandSession(port);
   commands.selectQueue();s.check();port.armResponses();s.check();
   s.stage=Stage.MAC;
   commands.executeBatch(12,randomBatches(WLAN_BASE,MAC_COMMON_VALS));
   commands.executeBatch(12,randomBatches(WLAN_BASE,MAC_CHIP_VALS));
   for(int i=0;i<4;i++)s.write(0x41c+4*i,0x18100800L+0x20202020L*i);
   s.write(0x120c,0);
   s.waitBits(MAC_STATUS,3,0,20);
   s.stage=Stage.BBP;
   int version=s.bbpVersion();
   commands.executeBatch(12,randomBatches(BBP_BASE,BBP_COMMON_VALS));
   commands.executeBatch(12,randomBatches(BBP_BASE,BBP_CHIP_VALS));
   s.stage=Stage.WCID;
   int[] address=new int[256],attributes=new int[256];
   for(int i=0;i<128;i++){address[2*i]=0xffffffff;address[2*i+1]=0x00ffffff;}
   java.util.Arrays.fill(attributes,1);
   commands.executeBatch(8,burstBatches(0x1800,address));
   commands.executeBatch(8,burstBatches(0xb000,new int[4]));
   commands.executeBatch(8,burstBatches(0xa800,attributes));
   // No autonomous beacon transmission during lab setup.
   s.write(0x1114,s.read(0x1114)&~0x1f0000L);
   s.stage=Stage.VERIFY;s.identity(asic,macRevision);
   return new Result((MAC_COMMON_VALS.length+MAC_CHIP_VALS.length)/2,(BBP_COMMON_VALS.length+BBP_CHIP_VALS.length)/2,version,s,commands,asic,macRevision);
  }catch(IOException|RuntimeException e){throw new Failure(s.stage,s.changed,e);}
 }
}
