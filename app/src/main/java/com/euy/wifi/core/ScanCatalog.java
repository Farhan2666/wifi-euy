package com.euy.wifi.core;

import java.util.*;
/** Conservative selectable network catalog. Association validates security again in native code. */
public final class ScanCatalog {
 public static final class Candidate {
  public final String ssid,bssid;public final int channel;
  Candidate(BeaconParser.Network n){ssid=n.ssid;bssid=n.bssid;channel=n.channel;}
  public String label(){return ssid+" · ch "+channel+"\n"+bssid+" · RSN (belum diverifikasi)";}
 }
 public final List<Candidate> networks;
 public final int rejected,ambiguous;
 private ScanCatalog(List<Candidate> n,int r,int a){
  networks=Collections.unmodifiableList(n);rejected=r;ambiguous=a;
 }
 public static ScanCatalog parse(byte[][] frames){
  Map<String,BeaconParser.Network> observed=new HashMap<>();
  Set<String> conflicting=new HashSet<>();int rejected=0;
  for(byte[] f:frames){
   try{
    BeaconParser.Network n=BeaconParser.parse(f);
    StationInput.bssid(n.bssid);
    if(n.channel<1||n.channel>11||n.ssid.isEmpty()||!safe(n.ssid)){++rejected;continue;}
    BeaconParser.Network old=observed.get(n.bssid);
    if(old!=null&&(!old.ssid.equals(n.ssid)||old.channel!=n.channel||
                  old.rsn!=n.rsn||old.privacy!=n.privacy))conflicting.add(n.bssid);
    else if(old==null)observed.put(n.bssid,n);
    if(!n.privacy||!n.rsn)++rejected;
   }catch(IllegalArgumentException e){++rejected;}
  }
  List<Candidate> selected=new ArrayList<>();
  for(BeaconParser.Network n:observed.values())
   if(!conflicting.contains(n.bssid)&&n.rsn&&n.privacy)selected.add(new Candidate(n));
  Collections.sort(selected,Comparator.comparing((Candidate n)->n.ssid)
     .thenComparingInt(n->n.channel).thenComparing(n->n.bssid));
  return new ScanCatalog(selected,rejected,conflicting.size());
 }
 private static boolean safe(String s){
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i);
   if(Character.isISOControl(c)||Character.getType(c)==Character.FORMAT||
      Character.getType(c)==Character.LINE_SEPARATOR||Character.getType(c)==Character.PARAGRAPH_SEPARATOR)return false;
  }
  return true;
 }
 public String report(){
  StringBuilder s=new StringBuilder("Kandidat RSN: ").append(networks.size())
   .append("\nFrame ditolak/tidak dipilih: ").append(rejected)
   .append("\nBSSID ambigu: ").append(ambiguous).append("\n");
  for(Candidate c:networks)s.append("\n").append(c.label()).append("\n");
  return s.append("\nHasil scan pasif; WPA2 dan internet belum terbukti.").toString();
 }
}
