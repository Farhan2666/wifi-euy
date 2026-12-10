import com.euy.wifi.core.*;
import java.util.*;
import java.io.IOException;

public final class Mt7601BringupTest {
 static int count;
 static final int[] PIPES={0x84,0x85,1,2,3,4,5,6};
 static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);count++;System.out.println("PASS "+label);}
 static void le(byte[] b,int i,long v){for(int k=0;k<4;k++)b[i+k]=(byte)(v>>>(k*8));}
 static byte[] firmware(){byte[] b=new byte[32+64+16+12];le(b,0,80);le(b,4,12);for(int i=32;i<b.length;i++)b[i]=(byte)(i+1);return b;}
 static final class Fake implements Mt7601Mcu.PreparedPort {
  final Map<Integer,Long> regs=new HashMap<>();
  final List<String> writes=new ArrayList<>();
  final List<Integer> addresses=new ArrayList<>();
  int controls,bulk,reset,boots,pauses;
  boolean cancel,noClock,shortWrite,shortBulk,wrongAfterReset,macAfterBoot,dmaAfterBoot;
  Fake(){regs.put(0,0x76010001L);regs.put(0x1000,0x76010500L);}
  long get(int addr){return regs.getOrDefault(addr,0L);}
  public int control(int t,int req,int v,int i,byte[] b,int timeout){
   if(timeout!=300)throw new AssertionError("control timeout");
   controls++;
   if(t==0xc0&&req==7&&v==0&&b.length==4){
    le(b,0,get(i));return 4;
   }
   if(t==0x40&&req==1&&i==0&&v==1&&b.length==0){
    reset++;writes.add("reset");
    if(wrongAfterReset)regs.put(0,0x76100001L);
    regs.put(0x730,0L);return 0;
   }
   if(t==0x40&&req==1&&i==0&&v==0x12&&b.length==64){
    boots++;writes.add("boot");
    regs.put(0x730,1L);
    if(macAfterBoot)regs.put(0x1004,4L);
    if(dmaAfterBoot)regs.put(0x208,2L);
    return 64;
   }
   if(t==0x40&&(req==2||req==0x42)&&b.length==0){
    if(shortWrite)return -1;
    int base=i&~3,shift=(i&2)*8;
    if(base==0x1004||base==0x24)throw new AssertionError("MAC/eFuse write forbidden");
    long value=(get(base)&~(65535L<<shift))|((long)v<<shift);
    regs.put(base,value);
    if((i&2)!=0){writes.add(Integer.toHexString(base)+"="+Long.toHexString(value));
     if(base==0x80&&(value&3)==3&&!noClock)regs.put(0x20,0xc00000L);
    }
    return 0;
   }
   throw new AssertionError("Unexpected transfer");
  }
  public int bulkCommandOut(byte[] b,int timeout){
   if(timeout!=1000)throw new AssertionError("bulk timeout");
   if(get(0x9a0)!=0x400230||get(0x9a4)!=1||get(0x9c4)!=0x44||get(0xa6c)!=3||get(0x238)!=0xc00000||get(0x800)!=1||reset!=1)
    throw new AssertionError("FCE was not prepared");
   bulk++;writes.add("bulk");addresses.add((int)get(0x230));regs.put(0x734,0x80000000L);
   return shortBulk?b.length-1:b.length;
  }
  public void pause(int ms){pauses++;}
  public boolean cancelled(){return cancel;}
 }
 static Mt7601Bringup.Result run(Fake f)throws IOException{byte[] b=firmware();return Mt7601Bringup.coldBoot(f,0x148f,0x7601,PIPES,b,Mt7601Mcu.sha256(b));}
 interface Io{void call()throws IOException;}
 static void refuses(Io fn,Mt7601Bringup.Stage stage,boolean changed,String name)throws Exception{
  try{fn.call();throw new AssertionError(name);}catch(Mt7601Bringup.Failure e){check(e.stage==stage&&e.deviceMayHaveChanged==changed,name);}
 }
 public static void main(String[] args)throws Exception{
  Fake f=new Fake();Mt7601Bringup.Result a=run(f);
  check(a.blocks==2&&a.payloadBytes==28&&a.asic==0x76010001L,"integrated firmware boot");
  check(f.reset==1&&f.bulk==2&&f.boots==1&&f.addresses.equals(Arrays.asList(64,0x80000)),"cold DMA order");
  check(f.writes.get(0).equals("80=3")&&f.writes.indexOf("reset")<f.writes.indexOf("bulk")&&f.writes.indexOf("bulk")<f.writes.indexOf("boot"),"power before FCE before firmware boot");
  check(f.get(0x1004)==0&&f.get(0x1200)==0,"no MAC RX/TX enabled");
  check(f.writes.contains("238=c80000")&&f.get(0x238)==0xc00000,"DMA clear pulse restored");
  Fake hash=new Fake();byte[] b=firmware();byte[] wrong=new byte[32];
  refuses(()->Mt7601Bringup.coldBoot(hash,0x148f,0x7601,PIPES,b,wrong),Mt7601Bringup.Stage.VALIDATE,false,"bad firmware digest");
  check(hash.controls==0,"bad digest no device transfers");
  Fake id=new Fake();refuses(()->Mt7601Bringup.coldBoot(id,0xbda,0x8179,PIPES,b,Mt7601Mcu.sha256(b)),Mt7601Bringup.Stage.VALIDATE,false,"wrong USB family");
  check(id.controls==0,"wrong ID no I/O");
  Fake pipes=new Fake();refuses(()->Mt7601Bringup.coldBoot(pipes,0x148f,0x7601,new int[]{1,2},b,Mt7601Mcu.sha256(b)),Mt7601Bringup.Stage.VALIDATE,false,"wrong USB topology");
  Fake chip=new Fake();chip.regs.put(0,0x76100001L);
  refuses(()->run(chip),Mt7601Bringup.Stage.IDENTITY,false,"wrong silicon");check(chip.writes.isEmpty(),"no write on wrong ASIC");
  Fake warm=new Fake();warm.regs.put(0x730,1L);
  refuses(()->run(warm),Mt7601Bringup.Stage.IDENTITY,false,"warm MCU refused");
  Fake active=new Fake();active.regs.put(0x1004,8L);
  refuses(()->run(active),Mt7601Bringup.Stage.IDENTITY,false,"active MAC refused");
  Fake busy=new Fake();busy.regs.put(0x208,2L);
  refuses(()->run(busy),Mt7601Bringup.Stage.IDENTITY,false,"busy DMA refused");
  Fake clock=new Fake();clock.noClock=true;
  refuses(()->run(clock),Mt7601Bringup.Stage.CLOCK_READY,true,"clock timeout");
  check(clock.pauses==200&&clock.reset==0&&clock.bulk==0,"bounded clock polling");
  Fake cut=new Fake();cut.shortWrite=true;
  refuses(()->run(cut),Mt7601Bringup.Stage.POWER,true,"short control power write ambiguous");
  check(cut.reset==0&&cut.bulk==0,"no continued initialization after short write");
  Fake changed=new Fake();changed.wrongAfterReset=true;
  refuses(()->run(changed),Mt7601Bringup.Stage.FCE_PREPARE,true,"silicon rechecked after volatile reset");
  check(changed.bulk==0,"no firmware after identity changes");
  Fake transport=new Fake();transport.shortBulk=true;
  refuses(()->run(transport),Mt7601Bringup.Stage.FIRMWARE,true,"partial firmware failure");
  check(transport.bulk==1&&transport.boots==0,"failed upload never starts firmware");
  Fake post=new Fake();post.macAfterBoot=true;
  refuses(()->run(post),Mt7601Bringup.Stage.VERIFY,true,"unexpected active MAC after boot");
  Fake stalled=new Fake();stalled.dmaAfterBoot=true;
  refuses(()->run(stalled),Mt7601Bringup.Stage.VERIFY,true,"DMA fails to idle after boot");
  Fake cancelled=new Fake();cancelled.cancel=true;
  refuses(()->run(cancelled),Mt7601Bringup.Stage.IDENTITY,false,"cancel before first transfer");
  check(cancelled.controls==0,"cancel no I/O");
  Fake snap=new Fake();snap.regs.put(0x80,3L);snap.regs.put(0x20,0xc00000L);snap.regs.put(0x24,0x80000000L);
  String report=Mt7601Bringup.inspectReadiness((t,q,v,i,d,ms)->{
   if(t!=0xc0||q!=7||v!=0||d.length!=4||ms!=1000)throw new AssertionError("non-read diagnostic");
   le(d,0,snap.get(i));return 4;
  });
  check(report.contains("PLL/XTAL ready: yes")&&report.contains("DMA idle: reported yes")&&report.contains("MCU boot flag: cold"),"read-only readiness snapshot");
  int[] calls={0};
  report=Mt7601Bringup.inspectReadiness((t,q,v,i,d,ms)->{calls[0]++;le(d,0,0x76100001L);return 4;});
  check(calls[0]==1&&report.contains("ASIC family not confirmed"),"wrong ASIC stops snapshot");
  report=Mt7601Bringup.inspectReadiness((t,q,v,i,d,ms)->{if(i==0x20)return -1;le(d,0,snap.get(i));return 4;});
  check(report.contains("Snapshot incomplete")&&!report.contains("PLL/XTAL ready:"),"short read prevents readiness conclusion");
  report=Mt7601Bringup.inspectReadiness((t,q,v,i,d,ms)->{le(d,0,i==0x24?0xffffffffL:snap.get(i));return 4;});
  check(report.contains("eFuse control: unavailable"),"all-ones status unavailable");
  System.out.println("MT7601U cold bring-up: "+count+" checks passed");
 }
}
