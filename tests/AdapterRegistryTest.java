import com.euy.wifi.core.*;
import java.util.Arrays;
public final class AdapterRegistryTest {
 static int n;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);n++;System.out.println("PASS "+label);}
 static Chipset.Profile id(int v,int p){return Chipset.identify(v,p);}
 static boolean layout(Chipset.Profile p,int num,int alt,int cls,int sub,int protocol,int in,int out){return UsbLayout.permits(p,num,alt,cls,sub,protocol,in,out);}
 static void bad(byte[] a,String label){try{UsbLayout.header(a);throw new AssertionError(label);}catch(IllegalArgumentException ok){check(true,label);}}
 public static void main(String[] args){
  check(id(0x0bda,0x8179)==Chipset.Profile.RTL8188E_READ,"RTL8188EU");
  check(id(0x0bda,0x0179)==Chipset.Profile.RTL8188E_READ,"RTL8188ETV candidate");
  check(id(0x0bda,0xf179)==Chipset.Profile.RTL8188F_READ,"RTL8188FU");
  check(id(0x2357,0x010c)==Chipset.Profile.RTL8188E_OTHER&&!id(0x2357,0x010c).registerProbe,"OEM 8188EU descriptors only");
  check(id(0x0bda,0x818b)==Chipset.Profile.RTL8192EU,"RTL8192EU");
  check(id(0x0bda,0xf192)==Chipset.Profile.RTL8192FU,"RTL8192FU");
  check(id(0x0bda,0x8176)==Chipset.Profile.RTL8192CU,"RTL8192CU family");
  check(id(0x148f,0x7601).backend==Chipset.Backend.MT7601_READ,"MT7601 exact probe");
  check(id(0x0e8d,0x760b)==Chipset.Profile.MT7601_OTHER,"MT7601 OEM ID");
  check(id(0x148f,0x760a)==Chipset.Profile.AMBIGUOUS&&id(0x7392,0xb711)==Chipset.Profile.AMBIGUOUS,"overlapping Linux USB IDs no guessing");
  check(id(0x148f,0x7610)==Chipset.Profile.MT7610&&id(0x0e8d,0x7612)==Chipset.Profile.MT7612,"different MediaTek radios");
  check(id(0x148f,0x5370)==Chipset.Profile.RALINK_RT28XX,"legacy Ralink");
  check(id(0x0bda,0xffff)==Chipset.Profile.UNKNOWN,"vendor alone not a match");
  Chipset.Profile e=id(0x0bda,0x8179);
  check(layout(e,0,0,255,255,255,1,2),"RTL8xxxu exact interface signature");
  check(!layout(e,0,0,255,0,0,1,2),"RTL8xxxu mismatched subclass/protocol");
  check(!layout(e,0,1,255,255,255,1,2),"alternate setting blocked");
  check(!layout(e,0,0,8,6,80,1,1),"mass storage blocked");
  check(!layout(e,0,0,255,255,255,0,2),"missing bulk IN blocked");
  check(!layout(Chipset.Profile.UNKNOWN,0,0,255,255,255,1,2),"shape cannot authorize unknown driver");
  check(!layout(Chipset.Profile.AMBIGUOUS,0,0,255,255,255,2,6),"ambiguous ID blocked");
  check(layout(Chipset.Profile.BU_8822,0,0,255,0,0,1,3)&&!layout(Chipset.Profile.BU_8822,1,0,255,0,0,1,3),"native claim must use interface zero");
  int[] calls={0};ProbeEngine.Result result=ProbeEngine.probe(e,(type,req,v,i,b,t)->{
   if(type!=0xc0||req!=5||v!=0xf0||i!=0||b.length!=4||t!=1000)throw new AssertionError("wrong request");
   calls[0]++;b[0]=1;b[1]=0x20;return 4;
  });
  check(calls[0]==3&&result.status==ProbeEngine.Status.READ_OK&&result.detail.contains("cut=2"),"8188EU read-only cut diagnostic");
  check(ProbeEngine.probe(Chipset.Profile.RTL8188F_READ,(t,q,v,i,b,ms)->{b[2]=(byte)0x80;b[0]=1;return 4;}).status==ProbeEngine.Status.SUSPICIOUS,"test chip flag refused");
  check(ProbeEngine.probe(Chipset.Profile.AMBIGUOUS,(a,b,c,d,f,g)->{throw new AssertionError("unexpected probe");}).status==ProbeEngine.Status.UNSUPPORTED,"ambiguous profile never probed");
  byte[] raw={18,1,0,2,0,0,0,64,(byte)0xda,0x0b,0x79,(byte)0x81,0,1,1,2,3,1};
  UsbLayout.Header h=UsbLayout.header(raw);
  check(h.matches(0x0bda,0x8179)&&h.usbVersion==0x200&&h.deviceVersion==0x100&&h.configurations==1,"device header fields");
  check(!h.matches(0x148f,0x7601),"header identity mismatch");
  bad(Arrays.copyOf(raw,17),"truncated header");
  byte[] broken=raw.clone();broken[1]=2;bad(broken,"not device descriptor");
  broken=raw.clone();broken[17]=0;bad(broken,"no configuration");
  System.out.println("Adapter registry: "+n+" checks passed");
 }
}
