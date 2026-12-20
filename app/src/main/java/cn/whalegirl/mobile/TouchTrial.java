package cn.whalegirl.mobile;

import android.accessibilityservice.*;
import android.content.*;
import android.graphics.Region;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.view.accessibility.*;
import android.widget.Toast;

/** Timed, local diagnostic, independent of the two reply paths.
 * It never calls performAction, accesses audio, or changes any other service. */
final class TouchTrial implements TouchMode.Host {
    private static final int REQUEST=AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
    private static TouchTrial current;
    private static String last="",lastStats="idle";
    private final ChatSender host;
    private final Store store;
    private final int revision;
    private final TouchMode mode=new TouchMode(this);
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ChatReadTest read;
    private final long created=SystemClock.elapsedRealtime();
    private boolean started,ever,temporaryPanel;
    private int seconds=15;
    private String state="waiting";
    private TouchTrial(ChatSender s){
        host=s;store=Store.get(s);revision=store.revision;read=new ChatReadTest(revision);
    }
    static boolean active(){return current!=null;}
    static String result(){return current==null?last:current.started?"微信只读中 · "+current.seconds+" 秒":"请在 20 秒内切到微信测试私聊";}
    static String stat(){return current==null?lastStats:current.report();}
    private String report(){return "active="+(this==current)+" step="+state+" owned="+mode.owns()+" direct="+ever+" seconds="+seconds+
            " peak="+read.peak+" labels="+read.labels+" editor="+read.editors+" scans="+read.samples+
            " hits="+read.seen+" raw="+read.original+" errors="+read.errors+" failed="+mode.failed;}
    static String button(){return current!=null&&current.started?"结束 · "+current.seconds+"s":"结束测试";}
    static void stop(String reason){if(current!=null)current.finish(reason);}
    static boolean arm(ChatSender service){
        if(service==null||active()||GroupDesk.active()||ChatSender.reading()||Build.VERSION.SDK_INT<30)return false;
        TouchTrial t=new TouchTrial(service);
        if(t.store.enabled||!service.groupUnlocked()||t.exploring()||GroupDesk.on(service)||!t.supported())return false;
        WeChatListener.invalidateAll();
        current=t;t.temporaryPanel=!GroupDesk.floating();
        if(t.temporaryPanel)GroupDesk.trialWindow(true);
        if(!GroupDesk.floating()){t.state="noPanel";t.finish("悬浮控制条不可用，未改变触控");return false;}
        GroupDesk.redraw();t.store.notifyUi();
        t.handler.postDelayed(t::check,250);
        try{
            Intent launch=service.getPackageManager().getLaunchIntentForPackage(Policy.WECHAT);
            if(launch!=null)service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }catch(RuntimeException ignored){}
        return true;
    }
    @Override public boolean exploring(){return host.getSystemService(AccessibilityManager.class).isTouchExplorationEnabled();}
    @Override public boolean supported(){
        AccessibilityServiceInfo info=host.getServiceInfo();
        return info!=null&&(info.flags&REQUEST)==0&&
            (info.getCapabilities()&AccessibilityServiceInfo.CAPABILITY_CAN_REQUEST_TOUCH_EXPLORATION)!=0;
    }
    @Override public void request(boolean enable){
        AccessibilityServiceInfo info=host.getServiceInfo();
        if(enable)info.flags|=REQUEST;
        else info.flags&=~REQUEST;
        host.setServiceInfo(info);
    }
    @Override public void direct(boolean enable){
        Region area=new Region();
        if(enable){
            DisplayMetrics metrics=new DisplayMetrics();
            host.getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(metrics);
            area.set(0,0,metrics.widthPixels,metrics.heightPixels);
        }
        host.setTouchExplorationPassthroughRegion(Display.DEFAULT_DISPLAY,area);
    }
    private void check(){
        if(this!=current)return;
        try{
            long now=SystemClock.elapsedRealtime();
            if(!host.groupUnlocked()||store.enabled||revision!=store.revision||GroupDesk.on(host)){
                finish("状态有变化，已结束");return;
            }
            if(!GroupDesk.trialReady()){
                if(started||now-created>=2300){state="panelMissing";finish("未找到悬浮控制条");}
                else handler.postDelayed(this::check,120);
                return;
            }
            AccessibilityNodeInfo root=host.groupWindow();
            if(!started){
                if(root==null){
                    if(now-created>=20000)finish("未进入微信，未改变触控");
                    else handler.postDelayed(this::check,300);
                    return;
                }
                state="request";
                if(!mode.begin(now)){finish("系统未提供临时触摸浏览");return;}
                started=true;
                handler.postDelayed(()->finish("15 秒测试结束"),TouchMode.DURATION);
                handler.postDelayed(this::check,80);return;
            }
            if(root==null){finish("已离开微信");return;}
            if(!mode.tick(now,true)){finish(ever?"测试结束":"系统未启用触摸浏览");return;}
            int left=(int)((mode.remaining(now)+999)/1000);
            if(left!=seconds){seconds=left;GroupDesk.redraw();}
            if(mode.ready){
                state="sampling";ever=true;
                if(mode.remaining(now)>500)read.accept(root,0);
            }
            handler.postDelayed(this::check,mode.ready?270:80);
        }catch(RuntimeException ex){state+="_"+ex.getClass().getSimpleName();read.errors++;finish("系统暂不支持，已停止");}
    }
    private void finish(String why){
        if(this!=current)return;
        current=null;handler.removeCallbacksAndMessages(null);
        mode.release();
        if(mode.owns())mode.release();
        read.active=false;lastStats=report();
        String reason=mode.failed?"系统未确认释放，请在无障碍设置核实":why;
        last=reason+" · 可见控件 "+read.peak+" 个，文字或描述 "+read.labels+" 个，输入框 "+read.editors+
                " 个，左侧测试词 "+Integer.bitCount(read.seen)+" 种。";
        if(temporaryPanel)GroupDesk.trialWindow(false);
        GroupDesk.redraw();store.notifyUi();
        Toast.makeText(host,last,Toast.LENGTH_LONG).show();
    }
}
