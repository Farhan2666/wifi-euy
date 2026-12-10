import com.euy.wifi.core.Mt7601Mcu;
import java.io.IOException;
import java.util.*;

public final class Mt7601McuTest {
 static int checks;
 static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);checks++;System.out.println("PASS "+msg);}
 static void le(byte[] b,int i,int v){for(int j=0;j<4;j++)b[i+j]=(byte)(v>>>(8*j));}
 static long read(byte[] b,int i){return (b[i]&255L)|((b[i+1]&255L)<<8)|((b[i+2]&255L)<<16)|((b[i+3]&255L)<<24);}
 static byte[] firmware(int ilm,int dlm){
  byte[] b=new byte[32+64+ilm+dlm];le(b,0,64+ilm);le(b,4,dlm);
  for(int i=32;i<b.length;i++)b[i]=(byte)(i*17+3);
  return b;
 }
 interface Io {void call()throws IOException;}
 static void refused(Io op,String label){boolean fail=false;try{op.call();}catch(IOException|IllegalArgumentException e){fail=true;}check(fail,label);}
 static final class Fake implements Mt7601Mcu.PreparedPort {
  final Map<Integer,Long> regs=new HashMap<>();
  final List<Long> addresses=new ArrayList<>(),lengths=new ArrayList<>();
  final List<byte[]> packets=new ArrayList<>();
  final List<String> calls=new ArrayList<>();
  boolean cancel,shortBulk,neverReady,neverBoot,shortControl;
  int pause,bootCalls;
  byte[] ivb;
  public int control(int type,int req,int v,int idx,byte[] data,int timeout)throws IOException{
   calls.add(type+":"+req+":"+idx);
   if(timeout!=300)throw new AssertionError("control timeout");
   if(shortControl)return -1;
   if(type==0xc0&&req==7&&data.length==4&&v==0){
    long val=regs.getOrDefault(idx,0L);le(data,0,(int)val);return 4;
   }
   if(type==0x40&&(req==2||req==0x42)&&data.length==0){
    int base=idx&~3;int shift=(idx&2)*8;
    long old=regs.getOrDefault(base,0L);
    regs.put(base,(old&~(65535L<<shift))|((long)v<<shift));return 0;
   }
   if(type==0x40&&req==1&&v==0x12&&idx==0&&data.length==64){
    bootCalls++;ivb=data.clone();if(!neverBoot)regs.put(0x730,1L);return 64;
   }
   throw new AssertionError("unexpected control request");
  }
  public int bulkCommandOut(byte[] data,int timeout){
   if(timeout!=1000)throw new AssertionError("bulk timeout");
   addresses.add(regs.get(0x230));lengths.add(regs.get(0x234));packets.add(data.clone());
   if(!neverReady)regs.put(0x734,0x80000000L);
   return shortBulk?data.length-1:data.length;
  }
  public void pause(int ms){if(ms!=10)throw new AssertionError("poll delay");pause++;}
  public boolean cancelled(){return cancel;}
 }
 static Mt7601Mcu.UploadResult execute(Fake f,byte[] fw)throws IOException{return Mt7601Mcu.uploadPrepared(f,fw,Mt7601Mcu.sha256(fw));}
 public static void main(String[] args)throws Exception{
  byte[] fw=firmware(0x3800+3,5);
  Fake f=new Fake();Mt7601Mcu.UploadResult r=execute(f,fw);
  check(r.blocks==3&&r.payloadBytes==0x3800+8&&!r.alreadyRunning,"ILM/DLM upload plan complete");
  check(f.addresses.equals(Arrays.asList(64L,64L+0x3800,0x80000L)),"ILM and DLM destination progression");
  check(f.lengths.equals(Arrays.asList(0x38000000L,0x40000L,0x80000L)),"FCE lengths aligned then shifted");
  byte[] tail=f.packets.get(1);
  check(read(tail,0)==0x10000003L&&tail.length==12&&tail[7]==0&&tail[8]==0&&tail[11]==0,"raw length, aligned zero padding and tail");
  check(Arrays.equals(Arrays.copyOfRange(tail,4,7),Arrays.copyOfRange(fw,96+0x3800,96+0x3800+3)),"chunk copies actual image bytes");
  check(Arrays.equals(f.ivb,Arrays.copyOfRange(fw,32,96))&&f.bootCalls==1,"IVB after all blocks");
  check(f.regs.get(0x9a8)==3L,"FCE descriptor advancement");
  Fake badReg=new Fake();badReg.regs.put(0x730,0xffffffffL);
  refused(()->execute(badReg,fw),"all-ones boot read is not proof of readiness");
  check(badReg.packets.isEmpty()&&badReg.bootCalls==0,"suspicious boot read prevents writes");
  Fake badReady=new Fake();badReady.neverReady=true;badReady.regs.put(0x734,0xffffffffL);
  refused(()->execute(badReady,fw),"all-ones MCU ready read rejected");
  check(badReady.packets.size()==1&&badReady.bootCalls==0,"suspicious MCU ready aborts upload");
  Fake warm=new Fake();warm.regs.put(0x730,1L);
  check(execute(warm,fw).alreadyRunning&&warm.packets.isEmpty()&&warm.bootCalls==0,"running firmware not overwritten");
  Fake hash=new Fake();byte[] wrong=Mt7601Mcu.sha256(fw);wrong[0]^=1;
  refused(()->Mt7601Mcu.uploadPrepared(hash,fw,wrong),"digest mismatch refused");
  check(hash.calls.isEmpty(),"digest mismatch no device I/O");
  Fake cut=new Fake();cut.shortBulk=true;refused(()->execute(cut,fw),"short bulk transfer aborted");
  check(cut.packets.size()==1&&cut.bootCalls==0&&!cut.regs.containsKey(0x9a8),"no descriptor advance or boot after short bulk");
  Fake wait=new Fake();wait.neverReady=true;refused(()->execute(wait,fw),"ready timeout aborted");
  check(wait.pause==49&&wait.packets.size()==1&&wait.bootCalls==0,"bounded readiness polling");
  Fake boot=new Fake();boot.neverBoot=true;refused(()->execute(boot,fw),"boot flag timeout");
  check(boot.pause==99&&boot.bootCalls==1,"no repeated boot attempt");
  Fake stopped=new Fake();stopped.cancel=true;refused(()->execute(stopped,fw),"cancel before first transfer");
  check(stopped.calls.isEmpty(),"cancel prevents I/O");
  Fake control=new Fake();control.shortControl=true;refused(()->execute(control,fw),"failed register read stops");
  byte[] cmd=Mt7601Mcu.commandPacket(1,7,new byte[]{1,0,0,0,1,0,0,0});
  check(read(cmd,0)==0x50170008L&&cmd.length==16&&read(cmd,12)==0,"MCU command header and tail");
  refused(()->Mt7601Mcu.commandPacket(1,1,new byte[193]),"oversized command refused");
  refused(()->Mt7601Mcu.commandPacket(1,1,new byte[3]),"unaligned command refused");
  Mt7601Mcu.Sequence seq=new Mt7601Mcu.Sequence();boolean ordered=true;
  for(int i=0;i<31;i++)ordered&=seq.next()==i%15+1;
  check(ordered,"response sequence wraps without zero");
  byte[] ack=new byte[4];le(ack,0,0x40070000);
  check(Mt7601Mcu.acknowledgement(ack,7)==Mt7601Mcu.Ack.DONE&&Mt7601Mcu.acknowledgement(ack,8)==Mt7601Mcu.Ack.IGNORE,"match ACK sequence");
  le(ack,0,0x40170000);check(Mt7601Mcu.acknowledgement(ack,7)==Mt7601Mcu.Ack.ERROR,"MCU error classified");
  le(ack,0,0x40270000);check(Mt7601Mcu.acknowledgement(ack,7)==Mt7601Mcu.Ack.RETRY,"MCU retry classified not automatically sent");
  le(ack,0,0x40078000);check(Mt7601Mcu.acknowledgement(ack,7)==Mt7601Mcu.Ack.IGNORE,"unsolicited event ignored");
  check(Mt7601Mcu.acknowledgement(new byte[3],7)==Mt7601Mcu.Ack.IGNORE,"truncated response ignored");
  String bootStatus=Mt7601Mcu.inspectBoot((t,q,v,i,d,ms)->{
   if(t!=0xc0||q!=7||v!=0||ms!=1000||d.length!=4)throw new AssertionError("not read-only");
   if(i==0x730)le(d,0,1);else if(i==0x238)le(d,0,0xc00000);else throw new AssertionError("unexpected register");
   return 4;
  });
  check(bootStatus.contains("reported yes")&&bootStatus.contains("RX: enabled")&&bootStatus.contains("TX: enabled"),"read-only boot status decoded");
  check(Mt7601Mcu.inspectBoot((t,q,v,i,d,ms)->-1).contains("unavailable"),"read-only failure not called running");
  System.out.println("MT7601U MCU foundation: "+checks+" checks passed");
 }
}
