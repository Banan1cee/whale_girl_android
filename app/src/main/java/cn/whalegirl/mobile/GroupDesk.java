package cn.whalegirl.mobile;

import cn.whalegirl.mobile.DiagnosticEvents.Kind;

import android.accessibilityservice.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.view.accessibility.*;
import android.widget.Toast;
import java.util.*;
import java.util.concurrent.*;

/** Lifetime is a single locally approved session. The notification responder stays OFF. */
final class GroupDesk implements GroupDriver.Port {
    static final String ACTION="cn.whalegirl.mobile.OPEN_GROUPS";
    private static final String TB="com.google.android.marvin.talkback";
    private static GroupDesk running;
    private static String report="",summary="idle";
    private static ChatSender service;
    private static FloatPanel panel;
    private final ChatSender host;
    private final Store store;
    private final int rev;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final GroupQueue queue;
    private final GroupDriver driver;
    private Store.Entry pendingEcho;
    private String pendingSpeaker="";
    private final Map<GroupQueue.Lane,WeChatListener.ChatLink> links=new HashMap<>();
    private final boolean readOnly;
    private final long created=SystemClock.elapsedRealtime();
    private long started, invalidSince, startedWall,permissionCheck;
    private boolean hadNotificationAccess;
    private final BridgeLink.Panel panelHealth=new BridgeLink.Panel();
    private boolean launched,firstWindow,standby;
    private long returningUntil;
    private int scans,visible,failed,peakRows,peakNames,edits;
    private final Map<String,Stat> stats=new LinkedHashMap<>();
    private final ExecutorService workers;
    private volatile boolean cancelled;
    static final class Stat {
        boolean row,clickable,preview,chat,proof,back,writable;
        int badge,peak,passed,words;
    }
    private GroupDesk(ChatSender h,Collection<ChatRule> targets,boolean read){
        host=h;store=Store.get(h);rev=store.revision;readOnly=read;
        queue=new GroupQueue(targets,store.config.merge);driver=new GroupDriver(queue,this);
        for(String name:queue.groups.keySet())stats.put(name,new Stat());
        workers=read?null:Executors.newFixedThreadPool(3);
    }
    static boolean on(Context c){
        AccessibilityManager a=c.getSystemService(AccessibilityManager.class);
        if(a==null||!a.isTouchExplorationEnabled())return false;
        for(AccessibilityServiceInfo info:a.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)){
            ComponentName n=ComponentName.unflattenFromString(String.valueOf(info.getId()));
            if(n!=null&&TB.equals(n.getPackageName())&&n.getClassName().endsWith(".TalkBackService"))return true;
        }
        return false;
    }
    static boolean hasReader(Context c){
        try{
            AccessibilityManager manager=c.getSystemService(AccessibilityManager.class);
            if(manager!=null)for(AccessibilityServiceInfo info:manager.getInstalledAccessibilityServiceList()){
                ComponentName n=ComponentName.unflattenFromString(String.valueOf(info.getId()));
                if(n!=null&&TB.equals(n.getPackageName())&&n.getClassName().endsWith(".TalkBackService"))
                    return true;
            }
        }catch(RuntimeException ignored){}
        return false;
    }
    static String readerStatus(Context c){
        return hasReader(c)?"已识别 · 未开启":"未识别适配的读屏";
    }
    static void settings(Context c){
        try{
            Intent i=new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
            i.putExtra(Intent.EXTRA_COMPONENT_NAME,new ComponentName(TB,TB+".TalkBackService").flattenToString());
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);c.startActivity(i);
        }catch(RuntimeException e){
            try{c.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
            catch(RuntimeException ex){Toast.makeText(c,"请在系统设置搜索 TalkBack",Toast.LENGTH_SHORT).show();}
        }
    }
    static void connect(ChatSender h){
        if(service!=null)detach(service);
        Diagnostics.record(h,Kind.CONNECT);
        service=h;panel=new FloatPanel(h);
        TalkBackLink.attach(h);
        WeChatListener.reconnect(h,false);
        if(!TalkBackLink.enabled(h)&&wantsPanel(h))panel.show();
    }
    static void detach(ChatSender h){
        if(service!=h)return;
        Diagnostics.record(h,Kind.DISCONNECT);
        TalkBackLink.detach();
        stop("无障碍服务断开");
        if(panel!=null)panel.hide();panel=null;service=null;
    }
    static SharedPreferences pref(Context c){return c.getSharedPreferences("group_ui",Context.MODE_PRIVATE);}
    static boolean trial(){return TouchTrial.arm(service);}
    static void trialWindow(boolean visible){if(panel!=null){if(visible)panel.show();else panel.hide();}}
    static boolean trialReady(){return panel!=null&&panel.attached();}
    static void hideForStandby(){if(panel!=null)panel.hide();}
    static boolean wantsPanel(Context c){
        // In 0.7.0 closing the bar inadvertently persisted "show=false".
        // A new setting distinguishes explicit opt-out from temporary dismissal.
        return pref(c).getBoolean(BridgeLink.PANEL_SETTING,true);
    }
    static void restorePanel(){if(panel!=null&&wantsPanel(service))panel.show();}
    private void ensurePanel(long now){
        if(readOnly||panel==null)return;
        if(panelHealth.retry(wantsPanel(host),panel.attached(),now)){
            panel.hide();panel.show();redraw();
        }
    }
    static Object session(){return running;}
    static ArrayList<ChatRule> targets(){
        ArrayList<ChatRule> items=new ArrayList<>();
        if(running!=null)for(GroupQueue.Lane lane:running.queue.groups.values())items.add(lane.rule);
        return items;
    }
    static boolean floating(){return panel!=null&&panel.shown();}
    static void redraw(){if(panel!=null)panel.refresh();}
    static boolean active(){return running!=null;}
    static boolean real(){return running!=null&&!running.readOnly;}
    static long elapsed(){return active()?SystemClock.elapsedRealtime()-running.created:0L;}
    private int initiated,generated,filled,submitted,apiErrors,recentIncluded;
    private String errorKind="none";
    private String hint="",structure="0";
    private boolean canWrite,hasTitle;
    static String hint(){return active()?running.hint:"";}
    static String counts(){
        int accepted=0,posted=0,skipped=0;
        if(running!=null)for(GroupQueue.Lane l:running.queue.groups.values()){
            accepted+=l.processed;posted+=l.posted;skipped+=l.skipped;
        }
        return "命中 "+accepted+"  ·  点击发送 "+posted+"  ·  跳过 "+skipped;
    }
    static String label(){
        if(!active())return "已暂停";
        if(!running.launched)return "等待开启 TalkBack";
        return running.readOnly?"只读运行中":"自动回复中";
    }
    static String result(){return active()?running.details():report;}
    static String debug(){return active()?running.metrics():summary;}
    static void stop(String reason){
        GroupDesk g=running;
        if(g==null)return;
        running=null;g.cancelled=true;
        g.ui.removeCallbacksAndMessages(null);
        if(g.workers!=null)g.workers.shutdownNow();
        summary="active=false "+g.metrics();report=reason+"\n"+g.details();
        g.endTrace(reason);
        g.links.clear();g.queue.close();redraw();g.store.update(reason);
    }
    static void notificationLost(){
        GroupDesk g=running;
        if(g==null||g.readOnly)return;
        g.links.clear();
        for(GroupQueue.Lane l:g.queue.groups.values()){
            if(l.notified&&l.dirty)l.miss("通知已断开，等待新消息");
        }
        if(g.standby){g.hint="通知重连中";redraw();}
        g.later(100);
    }
    static void notificationReady(){
        GroupDesk g=running;
        if(g==null||g.readOnly)return;
        g.hadNotificationAccess=true;
        if(g.standby){
            g.startedWall=System.currentTimeMillis();
            g.hint="等待微信通知";redraw();
        }
        g.later(100);
    }
    private String standbyText(){
        return BridgeLink.waitLabel(hadNotificationAccess,WeChatListener.connected(),WeChatListener.slow());
    }
    static void notifyOther(String title,boolean group,String body,long posted,WeChatListener.ChatLink link){
        GroupDesk g=running;
        if(g==null||g.returningUntil>0||!g.mayAct()||posted<g.startedWall)return;
        long age=System.currentTimeMillis()-posted;
        if(age<0||age>15000)return;
        boolean accepted=g.driver.signal(title,group,body,posted,SystemClock.elapsedRealtime());
        Diagnostics.record(g.host,g.queue.noticeResult);
        if(accepted){
            for(GroupQueue.Lane l:g.queue.groups.values())
                if(l.notified&&l.lastNotice==posted&&ChatMatch.header(l.rule.name,title,l.rule.group))g.links.put(l,link);
            g.later(30);
        }
    }
    static void event(){
        GroupDesk g=running;
        if(g!=null&&g.launched && (Build.VERSION.SDK_INT<29||!g.ui.hasCallbacks(g.early)))g.ui.postDelayed(g.early,65);
    }
    static boolean start(List<ChatRule> selected,boolean read){
        if(service==null||active()||TouchTrial.active()||ChatSender.reading())return false;
        if(!read&&(!TalkBackLink.approved(service)||!TalkBackLink.selected(service).equals(selected)||!on(service)))return false;
        Store s=Store.get(service);
        if(s.enabled||selected.isEmpty()||selected.size()>FollowState.MAX_CHATS||(!read&&(!s.config.ready()||s.config.resting())))return false;
        Set<String> unique=new HashSet<>();
        for(ChatRule r:selected)if(!unique.add(r.name)||r.mode==ChatRule.OFF)return false;
        if(TalkBackLink.enabled(service)&&!on(service))return false;
        for(ChatRule r:selected)if(s.config.rules.get(r.name)!=r||!s.roles.containsKey(r.role))return false;
        WeChatListener.invalidateAll();
        GroupDesk g=new GroupDesk(service,selected,read);
        running=g;report="";TalkBackLink.sessionStarted();
        Diagnostics.record(service,read?Kind.READ:Kind.START,selected.size());
        if(!read){
            g.hadNotificationAccess=WeChatListener.granted(service);
            WeChatListener.reconnect(service,false);
            g.panelHealth.reset(SystemClock.elapsedRealtime());
            restorePanel();
        }
        redraw();
        if(!TalkBackLink.enabled(service)&&!on(service))settings(service);
        g.ui.postDelayed(g.loop,250);s.notifyUi();return true;
    }
    private final Runnable early=this::run;
    private final Runnable loop=this::run;
    private void later(int ms){ui.removeCallbacks(loop);ui.removeCallbacks(early);if(running==this)ui.postDelayed(loop,ms);}
    private boolean valid(){return running==this&&service==host&&store.revision==rev&&!store.enabled&&host.groupUnlocked()
            &&(readOnly||TalkBackLink.approved(host)&&FollowState.authorized(FollowState.scope(targets()),TalkBackLink.selected(host)));}
    private void returnForNotice(long now){
        Intent home=new Intent(host,MainActivity.class).setAction(ACTION)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try{
            host.startActivity(home);
            returningUntil=now+3000;
            Diagnostics.record(host,Kind.PARK);
        }catch(RuntimeException denied){Diagnostics.record(host,Kind.PARK_FAILED);}
    }
    @android.annotation.TargetApi(33)
    private void refreshTitle(AccessibilityNodeInfo root){
        boolean accepted=false;
        try{accepted=host.clearCachedSubtree(root);}catch(RuntimeException ignored){}
        Diagnostics.record(host,Kind.REFRESH_TITLE,accepted?1:0);
    }
    private void run(){
        if(running!=this)return;
        try{
            long now=SystemClock.elapsedRealtime();
            if(!valid()){stop("手机锁定或设置变化，本轮已暂停");return;}
            if(!readOnly&&store.config.resting()){stop("进入免打扰时段，已取消本轮自动回复");return;}
            if(!on(host)){
                if(TalkBackLink.enabled(host)||launched||now-created>90000){stop("读屏已关闭或等待超时，本轮已暂停");return;}
                later(350);return;
            }
            ensurePanel(now);
            if(!readOnly&&now>=permissionCheck){
                permissionCheck=now+2400;
                boolean granted=WeChatListener.granted(host);
                if(hadNotificationAccess&&!granted){stop("通知使用权已关闭，本轮已暂停");return;}
                hadNotificationAccess=granted;
                if(granted&&!WeChatListener.connected())WeChatListener.reconnect(host,false);
            }
            if(!launched){
                Intent i=host.getPackageManager().getLaunchIntentForPackage(Policy.WECHAT);
                if(i==null){stop("未找到微信入口");return;}
                launched=true;started=now;startedWall=System.currentTimeMillis();
                boolean inWechat=host.groupWindow()!=null;
                standby=BridgeLink.waitAtHome(readOnly,inWechat,store.ui!=null,Build.VERSION.SDK_INT);
                Diagnostics.record(host,standby?Kind.STANDBY:Kind.ENTER);
                if(standby)hint=standbyText();
                redraw();store.notifyUi();
                if(!inWechat&&!standby)host.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                later(350);return;
            }
            if(readOnly&&now-started>=300000){stop("5 分钟只读测试结束");return;}
            AccessibilityNodeInfo root=host.groupWindow();
            // Require the dashboard to actually resume before accepting a fresh
            // notification. In particular, never replay the timed-out list item.
            if(returningUntil>0){
                if(root==null&&store.ui!=null)invalidSince=0;
                else if(now<returningUntil){later(200);return;}
                else Diagnostics.record(host,Kind.PARK_FAILED);
                returningUntil=0;
            }
            if(!standby&&driver.canRearm()&&BridgeLink.waitAtHome(readOnly,root!=null,store.ui!=null,Build.VERSION.SDK_INT)){
                driver.rearm(now);links.clear();standby=true;invalidSince=0;
                Diagnostics.record(host,Kind.STANDBY);
                startedWall=System.currentTimeMillis();hint=standbyText();redraw();store.notifyUi();
            }
            if(standby){
                if(root!=null){
                    standby=false;started=now;
                }else if(store.ui!=null){
                    invalidSince=0;
                    if(!WeChatListener.connected()){
                        String waiting=standbyText();
                        if(!waiting.equals(hint)){hint=waiting;redraw();store.notifyUi();}
                        later(500);return;
                    }
                    if(driver.firstNotice(now)){
                        standby=false;started=now;hint="核对目标会话";redraw();
                    }else if(linkFailures>0&&!hint.equals("通知入口失效")){
                        hint="通知入口失效";redraw();
                    }
                    later(400);return;
                }else{
                    if(invalidSince==0)invalidSince=now;
                    else if(now-invalidSince>=1600){stop("已离开鲸鲸，等待结束");return;}
                    later(250);return;
                }
            }
            if(root==null){
                if(!readOnly&&(firstWindow||now-started>7000)){
                    if(invalidSince==0){
                        invalidSince=now;driver.windowMissing();Diagnostics.record(host,host.otherForeground?Kind.OTHER_WINDOW:Kind.FOCUS_LOST);
                    }else if(now-invalidSince>driver.windowGrace()){stop("已离开微信，本轮已暂停");return;}
                }
                later(400);return;
            }
            if(invalidSince>0)Diagnostics.record(host,Kind.FOCUS_BACK,(int)Math.min(999999,now-invalidSince));
            firstWindow=true;invalidSince=0;
            GroupPage f=new GroupPage(root,queue.groups.keySet(),host.groupTitle(root));
            observe(f);
            if(f.editors==1){
                structure=f.structural()+" buttons="+f.buttons;canWrite=f.writable;hasTitle=f.headerParts>0;
            }
            String prev=hint;
            GroupQueue.Lane current=queue.groups.get(f.group);
            hint=f.incomplete||f.visible==0?"控件不可用":f.duplicate?"同名会话":f.list()?"列表已匹配":
                    current!=null&&f.chat(current.rule)?(f.last()==null?"等待文字":"会话已匹配"):
                    f.editors>0?(f.titles>0?"类型未匹配":"标题未匹配"):"等会话列表";
            if(!readOnly){
                if(!on(host)){stop("读屏已关");return;}
                if(!valid()){stop("操作条件变化");return;}
                if(driver.retryHeading(f,now)&&Build.VERSION.SDK_INT>=33)refreshTitle(root);
                driver.step(f,now);
                if(driver.canRearm()&&driver.takePanelRecovery(f,Build.VERSION.SDK_INT,
                        hadNotificationAccess&&WeChatListener.connected())&&mayAct())returnForNotice(now);
                if(driver.phase==GroupDriver.Phase.STOP){
                    Toast.makeText(host,driver.problem,Toast.LENGTH_SHORT).show();
                    stop(driver.problem);return;
                }
                if(!driver.started&&now-started>=30000&&driver.phase==GroupDriver.Phase.LIST){
                    hint=f.editors>0?"等可核对的标题":"等已选会话";
                }
                if(driver.ready(f))for(GroupQueue.Call call:queue.issue(now))request(call);
                if(driver.stay&&driver.selected!=null)hint=driver.selected.state;
                if(driver.phase==GroupDriver.Phase.BACK)hint=driver.unwindTo==null?"返回找新消息":"收起聊天卡片";
                if(driver.phase==GroupDriver.Phase.OPEN)hint=f.missingHeading()?"重新核对标题":"核对目标会话";
                if(driver.phase==GroupDriver.Phase.FILLED)hint="核对输入框"+driver.selected.progress();
                if(driver.phase==GroupDriver.Phase.VERIFY)hint="核对回显"+driver.selected.progress();
                if(!driver.waiting().isEmpty())hint=driver.waiting();
            }
            trace(f);
            if(driver.canRearm()&&f.editors==1&&f.titles==0)hint=returningUntil>0?"返回等新通知":"未核实·回面板";
            if(!hint.equals(prev)){
                redraw();
                if(!readOnly&&!floating()&&("等待新消息".equals(hint)||"请检查微信草稿".equals(hint)))
                    Toast.makeText(host,hint,Toast.LENGTH_SHORT).show();
            }
            later(readOnly?1600:driver.phase==GroupDriver.Phase.LIST&&driver.stable.isEmpty()?650:200);
        }catch(RuntimeException ex){failed++;stop("界面暂不可用，本轮已暂停");}
    }
    private void request(GroupQueue.Call call){
        initiated++;
        final long requestedAt=SystemClock.elapsedRealtime();
        Diagnostics.record(host,Kind.REQUEST);
        final Store.Config config=store.config;
        final Store.History history=store.history(call.rule,call.speaker);
        workers.execute(() -> {
            if(cancelled||Thread.currentThread().isInterrupted()||store.revision!=rev||config.resting())return;
            String reply="",message="";
            try{reply=config.call(call.prompt,call.rule,history,true);}catch(Exception e){message=Model.error(e);}
            if(cancelled)return;
            final String answer=reply,problem=message;
            ui.post(() -> {
                if(!valid())return;
                GroupQueue.Lane lane=queue.groups.get(call.rule.name);
                boolean current=lane.worker==call&&lane.version==call.version;
                if(current){
                    recentIncluded=history.included;
                    Diagnostics.record(host,Kind.CONTEXT,recentIncluded);
                }
                queue.finish(call,answer,SystemClock.elapsedRealtime());
                if(current&&!problem.isEmpty()){
                    lane.state=problem;apiErrors++;
                    errorKind=problem.contains("HTTP")?"http":problem.contains("超时")?"timeout":
                        problem.contains("网络")?"network":problem.contains("格式")?"format":problem.contains("密钥")?"key":"output";
                }
                if(!current)Diagnostics.record(host,Kind.OBSOLETE);
                else if(!lane.answer.isEmpty()){
                    generated++;
                    Diagnostics.record(host,Kind.ANSWER,(int)Math.min(999999,SystemClock.elapsedRealtime()-requestedAt),
                            DiagnosticEvents.lengthBand(lane.whole.length()));
                    if(lane.multi())Diagnostics.record(host,Kind.PARTS,lane.parts.size());
                }else if(problem.matches("^模型返回 HTTP [1-5][0-9]{2}.*")){
                    int offset="模型返回 HTTP ".length();
                    Diagnostics.record(host,Kind.HTTP,Integer.parseInt(problem.substring(offset,offset+3)));
                }else Diagnostics.record(host,problem.isEmpty()?Kind.OUTPUT:failure());
                later(50);
            });
        });
    }
    private boolean mayAct(){return !readOnly&&valid()&&launched&&on(host)&&!store.config.resting();}
    private int linkFailures;
    private String lastLink="none";
    @Override public boolean openNotice(GroupQueue.Lane lane){
        WeChatListener.ChatLink link=links.remove(lane);
        if(link==null||!mayAct())return false;
        lastLink=link.visit(lane);
        if("opened".equals(lastLink)){Diagnostics.record(host,Kind.DIRECT);return true;}
        Diagnostics.record(host,Kind.LINK_FAILED);
        linkFailures++;return false;
    }
    @Override public boolean click(AccessibilityNodeInfo n){
        return n!=null&&mayAct()&&Policy.WECHAT.equals(String.valueOf(n.getPackageName()))&&n.isVisibleToUser()
            && n.isEnabled()&&n.isClickable()&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
    @Override public boolean advance(GroupPage f,ChatRule rule,String draft){
        if(!mayAct()||driver.phase!=GroupDriver.Phase.FILLED||driver.selected==null
                ||driver.selected.rule!=rule||f.byContinuity||!f.chat(rule)||!f.canAdvance()
                ||f.window!=driver.stayWindow||!f.draftEquals(draft)||draft.isEmpty())return false;
        AccessibilityNodeInfo n=f.messageList;
        if(!n.refresh()||!f.editor.refresh()||!f.draftEquals(draft)||!mayAct()
                ||n.getWindowId()!=f.window||!Policy.WECHAT.equals(String.valueOf(n.getPackageName()))
                ||n.isEditable()||n.isPassword()||!f.canAdvance())return false;
        boolean moved=n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD.getId());
        Diagnostics.record(host,Kind.BOTTOM,moved?1:0);
        return moved;
    }
    @Override public boolean reveal(AccessibilityNodeInfo n){
        AccessibilityNodeInfo.AccessibilityAction action=AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN;
        // The WeChat text view sometimes delegates SHOW_ON_SCREEN to its
        // immediate row container. Never scroll arbitrary chat history.
        for(int i=0;i<3&&n!=null;i++,n=n.getParent()){
            if(!mayAct()||n.getWindowId()!=driver.stayWindow||!Policy.WECHAT.equals(String.valueOf(n.getPackageName()))
                    ||!n.isVisibleToUser()||!n.isEnabled()||n.isPassword()||n.isEditable()||n.isScrollable()
                    ||n.getCollectionInfo()!=null)return false;
            if(n.getActionList().contains(action))return n.performAction(action.getId());
        }
        return false;
    }
    @Override public boolean retract(GroupPage f,ChatRule rule,String expected){
        try{
            if(!mayAct()||driver.phase!=GroupDriver.Phase.FILLED||driver.selected==null||driver.selected.rule!=rule
                    ||f.byContinuity||!f.chat(rule)||!f.draftEquals(expected)||expected.isEmpty())return false;
            // Re-read identity and the actual field immediately before the one
            // destructive write. A user edit, even one space, invalidates it.
            AccessibilityNodeInfo root=host.groupWindow();
            if(root==null||root.getWindowId()!=f.window)return false;
            GroupPage live=new GroupPage(root,queue.groups.keySet(),host.groupTitle(root));
            if(!live.chat(rule)||live.byContinuity||!live.writable||!live.editor.equals(f.editor)
                    ||!live.draftEquals(expected)||!live.editor.refresh())return false;
            AccessibilityNodeInfo editor=live.editor;
            if(!mayAct()||!editor.isEnabled()||!editor.isVisibleToUser()||!editor.isEditable()||editor.isPassword()
                    ||editor.getWindowId()!=f.window||!Policy.WECHAT.equals(String.valueOf(editor.getPackageName()))
                    ||!live.draftEquals(expected))return false;
            Bundle b=new Bundle();
            b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"");
            return editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b);
        }catch(RuntimeException changed){return false;}
    }
    @Override public boolean fill(AccessibilityNodeInfo editor,String text){
        if(!mayAct()||Policy.answer(text).isEmpty()||!editor.isEnabled()||!editor.isVisibleToUser()||editor.isPassword()
                ||!Policy.WECHAT.equals(String.valueOf(editor.getPackageName()))||!editor.isShowingHintText()&&editor.getText()!=null&&editor.getText().length()>0)return false;
        Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);
        boolean wrote=editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b);
        if(wrote){filled++;Diagnostics.record(host,Kind.FILL,DiagnosticEvents.lengthBand(text.length()));}
        return wrote;
    }
    @Override public void submitted(GroupQueue.Lane l){
        submitted++;Diagnostics.record(host,Kind.CLICK);
        Store.Entry e=new Store.Entry(l.rule.name,String.join("\n",l.lines),l.answer,l.rule.group,"微信桥接 · 已点击发送，送达未知");
        e.token=store.config.historyKey(l.rule);e.roleName=store.roles.get(l.rule.role).title;e.submitted=true;
        e.waitForEcho=true;pendingEcho=e;pendingSpeaker=l.speaker;
        // Multi-part replies become one history turn only after all echoes.
        if(!l.multi())store.add(e);
        else Diagnostics.record(host,Kind.PART,l.part+1,l.parts.size());
        WeChatListener.recordSent(e);
    }
    @Override public void echoed(GroupQueue.Lane l){
        Store.Entry e=pendingEcho;pendingEcho=null;
        if(e==null||!valid()||!l.lastOut.equals(e.output)||!l.rule.name.equals(e.chat)
                ||!store.config.historyKey(l.rule).equals(e.token))return;
        Diagnostics.record(host,Kind.ECHO);
        if(l.multi()){
            if(l.hasNext())return;
            Store.Entry combined=new Store.Entry(e.chat,e.input,l.whole,e.group,
                    "微信桥接 · "+l.parts.size()+" 条均已见本机回显");
            combined.token=e.token;combined.roleName=e.roleName;
            combined.submitted=true;combined.waitForEcho=true;combined.echoed=true;
            store.remember(combined,pendingSpeaker);pendingSpeaker="";
            store.add(combined);return;
        }
        e.echoed=true;e.note="微信桥接 · 已见本机回显";
        store.remember(e,pendingSpeaker);pendingSpeaker="";
        store.changed(e);
    }
    private Kind previousStage;
    private int lastW,lastH,lastFocus=-1,rollbacks,cleared,unknownEcho,paired,lateCount,restarts;
    private Kind failure(){
        switch(errorKind){
            case "timeout":return Kind.TIMEOUT;
            case "network":return Kind.NETWORK;
            case "format":return Kind.FORMAT;
            case "key":return Kind.KEY;
            default:return Kind.OUTPUT;
        }
    }
    private Kind stage(GroupPage f){
        if(driver.phase==GroupDriver.Phase.STOP)return Kind.STOP;
        if(f.incomplete||f.visible==0)return Kind.UNAVAILABLE;
        if(driver.awaitingClear)return Kind.DRAFT;
        if(driver.waitingKeyboard)return Kind.KEYBOARD;
        if(driver.obscured>=0)return Kind.HOLD;
        if(driver.waitingPosition)return Kind.NO_ANCHOR;
        if(driver.phase==GroupDriver.Phase.BACK)return Kind.BACK;
        if(driver.phase==GroupDriver.Phase.OPEN)
            return f.editors==1&&(f.titles!=1||f.conflicting)?Kind.NO_TITLE:Kind.OPEN;
        if(f.list())return Kind.LIST;
        if(f.editors!=1)return Kind.NO_EDITOR;
        if(f.titles!=1||f.conflicting)return Kind.NO_TITLE;
        if(driver.phase==GroupDriver.Phase.FILLED){
            if(!driver.layoutWait)return Kind.CHECK;
            if("tail".equals(driver.flow))return Kind.CLIPPED;
            if("send".equals(driver.flow))return Kind.BUTTON;
            if("rows".equals(driver.flow)||"bottom".equals(driver.flow))return Kind.WAIT_ROWS;
            return Kind.LAYOUT;
        }
        if(driver.phase==GroupDriver.Phase.VERIFY)return Kind.CLICK;
        GroupQueue.Lane lane=queue.groups.get(f.group);
        if(lane==null||!f.chat(lane.rule))return Kind.UNVERIFIED;
        switch(lane.state){
            case "消息过长":return Kind.TOO_LONG;
            case "连发超出范围":return Kind.BURST;
            case "跳过非普通文字":return Kind.INPUT_SKIP;
            case "未命中规则":return Kind.RULE;
            case "稍后处理":return Kind.THROTTLE;
            case "无法核对新来信":return Kind.MISSED;
        }
        return f.last()==null?Kind.EMPTY:Kind.READY;
    }
    // Log transitions, never the per-frame text or the free-form status label.
    private void trace(GroupPage f){
        int focus=0;
        try{if(f.editor!=null&&f.editor.isFocused())focus=1;}catch(RuntimeException ignored){}
        Kind next=stage(f);
        if(f.width!=lastW||f.height!=lastH){
            lastW=f.width;lastH=f.height;
            Diagnostics.record(host,lastW<lastH?Kind.PORTRAIT:Kind.LANDSCAPE,lastW,lastH);
        }
        if(driver.scrollFlags!=0&&(rollbacks!=driver.retractAttempts
                ||next==Kind.CLICK&&next!=previousStage)){
            Diagnostics.record(host,Kind.BOTTOM_RESULT,driver.proofOld,driver.proofCurrent,driver.proofCommon,
                    driver.scrollFlags,driver.proofPart,driver.proofTotal);
        }
        if(rollbacks!=driver.retractAttempts){rollbacks=driver.retractAttempts;Diagnostics.record(host,Kind.ROLLBACK);}
        if(cleared!=driver.retracted){cleared=driver.retracted;Diagnostics.record(host,Kind.CLEARED);}
        if(unknownEcho!=driver.unconfirmed){unknownEcho=driver.unconfirmed;Diagnostics.record(host,Kind.UNKNOWN_ECHO);}
        if(paired!=driver.paired){paired=driver.paired;Diagnostics.record(host,Kind.PAIR);}
        if(lateCount!=driver.recoveredEcho||restarts!=driver.restartedAtEnd){
            lateCount=driver.recoveredEcho;restarts=driver.restartedAtEnd;
            Diagnostics.record(host,Kind.RELOCATE,lateCount,restarts);
        }
        if(next==previousStage&&focus==lastFocus)return;
        if(next==Kind.WAIT_ROWS||next==Kind.CLIPPED||next==Kind.DRAFT)
            Diagnostics.record(host,Kind.ROW_CHECK,driver.proofOld,driver.proofCurrent,driver.proofCommon,
                    driver.proofFlags,driver.proofPart,driver.proofTotal);
        if(next!=previousStage&&next!=Kind.CLICK&&next!=Kind.STOP)Diagnostics.record(host,next);
        if(next==Kind.NO_TITLE&&previousStage!=next){
            Diagnostics.record(host,Kind.TITLE,f.headerParts,f.idHits,f.idShown,f.idFound,f.titles,f.conflicting?1:0);
            Diagnostics.record(host,Kind.TITLE_REASON,f.idHidden,f.idProtected,f.idWrong,f.idOutside,f.containerMatched?1:0);
        }
        if(f.containerMatched&&f.titles==1&&!f.conflicting&&(previousStage==Kind.OPEN||previousStage==Kind.NO_TITLE))
            Diagnostics.record(host,Kind.PAGE_TITLE);
        if(next==Kind.NO_ANCHOR&&previousStage!=next)
            Diagnostics.record(host,Kind.POSITION,driver.lastOld,driver.lastCurrent,driver.lastShared);
        previousStage=next;lastFocus=focus;
        int recognized=0;
        for(GroupQueue.Bubble b:f.bubbles)if(b!=null)recognized++;
        Diagnostics.record(host,Kind.FRAME,f.lists,f.titles,recognized,f.editors,f.field.height(),focus,f.buttons);
    }
    private Kind stopped(String reason){
        if(driver.fault.startsWith("timeout"))return Kind.STOP_TIME;
        switch(driver.fault){
            case "draft":case "edit":return Kind.STOP_DRAFT;
            case "fill":return Kind.STOP_FILL;
            case "button":return Kind.STOP_CLICK;
            case "afterFill":case "window":case "back":case "duplicate":return Kind.STOP_CHAT;
        }
        if(reason.contains("锁定")||reason.contains("设置变化"))return Kind.LOCK;
        if(reason.contains("免打扰"))return Kind.QUIET;
        if(reason.contains("无障碍")||reason.contains("通知使用权"))return Kind.NO_ACCESS;
        if(reason.contains("读屏")||reason.contains("联动"))return Kind.READER_STOP;
        if(reason.contains("离开"))return Kind.LEFT;
        if(reason.contains("界面暂不可用"))return Kind.EXCEPTION;
        return reason.contains("暂停")?Kind.PAUSE:Kind.STOP;
    }
    private void endTrace(String reason){
        Diagnostics.record(host,stopped(reason));
        Diagnostics.record(host,Kind.TOTAL,driver.notices,driver.acceptedNotices,initiated,generated,filled,submitted,driver.verified,apiErrors);
        Diagnostics.record(host,Kind.NAV,driver.navMisses,driver.anchorLost,driver.resizeWaits,driver.resizeRestores,
                driver.cancelledDrafts,driver.retracted);
    }
    private void observe(GroupPage f){
        scans++;visible=Math.max(visible,f.visible);peakRows=Math.max(peakRows,f.lists);
        peakNames=Math.max(peakNames,f.tiles.size());edits=Math.max(edits,f.editors);
        if(f.incomplete||f.duplicate){failed++;return;}
        for(Map.Entry<String,GroupPage.Tile> e:f.tiles.entrySet()){
            GroupPage.Tile t=e.getValue();Stat s=stats.get(e.getKey());s.row=true;s.clickable|=t.target!=null;
            s.preview|=!t.preview.isEmpty();
            if(t.badge>0)s.badge=Math.max(s.badge,Math.min(3,t.badge));else if(t.badge==-1&&s.badge==0)s.badge=-1;
        }
        if(f.titles==1&&stats.containsKey(f.group)){
            Stat s=stats.get(f.group);ChatRule r=queue.groups.get(f.group).rule;
            s.chat=true;s.proof|=f.chat(r);s.writable|=f.writable;s.back|=f.backs==1;
            int n=0,pass=0;
            for(GroupQueue.Bubble b:f.bubbles)if(b!=null&&b.left&&!Policy.content(b.text).isEmpty()){
                n++;
                if(r.reason(r.group,b.text).isEmpty())pass++;
                if(b.text.endsWith("蓝鲸705"))s.words|=1;
                if(b.text.endsWith("蓝鲸816"))s.words|=2;
                if(b.text.endsWith("蓝鲸927"))s.words|=4;
            }
            s.peak=Math.max(s.peak,n);s.passed=Math.max(s.passed,pass);
        }
    }
    private String metrics(){
        StringBuilder b=new StringBuilder("read="+readOnly+" launched="+launched+" targets="+stats.size()+
                " scans="+scans+" visible="+visible+" lists="+peakRows+" matched="+peakNames+" editors="+edits+" errors="+failed+" phase="+driver.phase+" stay="+driver.stay+
                " private="+queue.groups.values().stream().filter(l->!l.rule.group).count()+" reason="+driver.fault+" waiting="+driver.awaitingClear+" send="+initiated+"/"+generated+"/"+filled+"/"+submitted+"/"+apiErrors+" recentIncluded="+recentIncluded+" modelError="+errorKind+" route="+driver.notices+"/"+driver.acceptedNotices+"/"+driver.returns+"/"+driver.opens+"/"+driver.arrived+"/"+driver.verified+" entry="+(standby&&!WeChatListener.connected()?"reconnecting":standby&&linkFailures==0?"armed":lastLink)+"/"+linkFailures+" nav="+driver.links+"/"+driver.extraBacks+"/"+driver.unconfirmed+" scroll="+driver.corrected+"/"+driver.anchorLost+"/"+driver.lastOld+"/"+driver.lastCurrent+"/"+driver.lastShared+" hold="+driver.titleHolds+"/"+driver.titleRestores+"/"+driver.positionRestores+"/"+(driver.obscured>=0?1:0)+"/"+(driver.waitingPosition?1:0)+" resize="+driver.resizeWaits+"/"+driver.resizeRestores+"/"+driver.cancelledDrafts+" undo="+driver.retractAttempts+"/"+driver.retracted+"/"+driver.retractSkipped+" flow="+driver.flow+"/"+driver.lastBlock+"/"+driver.reanchored+"/"+driver.reveals+" proof="+driver.proofOld+"/"+driver.proofCurrent+"/"+driver.proofCommon+"/"+driver.proofFlags+"/"+driver.proofPart+"/"+driver.proofTotal+"/"+driver.paired+" bottom="+driver.advances+"/"+driver.restoredBottom+" resume="+driver.recoveredEcho+"/"+driver.restartedAtEnd+"/"+driver.suffixRestores+" alignment="+driver.scrollFlags+" card="+driver.cardBacks+"/"+driver.returnProofs+"/"+driver.navMisses+" frame="+structure);
        for(Stat s:stats.values())b.append(" slot=").append(s.row?1:0).append(s.clickable?1:0).append(s.preview?1:0)
            .append('/').append(s.badge).append('/').append(s.chat?1:0).append(s.proof?1:0).append(s.back?1:0)
            .append('/').append(s.peak).append('/').append(s.passed).append('/').append(s.words);
        return b.toString();
    }
    private String details(){
        StringBuilder b=new StringBuilder();
        if(launched&&!hint.isEmpty())b.append(hint);
        if(driver.retracted>0)b.append(" · 已清理未发草稿 ").append(driver.retracted).append(" 次");
        if(driver.waitingKeyboard)b.append("。输入框位置尚未核对，收起键盘后会自动复查。");
        else if(driver.obscured>=0)b.append("。正在等原聊天的标题和消息恢复，期间不会填字或发送。");
        else if(driver.waitingPosition)b.append("。请将原聊天滚回最新消息，核对上次位置后会自动继续。");
        else if(driver.awaitingClear)b.append("清理未发草稿".equals(hint)?"。已取消本次回复，正在核对空输入框。":"。未改动输入框，请自行检查并保留或清空草稿。输入框清空后只回复新消息。");
        if(standby){
            if(driver.navMisses>0)b.append("。上次未能核实聊天标题，已跳过那条消息");
            if(!WeChatListener.connected())b.append("。保持在状态页，等提示变为「等待微信通知」后再发新消息。");
            else b.append("。保持亮屏，名单里的第一条合规微信通知会打开对应聊天。");
        }else if("未核实·回面板".equals(hint))b.append("。点悬浮窗的面板，等待新通知重新进入，不会补发。");
        if(!readOnly&&("标题未匹配".equals(hint)||"等可核对的标题".equals(hint)))b.append("。可在鲸鲸状态页重开 TalkBack，用新通知进入。");
        if(readOnly&&"标题未匹配".equals(hint)){
            b.append(hasTitle?"。请核对微信顶部标题与所选名称。":"。微信暂未提供可核对的标题。");
            if(canWrite)b.append("输入框支持直接填字，暂不需要切换键盘。");
        }
        if(!launched)b.append(TalkBackLink.enabled(host)?"正在准备微信窗口":"请在系统开启 TalkBack，90 秒内生效。");
        for(GroupQueue.Lane l:queue.groups.values()){
            Stat s=stats.get(l.rule.name);
            if(b.length()>0)b.append('\n');
            b.append(l.rule.group?"群聊 · ":"私聊 · ").append(l.rule.name).append("  ·  ");
            if(!readOnly)b.append(l.state).append("，已点击 ").append(l.posted);
            else {
                b.append(s.clickable?"列表可定位":s.row?"列表可见":s.chat?"已打开":"列表未匹配");
                if(s.badge!=0)b.append(s.badge<0?" · 未读标记":" · 有未读数");
                b.append(s.proof?" · 会话核对通过":s.chat?" · 会话类型待核实":" · 未打开");
                if(s.chat)b.append(s.writable?" · 支持控件填字":" · 尚未确认填字能力").append("\n左侧普通文字最多 ").append(s.peak).append(" 条，命中规则 ").append(s.passed).append(" 条");
            }
        }
        return b.toString();
    }
}
