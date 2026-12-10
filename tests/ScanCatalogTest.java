import com.euy.wifi.core.*;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
public final class ScanCatalogTest {
 static int count;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);count++;System.out.println("PASS "+label);}
 static byte[] beacon(int id,byte[] name,int channel,boolean rsn){
  byte[] f=new byte[41+name.length+(rsn?4:0)];
  f[0]=(byte)0x80;f[16]=2;f[21]=(byte)id;f[34]=(byte)(rsn?16:0);
  f[36]=0;f[37]=(byte)name.length;System.arraycopy(name,0,f,38,name.length);
  int p=38+name.length;f[p++]=3;f[p++]=1;f[p++]=(byte)channel;
  if(rsn){f[p++]=48;f[p++]=2;f[p++]=1;f[p]=0;}
  return f;
 }
 static byte[] b(int id,String name,int ch){return beacon(id,name.getBytes(StandardCharsets.UTF_8),ch,true);}
 public static void main(String[] args){
  ScanCatalog c=ScanCatalog.parse(new byte[][]{b(1,"Home",6),b(1,"Home",6),b(2,"Other",1),b(3,"",6),
   b(4,"Conflict",6),b(4,"Conflict",11),b(5,"bad\nname",6),b(6,"out",13),
   beacon(7,new byte[]{(byte)0xc3,0x28},6,true),beacon(8,new byte[]{'O'},6,false)});
  check(c.networks.size()==2&&c.ambiguous==1,"dedupe and reject conflicting BSSID");
  check(c.networks.get(0).ssid.equals("Home")&&c.networks.get(0).channel==6,"sort and preserve SSID/channel");
  check(c.rejected==5,"hidden/control/unsupported/invalid UTF8/non-RSN refused");
  byte[] bad=Arrays.copyOf(b(9,"x",6),b(9,"x",6).length+3);
  bad[bad.length-3]=61;bad[bad.length-2]=1;bad[bad.length-1]=11;
  check(ScanCatalog.parse(new byte[][]{bad}).networks.isEmpty(),"contradictory DS/HT channels refused");
  check(ScanCatalog.parse(new byte[][]{b(1,"Home",6),beacon(1,"Home".getBytes(StandardCharsets.UTF_8),6,false)}).ambiguous==1,"security disagreement excluded");
  byte[] invalid=b(1,"Home",6);invalid[16]=1;
  check(ScanCatalog.parse(new byte[][]{invalid}).networks.isEmpty(),"multicast BSSID refused");
  check(ScanCatalog.parse(new byte[][]{b(1,"A\u202eB",6)}).networks.isEmpty(),"bidi control excluded");
  check(ScanCatalog.parse(new byte[0][]).networks.isEmpty(),"empty scan no success");
  System.out.println("Scan catalog: "+count+" checks passed");
 }
}
