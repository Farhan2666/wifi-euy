package com.euy.wifi;

import android.app.*;
import android.content.*;
import android.hardware.usb.*;
import android.net.VpnService;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import com.euy.wifi.core.ReconnectPolicy;
import android.os.*;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Short, opt-in IPv4-only experiment. Optional VPN-bound HTTPS test; no tunnel server. */
public final class UsbVpnLab extends VpnService {
 private static final String START="com.euy.wifi.VPN_LAB_START",STOP="com.euy.wifi.VPN_LAB_STOP",CHANNEL="usb_wifi_lab";
 private static final int ID=251;
 private static final AtomicReference<Request> PENDING=new AtomicReference<>();
 private static final AtomicBoolean RUNNING=new AtomicBoolean();
 private static volatile String message="VPN lab belum dijalankan.";
 private static volatile String lastReport="";
 private final Handler main=new Handler(Looper.getMainLooper());
 // Completion posts use a separate handler: stopLab removes only its watchdog.
 private final Handler completion=new Handler(Looper.getMainLooper());
 private volatile boolean cancelled;
 private ParcelFileDescriptor tun;
 private final byte[] readBuffer=new byte[2048];
 private UsbManager manager;
 private Request request;
 private long nextCheck;
 private volatile long tunDeadline;
 private int retries;
 private boolean retryable;
 private final AtomicLong tunTx=new AtomicLong(),tunRx=new AtomicLong();
 private HttpsLab https;
 private volatile String httpsResult="HTTPS: tidak diminta.";
 private static volatile String liveEvidence="";
 static final class Request {
  final String device;final int vid,pid,deviceId,channel;final boolean checkHttps,extended,recover;final byte[] ssid,bssid,password;
  Request(UsbDevice d,int c,byte[] s,byte[] b,byte[] p,boolean check,boolean longer,boolean recovery){checkHttps=check;extended=longer;recover=longer&&recovery;deviceId=d.getDeviceId();device=d.getDeviceName();vid=d.getVendorId();pid=d.getProductId();channel=c;ssid=s;bssid=b;password=p;}
  void wipe(){Arrays.fill(password,(byte)0);}
 }
 static boolean active(){return RUNNING.get()||PENDING.get()!=null;}
 static String status(){return message;}
 static String report(){return lastReport;}
 static String evidence(){return liveEvidence;}
 static boolean launch(Context context,Request r){
  if(!NativeRadio.available()||RUNNING.get()||!PENDING.compareAndSet(null,r)){r.wipe();return false;}
  message="Memulai VPN lab melalui USB…";lastReport="";liveEvidence="";
  try{
   Intent i=new Intent(context,UsbVpnLab.class).setAction(START);
   if(Build.VERSION.SDK_INT>=26)context.startForegroundService(i);else context.startService(i);
   new Handler(Looper.getMainLooper()).postDelayed(()->{if(PENDING.compareAndSet(r,null)){r.wipe();message="Permintaan VPN kedaluwarsa.";context.getApplicationContext().stopService(new Intent(context.getApplicationContext(),UsbVpnLab.class));}},10000);
   return true;
  }catch(RuntimeException e){if(PENDING.compareAndSet(r,null))r.wipe();message="Tidak dapat memulai VPN.";return false;}
 }
 static void cancel(Context c){
  Request p=PENDING.getAndSet(null);if(p!=null)p.wipe();
  c.stopService(new Intent(c,UsbVpnLab.class));
 }
 @Override public int onStartCommand(Intent i,int flags,int startId){
  if(i==null||STOP.equals(i.getAction())){stopLab();return START_NOT_STICKY;}
  if(!START.equals(i.getAction())){stopLab();return START_NOT_STICKY;}
  Request p=PENDING.getAndSet(null);
  if(p==null){if(!RUNNING.get())stopLab();return START_NOT_STICKY;}
  if(!RUNNING.compareAndSet(false,true)){p.wipe();return START_NOT_STICKY;}
  request=p;manager=(UsbManager)getSystemService(USB_SERVICE);
  try{
   UsbDevice device=matchingDevice();
   if(device==null)throw new SecurityException("USB permission required");
   startForeground(ID,notification());
  }catch(RuntimeException e){p.wipe();RUNNING.set(false);message="Foreground service ditolak.";stopSelf();return START_NOT_STICKY;}
  main.postDelayed(this::stopLab,p.extended?360000:90000);
  new Thread(()->{
   StringBuilder reports=new StringBuilder();
   try{
    while(!stopped()){
     UsbDevice d=matchingDevice();
     if(d==null)throw new IllegalStateException("USB adapter unavailable");
     retryable=false;
     String report=NativeRadio.join(manager,d,p.channel,p.ssid,p.bssid,p.password,this);
     closeTun();
     reports.append("Attempt ").append(retries+1).append(":\n").append(report).append("\n").append(httpsResult).append("\n");
     if(!canRetry())break;
     long backoff=ReconnectPolicy.backoffMs(retries);
     message="USB link terputus; mencoba ulang "+(retries+1)+"/"+ReconnectPolicy.MAX_RETRIES+". VPN sementara ditutup.";
     long until=SystemClock.elapsedRealtime()+backoff;
     while(!stopped()&&SystemClock.elapsedRealtime()<until)Thread.sleep(200);
     if(!canRetry())break;
     ++retries;
     message="Membangun ulang koneksi ke BSSID yang sama…";
    }
   }catch(InterruptedException e){Thread.currentThread().interrupt();reports.append("VPN lab dihentikan.\n");}
   catch(RuntimeException|LinkageError e){reports.append("VPN lab gagal: ").append(e.getClass().getSimpleName()).append(": ").append(String.valueOf(e.getMessage())).append("\n");}
   finally{p.wipe();closeTun();}
   lastReport=reports+"Reconnect attempts: "+retries+"\nTUN TX packets: "+tunTx.get()+" / RX packets: "+tunRx.get()+"\n"+httpsResult;
   completion.post(()->{main.removeCallbacksAndMessages(null);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();RUNNING.set(false);message="VPN lab selesai / ditutup. Periksa laporan pengujian.";});
  },"wifi-euy-vpn-lab").start();
  return START_NOT_STICKY;
 }
 private Notification notification(){
  Notification.Builder b;
  if(Build.VERSION.SDK_INT>=26){
   NotificationManager n=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
   n.createNotificationChannel(new NotificationChannel(CHANNEL,"WiFi Euy USB lab",NotificationManager.IMPORTANCE_LOW));
   b=new Notification.Builder(this,CHANNEL);
  }else b=new Notification.Builder(this);
  PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,UsbVpnLab.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  PendingIntent open=PendingIntent.getActivity(this,2,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  return b.setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("WiFi Euy · VPN lab")
      .setContentText("Uji USB WiFi sementara, ketuk untuk membuka").setContentIntent(open).setOngoing(true)
      .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Hentikan",stop).build()).build();
 }
 private void stopLab(){
  cancelled=true;closeTun();main.removeCallbacksAndMessages(null);
  message="VPN ditutup; menunggu radio selesai.";
  stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
 }
 @Override public void onRevoke(){stopLab();}
 @Override public void onDestroy(){cancelled=true;closeTun();main.removeCallbacksAndMessages(null);super.onDestroy();}
 @Override public void onTimeout(int startId){stopLab();}
 // JNI callback methods; all descriptor access and close share one lock.
 private UsbDevice matchingDevice(){
  if(request==null||manager==null)return null;
  UsbDevice d=manager.getDeviceList().get(request.device);
  return d!=null&&d.getDeviceId()==request.deviceId&&d.getVendorId()==request.vid&&
    d.getProductId()==request.pid&&manager.hasPermission(d)?d:null;
 }
 @SuppressWarnings("deprecation")
 private boolean isolated(){
  try{
   ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
   if(cm==null)return false;
   for(Network n:cm.getAllNetworks()){
    NetworkCapabilities c=cm.getNetworkCapabilities(n);
    if(c==null)return false;
    if(c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)&&
      !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN))return false;
   }
   return true;
  }catch(RuntimeException e){return false;}
 }
 private boolean canRetry(){
  return ReconnectPolicy.allowed(request.recover,retryable,stopped(),matchingDevice()!=null,
      VpnService.prepare(this)==null,isolated(),retries,tunDeadline-SystemClock.elapsedRealtime());
 }
 public void markRetryable(){retryable=true;}
 public int durationMs(){
  if(request==null)return 0;
  int limit=request.extended?300000:45000;
  return tunDeadline==0?limit:(int)Math.max(0,Math.min(limit,tunDeadline-SystemClock.elapsedRealtime()));
 }
 public synchronized boolean openTun(String ip,int prefix,String dns){
  if(cancelled||tun!=null||durationMs()<5000||VpnService.prepare(this)!=null||(retries>0&&!isolated()))return false;
  try{
   tun=new Builder().setSession("WiFi Euy IPv4 lab").setMtu(1400)
      // USB radio is not an Android Network. Leave system default metadata;
      // do not advertise an empty underlying list (documented as no traffic).
      .addAddress(ip,prefix).addRoute("0.0.0.0",0).addDnsServer(dns).setBlocking(false).establish();
   if(tun==null)return false;
   if(tunDeadline==0)tunDeadline=SystemClock.elapsedRealtime()+durationMs();
   message="VPN IPv4 aktif (uji maks. "+(request.extended?"5 menit":"45 detik")+"). Internet belum terverifikasi.";
   httpsResult="HTTPS: tidak diminta.";
   if(request.checkHttps){
    https=new HttpsLab(this,ip,tunTx::get,tunRx::get);httpsResult="HTTPS: menunggu VPN.";https.start();
   }
   return true;
  }catch(RuntimeException e){closeTun();return false;}
 }
 public synchronized byte[] readTun(){
  if(cancelled||tun==null)return null;
  try{int n=Os.read(tun.getFileDescriptor(),readBuffer,0,readBuffer.length);if(n<=0){cancelled=true;closeTun();return null;}tunTx.incrementAndGet();return Arrays.copyOf(readBuffer,n);}
  catch(ErrnoException e){if(e.errno==OsConstants.EAGAIN||e.errno==OsConstants.EINTR)return null;cancelled=true;closeTun();return null;}
  catch(Exception e){cancelled=true;closeTun();return null;}
 }
 public synchronized boolean writeTun(byte[] packet){
  if(cancelled||tun==null||packet==null||packet.length>1500)return false;
  try{boolean ok=Os.write(tun.getFileDescriptor(),packet,0,packet.length)==packet.length;if(ok)tunRx.incrementAndGet();return ok;}
  catch(ErrnoException e){if(e.errno!=OsConstants.EAGAIN&&e.errno!=OsConstants.EINTR){cancelled=true;closeTun();}return false;}
  catch(Exception e){cancelled=true;closeTun();return false;}
 }
 public boolean stopped(){
  if(cancelled)return true;
  long now=SystemClock.elapsedRealtime();
  if(tunDeadline>0&&now>=tunDeadline){cancelled=true;closeTun();return true;}
  if(now>=nextCheck){
   nextCheck=now+500;
   updateEvidence();
   if(matchingDevice()==null){cancelled=true;closeTun();}
  }
  return cancelled;
 }
 private synchronized void updateEvidence(){
  if(https!=null)httpsResult=https.result();
  liveEvidence="TUN TX: "+tunTx.get()+" / RX: "+tunRx.get()+" paket"+(tun!=null?" · sisa uji "+Math.max(0,(tunDeadline-SystemClock.elapsedRealtime())/1000)+" dtk":"")+"\n"+httpsResult;
 }
 public synchronized void closeTun(){
  if(https!=null){https.cancel();httpsResult=https.result();https=null;}
  if(tun!=null){try{tun.close();}catch(java.io.IOException ignored){}tun=null;}
  updateEvidence();
 }
}
