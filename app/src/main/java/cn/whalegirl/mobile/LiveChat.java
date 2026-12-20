package cn.whalegirl.mobile;

import android.content.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;

/** 一次真实通知成功发送之后，在同一微信窗口内跟进。没有跨窗口恢复或历史补发。 */
final class LiveChat {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private static final String PREF="stay_in_chat";
    static boolean opted(Context c) {
        return Build.VERSION.SDK_INT>=30 && ScreenFlow.opted(c) &&
                c.getSharedPreferences("whale",Context.MODE_PRIVATE).getBoolean(PREF,false);
    }
    static void opt(Context c,boolean on) {
        c.getSharedPreferences("whale",Context.MODE_PRIVATE).edit().putBoolean(PREF,on).apply();
    }
    private final ChatSender service;
    private final Store store;
    private final Store.Entry seed;
    private final Store.Config config;
    private final ChatRule rule;
    private final int revision;
    private final long since=SystemClock.elapsedRealtime();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final TurnTracker turns=new TurnTracker();
    final int window;
    volatile boolean stopped;
    private long pending;
    private String generated;
    private int failures,missedFocus,nonEmpty;
    private final TurnTracker.Header header=new TurnTracker.Header();
    private String endCode="cancelled";
    private long lastId,readId;
    private boolean busy,transfer;
    private String incoming;
    private int samples;
    private String lastGeometry="";
    LiveChat(ChatSender service,Store.Entry seed,int window) {
        this.service=service; this.seed=seed; this.window=window;
        store=Store.get(service); config=store.config;
        rule=config.rules.get(seed.chat); revision=store.revision;
    }
    private boolean allowed() {
        return !stopped && store.enabled && store.revision==revision && config==store.config && config.auto &&
                rule!=null && config.historyKey(rule).equals(seed.token) && rule.mode!=ChatRule.OFF &&
                WeChatListener.connected() && opted(service) && ScreenFlow.keyboardSelected(service);
    }
    private boolean valid() {return allowed() && ScreenCapture.focused(service,window);}
    boolean owns(String title) {return title.equals(seed.chat) && valid();}
    void start() {
        if (!valid()) {endCode="initial";close("连续回复未启动，请核对窗口和输入法");return;}
        report("waiting_right");
        store.update("已点击微信发送，等待当前聊天的新来信");
        next(720);
    }
    void close(String reason) {
        if (stopped) return;
        stopped=true; main.removeCallbacksAndMessages(null);
        incoming=null;generated=null;
        if (!transfer) report("ended_"+endCode);
        service.endFollow(this);
        if (reason!=null && store.enabled && store.revision==revision) store.update(reason);
    }
    private void report(String phase) {
        service.followStats=phase+" frames="+samples+" "+lastGeometry;
    }
    private void next(long wait) {
        if (!stopped) main.postDelayed(this::tick,wait);
    }
    private static final class Scan {
        final VisualCheck view;
        final String recognized;
        Scan(VisualCheck v,String text){view=v;recognized=text;}
    }
    private void tick() {
        if (stopped) return;
        if (!valid()) {
            if (allowed() && missedFocus++<1) {next(500);return;}
            endCode=ScreenFlow.keyboardSelected(service)?"inactive":"keyboard";
            close("已离开本次聊天，等待下一条微信通知");return;
        }
        missedFocus=0;
        final long previous=lastId,alreadyRead=readId;
        int editor=WhaleKeyboard.active();
        boolean emptyByEditor=editor>=0 && WhaleKeyboard.matches(editor,"");
        final boolean tryRead=!busy && previous!=0 && previous!=alreadyRead;
        ScreenCapture.once(service,this::valid,image -> {
            VisualCheck v=LocalOcr.inspect(service,image,seed,true,true);
            String text=null;
            if (!stopped && tryRead && v.canRead() && !v.rightLatest && v.rightId!=0 &&
                    v.rightBubble.bottom<v.bubble.top && v.incomingId==previous && v.send.isEmpty() &&
                    (v.inputEmpty || emptyByEditor) && turnsAnchor==v.rightId)
                text=LocalOcr.read(service,image,v);
            return new Scan(v,text);
        },this::check,error -> {
            if (stopped) return;
            if ((error==3 || error==-1) && failures++<2) {next(1300);return;}
            close(error==-3?"手机本地文字识别不可用，等待下一条通知":"屏幕不可用，已结束当前聊天的连续回复");
            service.followStats="error="+error;
        });
    }
    private volatile long turnsAnchor;
    private void check(Scan sample) {
        if (stopped) return;
        samples++;
        failures=0;
        VisualCheck v=sample.view;
        lastGeometry="title="+v.headerScore+" field="+!v.field.isEmpty()+" empty="+v.inputEmpty+" right="+!v.rightBubble.isEmpty()+
            " latestRight="+v.rightLatest+" latestLeft="+v.last+" lines="+v.lines.size();
        long now=SystemClock.elapsedRealtime();
        if (!header.ready(now,v.headerScore>=85 && !v.field.isEmpty())) {
            // 微信会暂时以输入状态替换标题。只重查标题，不认领任何气泡。
            lastId=0;
            if (header.expired(now)) {endCode="title";close("会话标题长时间不匹配，等待下一条通知");return;}
            report("waiting_header");next(1100);return;
        }
        int editor=WhaleKeyboard.active();
        if (!v.send.isEmpty() || (!v.inputEmpty && !WhaleKeyboard.matches(editor,""))) {
            lastId=0;
            if (++nonEmpty<4) {report("waiting_empty");next(900);return;}
            endCode="draft";close("输入区已有内容，已停止连续回复");return;
        }
        nonEmpty=0;
        boolean below=v.canRead() && v.rightBubble.bottom<v.bubble.top;
        long id=below?v.incomingId:0;
        if (turnsAnchor==0 && v.rightLatest) turnsAnchor=v.rightId;
        TurnTracker.State state=turns.inspect(SystemClock.elapsedRealtime(),v.rightId,v.rightLatest,id,below);
        lastId=id;
        if (state==TurnTracker.State.LOST) {endCode="anchor";close("原来的对话位置已变化，等待下一条通知");return;}
        if (state==TurnTracker.State.WAIT_SENT && SystemClock.elapsedRealtime()-since>13000) {
            endCode="no_right";close("没看到右侧新回复，连续回复已停止，请核对微信");return;
        }
        report(state.name());
        if (busy && generated!=null) {
            if (turns.stillCurrent(pending) && id==pending) {
                Store.Entry reply=new Store.Entry(seed.chat,incoming,generated,rule.group,"正在复核聊天页新来信");
                reply.token=config.historyKey(rule);
                reply.roleName=config.roles.get(rule.role).title;
                store.add(reply);
                long bubble=pending;
                transfer=true;
                report("sending");
                close(null);
                service.continueInPlace(reply,window,revision,bubble);
                return;
            }
            generated=null;incoming=null;busy=false;
            turns.done(pending);pending=0;
            store.update("来信有变化，已放弃上一条生成结果");
        } else if (state==TurnTracker.State.NEW) {
            if (sample.recognized==null) {
                if (readId==id) turns.done(id); else turns.release(id);
            } else {
                readId=id;
                String text=sample.recognized;
                if (text.isEmpty()) {
                    report("uncertain");turns.done(id);
                    store.update("未能可靠识别最新来信，继续等待");
                } else {
                    String reason=rule.reason(rule.group,text);
                    if (reason.isEmpty()) reason=WeChatListener.acceptForeground(rule.name,text);
                    if (!reason.isEmpty()) {turns.done(id);store.update(reason);}
                    else generate(id,text);
                }
            }
        }
        next(state==TurnTracker.State.UNSTABLE?820:busy?1050:1650);
    }
    private void generate(long id,String text) {
        busy=true;pending=id;incoming=text;
        Store.History history=store.history(rule);
        report("generating");store.update("已从当前聊天收到新来信，正在生成回复");
        IO.execute(() -> {
            if (stopped || store.revision!=revision) return;
            try {
                String response=config.call(text,rule,history);
                main.post(() -> {
                    if (!stopped && allowed() && pending==id) generated=response;
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (stopped) return;
                    busy=false;incoming=null;turns.done(id);pending=0;store.update(Model.error(e));
                });
            }
        });
    }
}
