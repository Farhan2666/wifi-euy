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
import com.euy.wifi.core.ScanCatalog;
import com.euy.wifi.core.SessionBudget;
import java.util.*;
import java.util.concurrent.*;
public final class MainActivity extends Activity {
 private static final String ACTION="com.euy.wifi.USB_PERMISSION";
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private final Handler handler=new Handler(Looper.getMainLooper());
 private UsbManager manager;private LinearLayout list;private TextView status,report;private Button refresh;private Spinner channelPicker;private int pendingChannel;private static final int VPN_CONSENT=700;private UsbVpnLab.Request vpnRequest;private Button stopVpn;private String vpnSeen="";private boolean vpnWasActive;private TextView evidence;
 private String pending,token;private UsbDevice pendingDevice;private PendingIntent permissionIntent;private boolean busy,destroyed;private int requestCode;
 private Set<String> names=Collections.emptySet();
 private static final int SCAN_ALL=12, READ_EFUSE=13;
 private static final long SCAN_TTL_MS=120000;
 private NativeRadio.Sweep lastSweep;
 private UsbDevice sweepDevice;
 private long sweepExpires;
 private UsbDevice currentDevice(UsbDevice expected){
  if(expected==null)return null;
  UsbDevice current=manager.getDeviceList().get(expected.getDeviceName());
  if(current==null||current.getDeviceId()!=expected.getDeviceId()||
    current.getVendorId()!=expected.getVendorId()||current.getProductId()!=expected.getProductId()||
    !manager.hasPermission(current))return null;
  return current;
 }
 private void clearSweep(){lastSweep=null;sweepDevice=null;sweepExpires=0;}
 private boolean sweepValid(){
  return lastSweep!=null&&SystemClock.elapsedRealtime()<sweepExpires&&currentDevice(sweepDevice)!=null;
 }
 private static final int TEAL=Color.rgb(8,126,120),INK=Color.rgb(20,40,47);
 private final BroadcastReceiver receiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){
 if(!ACTION.equals(i.getAction())||pending==null||token==null||!token.equals(i.getStringExtra("token")))return;
 UsbDevice d=currentDevice(pendingDevice);int channel=pendingChannel;clearRequest();if(d==null){setBusy(false);status.setText("Izin ditolak atau adapter dilepas.");return;}startProbe(d,channel);
 }};
 private final Runnable poll=new Runnable(){public void run(){if(destroyed)return;Set<String> current=new HashSet<>(manager.getDeviceList().keySet());String vs=UsbVpnLab.status();boolean active=UsbVpnLab.active();if(lastSweep!=null&&(!sweepValid()||active)){clearSweep();render();}evidence.setText(UsbVpnLab.evidence());if(!vs.equals(vpnSeen)||active!=vpnWasActive){vpnSeen=vs;vpnWasActive=active;if(!busy&&!UsbVpnLab.report().isEmpty())report.setText(UsbVpnLab.report());render();}if(!current.equals(names)){if(pending!=null&&!current.contains(pending)){clearRequest();setBusy(false);}render();}handler.postDelayed(this,1200);}};
 @Override public void onCreate(Bundle b){super.onCreate(b);manager=(UsbManager)getSystemService(USB_SERVICE);makeUi();IntentFilter f=new IntentFilter(ACTION);ContextCompat.registerReceiver(this,receiver,f,ContextCompat.RECEIVER_NOT_EXPORTED);render();}
 @Override protected void onResume(){super.onResume();handler.removeCallbacks(poll);handler.post(poll);}
 @Override protected void onPause(){handler.removeCallbacks(poll);super.onPause();}
 @Override protected void onDestroy(){destroyed=true;if(vpnRequest!=null){vpnRequest.wipe();vpnRequest=null;}clearRequest();handler.removeCallbacksAndMessages(null);unregisterReceiver(receiver);worker.shutdownNow();super.onDestroy();}
 private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);t.setPadding(0,dp(5),0,dp(5));return t;}
 private Button button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->r.run());return b;}
 private void makeUi(){ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(22),dp(18),dp(22),dp(24));scroll.addView(root);setContentView(scroll);
 LinearLayout brand=new LinearLayout(this);brand.setOrientation(LinearLayout.HORIZONTAL);brand.setGravity(android.view.Gravity.CENTER_VERTICAL);
 ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.wifi_euy_logo);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
 LinearLayout.LayoutParams logoParams=new LinearLayout.LayoutParams(dp(64),dp(64));logoParams.setMarginEnd(dp(12));brand.addView(logo,logoParams);
 LinearLayout brandText=new LinearLayout(this);brandText.setOrientation(LinearLayout.VERTICAL);
 brandText.addView(text("WiFi Euy",32,INK,true));brandText.addView(text("EXTERNAL WI-FI LAB / v"+BuildConfig.VERSION_NAME,12,TEAL,true));
 brand.addView(brandText,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));root.addView(brand);root.addView(text("Uji berbagai adapter WiFi USB melalui OTG. MT7601U / RTL8188: diagnostik. Radio eksperimental untuk kandidat RTL8822B. Tanpa root.",16,INK,false));
 status=text("Memeriksa USB host...",16,TEAL,true);root.addView(status);evidence=text("",14,TEAL,false);root.addView(evidence);refresh=button("Segarkan daftar adapter",this::render);root.addView(refresh);stopVpn=button("Hentikan VPN lab",()->{UsbVpnLab.cancel(this);render();});stopVpn.setVisibility(NativeRadio.available()?android.view.View.VISIBLE:android.view.View.GONE);root.addView(stopVpn);root.addView(text(NativeRadio.available()?"Radio lab: scan pasif dan uji WPA2 + DHCP/ARP + VPN IPv4 melalui dongle USB (eksperimental).":"Radio lab belum disertakan dalam APK diagnostik ini.",14,INK,false));channelPicker=new Spinner(this);List<String> channels=new ArrayList<>();for(int ch=1;ch<=11;ch++)channels.add("Channel "+ch+" (2.4 GHz)");ArrayAdapter<String> ca=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,channels);ca.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);channelPicker.setAdapter(ca);channelPicker.setSelection(5);channelPicker.setEnabled(NativeRadio.available());root.addView(channelPicker);list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);root.addView(list);
 root.addView(text("Hasil diagnostik",20,INK,true));report=text("Belum ada pengujian.",14,INK,false);report.setTypeface(android.graphics.Typeface.MONOSPACE);report.setTextIsSelectable(true);root.addView(report);
 root.addView(button("Salin hasil diagnostik",()->{android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(ClipData.newPlainText("WiFi Euy diagnostic",report.getText()));Toast.makeText(this,"Hasil disalin",Toast.LENGTH_SHORT).show();}));
 root.addView(text("Build radio lab: uji VPN IPv4 opsional dan sementara. Saat VPN aktif, lalu lintas dapat terputus. Internet belum terverifikasi. Matikan data seluler dan WiFi internal sebelum uji.",14,INK,false));}
 private void setBusy(boolean b){busy=b;boolean blocked=b||UsbVpnLab.active();refresh.setEnabled(!blocked);channelPicker.setEnabled(!blocked&&NativeRadio.available());stopVpn.setEnabled(UsbVpnLab.active());for(int i=0;i<list.getChildCount();i++)list.getChildAt(i).setEnabled(!blocked);}
 private void render(){Map<String,UsbDevice> devices=manager.getDeviceList();names=new HashSet<>(devices.keySet());list.removeAllViews();boolean host=getPackageManager().hasSystemFeature(PackageManager.FEATURE_USB_HOST);
 if(!busy)status.setText(UsbVpnLab.active()?UsbVpnLab.status():!host?"USB host tidak dilaporkan sistem.":devices.isEmpty()?"Belum ada USB terdeteksi. Colok adapter via OTG.":devices.size()+" perangkat USB terdeteksi.");
 List<UsbDevice> sorted=new ArrayList<>(devices.values());Collections.sort(sorted,(a,b)->a.getDeviceName().compareTo(b.getDeviceName()));for(UsbDevice d:sorted){Button b=button(Chipset.id(d.getVendorId(),d.getProductId())+" | "+Chipset.identify(d.getVendorId(),d.getProductId()).label+"\n"+Chipset.identify(d.getVendorId(),d.getProductId()).capability()+"\nUji akses USB",()->request(d,0));b.setEnabled(!busy&&!UsbVpnLab.active());list.addView(b);if(Chipset.identify(d.getVendorId(),d.getProductId())==Chipset.Profile.MT7601_LAB){Button ef=button("Uji baca EEPROM MT7601U (eksperimental)",()->confirmEfuse(d));ef.setEnabled(!busy&&!UsbVpnLab.active());list.addView(ef);}if(NativeRadio.available()&&NativeRadio.supports(d)){Button all=button("Cari WiFi USB · channel 1–11",()->request(d,SCAN_ALL));all.setEnabled(!busy&&!UsbVpnLab.active());list.addView(all);if(sweepValid()&&d.getDeviceName().equals(sweepDevice.getDeviceName())&&!lastSweep.catalog.networks.isEmpty()){Button pick=button("Pilih jaringan ("+lastSweep.catalog.networks.size()+")",()->pickNetwork(d));pick.setEnabled(!busy&&!UsbVpnLab.active());list.addView(pick);}Button s=button("Scan satu channel (lab)",()->request(d,channelPicker.getSelectedItemPosition()+1));s.setEnabled(!busy&&!UsbVpnLab.active());list.addView(s);Button j=button("Uji koneksi WPA2 + DHCP (lab)",()->request(d,-(channelPicker.getSelectedItemPosition()+1)));j.setEnabled(!busy&&!UsbVpnLab.active());list.addView(j);}}setBusy(busy);}
 private void clearRequest(){pendingChannel=0;pending=null;pendingDevice=null;token=null;if(permissionIntent!=null){permissionIntent.cancel();permissionIntent=null;}}
 private void request(UsbDevice d,int channel){if(busy||UsbVpnLab.active()||!manager.getDeviceList().containsKey(d.getDeviceName()))return;setBusy(true);status.setText("Memeriksa akses adapter...");if(manager.hasPermission(d)){UsbDevice current=currentDevice(d);if(current==null){setBusy(false);status.setText("Adapter berubah. Segarkan daftar.");return;}startProbe(current,channel);return;}pending=d.getDeviceName();pendingDevice=d;pendingChannel=channel;
 try{token=UUID.randomUUID().toString();final String expected=token;Intent callback=new Intent(ACTION).setPackage(getPackageName()).putExtra("token",token);permissionIntent=PendingIntent.getBroadcast(this,++requestCode,callback,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_ONE_SHOT);manager.requestPermission(d,permissionIntent);handler.postDelayed(()->{if(expected.equals(token)){clearRequest();setBusy(false);status.setText("Waktu izin habis. Coba lagi.");}},60000);}
 catch(RuntimeException e){clearRequest();setBusy(false);status.setText("Permintaan izin gagal: "+e.getClass().getSimpleName());}}
 private void confirmEfuse(UsbDevice d){
  if(busy||UsbVpnLab.active())return;
  new AlertDialog.Builder(this).setTitle("Uji baca EEPROM MT7601U").setMessage("Hanya untuk adapter milikmu, USB ID 148f:7601. Menggunakan pemicu baca pada register kontrol eFuse, bukan programming, tanpa power-up/reset/firmware. Belum diuji pada hardware asli. Jika chip belum siap, uji berhenti. Hasil tidak menampilkan MAC atau isi EEPROM mentah.").setPositiveButton("Uji baca",(dialog,w)->request(d,READ_EFUSE)).setNegativeButton("Batal",null).show();
 }
 private void startProbe(UsbDevice d,int channel){if(channel<0){joinDialog(d,-channel);return;}if(channel==SCAN_ALL){startSweep(d);return;}setBusy(true);status.setText(channel==READ_EFUSE?"Memeriksa EEPROM MT7601U (uji baca)...":channel==0?"Menguji descriptor dan akses USB...":"Inisialisasi radio dan scan pasif channel "+channel+"...");worker.execute(()->{String result;try{result=channel==READ_EFUSE?UsbProbe.readCalibration(manager,d):channel==0?UsbProbe.inspect(manager,d):NativeRadio.scan(manager,d,channel);}catch(RuntimeException e){result="Pengujian gagal: "+e.getClass().getSimpleName()+": "+String.valueOf(e.getMessage());}final String output=result;handler.post(()->{if(destroyed)return;report.setText(output);setBusy(false);render();status.setText("Uji selesai. Periksa hasil; internet belum aktif.");});});}

 private void startSweep(UsbDevice d){
  clearSweep();setBusy(true);status.setText("Mencari WiFi via adapter USB (channel 1–11)…");
  try{
   worker.execute(()->{
    NativeRadio.Sweep found=null;String output;
    try{found=NativeRadio.sweep(manager,d);output=found.report();}
    catch(RuntimeException|LinkageError e){output="Scan USB gagal: "+e.getClass().getSimpleName()+": "+String.valueOf(e.getMessage());}
    final NativeRadio.Sweep result=found;final String summary=output;
    handler.post(()->{
     if(destroyed||isFinishing())return;
     UsbDevice current=currentDevice(d);
     if(result!=null&&current!=null&&!UsbVpnLab.active()){
      lastSweep=result;sweepDevice=current;sweepExpires=SystemClock.elapsedRealtime()+SCAN_TTL_MS;
     }
     report.setText(summary);setBusy(false);render();
     status.setText(result==null?"Scan USB gagal; periksa laporan.":!sweepValid()?"Adapter berubah; lakukan scan ulang.":
        result.catalog.networks.isEmpty()?"Tidak ada kandidat RSN valid.":"Pilih jaringan WiFi dari hasil scan.");
    });
   });
  }catch(RejectedExecutionException e){setBusy(false);render();status.setText("Scan dibatalkan.");}
 }
 private void pickNetwork(UsbDevice d){
  if(busy||UsbVpnLab.active()||!sweepValid()||!d.getDeviceName().equals(sweepDevice.getDeviceName())){
   clearSweep();render();status.setText("Hasil scan tidak lagi berlaku. Scan ulang.");return;
  }
  final NativeRadio.Sweep selected=lastSweep;
  final List<ScanCatalog.Candidate> candidates=selected.catalog.networks;
  if(candidates.isEmpty())return;
  String[] labels=new String[candidates.size()];
  for(int k=0;k<labels.length;k++)labels[k]=candidates.get(k).label();
  new AlertDialog.Builder(this).setTitle("Pilih jaringan WiFi USB")
   .setItems(labels,(dialog,k)->{
    UsbDevice current=currentDevice(d);
    if(current==null||busy||UsbVpnLab.active()||!sweepValid()||lastSweep!=selected){
     clearSweep();render();status.setText("Hasil scan kedaluwarsa atau adapter berubah. Scan ulang.");return;
    }
    ScanCatalog.Candidate c=candidates.get(k);
    channelPicker.setSelection(c.channel-1);
    joinDialog(current,c.channel,c.ssid,c.bssid);
   }).setNegativeButton("Batal",null).show();
 }
 private void joinDialog(UsbDevice d,int channel){joinDialog(d,channel,"","");}
 private void joinDialog(UsbDevice d,int channel,String selectedSsid,String selectedBssid){
  setBusy(true);
  LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(20),dp(8),dp(20),0);
  EditText ssid=new EditText(this);ssid.setHint("SSID (nama WiFi)");ssid.setSingleLine(true);ssid.setText(selectedSsid);ssid.setEnabled(selectedSsid.isEmpty());ssid.setSaveEnabled(false);form.addView(ssid);
  EditText bssid=new EditText(this);bssid.setHint("BSSID, contoh 00:11:22:33:44:55");bssid.setSingleLine(true);bssid.setText(selectedBssid);bssid.setEnabled(selectedBssid.isEmpty());bssid.setSaveEnabled(false);form.addView(bssid);
  EditText secret=new EditText(this);secret.setHint("Password WPA2 (8–63 ASCII)");secret.setSingleLine(true);
  secret.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);secret.setSaveEnabled(false);
  secret.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(63)});
  if(Build.VERSION.SDK_INT>=26)secret.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
  form.addView(secret);
  CheckBox vpn=new CheckBox(this);vpn.setText("Uji VPN IPv4 (45 detik standar)");form.addView(vpn);
  CheckBox https=new CheckBox(this);https.setText("Uji HTTPS otomatis ke example.com");https.setEnabled(false);form.addView(https);
  CheckBox longer=new CheckBox(this);longer.setText("Uji kestabilan sampai 5 menit (eksperimental)");longer.setEnabled(false);form.addView(longer);
  CheckBox soak=new CheckBox(this);soak.setText("Uji lebih lama: 30 menit (pantau panas dan daya USB)");soak.setEnabled(false);form.addView(soak);
  CheckBox recovery=new CheckBox(this);recovery.setText("Pulihkan koneksi otomatis (maks. 2 percobaan)");recovery.setEnabled(false);form.addView(recovery);
  longer.setOnCheckedChangeListener((button,checked)->{
   recovery.setEnabled(checked&&vpn.isChecked());soak.setEnabled(checked&&vpn.isChecked());
   if(!checked){recovery.setChecked(false);soak.setChecked(false);}
  });
  vpn.setOnCheckedChangeListener((button,checked)->{
   https.setEnabled(checked);longer.setEnabled(checked);
   if(!checked){https.setChecked(false);longer.setChecked(false);recovery.setChecked(false);soak.setChecked(false);}
   recovery.setEnabled(checked&&longer.isChecked());soak.setEnabled(checked&&longer.isChecked());
  });
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Uji WPA2 · channel "+channel)
   .setMessage("Hanya jaringan yang kamu miliki atau diizinkan. Pilih jaringan hasil scan atau isi SSID dan BSSID secara manual pada channel yang sama. Kandidat RSN belum tentu mendukung WPA2 lab. Uji DHCP/ARP saja jika opsi VPN tidak dicentang. Opsi VPN dapat mengalihkan trafik perangkat sementara dan menggantikan VPN lain. Uji 5/30 menit dapat berhenti lebih awal jika DHCP, gateway, WPA2 atau daya USB bermasalah. Uji 30 menit hanya untuk pengamatan setelah uji pendek berhasil; hentikan jika perangkat panas atau tidak stabil. Matikan WiFi internal dan data seluler untuk uji sebenarnya. Pemulihan opsional menutup VPN saat mencoba ulang; jaringan Android biasa bisa kembali aktif, jadi matikan uplink lain. Jika opsi HTTPS dicentang, satu request per sesi VPN dikirim ke example.com; tidak mengirim SSID atau password.")
    .setView(wrapForm(form)).setNegativeButton("Batal",(x,y)->{}).setPositiveButton("Uji",null).create();
  final boolean[] submitted={false};
  dialog.setOnDismissListener(x->{secret.getText().clear();if(!submitted[0])setBusy(false);});
  dialog.setOnShowListener(x->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   byte[] pass=null;
   if(currentDevice(d)==null||UsbVpnLab.active()){dialog.dismiss();clearSweep();render();status.setText("Adapter atau sesi berubah. Ulangi pengujian.");return;}
   try{
    byte[] name=ssid.getText().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    byte[] target=com.euy.wifi.core.StationInput.bssid(bssid.getText().toString());
    pass=com.euy.wifi.core.StationInput.password(secret.getText());
    com.euy.wifi.core.StationInput.validateSsid(name);
    final byte[] credentials=pass;
    clearSweep();submitted[0]=true;dialog.dismiss();
    if(vpn.isChecked()){
     vpnRequest=new UsbVpnLab.Request(d,channel,name,target,credentials,https.isChecked(),soak.isChecked()?SessionBudget.SOAK_MS:longer.isChecked()?SessionBudget.EXTENDED_MS:SessionBudget.SHORT_MS,recovery.isChecked());
     try{Intent consent=android.net.VpnService.prepare(this);if(consent!=null)startActivityForResult(consent,VPN_CONSENT);else launchVpn();}
     catch(RuntimeException e){vpnRequest.wipe();vpnRequest=null;setBusy(false);status.setText("Izin VPN gagal.");}
     return;
    }
    status.setText("Uji WPA2, DHCP dan ARP via USB…");
    try{worker.execute(()->{
     String result;
     try{result=NativeRadio.join(manager,d,channel,name,target,credentials);}
     catch(RuntimeException|LinkageError e){result="Uji WPA2 gagal: "+e.getClass().getSimpleName()+": "+String.valueOf(e.getMessage());}
     finally{Arrays.fill(credentials,(byte)0);}
     final String output=result;handler.post(()->{if(destroyed)return;report.setText(output);setBusy(false);render();status.setText("Uji WPA2 selesai. Internet belum aktif.");});
    });}catch(RuntimeException e){Arrays.fill(credentials,(byte)0);setBusy(false);status.setText("Uji dibatalkan.");}
   }catch(IllegalArgumentException e){if(pass!=null)Arrays.fill(pass,(byte)0);secret.setError(e.getMessage());}
  }));
  dialog.show();
 }

 private ScrollView wrapForm(LinearLayout form){ScrollView s=new ScrollView(this);s.addView(form);return s;}
 private void launchVpn(){
  UsbVpnLab.Request p=vpnRequest;vpnRequest=null;
  if(p==null){setBusy(false);return;}
  boolean ok=UsbVpnLab.launch(this,p);setBusy(false);render();
  if(!ok)status.setText("VPN lab tidak dapat dimulai.");
 }
 @Override protected void onActivityResult(int code,int result,Intent data){
  super.onActivityResult(code,result,data);
  if(code==VPN_CONSENT){
   if(result==RESULT_OK)launchVpn();
   else{if(vpnRequest!=null)vpnRequest.wipe();vpnRequest=null;setBusy(false);status.setText("Izin VPN dibatalkan.");}
  }
 }
}
