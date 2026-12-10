package com.euy.wifi;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import com.euy.wifi.core.ProbeEvidence;
import java.io.InputStream;
import java.net.Proxy;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import javax.net.ssl.HttpsURLConnection;

/** A single opt-in HTTPS request. No fallback socket, payload logging or custom TLS trust. */
final class HttpsLab {
 private final ConnectivityManager cm;
 private final String address;
 private final LongSupplier tx,rx;
 private final AtomicBoolean cancelled=new AtomicBoolean();
 private final AtomicReference<String> result=new AtomicReference<>("HTTPS: menunggu VPN.");
 private final Thread worker;
 HttpsLab(Context context,String address,LongSupplier tx,LongSupplier rx){
  cm=(ConnectivityManager)context.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
  this.address=address;this.tx=tx;this.rx=rx;
  worker=new Thread(this::run,"wifi-euy-https-check");worker.setDaemon(true);
 }
 void start(){worker.start();}
 String result(){return result.get();}
 void cancel(){
  cancelled.set(true);worker.interrupt();
  result.compareAndSet("HTTPS: menunggu VPN.","HTTPS: dibatalkan.");
  result.compareAndSet("HTTPS: menguji melalui VPN.","HTTPS: dihentikan sebelum hasil.");
 }
 private void finish(String message){
  if(!cancelled.get())result.compareAndSet("HTTPS: menguji melalui VPN.",message);
 }
 private boolean isOurVpn(Network n){
  if(n==null||cm==null)return false;
  NetworkCapabilities caps=cm.getNetworkCapabilities(n);
  if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))return false;
  LinkProperties lp=cm.getLinkProperties(n);if(lp==null)return false;
  for(LinkAddress a:lp.getLinkAddresses())if(address.equals(a.getAddress().getHostAddress()))return true;
  return false;
 }
 @SuppressWarnings("deprecation")
 private boolean otherInternetNetwork(){
  if(cm==null)return true;
  for(Network n:cm.getAllNetworks()){
   NetworkCapabilities caps=cm.getNetworkCapabilities(n);
   if(caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)&&
      !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))return true;
  }
  return false;
 }
 private void run(){
  if(cancelled.get()||!result.compareAndSet("HTTPS: menunggu VPN.","HTTPS: menguji melalui VPN."))return;
  HttpsURLConnection connection=null;
  try{
   long deadline=SystemClock.elapsedRealtime()+8000;
   Network vpn=null;
   while(!cancelled.get()&&SystemClock.elapsedRealtime()<deadline){
    Network n=cm==null?null:cm.getActiveNetwork();
    if(isOurVpn(n)){vpn=n;break;}
    Thread.sleep(200);
   }
   if(cancelled.get())return;
   if(vpn==null){finish("HTTPS: VPN dengan IP USB tidak terlihat oleh Android; tidak melakukan request.");return;}
   if(otherInternetNetwork()){finish("HTTPS: uji isolasi ditolak. Matikan data seluler/WiFi lain dan ulangi.");return;}
   long t0=tx.getAsLong(),r0=rx.getAsLong();
   if(cancelled.get()||!vpn.equals(cm.getActiveNetwork())||!isOurVpn(vpn)){finish("HTTPS: jalur VPN berubah sebelum request.");return;}
   // Network.openConnection binds both network I/O and DNS to this network.
   // Do not use URL.openConnection, protect(), or any alternate network.
   connection=(HttpsURLConnection)vpn.openConnection(new URL("https://example.com/"),Proxy.NO_PROXY);
   connection.setConnectTimeout(5000);connection.setReadTimeout(5000);
   connection.setUseCaches(false);connection.setInstanceFollowRedirects(false);
   connection.setRequestProperty("Connection","close");
   connection.setRequestProperty("Accept","text/html");
   int code=connection.getResponseCode(),body=0;
   if(code>=200&&code<300){try(InputStream in=connection.getInputStream()){if(in.read()!=-1)body=1;}}
   if(cancelled.get())return;
   boolean same=vpn.equals(cm.getActiveNetwork())&&isOurVpn(vpn);
   long t1=tx.getAsLong(),r1=rx.getAsLong();
   ProbeEvidence.Result outcome=ProbeEvidence.evaluate(true,otherInternetNetwork(),same,code,body,t0,r0,t1,r1);
   switch(outcome){
    case VPN_HTTPS_RESPONSE:
     finish("HTTPS: respons "+code+" melalui VPN terikat; TUN TX/RX bertambah ("+(t1-t0)+"/"+(r1-r0)+" paket). Konfirmasi router/hardware tetap diperlukan.");break;
    case OTHER_NETWORK_PRESENT:finish("HTTPS: jaringan lain terdeteksi; hasil tidak memenuhi isolasi.");break;
    case VPN_CHANGED:finish("HTTPS: VPN berubah; hasil tidak sah.");break;
    case NO_TUN_TRAFFIC:finish("HTTPS: respons tanpa bukti trafik TUN dua arah; hasil tidak sah.");break;
    default:finish("HTTPS: uji gagal, HTTP "+code+"; tidak membuktikan internet.");
   }
  }catch(InterruptedException e){Thread.currentThread().interrupt();finish("HTTPS: dibatalkan.");}
  catch(Exception e){finish("HTTPS: gagal ("+e.getClass().getSimpleName()+"); tidak ada fallback.");}
  finally{if(connection!=null)connection.disconnect();}
 }
}
