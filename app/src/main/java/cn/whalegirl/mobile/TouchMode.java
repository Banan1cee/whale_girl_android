package cn.whalegirl.mobile;

/** Only owns this service's request, never another screen reader's settings. */
final class TouchMode {
    static final long DURATION=15000;
    interface Host {
        boolean exploring();
        boolean supported();
        void request(boolean on);
        void direct(boolean on);
    }
    private final Host host;
    private long deadline;
    private boolean acquired;
    private boolean requestedRegion;
    boolean ready,failed;
    TouchMode(Host h){host=h;}
    boolean begin(long now){
        if(acquired||host.exploring()||!host.supported())return false;
        deadline=now+DURATION;
        acquired=true;
        try{host.request(true);return true;}
        catch(RuntimeException e){release();return false;}
    }
    boolean tick(long now,boolean allowed){
        if(!acquired)return false;
        if(!allowed||remaining(now)==0){release();return false;}
        try{
            if(host.exploring()){
                if(!ready){requestedRegion=true;host.direct(true);ready=true;}
            }else if(ready||remaining(now)<DURATION-2400){
                release();return false;
            }
            return true;
        }catch(RuntimeException e){release();return false;}
    }
    long remaining(long now){return Math.max(0,deadline-now);}
    boolean owns(){return acquired;}
    void release(){
        if(!acquired)return;
        try{
            if(requestedRegion)host.direct(false);
        }catch(RuntimeException ignored){failed=true;}
        finally{
            try{host.request(false);acquired=false;}
            catch(RuntimeException ignored){failed=true;}
            ready=false;
        }
    }
}
