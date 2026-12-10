import com.euy.wifi.core.ScanSummary;
import java.util.Arrays;
public class ScanSummaryTest {
 private static void check(boolean pass,String name){if(!pass)throw new AssertionError(name);System.out.println("PASS "+name);}
 private static byte[] beacon(int id,byte[] ssid){
  byte[] f=new byte[41+ssid.length];f[0]=(byte)0x80;f[16]=2;f[21]=(byte)id;
  f[36]=0;f[37]=(byte)ssid.length;System.arraycopy(ssid,0,f,38,ssid.length);
  f[38+ssid.length]=3;f[39+ssid.length]=1;f[40+ssid.length]=6;return f;
 }
 public static void main(String[] args){
  byte[] a=beacon(1,new byte[]{'H','o','m','e'}),b=beacon(2,new byte[]{'T','e','s','t'}),hidden=beacon(1,new byte[0]);
  String result=ScanSummary.render(new byte[][]{hidden,a,a,b,Arrays.copyOf(a,35)},6);
  check(result.contains("BSS unik: 2"),"deduplicate by BSSID");check(result.contains("Home"),"prefer visible SSID");check(result.contains("Frame ditolak: 1"),"reject truncated frame");
  check(!ScanSummary.render(new byte[][]{beacon(3,new byte[]{'x','\n','y'})},6).contains("x\ny"),"sanitize hostile SSID");
  check(ScanSummary.render(new byte[0][],6).contains("Tidak ada beacon valid"),"empty scan not marked success");
  check(result.contains("belum terhubung"),"no internet claim from passive scan");
 }
}
