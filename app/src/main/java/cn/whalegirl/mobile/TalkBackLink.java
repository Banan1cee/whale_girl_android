package cn.whalegirl.mobile;

import cn.whalegirl.mobile.DiagnosticEvents.Kind;

import android.content.*;
import android.os.*;
import android.view.accessibility.AccessibilityManager;
import java.util.*;

/** Listens for the actual TalkBack service. Touch exploration alone is not a reader. */
final class TalkBackLink implements AccessibilityManager.TouchExplorationStateChangeListener {
    private static TalkBackLink live;
    private final ChatSender host;
    private final Store state;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final AccessibilityManager manager;
    private final FollowState edges=new FollowState();
    private final Runnable tick=this::check;
    private boolean lastOn;
    static boolean enabled(Context c){return GroupDesk.pref(c).getBoolean("followReader",true);}
    static ArrayList<ChatRule> selected(Context c){
        Store s=Store.get(c);
        SharedPreferences p=GroupDesk.pref(c);
        ArrayList<ChatRule> list=new ArrayList<>();
        for(ChatRule r:s.config.rules.values()){
            if(r.mode!=ChatRule.OFF&&s.roles.containsKey(r.role)&&p.getBoolean("pick_"+r.token,false))list.add(r);
        }
        return list;
    }
    private static final String GRANT="confirmedPlanV1";
    static boolean approved(Context c){
        return enabled(c)&&Store.get(c).config.ready()
            &&FollowState.authorized(GroupDesk.pref(c).getString(GRANT,""),selected(c));
    }
    static void revoke(Context c){GroupDesk.pref(c).edit().remove(GRANT).apply();}
    static boolean authorize(Context c,List<ChatRule> targets){
        Store s=Store.get(c);
        String scope=FollowState.scope(targets);
        if(s.enabled||GroupDesk.active()||!s.config.ready()||scope.isEmpty()||!selected(c).containsAll(targets))return false;
        SharedPreferences.Editor editor=GroupDesk.pref(c).edit();
        for(ChatRule r:s.config.rules.values())editor.putBoolean("pick_"+r.token,targets.contains(r));
        editor.putBoolean("followReader",true).putString(GRANT,scope).apply();
        selectionChanged();
        return approved(c);
    }
    static void configure(Context c,boolean on){
        revoke(c);
        GroupDesk.pref(c).edit().putBoolean("followReader",on).apply();
        if(live!=null){
            live.off();live.edges.reset();live.schedule(100);
        }else Store.get(c).enable(false);
    }
    static void selectionChanged(){
        if(live!=null){live.edges.reset();if(GroupDesk.on(live.host))live.edges.acknowledge();live.schedule(100);}
    }
    static void attach(ChatSender service){
        detach();
        live=new TalkBackLink(service);
        live.manager.addTouchExplorationStateChangeListener(live,live.handler);
        if(enabled(service)&&live.state.enabled)live.state.enable(false);
        // A process restart with TalkBack already on is not a fresh user toggle.
        if(GroupDesk.on(service))live.edges.acknowledge();
        live.schedule(200);
    }
    static void detach(){
        if(live==null)return;
        TalkBackLink old=live;live=null;
        old.handler.removeCallbacksAndMessages(null);
        old.manager.removeTouchExplorationStateChangeListener(old);
    }
    static void sessionStarted(){if(live!=null&&enabled(live.host))live.edges.acknowledge();}
    private TalkBackLink(ChatSender s){
        host=s;state=Store.get(s);manager=s.getSystemService(AccessibilityManager.class);
    }
    private void off(){
        GroupDesk.stop("联动已暂停，所有待发任务已取消");
        state.enable(false);
        DraftAlert.cancel(host);
        GroupDesk.hideForStandby();
    }
    private void schedule(int delay){
        handler.removeCallbacks(tick);
        if(live==this)handler.postDelayed(tick,delay);
    }
    @Override public void onTouchExplorationStateChanged(boolean touch){
        if(live!=this||!enabled(host))return;
        if(!touch && !TouchTrial.active()){
            if(lastOn)Diagnostics.record(host,Kind.TB_OFF);
            edges.reset();lastOn=false;off();
        }
        schedule(touch?80:120);
    }
    private void check(){
        if(live!=this||!enabled(host))return;
        boolean on=GroupDesk.on(host);
        boolean changed=lastOn!=on;lastOn=on;
        if(changed)Diagnostics.record(host,on?Kind.TB_ON:Kind.TB_OFF);
        if(!on){
            if(!TouchTrial.active()&&(edges.update(true,false,false,false,0)==FollowState.Action.STOP
                    ||GroupDesk.active()||state.enabled||ChatSender.reading()))off();
            if(changed)state.notifyUi();
            schedule(1800);return;
        }
        if(TouchTrial.active()){TouchTrial.stop("检测到其他读屏，测试结束");}
        ArrayList<ChatRule> list=selected(host);
        boolean ready=approved(host)&&!state.config.resting();
        FollowState.Action a=edges.update(true,true,host.groupUnlocked(),ready,SystemClock.elapsedRealtime());
        if(a==FollowState.Action.START_APPROVED&&!GroupDesk.active()){
            if(state.enabled||ChatSender.reading())state.enable(false);
            if(GroupDesk.on(host)&&approved(host))GroupDesk.start(list,false);
        }
        if(changed)state.notifyUi();
        schedule(changed?400:900);
    }
    static String status(){
        if(live==null)return "connected=false";
        return "connected=true enabled="+enabled(live.host)+" tb="+GroupDesk.on(live.host)
                +" picks="+selected(live.host).size()+" session="+(GroupDesk.real()?"confirmed":GroupDesk.active()?"read":"idle")+
                " panel="+GroupDesk.floating()+" approved="+approved(live.host)
                +" attached="+GroupDesk.trialReady()+" wantPanel="+GroupDesk.wantsPanel(live.host)
                +" "+WeChatListener.binding();
    }
}
