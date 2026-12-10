import com.euy.wifi.core.*;
import java.util.concurrent.atomic.AtomicInteger;
public final class Mt7601Test {
 static int total;
 static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);total++;System.out.println("PASS "+label);}
 static byte[] le(long n){return new byte[]{(byte)n,(byte)(n>>8),(byte)(n>>16),(byte)(n>>24)};}
 static ProbeEngine.ControlPort read(long asic,long mac,AtomicInteger calls){return(t,q,v,i,b,ms)->{
   if(t!=0xc0||q!=7||v!=0||(i!=0&&i!=0x1000)||b.length!=4||ms!=1000)throw new AssertionError("unexpected vendor IO");
   calls.incrementAndGet();System.arraycopy(le(i==0?asic:mac),0,b,0,4);return 4;};}
 public static void main(String[] args){
  var p=Chipset.identify(0x148f,0x7601);check(p==Chipset.Profile.MT7601_LAB,"budget exact ID");
  check(!Chipset.identify(0x148f,0x760b).registerProbe,"other revision descriptor only");
  check(Chipset.identify(0x0bda,0xb812)==Chipset.Profile.BU_8822,"generic RTL8812BU mapping");
  AtomicInteger calls=new AtomicInteger();check(ProbeEngine.probe(p,read(0x76010001L,0x76010500L,calls)).status==ProbeEngine.Status.READ_OK&&calls.get()==6,"stable MT7601 read-only identity");
  check(ProbeEngine.probe(p,read(0x76100001L,0x76100500L,new AtomicInteger())).status==ProbeEngine.Status.SUSPICIOUS,"wrong ASIC rejected");
  check(ProbeEngine.probe(p,read(0xffffffffL,0xffffffffL,new AtomicInteger())).status==ProbeEngine.Status.SUSPICIOUS,"all ones rejected");
  check(ProbeEngine.probe(p,(a,b,c,d,e,f)->-1).status==ProbeEngine.Status.SHORT_OR_FAILED,"cold USB failure");
  AtomicInteger reads=new AtomicInteger();check(ProbeEngine.probe(p,(a,b,c,d,e,f)->{System.arraycopy(le(d==0?0x76010000L+reads.incrementAndGet():0x76010500L),0,e,0,4);return 4;}).status==ProbeEngine.Status.UNSTABLE,"unstable register rejected");
  check(ProbeEngine.probe(Chipset.Profile.MT7601_OTHER,(a,b,c,d,e,f)->{throw new AssertionError("unknown revision touched");}).status==ProbeEngine.Status.UNSUPPORTED,"no I/O on other revision");
  System.out.println("MT7601: "+total+" checks passed");
 }
}
