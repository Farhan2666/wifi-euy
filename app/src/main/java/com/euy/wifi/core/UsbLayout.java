package com.euy.wifi.core;
import java.util.Locale;
/** Pure Java gate for interface selection; never chooses a driver from endpoint shape alone. */
public final class UsbLayout {
 private UsbLayout(){}
 public static boolean permits(Chipset.Profile p,int number,int alt,int cls,int sub,int protocol,int bulkIn,int bulkOut){
  if(p==null||alt!=0||cls!=255||bulkIn<1||bulkOut<1)return false;
  if(p.backend==Chipset.Backend.RTL8822B_LAB)return number==0;
  if(!p.registerProbe)return false;
  return !p.strictRealtekInterface()||(sub==255&&protocol==255);
 }
 private static int le16(byte[] a,int i){return (a[i]&255)|((a[i+1]&255)<<8);}
 public static final class Header {
  public final int vid,pid,usbVersion,deviceVersion,deviceClass,configurations;
  Header(byte[] a){usbVersion=le16(a,2);deviceClass=a[4]&255;vid=le16(a,8);pid=le16(a,10);deviceVersion=le16(a,12);configurations=a[17]&255;}
  public boolean matches(int v,int p){return vid==v&&pid==p;}
  public String describe(){
   return String.format(Locale.ROOT,"Descriptor USB: %04x:%04x | bcdUSB=%04x | bcdDevice=%04x | class=%02x | configurations=%d",vid,pid,usbVersion,deviceVersion,deviceClass,configurations);
  }
 }
 public static Header header(byte[] raw){
  if(raw==null||raw.length<18||(raw[0]&255)!=18||(raw[1]&255)!=1||(raw[17]&255)==0)
   throw new IllegalArgumentException("Device descriptor tidak lengkap/valid");
  return new Header(raw);
 }
}
