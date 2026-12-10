package com.euy.wifi.core;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.util.Locale;
/** Offline parser, not a live scanner. */
public final class BeaconParser {
 public static final class Network {public final String ssid,bssid;public final int channel;public final boolean privacy,rsn;Network(String s,String b,int c,boolean p,boolean r){ssid=s;bssid=b;channel=c;privacy=p;rsn=r;}}
 private BeaconParser(){}
 public static Network parse(byte[] f){
 if(f==null||f.length<36)throw new IllegalArgumentException("Truncated frame");
 int fc=(f[0]&255)|((f[1]&255)<<8),sub=fc&0xfc;
 if((fc&3)!=0||(sub!=0x80&&sub!=0x50)||(fc&0xc700)!=0)throw new IllegalArgumentException("Unsupported frame");
 StringBuilder b=new StringBuilder();for(int i=16;i<22;i++){if(i!=16)b.append(':');b.append(String.format(Locale.ROOT,"%02x",f[i]&255));}
 boolean privacy=(f[34]&16)!=0,rsn=false;String ssid=null;int ds=-1,ht=-1;
 for(int p=36;p<f.length;){if(p+2>f.length)throw new IllegalArgumentException("Truncated IE header");int id=f[p++]&255,len=f[p++]&255;if(len>f.length-p)throw new IllegalArgumentException("Truncated IE");
 if(id==0){if(ssid!=null||len>32)throw new IllegalArgumentException("Invalid SSID IE");try{ssid=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(f,p,len)).toString();}catch(CharacterCodingException e){throw new IllegalArgumentException("Invalid UTF-8 SSID",e);}
 }else if(id==3&&len==1){int ch=f[p]&255;if(ds>=0&&ds!=ch)throw new IllegalArgumentException("Conflicting DS channels");ds=ch;}
 else if(id==61&&len>=1){int ch=f[p]&255;if(ht>=0&&ht!=ch)throw new IllegalArgumentException("Conflicting HT channels");ht=ch;}else if(id==48&&len>=2)rsn=true;p+=len;}
 if(ssid==null)throw new IllegalArgumentException("Missing SSID");if(ds>=0&&ht>=0&&ds!=ht)throw new IllegalArgumentException("Conflicting DS/HT channels");return new Network(ssid,b.toString(),ds>=0?ds:ht,privacy,rsn);
 }
}