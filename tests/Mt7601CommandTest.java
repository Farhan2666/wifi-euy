import com.euy.wifi.core.Mt7601Mcu;
import java.io.IOException;
import java.util.*;

public final class Mt7601CommandTest {
 static int count;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);count++;System.out.println("PASS "+label);}
 interface Io {void run()throws IOException;}
 static void reject(Io i,String label){boolean refused=false;try{i.run();}catch(IOException|IllegalArgumentException e){refused=true;}check(refused,label);}
 static byte[] ack(int seq,int event,boolean unsolicited){
  int v=0x40000000|(seq<<16)|(event<<20)|(unsolicited?0x8000:0);
  return new byte[]{(byte)v,(byte)(v>>>8),(byte)(v>>>16),(byte)(v>>>24)};
 }
 static final class Fake implements Mt7601Mcu.CommandPort{
  int sent,received,seq;
  boolean cancel,shortSend,autoAck,failRead,cancelAfterSend;
  final Deque<byte[]> replies=new ArrayDeque<>();
  public int send(byte[] b,int timeout){
   if(timeout!=500||b.length<8)throw new AssertionError("bad send");
   sent++;seq=b[2]&15;if(cancelAfterSend)cancel=true;
   return shortSend?b.length-1:b.length;
  }
  public byte[] receive(int timeout)throws IOException{
   if(timeout!=300)throw new AssertionError("bad receive timeout");received++;
   if(failRead)throw new IOException("simulated read failure");
   if(!replies.isEmpty())return replies.removeFirst();
   return autoAck?ack(seq,0,false):null;
  }
  public boolean cancelled(){return cancel;}
 }
 public static void main(String[] args)throws Exception{
  byte[] data={1,0,0,0,1,0,0,0};
  Fake f=new Fake();f.replies.add(ack(2,0,false));f.replies.add(ack(1,0,true));f.replies.add(ack(1,0,false));
  Mt7601Mcu.CommandSession session=new Mt7601Mcu.CommandSession(f);session.execute(1,data);
  check(f.sent==1&&f.received==3&&!session.failed(),"ignore wrong sequence and unsolicited event");
  f.autoAck=true;for(int i=0;i<15;i++)session.execute(1,data);
  check(f.seq==1&&f.sent==16&&!session.failed(),"serialized command sequence wraps");
  Fake timeout=new Fake();Mt7601Mcu.CommandSession t=new Mt7601Mcu.CommandSession(timeout);
  reject(()->t.execute(1,data),"five receive attempts then timeout");
  check(timeout.sent==1&&timeout.received==5&&t.failed(),"timeout poisons channel without resend");
  reject(()->t.execute(1,data),"poisoned channel rejects later command");
  check(timeout.sent==1,"poisoned channel performs no USB send");
  Fake err=new Fake();err.replies.add(ack(1,1,false));Mt7601Mcu.CommandSession e=new Mt7601Mcu.CommandSession(err);
  reject(()->e.execute(1,data),"MCU error terminates command");check(err.received==1&&err.sent==1&&e.failed(),"error never resends");
  Fake retry=new Fake();retry.replies.add(ack(1,2,false));Mt7601Mcu.CommandSession rr=new Mt7601Mcu.CommandSession(retry);
  reject(()->rr.execute(1,data),"MCU retry status not blindly replayed");check(retry.sent==1&&rr.failed(),"retry status poisons session");
  Fake cut=new Fake();cut.shortSend=true;Mt7601Mcu.CommandSession c=new Mt7601Mcu.CommandSession(cut);
  reject(()->c.execute(1,data),"short command send");check(cut.received==0&&c.failed(),"short send does not await acknowledgement");
  Fake stop=new Fake();stop.cancelAfterSend=true;Mt7601Mcu.CommandSession st=new Mt7601Mcu.CommandSession(stop);
  reject(()->st.execute(1,data),"cancel during send");check(stop.received==0&&st.failed(),"cancel blocks read");
  Fake invalid=new Fake();invalid.autoAck=true;Mt7601Mcu.CommandSession iv=new Mt7601Mcu.CommandSession(invalid);
  reject(()->iv.execute(128,data),"invalid command validation");check(!iv.failed()&&invalid.sent==0,"invalid input does not poison or touch USB");
  iv.execute(1,data);check(invalid.seq==1,"invalid command consumes no sequence");
  Fake io=new Fake();io.failRead=true;Mt7601Mcu.CommandSession ios=new Mt7601Mcu.CommandSession(io);
  reject(()->ios.execute(1,data),"USB response failure");check(io.sent==1&&ios.failed(),"response I/O failure poisons session");
  System.out.println("MT7601U command transactions: "+count+" checks passed");
 }
}
