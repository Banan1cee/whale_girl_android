package android.os;

import java.util.*;
public class Handler {
    static final Deque<Runnable> jobs=new ArrayDeque<>();
    public Handler(Looper ignored) {}
    public void removeCallbacksAndMessages(Object unused) { jobs.clear(); }
    public boolean hasCallbacks(Runnable r) { return jobs.contains(r); }
    public void removeCallbacks(Runnable r) { jobs.remove(r); }
    public void postDelayed(Runnable r,long delay) { jobs.addLast(() -> {SystemClock.now+=delay; r.run();}); }
    public static void next() { jobs.removeFirst().run(); }
    public static void drain() { int n=100; while (!jobs.isEmpty() && --n>0) next(); if(n==0) throw new AssertionError("timeout"); }
}
