package com.euy.wifi.core;
/** Bounded opt-in recovery after a classified post-connect transport loss. */
public final class ReconnectPolicy {
 private ReconnectPolicy(){}
 public static final int MAX_RETRIES=2;
 public static boolean allowed(boolean optedIn,boolean transportLoss,boolean stopped,
    boolean sameUsb,boolean consent,boolean isolated,int retries,long remainingMs){
  return optedIn&&transportLoss&&!stopped&&sameUsb&&consent&&isolated&&
    retries>=0&&retries<MAX_RETRIES&&remainingMs>=30000;
 }
 public static long backoffMs(int completedRetries){
  if(completedRetries<0||completedRetries>=MAX_RETRIES)throw new IllegalArgumentException("Retry count");
  return completedRetries==0?2000:5000;
 }
}
