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
  boolean stuckTemp,badBbpEcho,badRfEcho,allowIq,stuckRxdc,failRxdcAck,failDisable;
  int rxdcStarts,rxdcReads,rxdcStops,rxEnables;
  boolean rxdcInProgress,allowThermal,stuckTssi,allowChannel,badPowerReadback,badStationReadback;
  int tssiRead,tssiPolls;
  int[] tssiSamples={-10,30,-5,5};
  final List<Long> calibrationValues=new ArrayList<>();
  final List<Integer> rfAddresses=new ArrayList<>(),calibrations=new ArrayList<>();
  final Map<Integer,Integer> bbp=new HashMap<>(),rfValues=new HashMap<>();
  Fake(){regs.put(0,0x76010001L);regs.put(0x1000,0x76010500L);regs.put(0x730,1L);regs.put(0x80,3L);regs.put(0x20,0xc00000L);regs.put(0x1114,0x1f0000L);}
  long get(int r){return regs.getOrDefault(r,0L);}
  public int control(int t,int q,int v,int i,byte[] b,int ms){
   controls++;
   if(ms!=300)throw new AssertionError("timeout");
   if(t==0xc0&&q==7&&v==0&&b.length==4){le(b,0,wrongIdentity&&i==0?0x76100001L:active&&i==0x1004?4:badPowerReadback&&i==0x1324?get(i)^1:badStationReadback&&i==0x1010&&get(i)!=0?get(i)^1:get(i));return 4;}
   if(t==0x40&&q==2&&b.length==0){
    writes++;int base=i&~3,shift=(i&2)*8;
    long val=(get(base)&~(65535L<<shift))|((long)v<<shift);
    if(base==0x1004&&i==base&&v==0&&failDisable&&get(base)==8)return -1;
    regs.put(base,val);
    if(base==0x1004&&(val&4)!=0)throw new AssertionError("MAC TX forbidden");
    if(base==0x1004&&i==base&&v==8){if(!allowIq)throw new AssertionError("unexpected RX enable");rxEnables++;}
    if((i&2)!=0&&base==0x101c&&(val&0x20000)!=0){
     int offset=(int)((val>>>8)&255);
     if((val&0x10000)!=0){
      int data=offset==0?(noBbp?0:0x12):bbp.getOrDefault(offset,0);
      if(offset==47){tempReads++;if(stuckTemp)data|=0x10;if(allowThermal&&stuckTssi&&(data&0x10)!=0)tssiPolls++;}
      if(offset==49){data=sample&255;if(allowThermal){if(tssiRead>=4)throw new AssertionError("extra TSSI sample");data=tssiSamples[tssiRead++]&255;}}
      if(offset==159&&rxdcInProgress&&bbp.getOrDefault(158,0)==0x8c){rxdcReads++;data=stuckRxdc?0x4c:0x0c;}
      regs.put(base,((long)(badBbpEcho&&offset!=0?offset^1:offset)<<8)|data);
     }else{
      bbp.put(offset,(int)(val&255));
      if(offset==22&&(val&255)==0x40&&!stuckTemp)bbp.put(47,bbp.getOrDefault(47,0)&~0x10);
      if(allowThermal&&((offset==22&&(val&255)==0x40)||(offset==244&&(val&255)==0x31))){if(stuckTssi)bbp.put(47,0x50);else bbp.put(47,0x40);}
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
    if(base==0x1004&&(val&12)!=0&&(!allowIq||val!=8))throw new AssertionError("Unexpected MAC enable");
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
   long id=len>=8?u32(b,4):0,value=len>=8?u32(b,8):0;
   boolean cal=cmd==31&&len==8&&(((id==1||id==9)&&value==0)||
     (allowIq&&((id==6&&(value<=1||(allowChannel&&(value==0x10000||value==0x10001))))||((id==4||id==5||id==8)&&value==0)||id==7)));
   boolean dc=allowIq&&cmd==12&&((len==32&&u32(b,4)==0x4000009eL&&u32(b,8)==0x8d&&u32(b,12)==0x4000009fL&&u32(b,16)==0xfc&&u32(b,20)==0x4000009eL&&u32(b,24)==0x8c&&u32(b,28)==0x4000009fL&&u32(b,32)==0x4c)||
      (len==16&&u32(b,4)==0x4000009eL&&u32(b,8)==0x8d&&u32(b,12)==0x4000009fL&&u32(b,16)==0xe0));
   boolean therm=allowThermal&&cmd==12&&len>=8&&u32(b,4)>=0x40000000L&&u32(b,4)<=0x400000ffL;
   if(!Mt7601PostBoot.permitsCommand(cmd,Arrays.copyOfRange(b,4,4+len))&&!(allowRf&&(rf||cal||dc||therm)))throw new AssertionError("bench command guard rejected pinned setup");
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
    if(dc){
     if(len==32){if(get(0x1004)!=8)throw new AssertionError("RXDC requires RX only");rxdcStarts++;rxdcInProgress=true;}
     else{if(get(0x1004)!=0)throw new AssertionError("RXDC cleanup requires idle MAC");rxdcStops++;rxdcInProgress=false;}
    }
   }else if(cal){calibrations.add((int)id);calibrationValues.add(value);}
   else if(cmd==8){
    int addr=(int)u32(b,4);for(int i=8;i<4+len;i+=4){mem.put(addr+i-8,u32(b,i));regs.put(addr+i-8-0x410000,u32(b,i));}
   }else throw new AssertionError("unexpected MCU command");
   return b.length;
  }
  public byte[] receive(int ms){
   if(ms!=300||seq==0||arms!=1)throw new AssertionError("unexpected ACK");
   received++;if(missingAck||(failRxdcAck&&rxdcInProgress))return null;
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
  e[0xe3]=3;e[0xe7]=4;e[0xef]=5;
  Arrays.fill(e,0x52,0x52+14,(byte)6);e[0xde]=0x3f;e[0xdf]=2;
  return e;
 }
 static Mt7601PostBoot.Result readyIq(Fake f,Mt7601Efuse.Profile p)throws IOException{
  Mt7601PostBoot.Result result=run(f,512);f.allowRf=true;f.regs.put(0x13b0,0x00200000L);
  result.prepareRfTables(p,6,0x7ff,true);result.calibrateOscillator();f.allowIq=true;return result;
 }
 static Mt7601PostBoot.Result readyStation(Fake f,Mt7601Efuse.Profile p)throws IOException{
  Mt7601PostBoot.Result result=readyIq(f,p);result.calibrateIq();f.allowThermal=true;
  result.calibrateThermal();f.allowChannel=true;result.tuneChannel();return result;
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
  cal.allowIq=true;
  Mt7601PostBoot.IqCalibration iq=calibrated.calibrateIq();
  check(iq.rxdcPasses==2&&iq.mcuCalibrations==6&&iq.temperatureDelta==78,"second calibration stage completed");
  check(cal.calibrations.equals(Arrays.asList(1,9,6,6,4,5,8,7))&&cal.calibrationValues.equals(Arrays.asList(0L,0L,1L,0L,0L,0L,0L,78L)),"pinned BW/LOFT/TXIQ/RXIQ/DPD order");
  check(cal.rxdcStarts==2&&cal.rxdcStops==2&&cal.rxEnables==2&&cal.rxdcReads==2&&cal.get(0x1004)==0,"RXDC RX-only and disabled after both passes");
  check(cal.arms==1&&cal.received==22&&cal.cmdSeq.get(cal.cmdSeq.size()-1)==7,"MCU sequence wraps across calibration");
  fail(calibrated::calibrateIq,Mt7601PostBoot.Stage.RF_IQ_CALIBRATION,false,"IQ calibration cannot replay");
  fail(unprepared::calibrateIq,Mt7601PostBoot.Stage.RF_IQ_CALIBRATION,false,"initial calibration required");
  Fake dcTimeout=new Fake();Mt7601PostBoot.Result dc=readyIq(dcTimeout,profile);dcTimeout.stuckRxdc=true;
  fail(dc::calibrateIq,Mt7601PostBoot.Stage.RF_IQ_CALIBRATION,true,"RXDC timeout");
  check(dcTimeout.rxdcReads==20&&dcTimeout.get(0x1004)==0&&dcTimeout.calibrations.size()==2,"bounded RXDC poll disables RX and aborts later calibration");
  Fake dcAck=new Fake();Mt7601PostBoot.Result da=readyIq(dcAck,profile);dcAck.failRxdcAck=true;
  fail(da::calibrateIq,Mt7601PostBoot.Stage.RF_IQ_CALIBRATION,true,"RXDC intro ACK timeout");
  check(dcAck.get(0x1004)==0&&dcAck.calibrations.size()==2&&dcAck.rxdcStarts==1,"MCU failure attempts MAC disable");
  Fake disable=new Fake();Mt7601PostBoot.Result dis=readyIq(disable,profile);disable.failDisable=true;
  fail(dis::calibrateIq,Mt7601PostBoot.Stage.RF_IQ_CALIBRATION,true,"RX disable failure aborts entire stage");
  check(disable.rxdcStops==0&&disable.calibrations.size()==2,"uncertain RX disable prevents further commands");
  byte[] signed=calibration();signed[0xd1]=20;Fake cold=new Fake();cold.sample=10;
  Mt7601PostBoot.Result co=readyIq(cold,Mt7601Efuse.parse(signed));co.calibrateIq();
  check(cold.calibrationValues.get(cold.calibrationValues.size()-1)==(0xffffffffL&-390),"negative DPD temperature encoded as signed 32-bit");
  cal.allowThermal=true;
  Mt7601PostBoot.ThermalCalibration normal=calibrated.calibrateThermal();
  check(normal.mode==Mt7601Thermal.Mode.NORMAL&&!normal.pllProtected&&normal.tssi==null,"normal thermal mode without TSSI feedback");
  check(cal.tssiRead==0&&cal.bbp.get(75)==0x60&&cal.bbp.get(69)==0x12,"normal 20MHz table, no TSSI on disabled board");
  fail(calibrated::calibrateThermal,Mt7601PostBoot.Stage.RF_THERMAL,false,"thermal stage cannot replay");
  fail(unprepared::calibrateThermal,Mt7601PostBoot.Stage.RF_THERMAL,false,"thermal requires IQ calibration");
  byte[] te=calibration();te[0x37]=0x20;te[0x6e]=2;te[0xd0]=10;
  Mt7601Efuse.Profile tp=Mt7601Efuse.parse(te);
  Fake ts=new Fake();Mt7601PostBoot.Result tr=readyIq(ts,tp);tr.calibrateIq();ts.allowThermal=true;
  ts.regs.put(0x504,0x1110L);ts.regs.put(0x50c,0x2220L);ts.regs.put(0x13b4,0x100L);
  ts.bbp.put(21,0);ts.bbp.put(22,0);ts.bbp.put(244,0);
  int vga=ts.rfValues.getOrDefault((5<<14)|(3<<8),0),mix=ts.rfValues.getOrDefault((4<<14)|(39<<8),0);
  Mt7601PostBoot.ThermalCalibration t=tr.calibrateThermal();
  check(ts.tssiRead==4&&t.tssi!=null&&t.tssi.baseline==-10&&t.tssi.highBaseline==-5&&t.tssi.highOffsetDb==0,"four signed TSSI samples and gain difference");
  check(ts.get(0x13b4)==(0x100L|(t.tssi.initialOffset&63)),"only ALC compensation bits changed");
  check(ts.get(0x504)==0x1110L&&ts.get(0x50c)==0x2220L&&ts.rfValues.get((5<<14)|(3<<8))==vga&&ts.rfValues.get((4<<14)|(39<<8))==mix,"TSSI RF settings restored");
  check(ts.bbp.get(22)==0&&ts.bbp.get(244)==0&&ts.get(0x1004)==0,"TSSI triggers cleared and MAC idle");
  Fake timeoutTssi=new Fake();Mt7601PostBoot.Result tt=readyIq(timeoutTssi,tp);tt.calibrateIq();timeoutTssi.allowThermal=true;timeoutTssi.stuckTssi=true;
  timeoutTssi.bbp.put(21,0);timeoutTssi.bbp.put(22,0);timeoutTssi.bbp.put(244,0);
  fail(tt::calibrateThermal,Mt7601PostBoot.Stage.RF_THERMAL,true,"TSSI bounded timeout");
  check(timeoutTssi.tssiRead==0&&timeoutTssi.tssiPolls==20&&timeoutTssi.bbp.get(22)==0&&timeoutTssi.get(0x13b4)==0,"timeout restores trigger and skips compensation");
  Fake invalidTssi=new Fake();Mt7601PostBoot.Result it=readyIq(invalidTssi,tp);it.calibrateIq();invalidTssi.allowThermal=true;invalidTssi.tssiSamples=new int[]{10,10,-5,5};
  invalidTssi.bbp.put(21,0);invalidTssi.bbp.put(22,0);invalidTssi.bbp.put(244,0);
  fail(it::calibrateThermal,Mt7601PostBoot.Stage.RF_THERMAL,true,"zero TSSI difference rejected");
  check(invalidTssi.get(0x13b4)==0&&invalidTssi.bbp.get(22)==0,"invalid sample no fabricated compensation");
  cold.allowThermal=true;
  Mt7601PostBoot.ThermalCalibration low=co.calibrateThermal();
  check(low.mode==Mt7601Thermal.Mode.LOW&&low.pllProtected&&cold.bbp.get(75)==0x5e&&cold.rfValues.get((4<<14)|(4<<8))==6,"cold mode and PLL protection");
  check(Mt7601Thermal.mode(351,true)==Mt7601Thermal.Mode.HIGH&&Mt7601Thermal.mode(350,true)==Mt7601Thermal.Mode.NORMAL&&Mt7601Thermal.mode(-250,true)==Mt7601Thermal.Mode.LOW,"initial temperature thresholds");
  check(Mt7601Thermal.pllProtection(50,true)&&!Mt7601Thermal.pllProtection(51,true)&&!Mt7601Thermal.pllProtection(-50,false)&&Mt7601Thermal.pllProtection(-51,false),"PLL hysteresis boundaries");
  check(!Mt7601Thermal.recalibrateDpd(450,0)&&Mt7601Thermal.recalibrateDpd(-451,0),"DPD recalibration threshold");
  // Golden values from the pinned integer approximation (not ideal log10).
  int[] linear={1,2,3,10,40,255,65535},db={3,195,305,638,1023,1543,3087};
  for(int i=0;i<linear.length;i++)check(Mt7601Thermal.linearToDb(linear[i])==db[i],"fixed-point logarithm reference "+linear[i]);
  cal.allowChannel=true;cal.bbp.put(3,0x20);cal.bbp.put(4,0x38);cal.regs.put(0x132c,5L);
  Mt7601PostBoot.ChannelCalibration ch=calibrated.tuneChannel();
  check(ch.channel==6&&ch.frequencyMHz==2437&&ch.agc==46,"channel 6 and default AGC");
  check(cal.rfValues.get(17<<8)==0xec&&cal.rfValues.get(18<<8)==0xee&&cal.rfValues.get(19<<8)==8&&cal.rfValues.get(20<<8)==0x51,"frequency readback");
  check(cal.get(0x13b0)==0x00200006L&&cal.get(0x132c)==4&&(cal.bbp.get(3)&0x20)==0&&(cal.bbp.get(4)&0x38)==0,"20MHz and bounded ALC");
  check(cal.bbp.get(62)==50&&cal.bbp.get(63)==50&&cal.bbp.get(64)==50&&cal.bbp.get(66)==46,"EEPROM gain and AGC");
  check(cal.get(0x1314)==0x0000023fL&&cal.get(0x1318)==0x00000300L&&cal.get(0x131c)==0x00000400L&&cal.get(0x1324)==0x00000500L,"all five power words");
  check(cal.get(0x13d4)==0x00040003L&&cal.get(0x13dc)==5L,"extended power register derivation");
  check(cal.calibrationValues.subList(cal.calibrationValues.size()-2,cal.calibrationValues.size()).equals(Arrays.asList(0x10001L,0x10000L))&&cal.get(0x1004)==0,"bandwidth selection and idle MAC");
  fail(calibrated::tuneChannel,Mt7601PostBoot.Stage.RF_CHANNEL,false,"channel cannot be replayed");
  fail(unprepared::tuneChannel,Mt7601PostBoot.Stage.RF_CHANNEL,false,"thermal prerequisite");
  Fake limit=new Fake();Mt7601PostBoot.Result lim=readyIq(limit,profile);lim.calibrateIq();limit.allowThermal=true;lim.calibrateThermal();limit.allowChannel=true;limit.regs.put(0x13b0,0x00100000L);
  int beforeTune=limit.writes;
  fail(lim::tuneChannel,Mt7601PostBoot.Stage.RF_CHANNEL,false,"changed ALC limit refused");
  check(limit.writes==beforeTune,"changed ALC makes no writes");
  Fake tuneFail=new Fake();Mt7601PostBoot.Result tune=readyIq(tuneFail,profile);tune.calibrateIq();tuneFail.allowThermal=true;tune.calibrateThermal();tuneFail.allowChannel=true;tuneFail.missingAck=true;
  fail(tune::tuneChannel,Mt7601PostBoot.Stage.RF_CHANNEL,true,"channel frequency batch ACK failure");
  check(tuneFail.get(0x13b0)==0x00200000L&&tuneFail.calibrations.size()==8,"no power or bandwidth update after failed frequency command");
  Fake badRead=new Fake();Mt7601PostBoot.Result br=readyIq(badRead,profile);br.calibrateIq();badRead.allowThermal=true;br.calibrateThermal();badRead.allowChannel=true;badRead.badPowerReadback=true;
  fail(br::tuneChannel,Mt7601PostBoot.Stage.RF_CHANNEL,true,"power readback mismatch aborts");
  byte[] extra=calibration();extra[0xf0]=(byte)255;
  try{Mt7601RfPlan.create(Mt7601Efuse.parse(extra),6,0x7ff,true,0x00200000L);throw new AssertionError("erased rate byte accepted");}
  catch(IOException erasedRateException){check(erasedRateException.getMessage().contains("Additional rate"),"unknown extra EEPROM rate slot refused");}
  byte[] own={2,1,2,3,4,5},ap={2,6,7,8,9,10};
  long oldOwn=cal.get(0x1008),oldHigh=cal.get(0x100c),oldFilter=cal.get(0x1400);
  cal.regs.put(0x106c,0xffffffffL);
  Mt7601PostBoot.StationIdentity si=calibrated.prepareStation(own,ap);
  check(si.channel==6&&si.wcid==1&&Arrays.equals(si.own(),own)&&Arrays.equals(si.bssid(),ap),"selected station identity");
  check(cal.get(0x1008)==0x03020102L&&cal.get(0x100c)==0xff0504L,"station MAC and mask");
  check(cal.get(0x1010)==0x08070602L&&cal.get(0x1014)==0x0a09L,"selected BSSID");
  check(cal.get(0x1808)==0x08070602L&&cal.get(0x180c)==0x0a09L&&cal.get(0xa804)==0,"single WCID with no cipher");
  check(cal.get(0x106c)==0xfffffffdL&&cal.get(0x1400)==0x17f9f&&cal.get(0x1004)==0,"station RX filter and idle MAC");
  byte[] copy=si.own();copy[0]=0;check(si.own()[0]==2,"immutable station identity");
  fail(()->calibrated.prepareStation(own,ap),Mt7601PostBoot.Stage.STATION_IDENTITY,false,"no identity rearm");
  calibrated.clearPreparedStation();
  check(cal.get(0x1008)==oldOwn&&cal.get(0x100c)==oldHigh&&cal.get(0x1400)==oldFilter&&cal.get(0x106c)==0xffffffffL&&cal.get(0x1808)==0xffffffffL&&cal.get(0xa804)==1,"restore saved idle state");
  fail(calibrated::clearPreparedStation,Mt7601PostBoot.Stage.STATION_CLEAR,false,"no repeated restore");
  fail(()->unprepared.prepareStation(own,ap),Mt7601PostBoot.Stage.STATION_IDENTITY,false,"tuned channel required");
  Fake badAddr=new Fake();Mt7601PostBoot.Result ba=readyStation(badAddr,profile);int addrWrites=badAddr.writes;
  fail(()->ba.prepareStation(own,new byte[]{1,0,0,0,0,0}),Mt7601PostBoot.Stage.STATION_IDENTITY,false,"multicast BSSID refused");
  check(badAddr.writes==addrWrites,"invalid address no writes");
  Fake cipher=new Fake();Mt7601PostBoot.Result ci=readyStation(cipher,profile);cipher.regs.put(0xa808,4L);
  int cipherWrites=cipher.writes;
  fail(()->ci.prepareStation(own,ap),Mt7601PostBoot.Stage.STATION_IDENTITY,false,"nonempty cipher mode refused");
  check(cipher.writes==cipherWrites,"cipher mismatch no identity writes");
  Fake mismatch=new Fake();Mt7601PostBoot.Result mi=readyStation(mismatch,profile);mismatch.badStationReadback=true;mismatch.regs.put(0x1010,0L);
  fail(()->mi.prepareStation(own,ap),Mt7601PostBoot.Stage.STATION_IDENTITY,true,"station readback failure");
  fail(mi::clearPreparedStation,Mt7601PostBoot.Stage.STATION_CLEAR,false,"uncertain station cannot blindly restore");
  check(mismatch.get(0x1004)==0,"MAC idle despite failed readback");
  System.out.println("MT7601U post-firmware setup: "+n+" checks passed");
 }
}
