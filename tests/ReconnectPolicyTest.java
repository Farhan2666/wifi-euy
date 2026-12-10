import com.euy.wifi.core.ReconnectPolicy;
public final class ReconnectPolicyTest {
 static int count;
 static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);++count;System.out.println("PASS "+name);}
 static boolean can(boolean opt,boolean loss,boolean stop,boolean usb,boolean consent,boolean isolated,int tries,long left){
  return ReconnectPolicy.allowed(opt,loss,stop,usb,consent,isolated,tries,left);
 }
 public static void main(String[] args){
  check(can(true,true,false,true,true,true,0,60000),"classified transport loss");
  check(!can(false,true,false,true,true,true,0,60000),"requires opt in");
  check(!can(true,false,false,true,true,true,0,60000),"no retry on unclassified failure");
  check(!can(true,true,true,true,true,true,0,60000),"stop wins");
  check(!can(true,true,false,false,true,true,0,60000),"same permitted USB required");
  check(!can(true,true,false,true,false,true,0,60000),"VPN consent required");
  check(!can(true,true,false,true,true,false,0,60000),"other visible uplink blocks retry");
  check(can(true,true,false,true,true,true,1,30000),"second retry with minimum time");
  check(!can(true,true,false,true,true,true,2,60000),"retry cap");
  check(!can(true,true,false,true,true,true,0,29999),"original deadline");
  check(!can(true,true,false,true,true,true,-1,60000),"invalid retry count");
  check(ReconnectPolicy.backoffMs(0)==2000&&ReconnectPolicy.backoffMs(1)==5000,"bounded backoff");
  System.out.println("Reconnect policy: "+count+" checks passed");
 }
}
