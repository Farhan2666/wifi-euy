import com.euy.wifi.core.SessionBudget;
public final class SessionBudgetTest {
 static int count;
 static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);++count;System.out.println("PASS "+name);}
 public static void main(String[] args){
  int shortMs=SessionBudget.SHORT_MS,ext=SessionBudget.EXTENDED_MS,soak=SessionBudget.SOAK_MS;
  check(SessionBudget.hardDeadline(1000,shortMs)==91000,"short watchdog budget");
  check(SessionBudget.hardDeadline(1000,ext)==361000,"extended watchdog budget");
  long hard=SessionBudget.hardDeadline(1000,soak);
  check(hard==1861000,"30-minute soak plus setup allowance");
  long first=SessionBudget.firstTunDeadline(11000,soak,hard,0);
  check(first==1811000,"first TUN gets bounded soak duration");
  check(SessionBudget.firstTunDeadline(40000,soak,hard,first)==first,"reconnect cannot extend deadline");
  check(SessionBudget.remaining(40000,soak,hard,first)==1771000,"remaining after reconnect");
  check(SessionBudget.firstTunDeadline(81000,soak,hard,0)==hard,"late setup capped by hard deadline");
  check(SessionBudget.remaining(hard,soak,hard,0)==0,"hard deadline before TUN");
  check(!SessionBudget.expired(first-1,hard,first)&&SessionBudget.expired(first,hard,first),"TUN expiration boundary");
  check(SessionBudget.expired(hard+100000,hard,first),"elapsed time jump including suspend expires");
  check(SessionBudget.remaining(first+10,soak,hard,first)==0,"no negative duration");
  check(SessionBudget.label(soak).equals("30 menit"),"duration label");
  boolean refused=false;try{SessionBudget.validate(0);}catch(IllegalArgumentException e){refused=true;}
  check(refused,"unsupported duration rejected");
  System.out.println("Session budget: "+count+" checks passed");
 }
}
