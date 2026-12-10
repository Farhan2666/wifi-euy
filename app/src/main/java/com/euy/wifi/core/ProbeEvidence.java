package com.euy.wifi.core;

/** Conservative evidence classifier, independent of Android and of the public test server. */
public final class ProbeEvidence {
 public enum Result { NO_VPN, OTHER_NETWORK_PRESENT, VPN_CHANGED, HTTP_FAILED, NO_TUN_TRAFFIC, VPN_HTTPS_RESPONSE }
 private ProbeEvidence(){}
 public static Result evaluate(boolean vpnBefore,boolean otherNetwork,boolean sameVpnAfter,
      int httpCode,int bodyBytes,long txBefore,long rxBefore,long txAfter,long rxAfter){
  if(!vpnBefore)return Result.NO_VPN;
  if(otherNetwork)return Result.OTHER_NETWORK_PRESENT;
  if(!sameVpnAfter)return Result.VPN_CHANGED;
  if(httpCode<200||httpCode>=300||bodyBytes<1)return Result.HTTP_FAILED;
  if(txAfter<=txBefore||rxAfter<=rxBefore)return Result.NO_TUN_TRAFFIC;
  return Result.VPN_HTTPS_RESPONSE;
 }
}
