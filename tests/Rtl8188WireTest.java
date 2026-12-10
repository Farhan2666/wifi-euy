import com.euy.wifi.core.Rtl8188Wire;
import java.util.Arrays;
import java.util.zip.CRC32;
import static com.euy.wifi.core.Rtl8188Wire.Variant.*;
import static com.euy.wifi.core.Rtl8188Wire.Fcs.*;
public final class Rtl8188WireTest {
 static int n;
 static void check(boolean b,String name){if(!b)throw new AssertionError(name);n++;System.out.println("PASS "+name);}
 static void refuse(Runnable r,String name){boolean ok=false;try{r.run();}catch(IllegalArgumentException e){ok=true;}check(ok,name);}
 static void le(byte[] b,int p,long v){for(int i=0;i<4;i++)b[p+i]=(byte)(v>>>(8*i));}
 static byte[] beacon(int id,int ch){
  byte[] f=new byte[49];f[0]=(byte)0x80;f[16]=2;f[21]=(byte)id;f[34]=16;
  byte[] ies={0,4,'H','o','m','e',3,1,(byte)ch,48,2,1,0};System.arraycopy(ies,0,f,36,ies.length);return f;
 }
 static byte[] addFcs(byte[] f){CRC32 c=new CRC32();c.update(f);byte[] b=Arrays.copyOf(f,f.length+4);le(b,f.length,c.getValue());return b;}
 static byte[] record(byte[] f,Rtl8188Wire.Variant v,int count,int report,int err,int drv,int shift,boolean padded){
  int start=24+drv*8+shift,size=start+f.length,align=v==EU?128:8;
  byte[] b=new byte[padded?(size+align-1)&-align:size];
  le(b,0,f.length|((long)drv<<16)|((long)shift<<24)|err);
  if(v==EU){le(b,8,(long)count<<16);le(b,12,(long)report<<14);}
  else le(b,8,(long)report<<28);
  System.arraycopy(f,0,b,start,f.length);return b;
 }
 static byte[] join(byte[]... records){int n=0;for(byte[] b:records)n+=b.length;byte[] out=new byte[n];int p=0;for(byte[] b:records){System.arraycopy(b,0,out,p,b.length);p+=b.length;}return out;}
 public static void main(String[] args){
  byte[] a=record(beacon(1,6),EU,2,0,0,2,2,true),b=record(beacon(2,11),EU,0,0,0,0,0,false);
  Rtl8188Wire.Result x=Rtl8188Wire.decodeBeacons(join(a,b),EU,ABSENT);
  check(x.segments==2&&x.rejected==0&&x.catalog.networks.size()==2,"EU aggregate 128-byte alignment and driver info");
  check(x.catalog.networks.get(1).channel==11,"EU advertised channel");
  byte[] c=record(beacon(1,6),FU,0,0,0,1,1,true),d=record(beacon(3,1),FU,0,0,0,0,0,false);
  x=Rtl8188Wire.decodeBeacons(join(c,d),FU,ABSENT);
  check(x.segments==2&&x.catalog.networks.size()==2,"FU aggregate 8-byte alignment");
  byte[] r=record(beacon(2,11),EU,1,2,0,0,0,false);
  x=Rtl8188Wire.decodeBeacons(r,EU,ABSENT);
  check(x.reports==1&&x.catalog.networks.isEmpty(),"EU TX report excluded");
  r=record(beacon(2,11),FU,0,1,0,0,0,false);
  check(Rtl8188Wire.decodeBeacons(r,FU,ABSENT).reports==1,"FU C2H report excluded");
  byte[] crc=record(beacon(1,6),FU,0,0,1<<14,0,0,false);
  check(Rtl8188Wire.decodeBeacons(crc,FU,ABSENT).rejected==1,"CRC error rejected");
  byte[] icv=record(beacon(1,6),FU,0,0,1<<15,0,0,false);
  check(Rtl8188Wire.decodeBeacons(icv,FU,ABSENT).rejected==1,"ICV error rejected");
  byte[] sec=record(beacon(1,6),FU,0,0,1<<20,0,0,false);
  check(Rtl8188Wire.decodeBeacons(sec,FU,ABSENT).rejected==1,"encrypted frame rejected");
  byte[] data=beacon(1,6);data[0]=8;
  check(Rtl8188Wire.decodeBeacons(record(data,FU,0,0,0,0,0,false),FU,ABSENT).catalog.networks.isEmpty(),"ordinary data not output");
  byte[] fcs=record(addFcs(beacon(1,6)),FU,0,0,0,0,0,false);
  check(Rtl8188Wire.decodeBeacons(fcs,FU,PRESENT).catalog.networks.size()==1,"explicit FCS verified and removed");
  fcs[fcs.length-1]^=1;
  check(Rtl8188Wire.decodeBeacons(fcs,FU,PRESENT).rejected==1,"bad explicit FCS rejected");
  refuse(()->Rtl8188Wire.decodeBeacons(Arrays.copyOf(d,d.length-1),FU,ABSENT),"truncated frame");
  byte[] over=d.clone();le(over,0,0x3fff);refuse(()->Rtl8188Wire.decodeBeacons(over,FU,ABSENT),"descriptor overrun");
  refuse(()->Rtl8188Wire.decodeBeacons(a,EU,ABSENT),"EU declared count mismatch");
  byte[] badTail=Arrays.copyOf(d,d.length+1);badTail[badTail.length-1]=1;
  refuse(()->Rtl8188Wire.decodeBeacons(badTail,FU,ABSENT),"unexpected trailing data");
  byte[] conflict=join(c,record(beacon(1,11),FU,0,0,0,0,0,false));
  check(Rtl8188Wire.decodeBeacons(conflict,FU,ABSENT).catalog.ambiguous==1,"conflicting channel excluded by catalog");
  check(Rtl8188Wire.decodeBeacons(new byte[0],EU,ABSENT).catalog.networks.isEmpty(),"no traffic is not network evidence");
  System.out.println("RTL8188 transport codec: "+n+" checks passed");
 }
}
