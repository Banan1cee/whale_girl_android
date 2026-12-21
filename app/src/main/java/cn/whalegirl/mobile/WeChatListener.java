package cn.whalegirl.mobile;

import cn.whalegirl.mobile.DiagnosticEvents.Kind;

import android.app.*;
import android.content.*;
import android.content.*;
import android.os.*;
import android.service.notification.*;
import java.util.*;
import java.util.concurrent.*;

public final class WeChatListener extends NotificationListenerService {
    // 系统回调、草稿和可回复的通知句柄只在主线程更新。工作线程只接收一次请求的快照。
    private static final ExecutorService IO = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private static final Policy.Gate gate = new Policy.Gate();
    private static WeChatListener live;
    private static long probeUntil;
    private final Map<String,Ticket> tickets = new HashMap<>();
    private Store store;
    static boolean connected() { return live!=null; }
    private static final BridgeLink recovery=new BridgeLink();
    private static final Handler retryHandler=new Handler(Looper.getMainLooper());
    private static Runnable retry;
    private static int requests,bindErrors,connections,losses;
    static boolean granted(Context context){
        try{
            NotificationManager nm=context.getSystemService(NotificationManager.class);
            return nm!=null&&nm.isNotificationListenerAccessGranted(new ComponentName(context,WeChatListener.class));
        }catch(RuntimeException denied){return false;}
    }
    static String binding(){
        return "listener="+connected()+" bindRequests="+requests+" bindErrors="+bindErrors+
                " connections="+connections+" losses="+losses;
    }
    private static void cancelRetry(){
        if(retry!=null)retryHandler.removeCallbacks(retry);
        retry=null;
    }
    static boolean slow(){return recovery.slow();}
    // Only called on the main thread. No permission change, no polling of old
    // notifications and no direct service launch. A bind never starts a reply.
    static void reconnect(Context c,boolean manual){
        Context app=c.getApplicationContext();
        if(connected()){cancelRetry();recovery.reset();return;}
        if(manual){cancelRetry();recovery.reset();}
        long now=SystemClock.elapsedRealtime();
        if(!manual&&now<recovery.retryAt)return;
        if(!recovery.due(granted(app),false,now)){cancelRetry();return;}
        cancelRetry();
        requests++;
        Diagnostics.record(app,Kind.REBIND);
        try{NotificationListenerService.requestRebind(new ComponentName(app,WeChatListener.class));}
        catch(RuntimeException e){bindErrors++;Diagnostics.record(app,Kind.BIND_FAILED);}
        if(recovery.retryAutomatically()){
            retry=()->{
                retry=null;
                if(!connected()){
                    reconnect(app,false);
                    Store.get(app).notifyUi();
                }
            };
            retryHandler.postDelayed(retry,Math.max(1,recovery.retryAt-now));
        }
    }
    @Override protected void dump(java.io.FileDescriptor fd,java.io.PrintWriter out,String[] args) {
        if (store==null) { out.println("Whale listener disconnected"); return; }
        Store.Config c=store.config;
        out.println("Whale listener enabled="+store.enabled+" auto="+c.auto+" sender="+ChatSender.connected()+
            " keyConfigured="+!c.sealed.isEmpty()+" active="+c.active()+" private="+c.count(false)+
            " groups="+c.count(true)+" roles="+c.roles.size()+" services="+Providers.ALL.length+" pending="+tickets.size()
            +" memory="+(c.deep?"enhanced":c.memory?"recent":"off")+" rounds="+c.turns+" budget="+c.budget
            +" limit="+c.outputTokens+" journalError="+store.memoryUnavailable());
    }
    static String probeText(Store state) {
        return Policy.probeText(SystemClock.elapsedRealtime(),probeUntil,state.probe);
    }
    static String acceptForeground(String title,String text) {
        return gate.accept(SystemClock.elapsedRealtime(),title,text,true);
    }
    static void recordSent(Store.Entry item) {
        gate.sent(SystemClock.elapsedRealtime(),item.chat,item.output);
    }
    static void invalidateAll() {
        ChatSender.cancel();
        if (live!=null) live.tickets.clear();
        probeUntil=0;
    }
    static void probe() {
        if (live == null) return;
        probeUntil = SystemClock.elapsedRealtime()+120_000;
        live.store.lastTitle="";
        live.store.probe="";
        live.store.notifyUi();
        live.main.postDelayed(() -> {
            if (probeUntil!=0 && SystemClock.elapsedRealtime()>=probeUntil) {
                probeUntil=0;
                if (live!=null) {
                    live.store.probe="检测超时，未收到微信通知";
                    live.store.notifyUi();
                }
            }
        },120_100);
    }

    @Override public void onListenerConnected() {
        cancelRetry();recovery.reset();connections++;
        live=this;
        store=Store.get(this);
        Diagnostics.record(this,Kind.BOUND);
        GroupDesk.notificationReady();
        store.notifyUi();
    }
    private void stopListening() {
        if (live!=this) return;
        boolean authorized=granted(this);
        Diagnostics.record(this,Kind.LOST);
        tickets.clear();probeUntil=0;live=null;losses++;
        // Notification tickets are invalid after a disconnect. A live verified
        // controls session can still receive new bubbles in the current chat.
        if(authorized&&GroupDesk.real()){
            GroupDesk.notificationLost();
        }else{
            invalidateAll();store.revision++;
        }
        if(authorized)reconnect(this,false);
        store.update(authorized?"通知服务断开，正在重连":"通知使用权已关闭");
    }
    @Override public void onListenerDisconnected() { stopListening(); }
    @Override public void onDestroy() { stopListening(); super.onDestroy(); }

    private static class Notice {
        String title="", body="";
        boolean group;
        Notification.Action action;
        RemoteInput field;
        PendingIntent open;
        @SuppressWarnings("deprecation")
        Notice(Notification n) {
            if ((n.flags & (Notification.FLAG_GROUP_SUMMARY | Notification.FLAG_ONGOING_EVENT))!=0 ||
                    Notification.CATEGORY_CALL.equals(n.category)) return;
            Bundle extras=n.extras;
            if (extras==null) return;
            title=Policy.clean(extras.getCharSequence(Notification.EXTRA_TITLE));
            String conversation=Policy.clean(extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE));
            group=extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION,false);
            if (!conversation.isEmpty() && (group || !conversation.equals(title))) {
                group=true;
                title=conversation;
            }
            String text=Policy.clean(extras.getCharSequence(Notification.EXTRA_TEXT));
            if (text.isEmpty()) text=Policy.clean(extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
            Parcelable[] raw=extras.getParcelableArray(Notification.EXTRA_MESSAGES);
            if (Build.VERSION.SDK_INT>=30 && raw!=null && raw.length>0) {
                List<Notification.MessagingStyle.Message> messages=Notification.MessagingStyle.Message.getMessagesFromBundleArray(raw);
                if (messages.isEmpty()) return;
                Notification.MessagingStyle.Message last=messages.get(messages.size()-1);
                // MessagingStyle 中没有发送者的气泡来自本机。
                if (last.getSenderPerson()==null || last.getDataUri()!=null) return;
                text=Policy.clean(last.getText());
            } else if (raw!=null && raw.length>0) {
                // Android 9 和 10 未提供 getMessagesFromBundleArray。缺失发送者时保守跳过。
                if (!(raw[raw.length-1] instanceof Bundle)) return;
                Bundle last=(Bundle)raw[raw.length-1];
                if (last.getParcelable("sender_person")==null && last.getCharSequence("sender")==null) return;
                if (last.containsKey("uri")) return;
                text=Policy.clean(last.getCharSequence("text"));
            }
            body=Policy.content(text);
            open=n.contentIntent;
            if (n.actions==null) return;
            for (Notification.Action a:n.actions) {
                if (a==null || a.actionIntent==null || !Policy.WECHAT.equals(a.actionIntent.getCreatorPackage()) ||
                        !android.os.Process.myUserHandle().equals(a.actionIntent.getCreatorUserHandle())
                        || a.getRemoteInputs()==null) continue;
                if (Build.VERSION.SDK_INT>=31 && a.actionIntent.isImmutable()) continue;
                if (a.getSemanticAction()!=Notification.Action.SEMANTIC_ACTION_REPLY &&
                        !Policy.clean(a.title).matches("(?i)回复|快捷回复|直接回复|回覆|reply|quick reply")) continue;
                for (RemoteInput r:a.getRemoteInputs()) {
                    if (r.getAllowFreeFormInput()) { action=a; field=r; return; }
                }
            }
        }
    }

    // 由「添加会话」里的按钮触发，只在内存中列出本用户现有通知的标题。
    static Map<String,Boolean> visibleChats() {
        Map<String,Boolean> result=new LinkedHashMap<>();
        if (live==null) return result;
        try {
            StatusBarNotification[] active=live.getActiveNotifications();
            if (active!=null) for (StatusBarNotification a:active) {
                if (!Policy.WECHAT.equals(a.getPackageName()) || !android.os.Process.myUserHandle().equals(a.getUser())) continue;
                Notice n=new Notice(a.getNotification());
                if (!Policy.generic(n.title)) result.put(n.title,n.group);
            }
        } catch (RuntimeException ignored) {}
        return result;
    }

    // A navigation hint can never reply. Re-read this exact active notification
    // just before opening WeChat. No stored extras, deep links or injected text.
    static final class ChatLink {
        private final String key,title,body;
        private final long post;
        private final boolean group;
        private final PendingIntent open;
        ChatLink(StatusBarNotification sbn,Notice n){
            key=sbn.getKey();title=n.title;body=n.body;post=sbn.getPostTime();open=n.open;group=n.group;
        }
        String visit(GroupQueue.Lane target){
            WeChatListener listener=live;
            if(listener==null||Build.VERSION.SDK_INT<31||open==null
                    ||!target.notified||!target.dirty||target.lastNotice!=post||!target.hint.equals(body)
                    ||!ChatMatch.header(target.rule.name,title,target.rule.group)
                    ||!target.rule.reason(group,body).isEmpty())return "mismatch";
            try{
                if(!open.isActivity()||!Policy.WECHAT.equals(open.getCreatorPackage())
                        ||!android.os.Process.myUserHandle().equals(open.getCreatorUserHandle()))return "creator";
                StatusBarNotification[] found=listener.getActiveNotifications(new String[]{key});
                if(found==null||found.length!=1||!key.equals(found[0].getKey())
                        ||!Policy.WECHAT.equals(found[0].getPackageName())
                        ||!android.os.Process.myUserHandle().equals(found[0].getUser()))return "inactive";
                Notice now=new Notice(found[0].getNotification());
                long age=System.currentTimeMillis()-post;
                if(age<0||age>15000||group!=now.group||!open.equals(now.open)
                        ||!Policy.sameNotification(title,body,post,now.title,now.body,found[0].getPostTime()))return "updated";
                if(!GroupDesk.real()||live!=listener)return "paused";
                open.send();
                return "opened";
            }catch(PendingIntent.CanceledException|RuntimeException unavailable){return "unavailable";}
        }
    }
    private static class Ticket {
        final String key;
        final Notice notice;
        final int revision;
        final long postTime, created=SystemClock.elapsedRealtime();
        Store.Entry entry;
        Ticket(StatusBarNotification sbn, Notice notice, int revision) {
            key=sbn.getKey(); postTime=sbn.getPostTime(); this.notice=notice; this.revision=revision;
        }
    }
    private void discard(String key) {
        if (tickets.remove(key)!=null) store.notifyUi();
    }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        if (live==this && sbn!=null && Policy.WECHAT.equals(sbn.getPackageName())) discard(sbn.getKey());
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (live!=this || sbn==null || !Policy.WECHAT.equals(sbn.getPackageName()) ||
                !android.os.Process.myUserHandle().equals(sbn.getUser())) return;
        if(GroupDesk.real()){
            try{
                Notice notice=new Notice(sbn.getNotification());
                GroupDesk.notifyOther(notice.title,notice.group,notice.body,sbn.getPostTime(),new ChatLink(sbn,notice));
            }catch(RuntimeException ignored){}
            return;
        }
        if (!store.enabled && SystemClock.elapsedRealtime()>=probeUntil) return;
        try { receive(sbn); }
        catch (RuntimeException e) { Diagnostics.record(this,Kind.BAD_NOTICE); discard(sbn.getKey()); store.update("无法解析此微信通知"); }
    }
    private void receive(StatusBarNotification sbn) {
        long now=SystemClock.elapsedRealtime();
        Notice n=new Notice(sbn.getNotification());
        Ticket previous=tickets.get(sbn.getKey());
        if (previous!=null && Policy.sameNotification(previous.notice.title,previous.notice.body,previous.postTime,
                n.title,n.body,sbn.getPostTime())) return;
        // 微信可能复用同一通知 ID，旧回复不能应用到更新后的通知上。
        discard(sbn.getKey());
        ChatSender.supersede(n.title,n.body);
        if (now<probeUntil) {
            if (n.title.isEmpty()) return;
            probeUntil=0;
            store.lastTitle=Policy.generic(n.title) ? "" : n.title;
            store.probe=(store.lastTitle.isEmpty() ? "无明确标题" : n.title) +
                (n.body.isEmpty() ? "  ·  正文不可用" : "  ·  有正文") +
                (n.action==null ? (n.open!=null ? "  ·  可尝试界面发送" : "  ·  无发送入口") : "  ·  有快捷回复");
            store.notifyUi();
            return;
        }
        if (!store.enabled || n.title.isEmpty()) return;
        long age=System.currentTimeMillis()-sbn.getPostTime();
        if (age<0 || age>Policy.MAX_AGE) return;
        Store.Config c=store.config;
        ChatRule rule=c.rules.get(n.title);
        if (rule==null) { store.update("会话未加入名单"); return; }
        if (!c.roles.containsKey(rule.role)) { store.update("人设不可用，请重新选择"); return; }
        String reason=rule.reason(n.group,n.body);
        if (!reason.isEmpty()) { store.update(reason); return; }
        n.group=rule.group;
        if (ChatSender.following(n.title)) return;
        reason=gate.accept(now,n.title,n.body);
        if (!reason.isEmpty()) { store.update(reason); return; }
        tickets.values().removeIf(old -> old.notice.title.equals(n.title));
        Ticket t=new Ticket(sbn,n,store.revision);
        tickets.put(t.key,t);
        main.postDelayed(() -> { if (tickets.get(t.key)==t) discard(t.key); },Policy.MAX_AGE);
        Store.History history=store.history(rule);
        store.update("鲸鲸正在组织回复…");
        IO.execute(() -> {
            if (t.revision!=store.revision || SystemClock.elapsedRealtime()-t.created>Policy.MAX_AGE) return;
            try {
                String reply=c.call(n.body,rule,history);
                main.post(() -> {
                    if (live!=this || store.revision!=t.revision || !store.enabled) return;
                    boolean valid=current(t);
                    t.entry=new Store.Entry(n.title,n.body,reply,n.group,!valid?"通知已更新或失效":
                            n.action!=null?"待确认":"已生成草稿");
                    t.entry.token=c.historyKey(rule);
                    t.entry.roleName=c.roles.get(rule.role).title;
                    store.add(t.entry);
                    if (valid && c.auto && submit(t)) return;
                    if (!t.entry.submitted) DraftAlert.show(this);
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (live==this && store.revision==t.revision) store.update(Model.error(e));
                });
            }
        });
    }
    private boolean current(Ticket t) {
        return Policy.current(t.revision,store.revision,
            SystemClock.elapsedRealtime()-t.created,store.enabled,tickets.get(t.key)==t);
    }
    private static Ticket find(Store.Entry entry) {
        if (live!=null && !entry.submitted) {
            for (Ticket t:live.tickets.values()) if (t.entry==entry && t.notice.action!=null && live.current(t)) return t;
        }
        return null;
    }
    static boolean canSend(Store.Entry e) { return find(e)!=null; }
    static void send(Store.Entry e) {
        Ticket ticket=find(e);
        if (ticket!=null) live.submit(ticket);
    }
    private boolean submit(Ticket t) {
        if (!current(t) || t.entry.submitted) return false;
        tickets.remove(t.key);
        t.entry.note="通知已失效，请复制回复";
        try {
            // 提交前再读系统当前通知，所有条件都匹配才允许使用本次的快捷回复动作。
            StatusBarNotification[] active=getActiveNotifications(new String[]{t.key});
            if (active!=null && active.length==1 && t.key.equals(active[0].getKey()) &&
                    Policy.WECHAT.equals(active[0].getPackageName()) &&
                    android.os.Process.myUserHandle().equals(active[0].getUser())) {
                Notice now=new Notice(active[0].getNotification());
                boolean same=Policy.sameNotification(t.notice.title,t.notice.body,t.postTime,
                        now.title,now.body,active[0].getPostTime());
                if (same && t.notice.action==null && now.action==null && store.config.auto &&
                        Objects.equals(now.open,t.notice.open)) {
                    if (ChatSender.begin(now.open,t.entry,t.revision)) return true;
                } else if (same && t.notice.action!=null && now.action!=null &&
                        now.action.actionIntent.equals(t.notice.action.actionIntent) &&
                        now.field.getResultKey().equals(t.notice.field.getResultKey())) {
                    Bundle results=new Bundle();
                    results.putCharSequence(now.field.getResultKey(),t.entry.output);
                    Intent data=new Intent();
                    RemoteInput.addResultsToIntent(new RemoteInput[]{now.field},data,results);
                    RemoteInput.setResultsSource(data,RemoteInput.SOURCE_FREE_FORM_INPUT);
                    now.action.actionIntent.send(this,0,data);
                    t.entry.submitted=true;
                    t.entry.note="已提交给微信，送达未知";
                    gate.sent(SystemClock.elapsedRealtime(),t.entry.chat,t.entry.output);
                }
            }
        } catch (Exception e) { t.entry.note="提交失败，请先在微信核对"; }
        store.changed(t.entry);
        return t.entry.submitted;
    }
}
