import com.euy.wifi.core.*;
import java.util.*;
import java.io.IOException;
public final class Mt7601PostBootTest {
 static int n;
 static void check(boolean b,String name){if(!b)throw new AssertionError(name);n++;System.out.println("PASS "+name);}
 static long u32(byte[] b,int o){return (b[o]&255L)|((b[o+1]&255L)<<8)|((b[o+2]&255L)<<16)|((b[o+3]&255L)<<24);}
 static void le(byte[] b,int o,long v){for(int i=0;i<4;i++)b[o+i]=(byte)(v>>>(8*i));}
 static final class Fake implements Mt7601PostBoot.Port {
  final Map<Integer,Long> regs=new HashMap<>(),mem=new HashMap<>();
  final List<Integer> bbpAddresses=new ArrayList<>(),bbpValues=new ArrayList<>(),cmdSeq=new ArrayList<>();
  final List<Integer> commands=new ArrayList<>();
  int controls,writes,sent,received,seq,arms;
  boolean cancel,noBbp,shortCommand,missingAck,wrongIdentity,active,failArm,allowRf,stuckRf;
  int rfTrim=-1,sample=12,tempReads;
  boolean stuckTemp,badBbpEcho,badRfEcho;
  final List<Integer> rfAddresses=new ArrayList<>(),calibrations=new ArrayList<>();
  final Map<Integer,Integer> bbp=new HashMap<>(),rfValues=new HashMap<>();
  Fake(){regs.put(0,0x76010001L);regs.put(0x1000,0x76010500L);regs.put(0x730,1L);regs.put(0x80,3L);regs.put(0x20,0xc00000L);regs.put(0x1114,0x1f0000L);}
  long get(int r){return regs.getOrDefault(r,0L);}
  public int control(int t,int q,int v,int i,byte[] b,int ms){
   controls++;
   if(ms!=300)throw new AssertionError("timeout");
   if(t==0xc0&&q==7&&v==0&&b.length==4){le(b,0,wrongIdentity&&i==0?0x76100001L:active&&i==0x1004?4:get(i));return 4;}
   if(t==0x40&&q==2&&b.length==0){
    writes++;int base=i&~3,shift=(i&2)*8;
    long val=(get(base)&~(65535L<<shift))|((long)v<<shift);
    regs.put(base,val);
    if((i&2)!=0&&base==0x101c&&(val&0x20000)!=0){
     int offset=(int)((val>>>8)&255);
     if((val&0x10000)!=0){
      int data=offset==0?(noBbp?0:0x12):bbp.getOrDefault(offset,0);
      if(offset==47){tempReads++;if(stuckTemp)data|=0x10;}
      if(offset==49)data=sample&255;
      regs.put(base,((long)(badBbpEcho&&offset!=0?offset^1:offset)<<8)|data);
     }else{
      bbp.put(offset,(int)(val&255));
      if(offset==22&&(val&255)==0x40&&!stuckTemp)bbp.put(47,bbp.getOrDefault(47,0)&~0x10);
      regs.put(base,val&~0x20000L);
     }
    }
    if((i&2)!=0&&base==0x500){
     if(!allowRf||(val&0x80000000L)==0)throw new AssertionError("unexpected RF CSR");
     int address=(int)(val&0x3ff00L);
     if((val&0x40000000L)!=0){
      rfValues.put(address,(int)(val&255));
      if(address==0xc00)rfTrim=(int)(val&255);
     }
     if(!stuckRf)regs.put(base,(long)(badRfEcho&&(val&0x40000000L)==0?address^0x100:address)|rfValues.getOrDefault(address,0));
    }
    if(base==0x1004&&(val&12)!=0)throw new AssertionError("RF MAC enable");
    return 0;
   }
   throw new AssertionError("unexpected control");
  }
  public int bulkCommandOut(byte[] b,int ms){throw new AssertionError("unexpected firmware transfer");}
  public void pause(int ms){}
  public boolean cancelled(){return cancel;}
  public void armResponses()throws IOException{if(failArm)throw new IOException("arm failed");if(sent!=1||commands.get(0)!=1)throw new AssertionError("queue order");arms++;}
  public int send(byte[] b,int ms){
   if(ms!=500)throw new AssertionError("send timeout");
   long h=u32(b,0);int len=(int)(h&65535),cmd=(int)((h>>>20)&127);
   seq=(int)((h>>>16)&15);sent++;commands.add(cmd);cmdSeq.add(seq);
   if(b.length!=len+8||len>192||u32(b,b.length-4)!=0)throw new AssertionError("MCU framing");
   boolean rf=cmd==12&&len>=8&&(u32(b,4)&0x80000000L)!=0;
   boolean cal=cmd==31&&len==8&&(u32(b,4)==1||u32(b,4)==9)&&u32(b,8)==0;
   if(!Mt7601PostBoot.permitsCommand(cmd,Arrays.copyOfRange(b,4,4+len))&&!(allowRf&&(rf||cal)))throw new AssertionError("bench command guard rejected pinned setup");
   if(shortCommand)return b.length-1;
   if(cmd==1){if(seq!=0||u32(b,4)!=1||u32(b,8)!=1||arms!=0)throw new AssertionError("Q_SELECT");}
   else if(arms!=1)throw new AssertionError("not armed");
   else if(cmd==12){
    for(int i=4;i<4+len;i+=8){
     int a=(int)u32(b,i);long v=u32(b,i+4);
     mem.put(a,v);
     if(a>=0x40000000&&a<=0x400000ff){bbpAddresses.add(a-0x40000000);bbpValues.add((int)v);bbp.put(a-0x40000000,(int)v);}
     else if(a>=0x410000&&a<=0x41ffff)regs.put(a-0x410000,v);
     else if(allowRf&&(a&0xfff0ffc0)==0x80000000){rfAddresses.add(a);rfValues.put(((a>>>16)&15)<<14|(a&63)<<8,(int)v);}
     else throw new AssertionError("bad register");
    }
   }else if(cal){calibrations.add((int)u32(b,4));}
   else if(cmd==8){
    int addr=(int)u32(b,4);for(int i=8;i<4+len;i+=4)mem.put(addr+i-8,u32(b,i));
   }else throw new AssertionError("unexpected MCU command");
   return b.length;
  }
  public byte[] receive(int ms){
   if(ms!=300||seq==0||arms!=1)throw new AssertionError("unexpected ACK");
   received++;if(missingAck)return null;
   byte[] b=new byte[4];le(b,0,0x40000000L|((long)seq<<16));return b;
  }
 }
 static Mt7601PostBoot.Result run(Fake f,int packet)throws IOException{return Mt7601PostBoot.initialize(f,0x76010001L,0x76010500L,packet);}
 interface Io{void call()throws IOException;}
 static void fail(Io fn,Mt7601PostBoot.Stage s,boolean changed,String label)throws Exception{
  try{fn.call();throw new AssertionError(label);}catch(Mt7601PostBoot.Failure e){check(e.stage==s&&e.deviceMayHaveChanged==changed,label);}
 }
 static byte[] calibration(){
  byte[] e=new byte[256];e[0]=1;e[1]=0x76;e[3]=13;e[4]=2;e[9]=5;
  e[0x34]=0x11;e[0x39]=1;e[0x3a]=20;e[0x44]=5;e[0xd1]=10;
  Arrays.fill(e,0x52,0x52+14,(byte)6);e[0xde]=0x3f;e[0xdf]=2;
  return e;
 }
 public static void main(String[] args)throws Exception{
  Fake f=new Fake();Mt7601PostBoot.Result x=run(f,512);
  check(x.macPairs==44&&x.bbpPairs==166&&x.bbpVersion==0x12,"pinned MAC/BBP tables and version");
  check(f.commands.get(0)==1&&f.cmdSeq.get(0)==0&&f.arms==1,"unacknowledged Q_SELECT before arm");
  check(f.received==7,"one final ACK per MAC, BBP and WCID table");
  check(f.cmdSeq.stream().filter(i->i==0).count()>1,"nonfinal chunks have sequence zero");
  check(f.bbpAddresses.size()==x.bbpPairs,"all ordered BBP writes emitted");
  int k=f.bbpAddresses.indexOf(142);
  check(k>=0&&f.bbpAddresses.subList(k,k+4).equals(Arrays.asList(142,143,142,143))&&f.bbpValues.subList(k,k+4).equals(Arrays.asList(4,0x37,3,0x99)),"indexed BBP duplicates preserve order");
  check(f.mem.get(0x411004)==0L&&f.get(0x1004)==0,"MAC remains disabled");
  check(f.get(0x238)==0xe01c80,"high speed RX aggregation configuration");
  check(f.get(0x41c)==0x18100800L&&f.get(0x428)==0x78706860L,"beacon offset table");
  check((f.get(0x1114)&0x1f0000)==0,"beacon transmission disabled");
  check(f.mem.get(0x411800)==0xffffffffL&&f.mem.get(0x411804)==0x00ffffffL&&f.mem.get(0x411bfc)==0x00ffffffL,"WCID address initialization");
  check(f.mem.get(0x41b000)==0L&&f.mem.get(0x41b00c)==0L&&f.mem.get(0x41a800)==1L&&f.mem.get(0x41abfc)==1L,"key modes and WCID attribute initialization");
  check(!Mt7601PostBoot.permitsCommand(31,new byte[8]),"RF calibration command blocked by bench guard");
  byte[] arbitrary=new byte[8];le(arbitrary,0,0x411004);le(arbitrary,4,4);
  check(!Mt7601PostBoot.permitsCommand(12,arbitrary),"arbitrary MAC enable refused by guard");
  Fake slow=new Fake();run(slow,64);check(slow.get(0x238)==0xc01c80,"full speed no aggregation");
  Fake bad=new Fake();bad.wrongIdentity=true;fail(()->run(bad,512),Mt7601PostBoot.Stage.IDENTITY,false,"wrong ASIC");check(bad.writes==0&&bad.sent==0,"wrong ASIC no output");
  Fake active=new Fake();active.active=true;fail(()->run(active,512),Mt7601PostBoot.Stage.IDENTITY,false,"active MAC refused");
  Fake invalid=new Fake();fail(()->run(invalid,1024),Mt7601PostBoot.Stage.IDENTITY,false,"unknown speed refused");check(invalid.controls==0,"bad speed no I/O");
  Fake shortCmd=new Fake();shortCmd.shortCommand=true;fail(()->run(shortCmd,512),Mt7601PostBoot.Stage.COMMAND_QUEUE,true,"partial queue command");check(shortCmd.sent==1&&shortCmd.arms==0,"no arm after failed command");
  Fake arm=new Fake();arm.failArm=true;fail(()->run(arm,512),Mt7601PostBoot.Stage.COMMAND_QUEUE,true,"response arm failure");
  Fake timeout=new Fake();timeout.missingAck=true;fail(()->run(timeout,512),Mt7601PostBoot.Stage.MAC,true,"MAC batch missing ACK");check(timeout.received==5&&timeout.bbpAddresses.isEmpty(),"no BBP setup after failed MAC table");
  Fake bbp=new Fake();bbp.noBbp=true;fail(()->run(bbp,512),Mt7601PostBoot.Stage.BBP,true,"invalid BBP revision");check(bbp.bbpAddresses.isEmpty(),"no blind BBP writes");
  Fake stop=new Fake();stop.cancel=true;fail(()->run(stop,512),Mt7601PostBoot.Stage.IDENTITY,false,"cancelled");check(stop.controls==0,"cancel no transfers");
  byte[] e=calibration();Mt7601Efuse.Profile profile=Mt7601Efuse.parse(e);
  Fake rf=new Fake();Mt7601PostBoot.Result setup=run(rf,512);rf.allowRf=true;rf.regs.put(0x13b0,0x00200000L);
  Mt7601RfPlan.Plan plan=setup.prepareRfTables(profile,6,0x7ff,true);
  check(rf.rfTrim==20&&rf.rfAddresses.size()==163&&plan.initialTablePairs==163,"EEPROM trim and all RF banks");
  check(rf.rfAddresses.get(0)==0x80000000&&rf.rfAddresses.contains(0x80040000)&&rf.rfAddresses.contains(0x80050000),"RF bank order");
  check(rf.arms==1&&rf.received==10&&rf.cmdSeq.get(rf.cmdSeq.size()-1)==10,"same MCU session sequence through RF tables");
  check(rf.get(0x1004)==0&&rf.get(0x13b0)==0x00200000L,"no MAC enable or channel power write");
  check(plan.channel==6&&plan.frequencyMHz==2437&&Arrays.equals(plan.frequencyRegisters(),new int[]{0xec,0xee,8,0x51}),"channel 6 future frequency plan");
  check(plan.rateOffsets()[0]==-1&&plan.rateOffsets()[1]==2&&plan.temperatureDelta(12)==78,"signed calibration data");
  fail(()->setup.prepareRfTables(profile,6,0x7ff,true),Mt7601PostBoot.Stage.RF_TABLES,false,"RF tables cannot be replayed");
  Fake blocked=new Fake();Mt7601PostBoot.Result prep=run(blocked,512);int before=blocked.writes;
  blocked.regs.put(0x13b0,0x00200000L);
  fail(()->prep.prepareRfTables(profile,6,1,true),Mt7601PostBoot.Stage.RF_TABLES,false,"local restriction before RF output");
  check(blocked.writes==before&&blocked.rfAddresses.isEmpty(),"invalid channel does not write");
  Fake stuck=new Fake();Mt7601PostBoot.Result st=run(stuck,512);stuck.allowRf=true;stuck.stuckRf=true;stuck.regs.put(0x13b0,0x00200000L);
  fail(()->st.prepareRfTables(profile,6,0x7ff,true),Mt7601PostBoot.Stage.RF_TABLES,true,"RF CSR busy timeout");
  check(stuck.rfAddresses.isEmpty(),"no tables after stuck RF CSR");
  Fake noAck=new Fake();Mt7601PostBoot.Result na=run(noAck,512);noAck.allowRf=true;noAck.missingAck=true;noAck.regs.put(0x13b0,0x00200000L);
  fail(()->na.prepareRfTables(profile,6,0x7ff,true),Mt7601PostBoot.Stage.RF_TABLES,true,"RF command timeout");
  check(!noAck.rfAddresses.contains(0x80040000),"later RF bank not sent after failed first table");
  Fake cal=new Fake();Mt7601PostBoot.Result calibrated=run(cal,512);cal.allowRf=true;cal.regs.put(0x13b0,0x00200000L);
  calibrated.prepareRfTables(profile,6,0x7ff,true);cal.regs.put(0x504,0x1010L);cal.regs.put(0x50c,0x2020L);
  Mt7601PostBoot.InitialCalibration initial=calibrated.calibrateOscillator();
  check(initial.rawTemperature==12&&initial.temperatureDelta==78,"signed boot temperature and EEPROM reference");
  check(cal.calibrations.equals(Arrays.asList(1,9))&&cal.rfValues.get(0x400)==0x8a,"R / VCO / TXDCOC sequence");
  check(cal.arms==1&&cal.received==12&&cal.cmdSeq.get(cal.cmdSeq.size()-1)==12,"same MCU session through initial calibration");
  check(cal.get(0x504)==0x1010L&&cal.get(0x50c)==0x2020L&&cal.bbp.get(22)==0,"temperature RF bypass and trigger restored");
  check(cal.get(0x1004)==0,"MAC remains idle");
  fail(calibrated::calibrateOscillator,Mt7601PostBoot.Stage.RF_INITIAL_CALIBRATION,false,"initial calibration not replayable");
  Fake noRf=new Fake();Mt7601PostBoot.Result unprepared=run(noRf,512);
  fail(unprepared::calibrateOscillator,Mt7601PostBoot.Stage.RF_INITIAL_CALIBRATION,false,"RF tables required");
  Fake tempFail=new Fake();Mt7601PostBoot.Result tf=run(tempFail,512);tempFail.allowRf=true;tempFail.regs.put(0x13b0,0x00200000L);
  tf.prepareRfTables(profile,6,0x7ff,true);tempFail.stuckTemp=true;
  fail(tf::calibrateOscillator,Mt7601PostBoot.Stage.RF_INITIAL_CALIBRATION,true,"stuck temperature measurement");
  check(tempFail.calibrations.isEmpty()&&tempFail.tempReads<=102,"no calibration after timeout");
  Fake echo=new Fake();Mt7601PostBoot.Result er=run(echo,512);echo.allowRf=true;echo.regs.put(0x13b0,0x00200000L);
  er.prepareRfTables(profile,6,0x7ff,true);echo.badRfEcho=true;
  fail(er::calibrateOscillator,Mt7601PostBoot.Stage.RF_INITIAL_CALIBRATION,true,"wrong RF response register");
  check(echo.calibrations.equals(Arrays.asList(1)),"no TXDCOC after RF echo mismatch");
  Fake ackFail=new Fake();Mt7601PostBoot.Result af=run(ackFail,512);ackFail.allowRf=true;ackFail.regs.put(0x13b0,0x00200000L);
  af.prepareRfTables(profile,6,0x7ff,true);ackFail.missingAck=true;
  fail(af::calibrateOscillator,Mt7601PostBoot.Stage.RF_INITIAL_CALIBRATION,true,"missing calibration ACK");
  check(ackFail.calibrations.equals(Arrays.asList(1)),"failed calibration never replayed");
  System.out.println("MT7601U post-firmware setup: "+n+" checks passed");
 }
}
