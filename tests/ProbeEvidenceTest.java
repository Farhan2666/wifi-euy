import com.euy.wifi.core.ProbeEvidence;
import static com.euy.wifi.core.ProbeEvidence.Result.*;
public final class ProbeEvidenceTest {
 static int count;
 static void check(ProbeEvidence.Result actual,ProbeEvidence.Result expected){if(actual!=expected)throw new AssertionError(actual+" != "+expected);count++;}
 public static void main(String[] args){
  check(ProbeEvidence.evaluate(false,false,true,200,1,0,0,1,1),NO_VPN);
  check(ProbeEvidence.evaluate(true,true,true,200,1,0,0,1,1),OTHER_NETWORK_PRESENT);
  check(ProbeEvidence.evaluate(true,false,false,200,1,0,0,1,1),VPN_CHANGED);
  check(ProbeEvidence.evaluate(true,false,true,302,1,0,0,1,1),HTTP_FAILED);
  check(ProbeEvidence.evaluate(true,false,true,200,0,0,0,1,1),HTTP_FAILED);
  check(ProbeEvidence.evaluate(true,false,true,200,1,5,4,5,9),NO_TUN_TRAFFIC);
  check(ProbeEvidence.evaluate(true,false,true,200,1,5,4,8,4),NO_TUN_TRAFFIC);
  check(ProbeEvidence.evaluate(true,false,true,200,1,5,4,8,9),VPN_HTTPS_RESPONSE);
  System.out.println("VPN HTTPS evidence: "+count+" checks passed");
 }
}
