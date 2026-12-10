package com.euy.wifi.core;
import java.util.Locale;
/** Read-only USB experiment; not a Wi-Fi connection. */
public final class ProbeEngine {
 public static final int REQUEST_TYPE=0xc0,REQUEST=5,SYS_CFG=0xf0,TIMEOUT_MS=1000;
 public interface ControlPort {int read(int requestType,int request,int value,int index,byte[] data,int timeoutMs);}
 public enum Status {READ_OK,SHORT_OR_FAILED,UNSTABLE,SUSPICIOUS,UNSUPPORTED}
 public static final class Result { public final Status status;public final String detail;Result(Status s,String d){status=s;detail=d;} }
 private ProbeEngine(){}
 public static long littleEndian32(byte[] b){if(b.length!=4)throw new IllegalArgumentException("Need four bytes");return (b[0]&255L)|((b[1]&255L)<<8)|((b[2]&255L)<<16)|((b[3]&255L)<<24);}
 public static Result probe(Chipset.Profile profile,ControlPort port){
 if(profile==Chipset.Profile.MT7601_LAB)return probeMt7601(port);
 if(!profile.registerProbe)return new Result(Status.UNSUPPORTED,"Tidak ada probe register untuk profil ini.");
 long first=-1;
 for(int i=0;i<3;i++){byte[] b=new byte[4];int n=port.read(REQUEST_TYPE,REQUEST,SYS_CFG,0,b,TIMEOUT_MS);if(n!=4)return new Result(Status.SHORT_OR_FAILED,"Read "+(i+1)+": "+n+" / 4 byte");long v=littleEndian32(b);if(i==0)first=v;else if(first!=v)return new Result(Status.UNSTABLE,"Register berubah; perlu investigasi.");}
 String hex=String.format(Locale.ROOT,"SYS_CFG=0x%08x (3x read)",first);
 if(first==0||first==0xffffffffL)return new Result(Status.SUSPICIOUS,hex+"; perlu verifikasi.");
 if(profile.strictRealtekInterface()){
  // rtl8xxxu regs.h: chip cut bits 12–15, test-chip bit 23.
  // These are revision hints, not an independent family signature.
  int cut=(int)((first>>>12)&15);
  if((first&(1L<<23))!=0)return new Result(Status.SUSPICIOUS,hex+"; test-chip flag aktif; tidak didukung.");
  return new Result(Status.READ_OK,hex+"; cut="+cut+"; respons register stabil, bukan bukti tipe silikon atau koneksi.");
 }
 return new Result(Status.READ_OK,hex+"; respons USB stabil, bukan bukti koneksi WiFi.");
 }

 /** Linux v6.12 mt7601u/usb.c, usb.h, regs.h: vendor IN multi-read,
  * wValue=0, wIndex=register offset; never write/reset/upload firmware.
  * A cold chip may not respond without power-up; do not infer unsupported. */
 private static Result probeMt7601(ControlPort port){
  long asic=-1,mac=-1;
  for(int round=0;round<3;round++){
   byte[] a=new byte[4],m=new byte[4];
   if(port.read(0xc0,7,0,0x0000,a,TIMEOUT_MS)!=4||
      port.read(0xc0,7,0,0x1000,m,TIMEOUT_MS)!=4)
    return new Result(Status.SHORT_OR_FAILED,"MT7601U read gagal; cold-power state atau USB perlu dicek.");
   long av=littleEndian32(a),mv=littleEndian32(m);
   if(round>0&&(av!=asic||mv!=mac))return new Result(Status.UNSTABLE,"MT7601U ASIC/MAC register berubah.");
   asic=av;mac=mv;
  }
  String s=String.format(Locale.ROOT,"ASIC=0x%08x, MAC=0x%08x (3x read)",asic,mac);
  if((asic>>>16)!=0x7601||mac==0||mac==0xffffffffL)return new Result(Status.SUSPICIOUS,s+"; silikon belum terkonfirmasi.");
  return new Result(Status.READ_OK,s+"; identitas MT7601U cocok. Ini diagnostik, belum driver radio atau internet.");
 }
}
