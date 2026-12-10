import com.euy.wifi.core.*;
import java.io.IOException;
import java.util.Arrays;
public final class Mt7601RfPlanTest {
 static int n;
 static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);n++;System.out.println("PASS "+msg);}
 static byte[] ee(){byte[] b=new byte[256];b[0]=1;b[1]=0x76;b[3]=13;b[4]=2;b[9]=5;b[0x34]=0x11;b[0x39]=1;b[0x3a]=20;b[0x44]=6;b[0xd1]=10;Arrays.fill(b,0x52,0x60,(byte)6);return b;}
 static Mt7601RfPlan.Plan make(byte[] b,int ch,int mask,boolean xtal,long limit)throws IOException{return Mt7601RfPlan.create(Mt7601Efuse.parse(b),ch,mask,xtal,limit);}
 interface Call{void run()throws IOException;}
 static void refused(Call c,String msg){try{c.run();throw new AssertionError(msg);}catch(IOException e){check(true,msg);}}
 public static void main(String[] args)throws Exception{
  byte[] b=ee();Mt7601RfPlan.Plan p=make(b,11,0x7ff,true,0x00200000);
  check(p.frequencyMHz==2462&&p.channelPowerIndex==6&&p.lnaGain==6,"channel 11 preflight");
  check(Arrays.equals(p.frequencyRegisters(),new int[]{0x46,0x44,8,0x52}),"pinned channel 11 frequency values");
  byte[] e=ee();e[0x39]=2;
  refused(()->make(e,6,0x7ff,true,0x00200000),"EEPROM excludes channel");
  refused(()->make(b,12,0x7ff,true,0x00200000),"no channel 12/13/14");
  refused(()->make(b,6,1,true,0x00200000),"explicit local restriction");
  refused(()->make(b,6,0x7ff,false,0x00200000),"unverified oscillator");
  refused(()->make(b,6,0x7ff,true,0),"hardware limit missing");
  refused(()->make(b,6,0x7ff,true,0xffffffffL),"all-ones ALC invalid");
  refused(()->make(b,6,0x7ff,true,0x00050000),"channel power above bound");
  byte[] missing=ee();missing[0xde]=(byte)255;
  refused(()->make(missing,6,0x7ff,true,0x00200000),"missing per-rate calibration");
  byte[] high=ee();high[0xde]=31;
  refused(()->make(high,6,0x7ff,true,0x00200000),"positive rate offset exceeds limit");
  byte[] temp=ee();temp[0xd1]=(byte)255;
  refused(()->make(temp,6,0x7ff,true,0x00200000),"missing reference temperature");
  byte[] tssi=ee();tssi[0x37]=0x20;tssi[0xd0]=10;tssi[0x6e]=2;
  check(make(tssi,6,0x7ff,true,0x00200000).channelPowerIndex==10,"TSSI target used instead of per-channel raw");
  tssi[0x6e]=0;refused(()->make(tssi,6,0x7ff,true,0x00200000),"invalid TSSI slope");
  int[] freq=p.frequencyRegisters();freq[0]=0;check(p.frequencyRegisters()[0]==0x46,"immutable frequency data");
  int[] offsets=p.rateOffsets();offsets[0]=31;check(p.rateOffsets()[0]==0,"immutable rate data");
  System.out.println("MT7601U RF plan: "+n+" checks passed");
 }
}
