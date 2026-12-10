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
 if(!profile.registerProbe)return new Result(Status.UNSUPPORTED,"Tidak ada probe register untuk profil ini.");
 long first=-1;
 for(int i=0;i<3;i++){byte[] b=new byte[4];int n=port.read(REQUEST_TYPE,REQUEST,SYS_CFG,0,b,TIMEOUT_MS);if(n!=4)return new Result(Status.SHORT_OR_FAILED,"Read "+(i+1)+": "+n+" / 4 byte");long v=littleEndian32(b);if(i==0)first=v;else if(first!=v)return new Result(Status.UNSTABLE,"Register berubah; perlu investigasi.");}
 String hex=String.format(Locale.ROOT,"SYS_CFG=0x%08x (3x read)",first);
 if(first==0||first==0xffffffffL)return new Result(Status.SUSPICIOUS,hex+"; perlu verifikasi.");
 return new Result(Status.READ_OK,hex+"; respons USB stabil, bukan bukti koneksi WiFi.");
 }
}