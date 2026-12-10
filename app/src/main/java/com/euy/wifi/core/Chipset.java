package com.euy.wifi.core;
import java.util.Locale;
public final class Chipset {
 public enum Profile {
 T2U_PLUS("RTL8821AU (Archer T2U Plus, kandidat uji)",true), AU_8821("RTL8821AU / RTL8811AU",false), AU_8812("RTL8812AU (kandidat)",false), BU_8822("RTL8822BU / RTL8812BU",false), CU_8821("RTL8821CU / RTL8811CU",false), MT7601_LAB("MediaTek MT7601U (diagnostik murah; radio belum didukung)",true), MT7601_OTHER("MediaTek MT7601U (kandidat, descriptor saja)",false), ZERO_CD("Installer USB / ZeroCD",false), UNKNOWN("Belum dikenali",false);
 public final String label; public final boolean registerProbe;
 Profile(String label,boolean registerProbe){this.label=label;this.registerProbe=registerProbe;}
 }
 private Chipset(){}
 public static String id(int vid,int pid){return String.format(Locale.ROOT,"%04x:%04x",vid,pid);}
 public static Profile identify(int vid,int pid){
 switch(id(vid,pid)){
 case "2357:0120":return Profile.T2U_PLUS;
 case "2357:011e":case "0bda:0811":case "0bda:0821":return Profile.AU_8821;
 case "0bda:8812":return Profile.AU_8812;
 case "2357:012d":case "0bda:b812":case "0bda:b82c":return Profile.BU_8822;
 case "148f:7601":return Profile.MT7601_LAB;
 case "148f:760a":case "148f:760b":case "148f:760c":case "148f:760d":case "2717:4106":return Profile.MT7601_OTHER;
 case "0bda:c811":return Profile.CU_8821;
 case "0bda:1a2b":return Profile.ZERO_CD;
 default:return Profile.UNKNOWN;
 }}
}