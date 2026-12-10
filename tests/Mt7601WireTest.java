import com.euy.wifi.core.Mt7601Wire;
import java.util.Arrays;
public final class Mt7601WireTest {
 static int n;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);n++;System.out.println("PASS "+label);}
 static void fails(Runnable r,String label){boolean refused=false;try{r.run();}catch(IllegalArgumentException e){refused=true;}check(refused,label);}
 static void le16(byte[] b,int i,int v){b[i]=(byte)v;b[i+1]=(byte)(v>>>8);}
 static void le32(byte[] b,int i,int v){le16(b,i,v);le16(b,i+2,v>>>16);}
 static byte[] frame(int id,int ch){byte[] f=new byte[49];f[0]=(byte)0x80;f[16]=2;f[21]=(byte)id;f[34]=16;
  byte[] ie={0,4,'H','o','m','e',3,1,(byte)ch,48,2,1,0};System.arraycopy(ie,0,f,36,ie.length);return f;}
 static byte[] seg(byte[] f,int flags,int type,boolean pad){
  int dma=(28+f.length+(pad?2:0)+3)&~3;byte[] b=new byte[dma+8];le16(b,0,dma);
  le32(b,4,flags|(pad?1<<14:0));le32(b,8,f.length<<16);le32(b,b.length-4,type<<30);
  if(pad){System.arraycopy(f,0,b,32,24);System.arraycopy(f,24,b,58,f.length-24);}
  else System.arraycopy(f,0,b,32,f.length);
  return b;
 }
 static byte[] join(byte[]... parts){int size=0;for(byte[] b:parts)size+=b.length;byte[] out=new byte[size];int off=0;
  for(byte[] b:parts){System.arraycopy(b,0,out,off,b.length);off+=b.length;}return out;}
 public static void main(String[] args){
  byte[] fw=new byte[32+80+16];le32(fw,0,80);le32(fw,4,16);le16(fw,8,7);le16(fw,10,0x1234);
  Mt7601Wire.FirmwareLayout l=Mt7601Wire.firmware(fw);
  check(l.ivbOffset==32&&l.ilmOffset==96&&l.ilmLength==16&&l.dlmOffset==112&&l.dlmLength==16&&l.firmwareVersion==0x1234,"firmware section boundaries");
  fails(()->Mt7601Wire.firmware(Arrays.copyOf(fw,fw.length-1)),"truncated firmware");
  byte[] overflow=fw.clone();le32(overflow,0,-1);fails(()->Mt7601Wire.firmware(overflow),"unsigned length overflow");
  byte[] noIlm=fw.clone();le32(noIlm,0,64);le32(noIlm,4,32);fails(()->Mt7601Wire.firmware(noIlm),"IVB-only image refused");
  int[] endpoints={0x84,0x81,2,1,3,4,5,6};Mt7601Wire.Pipes pipes=Mt7601Wire.pipes(endpoints);
  check(pipes.packetIn==0x84&&pipes.commandIn==0x81&&pipes.outputAddresses()[0]==2,"preserve descriptor order");
  fails(()->Mt7601Wire.pipes(new int[]{0x81,0x82,1,2,3,4,5,5}),"duplicate endpoint");
  fails(()->Mt7601Wire.pipes(new int[]{0x81,1,2,3,4,5,6,7}),"wrong direction counts");
  byte[] a=seg(frame(1,6),0,0,false),b=seg(frame(2,11),0,0,true);
  Mt7601Wire.RxResult rx=Mt7601Wire.decodeBeacons(join(a,b,new byte[4]));
  check(rx.segments==2&&rx.rejected==0&&rx.catalog.networks.size()==2,"aggregate and L2 padding");
  check(rx.catalog.networks.get(1).channel==11,"advertised channel after padding");
  rx=Mt7601Wire.decodeBeacons(join(a,seg(frame(2,11),1<<8,0,false),seg(frame(3,1),0,1,false),seg(frame(4,1),1<<16,0,false)));
  check(rx.segments==4&&rx.rejected==3&&rx.catalog.networks.size()==1,"CRC/MCU/decrypted frames refused");
  byte[] data=frame(3,6);data[0]=8;
  check(Mt7601Wire.decodeBeacons(seg(data,0,0,false)).catalog.networks.isEmpty(),"non-management data ignored");
  byte[] bad=a.clone();le32(bad,8,4095<<16);
  check(Mt7601Wire.decodeBeacons(bad).rejected==1,"MPDU overrun rejected");
  fails(()->Mt7601Wire.decodeBeacons(Arrays.copyOf(a,a.length-1)),"truncated segment");
  byte[] unaligned=a.clone();le16(unaligned,0,41);fails(()->Mt7601Wire.decodeBeacons(unaligned),"unaligned DMA length");
  byte[] conflict=join(a,seg(frame(1,11),0,0,false));
  check(Mt7601Wire.decodeBeacons(conflict).catalog.ambiguous==1,"conflicting beacon channel rejected by existing catalog");
  check(Mt7601Wire.decodeBeacons(new byte[0]).catalog.networks.isEmpty(),"empty RX is not evidence");
  System.out.println("MT7601U transport format: "+n+" checks passed");
 }
}
