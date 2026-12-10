import com.euy.wifi.core.Mt7601Efuse;
import java.io.IOException;
import java.util.*;

public final class Mt7601EfuseTest {
 static int n;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);n++;System.out.println("PASS "+label);}
 interface Io {void run()throws IOException;}
 static void refuse(Io f,String label){boolean ok=false;try{f.run();}catch(IOException|IllegalArgumentException e){ok=true;}check(ok,label);}
 static byte[] image(){
  byte[] b=new byte[256];b[0]=1;b[1]=0x76;b[2]=3;b[3]=13;b[4]=2;b[9]=5;
  b[0x34]=0x11;b[0x39]=1;b[0x3a]=20;b[0xdb]=(byte)0x83;b[0x46]=5;b[0x47]=-3;
  for(int i=0;i<14;i++)b[0x52+i]=6;
  return b;
 }
 static final class Fake implements Mt7601Efuse.Port {
  byte[] ee=image();
  long ctrl=0x80000000L;
  final List<Integer> addresses=new ArrayList<>(),modes=new ArrayList<>();
  int reads,writes,pauses,low;
  boolean cold,timeout,emptyMap,badAsic,cancel,missing,shortWrite;
  boolean mapErased;
  int selected,mode;
  public int control(int t,int req,int v,int reg,byte[] b,int ms){
   if(ms!=300)throw new AssertionError("timeout");
   if(t==0xc0&&req==7&&v==0&&b.length==4){
    reads++;long val;
    switch(reg){
     case 0:val=badAsic?0x76100001L:0x76010001L;break;
     case 0x1000:val=0x76010500L;break;
     case 0x20:val=cold?0:0xc00000;break;
     case 0x80:val=3;break;
     case 0x24:val=ctrl;break;
     default:
      if(reg<0x28||reg>0x34||(reg&3)!=0)throw new AssertionError("unexpected register");
      int offset=reg-0x28;val=0;
      for(int k=0;k<4;k++){
       int item=mode==1?(mapErased?255:emptyMap?0:1):ee[selected+offset+k]&255;
       val|=(long)item<<(8*k);
      }
    }
    for(int k=0;k<4;k++)b[k]=(byte)(val>>>(8*k));return 4;
   }
   if(t==0x40&&req==2&&b.length==0&&(reg==0x24||reg==0x26)){
    writes++;
    if(shortWrite)return -1;
    if(reg==0x24){low=v;if(((v>>>6)&3)>1)throw new AssertionError("not read mode");return 0;}
    long c=((long)v<<16)|low;
    if((c&0xc0000000L)!=0xc0000000L)throw new AssertionError("missing read kick/selection");
    selected=(int)((c>>>16)&1023);mode=(int)((c>>>6)&3);
    if(mode>1)throw new AssertionError("program mode");
    addresses.add(selected);modes.add(mode);
    ctrl=timeout?c:(c&~0x4000003fL)|(missing&&mode==0?63L:0);
    return 0;
   }
   throw new AssertionError("unexpected USB write");
  }
  public boolean cancelled(){return cancel;}
  public void pause(int ms){if(ms!=1)throw new AssertionError("poll delay");pauses++;}
 }
 public static void main(String[] args)throws Exception{
  Fake f=new Fake();Mt7601Efuse.Profile p=Mt7601Efuse.readPrepared(f);
  check(f.addresses.size()==18&&f.addresses.get(0)==0x1e0&&f.addresses.get(1)==0x1f0,"physical map before logical image");
  check(f.modes.get(0)==1&&f.modes.get(1)==1&&f.modes.subList(2,18).stream().allMatch(x->x==0),"only physical/logical read modes");
  check(f.writes==36&&f.addresses.get(17)==240,"16 logical read blocks");
  check(p.chipId==0x7601&&p.eepromVersion==13&&p.faeVersion==3&&p.validMac,"EEPROM fields");
  check(p.rxPaths==1&&p.txPaths==1&&p.frequencyTrim==17&&p.warnings().isEmpty(),"basic calibration structure");
  check(p.candidateChannels().length==11&&p.candidateChannels()[10]==11,"region intersected with lab channels");
  check(!p.report().contains("02:00:00:00:00:05"),"stored MAC not disclosed");
  int[] channels=p.candidateChannels();channels[0]=99;check(p.candidateChannels()[0]==1,"immutable channel copy");
  byte[] b=image();b[0x39]=2;
  check(Arrays.equals(Mt7601Efuse.parse(b).candidateChannels(),new int[]{10,11}),"restricted EEPROM region");
  b[0x39]=4;check(Mt7601Efuse.parse(b).candidateChannels().length==0,"channel 14 excluded");
  b[0x39]=(byte)255;check(Mt7601Efuse.parse(b).candidateChannels().length==0,"unknown region not defaulted");
  b=image();b[4]=3;b[3]=14;b[0x34]=0x22;b[0x3a]=(byte)255;
  check(!Mt7601Efuse.parse(b).validMac&&Mt7601Efuse.parse(b).warnings().size()>=4,"invalid calibration metadata reported");
  refuse(()->Mt7601Efuse.parse(new byte[255]),"truncated EEPROM");
  Fake cold=new Fake();cold.cold=true;refuse(()->Mt7601Efuse.readPrepared(cold),"cold chip not powered");
  check(cold.writes==0,"cold chip no writes");
  Fake wrong=new Fake();wrong.badAsic=true;refuse(()->Mt7601Efuse.readPrepared(wrong),"wrong ASIC refused");check(wrong.writes==0,"wrong ASIC no writes");
  Fake busy=new Fake();busy.ctrl|=0x40000000L;refuse(()->Mt7601Efuse.readPrepared(busy),"busy controller refused");
  check(busy.writes==0,"busy controller untouched");
  Fake timeout=new Fake();timeout.timeout=true;refuse(()->Mt7601Efuse.readPrepared(timeout),"bounded busy poll");
  check(timeout.pauses==19&&timeout.addresses.size()==1,"no second trigger after timeout");
  Fake empty=new Fake();empty.emptyMap=true;refuse(()->Mt7601Efuse.readPrepared(empty),"empty physical map");
  check(empty.addresses.size()==2,"missing calibration prevents logical read");
  Fake erased=new Fake();erased.mapErased=true;refuse(()->Mt7601Efuse.readPrepared(erased),"erased usage map");
  Fake miss=new Fake();miss.missing=true;p=Mt7601Efuse.readPrepared(miss);
  check(!p.validMac&&!p.warnings().isEmpty(),"unmapped data remains invalid not fabricated");
  Fake stop=new Fake();stop.cancel=true;refuse(()->Mt7601Efuse.readPrepared(stop),"cancellation");check(stop.reads==0&&stop.writes==0,"cancel before transfer");
  Fake cut=new Fake();cut.shortWrite=true;refuse(()->Mt7601Efuse.readPrepared(cut),"short control write");
  check(cut.writes==1&&cut.addresses.isEmpty(),"abort before high-half kick on short write");
  System.out.println("MT7601U eFuse read: "+n+" checks passed");
 }
}
