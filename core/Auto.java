package paw;

import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.*;

// No timer until both an unlocked session and foreground permission exist.
// Never wait for the network while holding this monitor or the Ledger monitor.
final class Auto {
  private final Sync sync;
  private final ScheduledThreadPoolExecutor timer;
  private ScheduledFuture<?> alarm;
  private long lease, retry, firstWrite, due, generation;
  private int failures;
  private boolean enabled, stopped;
  volatile Consumer<JSONObject> changed = result -> {};

  Auto(Sync sync) {
    this.sync=sync;
    timer=new ScheduledThreadPoolExecutor(1, r -> {
      Thread t=new Thread(r,"ledger-poll");
      t.setDaemon(true);
      return t;
    });
    timer.setRemoveOnCancelPolicy(true);
    timer.setKeepAliveTime(10,TimeUnit.SECONDS);
    timer.allowCoreThreadTimeOut(true);
  }

  private static long now() { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime()); }
  static long delay(int failures, boolean limited) {
    long base=8000L << Math.min(7,failures);
    long delay=ThreadLocalRandom.current().nextLong(base,base+base/2);
    return Math.min(900000, Math.max(limited?60000:0,delay));
  }

  synchronized void foregroundRefresh() { if(active() && retry==0) { cancel(); plan(now()+350); } }

  synchronized void foreground(long millis) {
    boolean resume=lease<=now();
    lease=millis==0?0:now()+millis;
    if(millis==0) cancel();
    else if(resume || alarm==null) plan(now()+350);
  }

  synchronized void write() {
    if(!active()) return;
    long n=now();
    if(firstWrite==0) firstWrite=n;
    long when=Math.min(n+1500,firstWrite+5000);
    if(alarm==null || due>n+350) {
      cancel();
      plan(when);
    }
  }

  private void cancel() {
    generation++;
    if(alarm!=null) alarm.cancel(false);
    alarm=null;
  }

  synchronized boolean active() {
    return enabled && !stopped && lease>now() && !timer.isShutdown();
  }

  synchronized void pause() {
    enabled=false;
    firstWrite=0;
    cancel();
  }

  synchronized void close() {
    pause();
    timer.shutdownNow();
  }

  synchronized void completed(JSONObject state,boolean auto) {
    pause();
    enabled=auto && state.optBoolean("ready");
    String mode=state.optString("state");
    stopped=false;
    if(mode.equals("offline") || mode.equals("busy")) {
      retry=now()+delay(failures++,mode.equals("busy"));
    } else {
      failures=0;
      retry=0;
      stopped=!(mode.equals("pending") || mode.equals("checked") || mode.equals("more") || mode.equals("unverified"));
    }
    long wait=mode.equals("more")?3500:mode.equals("pending")?1500:
        ThreadLocalRandom.current().nextLong(40000,55001);
    plan(retry==0?now()+wait:retry);
  }

  synchronized JSONObject info(JSONObject status) throws Exception {
    return status.put("running",active()).put("retryMs",enabled?Math.max(0,retry-now()):0);
  }

  private void plan(long when) {
    if(!active()) return;
    long ticket=++generation;
    due=Math.max(retry,when);
    alarm=timer.schedule(()->tick(ticket),Math.max(0,due-now()),TimeUnit.MILLISECONDS);
  }

  private void tick(long ticket) {
    JSONObject status;
    synchronized(sync) {
      synchronized(this) {
        if(ticket!=generation || !active()) return;
        firstWrite=0;
      }
      try { status=sync.check(); }
      catch(Exception failure) { pause(); return; }
    }
    changed.accept(status);
  }
}
