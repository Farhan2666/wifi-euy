package com.euy.wifi.core;
import java.util.Locale;
/** Candidate classification from exact USB IDs, not proof of silicon. */
public final class Chipset {
 public enum Backend {DESCRIPTORS, REALTEK_READ, MT7601_READ, RTL8822B_LAB}
 public enum Profile {
  T2U_PLUS("RTL8821AU (Archer T2U Plus, kandidat)",Backend.REALTEK_READ),
  AU_8821("RTL8821AU / RTL8811AU",Backend.DESCRIPTORS),
  AU_8812("RTL8812AU (kandidat)",Backend.DESCRIPTORS),
  BU_8822("RTL8822BU / RTL8812BU",Backend.RTL8822B_LAB),
  CU_8821("RTL8821CU / RTL8811CU",Backend.DESCRIPTORS),
  RTL8188E_READ("RTL8188EU/EUS (kandidat)",Backend.REALTEK_READ),
  RTL8188F_READ("RTL8188FU/FTV (kandidat)",Backend.REALTEK_READ),
  RTL8188E_OTHER("RTL8188EU family (kandidat)",Backend.DESCRIPTORS),
  RTL8192EU("RTL8192EU (kandidat)",Backend.DESCRIPTORS),
  RTL8192FU("RTL8192FU (kandidat)",Backend.DESCRIPTORS),
  RTL8192CU("RTL8188CU / RTL8192CU (kandidat)",Backend.DESCRIPTORS),
  RTL8710BU("RTL8710BU / RTL8188GU (kandidat)",Backend.DESCRIPTORS),
  RTL8723BU("RTL8723BU (kandidat)",Backend.DESCRIPTORS),
  MT7601_LAB("MediaTek MT7601U",Backend.MT7601_READ),
  MT7601_OTHER("MediaTek MT7601U (kandidat)",Backend.DESCRIPTORS),
  MT7610("MediaTek MT7610U family (kandidat)",Backend.DESCRIPTORS),
  MT7612("MediaTek MT7612U family (kandidat)",Backend.DESCRIPTORS),
  RALINK_RT28XX("Ralink RT28xx/RT30xx/RT53xx (kandidat)",Backend.DESCRIPTORS),
  AMBIGUOUS("USB ID cocok lebih dari satu keluarga chipset",Backend.DESCRIPTORS),
  ZERO_CD("Installer USB / ZeroCD",Backend.DESCRIPTORS),
  UNKNOWN("Belum dikenali",Backend.DESCRIPTORS);
  public final String label;
  public final Backend backend;
  public final boolean registerProbe;
  Profile(String label,Backend backend){
   this.label=label;this.backend=backend;
   registerProbe=backend==Backend.REALTEK_READ||backend==Backend.MT7601_READ;
  }
  public String capability(){
   switch(backend){
    case RTL8822B_LAB:return "Kandidat radio native eksperimental";
    case MT7601_READ:return "Diagnostik MT7601U; driver radio belum tersedia";
    case REALTEK_READ:return "Diagnostik register baca-saja; driver radio belum tersedia";
    default:return "Descriptor saja; driver radio belum tersedia";
   }
  }
  public boolean strictRealtekInterface(){return this==RTL8188E_READ||this==RTL8188F_READ;}
 }
 private Chipset(){}
 public static String id(int vid,int pid){return String.format(Locale.ROOT,"%04x:%04x",vid,pid);}
 public static Profile identify(int vid,int pid){
  // Linux v6.12 rtl8xxxu/core.c, mt7601u/usb.c, mt76x0/usb.c,
  // mt76x2/usb.c, rt2800usb.c; existing exact radio allowlist unchanged.
  switch(id(vid,pid)){
   case "2357:0120":return Profile.T2U_PLUS;
   case "2357:011e":case "0bda:0811":case "0bda:0821":return Profile.AU_8821;
   case "0bda:8812":return Profile.AU_8812;
   case "2357:012d":case "0bda:b812":case "0bda:b82c":return Profile.BU_8822;
   case "0bda:8179":case "0bda:0179":return Profile.RTL8188E_READ;
   case "0bda:f179":return Profile.RTL8188F_READ;
   case "0df6:0076":case "2001:3311":case "2001:330f":case "2001:3310":case "2001:331b":
   case "07b8:8179":case "056e:4008":case "2357:010c":case "2357:0111":case "2c4e:0102":
   case "0b05:18f0":case "7392:b811":case "0bda:ffef":return Profile.RTL8188E_OTHER;
   case "0bda:818b":case "2357:0108":case "2357:0109":case "2001:3319":case "2357:0126":case "2357:0107":return Profile.RTL8192EU;
   case "0bda:f192":case "0bda:318b":case "2357:0135":case "0b05:18f1":case "7392:b722":return Profile.RTL8192FU;
   case "0bda:8176":case "0bda:8178":case "7392:7811":return Profile.RTL8192CU;
   case "0bda:b711":case "0bda:2005":return Profile.RTL8710BU;
   case "0bda:b720":case "7392:a611":return Profile.RTL8723BU;
   case "148f:7601":return Profile.MT7601_LAB;
   // Conflicting USB IDs appear in two independent Linux tables.
   case "148f:760a":case "7392:b711":return Profile.AMBIGUOUS;
   case "148f:760b":case "148f:760c":case "148f:760d":case "2717:4106":
   case "0b05:17d3":case "0e8d:760a":case "0e8d:760b":case "13d3:3431":case "13d3:3434":
   case "2001:3d04":case "2955:0001":case "2955:1001":case "2a5f:1000":case "7392:7710":return Profile.MT7601_OTHER;
   case "148f:7610":case "0e8d:7610":case "7392:a711":case "148f:761a":case "2357:0105":return Profile.MT7610;
   case "0e8d:7612":case "0e8d:7632":case "2c4e:0103":return Profile.MT7612;
   case "148f:2870":case "148f:3070":case "148f:3071":case "148f:3072":case "148f:5370":case "148f:5372":return Profile.RALINK_RT28XX;
   case "0bda:c811":return Profile.CU_8821;
   case "0bda:1a2b":return Profile.ZERO_CD;
   default:return Profile.UNKNOWN;
  }
 }
}
