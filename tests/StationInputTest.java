import com.euy.wifi.core.StationInput;
import java.util.Arrays;
public class StationInputTest {
 static int n;
 static void check(boolean v){if(!v)throw new AssertionError("check "+n);n++;}
 static void reject(Runnable r){try{r.run();throw new AssertionError("accepted bad input");}catch(IllegalArgumentException e){n++;}}
 public static void main(String[] a){
  check(Arrays.equals(StationInput.bssid("02:11:22:33:44:55"),new byte[]{2,17,34,51,68,85}));
  reject(()->StationInput.bssid("ff:ff:ff:ff:ff:ff"));reject(()->StationInput.bssid("00:00:00:00:00:00"));
  reject(()->StationInput.bssid("not a MAC"));reject(()->StationInput.password("short"));
  check(StationInput.password("12345678").length==8);reject(()->StationInput.password("1234567\n"));
  reject(()->StationInput.validateSsid(new byte[33]));reject(()->StationInput.validateSsid(new byte[]{0}));
  StationInput.validateSsid(new byte[]{'a'});n++;
  System.out.println("Station input: "+n+" checks passed");
 }
}
