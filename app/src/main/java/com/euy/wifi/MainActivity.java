package com.euy.wifi;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.usb.*;
import android.os.*;
import android.widget.*;
import androidx.core.content.ContextCompat;
import com.euy.wifi.core.Chipset;
import java.util.*;
import java.util.concurrent.*;
public final class MainActivity extends Activity {
 private static final String ACTION="com.euy.wifi.USB_PERMISSION";
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private final Handler handler=new Handler(Looper.getMainLooper());
 private UsbManager manager;private LinearLayout list;private TextView status,report;private Button refresh;
 private String pending,token;private PendingIntent permissionIntent;private boolean busy,destroyed;private int requestCode;
 private Set<String> names=Collections.emptySet();
 private static final int TEAL=Color.rgb(8,126,120),INK=Color.rgb(20,40,47);
 private final BroadcastReceiver receiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){
 if(!ACTION.equals(i.getAction())||pending==null||token==null||!token.equals(i.getStringExtra("token")))return;
 UsbDevice d=manager.getDeviceList().get(pending);clearRequest();if(d==null||!manager.hasPermission(d)){setBusy(false);status.setText("Izin ditolak atau adapter dilepas.");return;}startProbe(d);
 }};
 private final Runnable poll=new Runnable(){public void run(){if(destroyed)return;Set<String> current=new HashSet<>(manager.getDeviceList().keySet());if(!current.equals(names)){if(pending!=null&&!current.contains(pending)){clearRequest();setBusy(false);}render();}handler.postDelayed(this,1200);}};
 @Override public void onCreate(Bundle b){super.onCreate(b);manager=(UsbManager)getSystemService(USB_SERVICE);makeUi();IntentFilter f=new IntentFilter(ACTION);ContextCompat.registerReceiver(this,receiver,f,ContextCompat.RECEIVER_NOT_EXPORTED);render();}
 @Override protected void onResume(){super.onResume();handler.removeCallbacks(poll);handler.post(poll);}
 @Override protected void onPause(){handler.removeCallbacks(poll);super.onPause();}
 @Override protected void onDestroy(){destroyed=true;clearRequest();handler.removeCallbacksAndMessages(null);unregisterReceiver(receiver);worker.shutdownNow();super.onDestroy();}
 private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);t.setPadding(0,dp(5),0,dp(5));return t;}
 private Button button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->r.run());return b;}
 private void makeUi(){ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(22),dp(18),dp(22),dp(24));scroll.addView(root);setContentView(scroll);
 root.addView(text("WiFi Euy",32,INK,true));root.addView(text("EXTERNAL WI-FI LAB / v0.1.2-alpha",12,TEAL,true));root.addView(text("Uji adapter USB WiFi melalui OTG. Tanpa root.",16,INK,false));
 status=text("Memeriksa USB host...",16,TEAL,true);root.addView(status);refresh=button("Segarkan daftar adapter",this::render);root.addView(refresh);list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);root.addView(list);
 root.addView(text("Hasil diagnostik",20,INK,true));report=text("Belum ada pengujian.",14,INK,false);report.setTypeface(android.graphics.Typeface.MONOSPACE);report.setTextIsSelectable(true);root.addView(report);
 root.addView(button("Salin hasil diagnostik",()->{android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(ClipData.newPlainText("WiFi Euy diagnostic",report.getText()));Toast.makeText(this,"Hasil disalin",Toast.LENGTH_SHORT).show();}));
 root.addView(text("Versi ini hanya menguji akses USB. Belum scan WiFi, autentikasi, atau internet. Tidak meminta izin VPN.",14,INK,false));}
 private void setBusy(boolean b){busy=b;refresh.setEnabled(!b);for(int i=0;i<list.getChildCount();i++)list.getChildAt(i).setEnabled(!b);}
 private void render(){Map<String,UsbDevice> devices=manager.getDeviceList();names=new HashSet<>(devices.keySet());list.removeAllViews();boolean host=getPackageManager().hasSystemFeature(PackageManager.FEATURE_USB_HOST);
 if(!busy)status.setText(!host?"USB host tidak dilaporkan sistem.":devices.isEmpty()?"Belum ada USB terdeteksi. Colok adapter via OTG.":devices.size()+" perangkat USB terdeteksi.");
 List<UsbDevice> sorted=new ArrayList<>(devices.values());Collections.sort(sorted,(a,b)->a.getDeviceName().compareTo(b.getDeviceName()));for(UsbDevice d:sorted){Button b=button(Chipset.id(d.getVendorId(),d.getProductId())+" | "+Chipset.identify(d.getVendorId(),d.getProductId()).label+"\nUji akses USB",()->request(d));b.setEnabled(!busy);list.addView(b);}}
 private void clearRequest(){pending=null;token=null;if(permissionIntent!=null){permissionIntent.cancel();permissionIntent=null;}}
 private void request(UsbDevice d){if(busy||!manager.getDeviceList().containsKey(d.getDeviceName()))return;setBusy(true);status.setText("Memeriksa akses adapter...");if(manager.hasPermission(d)){startProbe(d);return;}pending=d.getDeviceName();
 try{token=UUID.randomUUID().toString();final String expected=token;Intent callback=new Intent(ACTION).setPackage(getPackageName()).putExtra("token",token);permissionIntent=PendingIntent.getBroadcast(this,++requestCode,callback,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_ONE_SHOT);manager.requestPermission(d,permissionIntent);handler.postDelayed(()->{if(expected.equals(token)){clearRequest();setBusy(false);status.setText("Waktu izin habis. Coba lagi.");}},60000);}
 catch(RuntimeException e){clearRequest();setBusy(false);status.setText("Permintaan izin gagal: "+e.getClass().getSimpleName());}}
 private void startProbe(UsbDevice d){setBusy(true);status.setText("Menguji descriptor dan akses USB...");worker.execute(()->{String result;try{result=UsbProbe.inspect(manager,d);}catch(RuntimeException e){result="Pengujian gagal: "+e.getClass().getSimpleName();}final String output=result;handler.post(()->{if(destroyed)return;report.setText(output);setBusy(false);render();status.setText("Uji selesai. Periksa hasil; internet belum aktif.");});});}
}