package com.euy.wifi.core;

/** All inputs are elapsed-realtime milliseconds, including device suspend. */
public final class SessionBudget {
 public static final int SHORT_MS=45000, EXTENDED_MS=300000, SOAK_MS=1800000;
 private SessionBudget(){}
 public static int validate(int limit){
  if(limit!=SHORT_MS&&limit!=EXTENDED_MS&&limit!=SOAK_MS)throw new IllegalArgumentException("Unsupported session duration");
  return limit;
 }
 public static long hardDeadline(long now,int limit){
  validate(limit);
  return now+limit+(limit==SHORT_MS?45000L:60000L);
 }
 public static long firstTunDeadline(long now,int limit,long hardDeadline,long previous){
  validate(limit);
  // Reopening TUN never restarts the original session budget.
  return previous>0?Math.min(previous,hardDeadline):Math.min(now+limit,hardDeadline);
 }
 public static int remaining(long now,int limit,long hardDeadline,long tunDeadline){
  validate(limit);
  long deadline=tunDeadline>0?Math.min(hardDeadline,tunDeadline):hardDeadline;
  return (int)Math.max(0,Math.min((long)limit,deadline-now));
 }
 public static boolean expired(long now,long hardDeadline,long tunDeadline){
  return now>=hardDeadline||(tunDeadline>0&&now>=tunDeadline);
 }
 public static String label(int limit){
  validate(limit);return limit==SHORT_MS?"45 detik":limit==EXTENDED_MS?"5 menit":"30 menit";
 }
}
