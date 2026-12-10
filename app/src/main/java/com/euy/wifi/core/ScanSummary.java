package com.euy.wifi.core;
import java.util.*;
/** Summarize only beacon/probe responses. Never report station connectivity. */
public final class ScanSummary {
 private ScanSummary(){}
 public static String render(byte[][] frames,int tuned){
  Map<String,BeaconParser.Network> byBssid=new LinkedHashMap<>();
  int malformed=0;
  for(byte[] frame:frames){
   try{
    BeaconParser.Network n=BeaconParser.parse(frame);
    BeaconParser.Network previous=byBssid.get(n.bssid);
    if(previous==null||!n.ssid.isEmpty())byBssid.put(n.bssid,n);
   }catch(IllegalArgumentException e){malformed++;}
  }
  List<BeaconParser.Network> networks=new ArrayList<>(byBssid.values());
  Collections.sort(networks,(a,b)->{int x=a.ssid.compareTo(b.ssid);return x!=0?x:a.bssid.compareTo(b.bssid);});
  StringBuilder s=new StringBuilder("Channel radio: ").append(tuned).append("\nBSS unik: ").append(networks.size()).append("\nFrame ditolak: ").append(malformed).append("\n");
  for(BeaconParser.Network n:networks){
   s.append("\n").append(n.ssid.isEmpty()?"[hidden SSID]":safe(n.ssid)).append("\n").append(n.bssid).append(" | ");
   s.append(n.channel>=1&&n.channel<=196?"channel "+n.channel:"channel AP tidak diketahui").append(" | ").append(n.rsn?"RSN (jenis keamanan belum diverifikasi)":n.privacy?"protected (jenis belum diketahui)":"open advertised").append("\n");
  }
  if(networks.isEmpty())s.append("\nTidak ada beacon valid. Ini bukan bukti radio atau koneksi berhasil.");
  return s.append("\nScan pasif saja; belum terhubung ke router atau internet.").toString();
 }
 private static String safe(String text){
  StringBuilder out=new StringBuilder();for(int i=0;i<text.length();i++){char c=text.charAt(i);out.append(Character.isISOControl(c)||Character.getType(c)==Character.FORMAT?'\ufffd':c);}return out.toString();
 }
}
