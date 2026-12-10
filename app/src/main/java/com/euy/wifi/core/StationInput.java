package com.euy.wifi.core;
import java.util.Arrays;
/** Byte-level checks shared by the dialog and host tests; no credential persistence. */
public final class StationInput {
 private StationInput(){}
 public static void validateSsid(byte[] v){
  if(v==null||v.length<1||v.length>32)throw new IllegalArgumentException("SSID harus 1–32 byte UTF-8");
  for(byte b:v)if(b==0)throw new IllegalArgumentException("SSID tidak boleh memuat NUL");
 }
 public static byte[] bssid(String s){
  if(s==null||!s.matches("(?i)[0-9a-f]{2}(:[0-9a-f]{2}){5}"))throw new IllegalArgumentException("Format BSSID salah");
  String[] a=s.split(":");byte[] b=new byte[6];boolean nonzero=false;
  for(int i=0;i<6;i++){b[i]=(byte)Integer.parseInt(a[i],16);nonzero|=b[i]!=0;}
  if(!nonzero||(b[0]&1)!=0)throw new IllegalArgumentException("BSSID harus unicast dan bukan nol");
  return b;
 }
 public static byte[] password(CharSequence s){
  if(s==null||s.length()<8||s.length()>63)throw new IllegalArgumentException("Password WPA2 harus 8–63 karakter");
  byte[] p=new byte[s.length()];
  for(int i=0;i<p.length;i++){char c=s.charAt(i);if(c<32||c>126){Arrays.fill(p,(byte)0);throw new IllegalArgumentException("Password lab harus ASCII");}p[i]=(byte)c;}
  return p;
 }
}
