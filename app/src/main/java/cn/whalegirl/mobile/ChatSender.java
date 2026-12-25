package cn.whalegirl.mobile;

import android.accessibilityservice.AccessibilityService;
import android.app.*;
import android.content.*;
import android.graphics.Rect;
import android.os.*;
import android.view.accessibility.*;
import java.io.*;
import java.util.*;

/** 仅处理用户授权的微信任务、当前聊天续聊或主动检测。手势必须定位到已核实的区域。 */
public final class ChatSender extends AccessibilityService {
    private static ChatSender live;
    static boolean connected() { return live!=null; }
    private final Handler main=new Handler(Looper.getMainLooper());
    private Store store;
    private Job job;
    private ScreenFlow visual;
    private LiveChat follow;
    String followStats="idle";
    private void cancelFollow() { if (follow!=null) follow.close(null); }
    void endFollow(LiveChat loop) { if (follow==loop) follow=null; }
    static boolean following(String title) {
        return live!=null && live.follow!=null && live.follow.owns(title);
    }
    void continueInPlace(Store.Entry item,int window,int revision,long bubble) {
        if (live!=this || job!=null || visual!=null || !LiveChat.opted(this) || !store.enabled ||
                !store.config.auto || store.revision!=revision || !ScreenCapture.focused(this,window)) {
            item.note="当前会话已离开，已留草稿"; store.changed(item);return;
        }
        job=new Job(item,revision);
        job.window=window;
        phase="visual_follow";
        visual=new ScreenFlow(this,item,window,false,bubble);
        visual.start();
    }
    String visualStats="off";
    private long noEditor;
    private void cancelVisual() {
        if (visual!=null) visual.cancel();
        visual=null; noEditor=0;
    }
    void visualDone(ScreenFlow owner,String status,boolean clicked) {
        if (visual!=owner) return;
        cancelVisual();
        if (job==null) {
            probeUntil=0; phase="visual_end";
            store.update(status); return;
        }
        if (!clicked) { fail(status); return; }
        Store.Entry item=job.item;
        int activeWindow=job.window;
        job=null; phase="clicked";
        item.submitted=true; item.note=status;
        WeChatListener.recordSent(item);
        store.changed(item);
        if (LiveChat.opted(this) && activeWindow!=-1) {
            follow=new LiveChat(this,item,activeWindow);
            follow.start();
        }
    }
    // Isolated from tick()/ScreenFlow. Does not fill, click, generate or read notifications.
    private ChatReadTest reader;
    private long pendingEvent;
    private final Runnable readOnce=() -> readSample();
    private long checkAgain, lastSample;
    private final Runnable checkSettle=() -> {
        if(checkAgain>0 && pendingEvent==0 && readerValid()){
            pendingEvent=checkAgain; checkAgain=0; readSample();
        }
    };
    private final Runnable readGuard=new Runnable(){
        @Override public void run(){
            if(!readerValid())return;
            if(pendingEvent==0 && (reader.peak==0||SystemClock.elapsedRealtime()-lastSample>3500))readSample();
            if(reader!=null && reader.active)main.postDelayed(this,1500);
        }
    };
    static boolean reading(){return live!=null && live.reader!=null && live.reader.active;}
    static String readReport(){return live==null||live.reader==null?"":live.reader.display();}
    static boolean startReading(){
        ChatSender s=live;
        if(s==null || s.store==null || s.store.enabled || TouchTrial.active() || GroupDesk.active() || !s.unlocked() || reading() ||
                s.job!=null || s.visual!=null || s.follow!=null || s.probeUntil!=0)return false;
        s.reader=new ChatReadTest(s.store.revision);
        s.pendingEvent=0; s.lastSample=0; s.checkAgain=0;
        s.main.postDelayed(s.readGuard,250);
        s.store.notifyUi();GroupDesk.redraw();
        return true;
    }
    private void finishReader(){
        if(reader==null || !reader.active)return;
        reader.active=false;GroupDesk.redraw();
        pendingEvent=0;
        checkAgain=0; main.removeCallbacks(checkSettle);
        main.removeCallbacks(readGuard);
        main.removeCallbacks(readOnce);
        store.notifyUi();
    }
    static void stopReading(){if(live!=null)live.finishReader();}
    private boolean readerValid(){
        if(reader==null||!reader.active)return false;
        if(live!=this || store.enabled || reader.revision!=store.revision || !unlocked()
                || SystemClock.elapsedRealtime()>=reader.deadline){
            finishReader(); return false;
        }
        return true;
    }
    private void readSample(){
        long event=pendingEvent;
        pendingEvent=0;
        if(!readerValid())return;
        lastSample=SystemClock.elapsedRealtime();
        try{
            AccessibilityNodeInfo n=foregroundRoot();
            if(n!=null && pendingWindows==1)reader.accept(n,event);
        }catch(RuntimeException ignored){reader.errors++;}
    }

    private long probeUntil;
    private String diagnostic="idle", phase="idle", structure="",probeStatus="";
    private static class Job {
        Store.Entry item;
        int revision,window=-1;
        long started=SystemClock.elapsedRealtime();
        boolean wrote;
        String problem="微信未打开对应的聊天窗口";
        Job(Store.Entry e,int rev) { item=e; revision=rev; }
    }
    @Override public void onServiceConnected() {
        super.onServiceConnected();
        store=Store.get(this);
        live=this;
        GroupDesk.connect(this);
        store.notifyUi();
    }
    @Override public void onInterrupt() { cancel(); }
    @Override public boolean onUnbind(Intent intent) { detach(); return super.onUnbind(intent); }
    @Override public void onDestroy() { detach(); super.onDestroy(); }
    private void detach() {
        if (live!=this) return;
        GroupDesk.detach(this);
        cancel(); live=null;
        store.notifyUi();
    }
    static void cancel() {
        TouchTrial.stop("助手状态变化，测试结束");
        GroupDesk.stop("设置变化或服务中断，本轮已暂停");
        GroupDesk.redraw();
        ChatSender s=live;
        if (s==null) return;
        s.finishReader();
        s.probeUntil=0;
        s.cancelVisual();
        s.cancelFollow();
        s.main.removeCallbacksAndMessages(null);
        if (s.job!=null) s.fail("发送任务已取消");
    }
    static void supersede(String title,String body) {
        ChatSender s=live;
        if (s!=null && s.job!=null && s.job.item.chat.equals(title) && !s.job.item.input.equals(body))
            s.fail("会话有更新，停止发送");
    }
    private boolean unlocked() {
        return getSystemService(PowerManager.class).isInteractive() &&
                !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    static boolean begin(PendingIntent open,Store.Entry e,int revision) {
        ChatSender s=live;
        if (s==null) { e.note="缺少微信自动发送无障碍服务"; return false; }
        if (open==null || !Policy.WECHAT.equals(open.getCreatorPackage()) ||
                !android.os.Process.myUserHandle().equals(open.getCreatorUserHandle()) ||
                (Build.VERSION.SDK_INT>=31 && !open.isActivity())) {
            e.note="通知没有可核对的微信聊天入口"; return false;
        }
        if (!s.unlocked()) { e.note="屏幕已锁定或熄灭，已留草稿"; return false; }
        if (s.job!=null) { e.note="正在处理另一条回复，已留草稿"; return false; }
        if (!s.store.enabled || !s.store.config.auto || revision!=s.store.revision || e.submitted) return false;
        s.probeUntil=0;
        s.cancelFollow(); s.cancelVisual(); s.visualStats="off"; s.job=new Job(e,revision);
        s.phase="opening";
        try {
            if (Build.VERSION.SDK_INT>=34) {
                ActivityOptions options=ActivityOptions.makeBasic();
                options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                open.send(s,0,null,null,null,null,options.toBundle());
            } else open.send();
            e.note="正在核对微信聊天页";
            s.store.changed(e);
            s.schedule(400);
            return true;
        } catch (Exception ex) {
            s.job=null; s.phase="open_failed";
            e.note="微信通知打开失败，已留草稿";
            return false;
        }
    }
    static void probe() {
        ChatSender s=live;
        if (s==null || s.store.enabled || s.job!=null || reading() || GroupDesk.active()) return;
        s.cancelVisual(); s.visualStats="off"; s.probeUntil=SystemClock.elapsedRealtime()+30000;
        s.phase="probe"; s.diagnostic="no_wechat"; s.structure=""; s.probeStatus="检测结束，请在 30 秒内切到微信测试聊天页";
        s.store.update("请在 30 秒内打开微信测试私聊，检测不会填字或发送");
        s.schedule(450);
    }
    boolean groupUnlocked(){return unlocked();}
    String groupTitle(AccessibilityNodeInfo r){
        for(AccessibilityWindowInfo w:getWindows())if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION&&
                w.isActive()&&w.isFocused()&&w.getId()==r.getWindowId())return Policy.clean(w.getTitle());
        return "";
    }
    AccessibilityNodeInfo groupWindow(){
        AccessibilityNodeInfo n=foregroundRoot();
        return pendingWindows==1?n:null;
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if(live==this&&GroupDesk.active()){GroupDesk.event();return;}
        if(live==this && reader!=null && reader.active){
            if(!readerValid() || event==null || !Policy.WECHAT.equals(String.valueOf(event.getPackageName())))return;
            reader.events++;
            if(event.getEventType()==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)reader.focuses++;
            if(pendingEvent==0){
                pendingEvent=Math.max(1,event.getEventTime());
                main.removeCallbacks(readOnce);
                main.postDelayed(readOnce,45);
                checkAgain=pendingEvent;
                main.removeCallbacks(checkSettle);
                main.postDelayed(checkSettle,450);
            }
            return;
        }
        if (live==this && (job!=null || probeUntil!=0)) {
            if (Build.VERSION.SDK_INT>=29 && !main.hasCallbacks(tickTask)) schedule(130);
        }
    }
    boolean otherForeground;
    private int pendingWindows;
    private AccessibilityNodeInfo foregroundRoot() {
        AccessibilityNodeInfo root=getRootInActiveWindow();
        otherForeground=root!=null&&!Policy.WECHAT.equals(String.valueOf(root.getPackageName()));
        if (root==null || otherForeground) return null;
        pendingWindows=0;
        AccessibilityNodeInfo chosen=root;
        for (AccessibilityWindowInfo w:getWindows()) {
            if (w.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION || !w.isActive() || !w.isFocused()) continue;
            if (w.getId()!=root.getWindowId()) continue;
            AccessibilityNodeInfo candidate=w.getRoot();
            if (candidate!=null && Policy.WECHAT.equals(String.valueOf(candidate.getPackageName()))) {
                pendingWindows++;
                chosen=candidate;
            }
        }
        if (!chosen.refresh() || !Policy.WECHAT.equals(String.valueOf(chosen.getPackageName()))) return null;
        return chosen;
    }
    private Frame foreground(Store.Entry item) {
        AccessibilityNodeInfo chosen=foregroundRoot();
        return chosen==null?null:new Frame(chosen,item);
    }
    private final Runnable tickTask=this::tick;
    private void schedule(long ms) { main.removeCallbacks(tickTask); main.postDelayed(tickTask,ms); }
    private void fail(String reason) {
        Job j=job;
        if (j==null) return;
        job=null; cancelVisual();
        main.removeCallbacks(tickTask);
        phase="stopped";
        j.item.note=reason+(j.wrote?"，请检查微信输入框":"");
        store.changed(j.item);
        DraftAlert.show(this);
    }
    private void tick() {
        if (live!=this || visual!=null || (job==null && probeUntil==0)) return;
        long now=SystemClock.elapsedRealtime();
        if (probeUntil!=0 && (now>probeUntil || store.enabled)) {
            probeUntil=0;
            phase="probe_end"; store.update(probeStatus);
            return;
        }
        Job j=job;
        if (j!=null && (!ChatMatch.eligible(store.enabled,store.config.auto,j.revision,
                store.revision,now-j.started,getSystemService(PowerManager.class).isInteractive(),
                getSystemService(KeyguardManager.class).isKeyguardLocked()) || now-j.started>9500)) {
            fail(!unlocked()?"屏幕已锁定或熄灭":j.problem); return;
        }
        if (!unlocked()) { schedule(450); return; }
        try {
            Frame f=foreground(j==null?null:j.item);
            if (f!=null) {
                diagnostic=f.stats()+" activeWindows="+pendingWindows;
                structure=f.structure.toString();
                if (f.inputs==0 && f.lists==0 && (j==null || !j.wrote) && pendingWindows==1 &&
                        Build.VERSION.SDK_INT>=30 && ScreenFlow.opted(this)) {
                    if (noEditor==0) noEditor=now;
                    if (now-noEditor>1250) {
                        Store.Entry target=j!=null?j.item:null;
                        if (target==null) for (Store.Entry e:store.entries()) {
                            if (store.config.rules.containsKey(e.chat)) { target=e; break; }
                        }
                        if (target==null) {
                            store.update("检测需要一条本机已有的会话草稿");
                            probeUntil=0; return;
                        }
                        phase="visual";
                        if (j!=null) j.window=f.window;
                        visual=new ScreenFlow(this,target,f.window,j==null,0);
                        visual.start(); return;
                    }
                } else noEditor=0;
                if (j==null) {
                    probeStatus="检测到 "+f.count+" 个控件、"+f.inputs+" 个输入框、"+f.lists+" 个消息列表。请切换到文字聊天页再检测。";
                    if (f.inputs==1 && f.lists==1 && !f.incomplete) {
                        probeUntil=0; phase="probe_ok";
                        store.update("检测通过 · 找到微信输入框和消息列表，未填字或发送");
                        return;
                    }
                } else if (handle(j,f)) return;
            } else if (j!=null && j.wrote) { fail("前台已切换，停止发送"); return; }
        } catch (RuntimeException e) {
            if (j!=null && j.wrote) { fail("界面已变化，停止发送"); return; }
        }
        schedule(job==null?500:260);
    }
    private boolean handle(Job j,Frame f) {
        if (!f.ok()) {
            j.problem=f.problem();
            if (j.wrote) { fail(j.problem); return true; }
            return false;
        }
        if (j.window!=-1 && j.window!=f.window) { fail("微信窗口已变化"); return true; }
        if (!ChatMatch.editorSafe(f.value,j.item.output,j.wrote)) {
            if (!j.wrote || !f.value.isEmpty()) { fail("输入框已有内容或被修改"); return true; }
            j.problem="微信没有接受文字"; return false;
        }
        if (job!=j || !unlocked() || !store.enabled || store.revision!=j.revision) { fail("发送条件已变化"); return true; }
        if (!j.wrote) {
            // 等界面稳定，两次检查必须落在同一个微信窗口。
            if (j.window==-1) { j.window=f.window; schedule(230); return true; }
            Bundle extras=new Bundle();
            extras.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,j.item.output);
            if (!f.editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,extras)) { fail("微信输入框拒绝写入"); return true; }
            j.wrote=true; phase="filled"; j.problem="未找到唯一的发送按钮"; schedule(360);
            return true;
        }
        if (f.send==null || f.buttons!=1) return false;
        // 最多点击一次。微信若没有回执，仍禁止重试。
        boolean clicked=f.send.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        if (!clicked) { fail("微信未接受点击"); return true; }
        job=null;
        phase="clicked";
        j.item.submitted=true;
        j.item.note="已点击微信发送，送达未知";
        WeChatListener.recordSent(j.item);
        store.changed(j.item);
        main.postDelayed(() -> backIfSafe(j),850);
        return true;
    }
    private void backIfSafe(Job done) {
        if (live!=this || job!=null || !unlocked() || store.revision!=done.revision || !store.enabled) return;
        try {
            AccessibilityNodeInfo r=getRootInActiveWindow();
            if (r==null || !Policy.WECHAT.equals(String.valueOf(r.getPackageName())) || r.getWindowId()!=done.window) return;
            Frame f=new Frame(r,done.item);
            if (f.heading && f.inputs==1 && f.value.isEmpty() && f.outgoing && f.back!=null && f.backs==1)
                f.back.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        } catch (RuntimeException ignored) {}
    }

    @Override protected void dump(FileDescriptor fd,PrintWriter out,String[] args) {
        out.println("Whale link "+TalkBackLink.status());
        out.println("Whale touch "+TouchTrial.stat());
        out.println("Whale groups "+GroupDesk.debug());
        if(reader!=null)out.println("Whale read "+reader.stats());
        out.println("Whale sender "+phase+" "+diagnostic);
        out.println(structure);
        out.println("Whale vision "+visualStats);
        out.println("Whale follow "+followStats+" opted="+LiveChat.opted(this));
    }

    private static class Frame {
        final int window,width,header;
        int inputs,buttons,count,backs,lists;
        boolean heading,match,incoming,outgoing,incomplete;
        String value="";
        AccessibilityNodeInfo editor,send,back;
        StringBuilder structure=new StringBuilder();
        final Rect screen=new Rect(),field=new Rect();
        final Store.Entry item;
        final List<AccessibilityNodeInfo> nodes=new ArrayList<>();
        final Map<AccessibilityNodeInfo,Integer> rows=new HashMap<>();
        int lastRow=-1;
        Frame(AccessibilityNodeInfo root,Store.Entry item) {
            this.item=item;
            window=root.getWindowId(); root.getBoundsInScreen(screen);
            width=screen.width();
            header=screen.top+Math.min(screen.height()/4,width/3);
            walk(root,0,-1);
            if (inputs==1 && item!=null) inspect();
        }
        private static String text(AccessibilityNodeInfo n) {
            return n.getText()==null || n.isShowingHintText()?"":n.getText().toString();
        }
        void walk(AccessibilityNodeInfo n,int depth,int row) {
            if (depth>55 || ++count>900) { incomplete=true; return; }
            if (n.isPassword() || n.getPackageName()!=null && !Policy.WECHAT.equals(String.valueOf(n.getPackageName()))) return;
            String type=String.valueOf(n.getClassName());
            Rect b=new Rect(); n.getBoundsInScreen(b);
            boolean visible=n.isVisibleToUser() && Rect.intersects(b,screen);
            if (count<11) {
                String marker=type.endsWith("Layout")?"layout":type.endsWith("View")?"view":
                    type.endsWith("DecorView")?"decor":"other";
                structure.append("L[").append(depth).append(" ").append(marker).append(" children=").append(n.getChildCount())
                    .append(" visible=").append(visible).append(" ").append(b.toShortString()).append("] ");
            }
            if (visible && Policy.WECHAT.equals(String.valueOf(n.getPackageName()))) {
                if (n.isEditable() || type.endsWith("EditText")) {
                    inputs++;
                    editor=n; field.set(b);
                    if (item!=null) value=text(n);
                }
                if (item!=null) nodes.add(n);
                if (row>=0) { lastRow=Math.max(lastRow,row); rows.put(n,row); }
            }
            boolean list=visible && row<0 && b.width()>=width*.78 && b.height()>width*.28 &&
                    (type.endsWith("ListView") || type.endsWith("RecyclerView") || n.getCollectionInfo()!=null ||
                        (n.isScrollable() && b.top>=screen.top+width*.08 && !type.endsWith("ViewPager")));
            if (list) lists++;
            // 固定类型和几何信息，诊断中没有任何用户文本或资源名。
            if (visible && (list || n.isEditable() || type.endsWith("TextView") || type.endsWith("Button")) && structure.length()<1100)
                structure.append(list?"L":n.isEditable()?"E":type.endsWith("Button")?"B":"T").append(b.toShortString()).append(" ");
            int children=n.getChildCount();
            if (children>200) { incomplete=true; return; }
            for (int i=0;i<children && !incomplete;i++) {
                AccessibilityNodeInfo child=n.getChild(i);
                if (child!=null) walk(child,depth+1,list?i:row);
                else if (list && i==children-1) incomplete=true;
            }
        }
        AccessibilityNodeInfo clickable(AccessibilityNodeInfo n,Rect ref) {
            for (int i=0;n!=null && i<3;i++,n=n.getParent()) {
                Rect b=new Rect(); n.getBoundsInScreen(b);
                if (!n.isVisibleToUser() || !n.isEnabled() || !Policy.WECHAT.equals(String.valueOf(n.getPackageName())) ||
                        b.width()>width*.38 || b.height()>width*.24 || !Rect.intersects(b,ref)) return null;
                if (n.isClickable()) return n;
            }
            return null;
        }
        void inspect() {
            for (AccessibilityNodeInfo n:nodes) {
                if (n==editor) continue;
                Rect b=new Rect(); n.getBoundsInScreen(b);
                boolean top=b.centerY()<header && b.bottom<field.top && !rows.containsKey(n);
                boolean button=b.left>=field.right-width*.04 && b.centerX()>screen.left+width*.68 &&
                        b.centerY()>=field.top-width*.05 && b.centerY()<=field.bottom+width*.05;
                boolean last=lastRow>=0 && rows.containsKey(n) && rows.get(n)==lastRow &&
                        b.centerY()<field.top && b.top>screen.top && n.getChildCount()==0;
                if (!top && !button && !last) continue;
                String t=Policy.clean(text(n)), d=Policy.clean(n.getContentDescription());
                if (top) {
                    if (b.centerX()>screen.left+width*.14 && b.centerX()<screen.right-width*.09 &&
                            (ChatMatch.header(item.chat,t,item.group) || ChatMatch.header(item.chat,d,item.group)))
                        heading=true;
                    if (b.centerX()<screen.left+width*.22 && (d.matches("(?i)返回|Back") || t.matches("(?i)返回|Back"))) {
                        AccessibilityNodeInfo v=clickable(n,b);
                        if (v!=null && !v.equals(back)) { backs++; back=v; }
                    }
                }
                if (button && (ChatMatch.sendLabel(t) || ChatMatch.sendLabel(d))) {
                    AccessibilityNodeInfo v=clickable(n,b);
                    if (v!=null && !v.equals(send)) { buttons++; send=v; }
                }
                if (last && !n.isEditable()) {
                    String label=t.isEmpty()?d:t;
                    if (ChatMatch.bubble(item.input,label,item.group)) {
                        match=true;
                        if (ChatMatch.incoming(width,b.left-screen.left,b.right-screen.left)) incoming=true;
                    }
                    if (item.output.equals(label) && ChatMatch.incoming(width,screen.right-b.right,screen.right-b.left))
                        outgoing=true;
                }
            }
        }
        boolean ok() {
            return !incomplete && inputs==1 && editor.isEnabled() && field.top>header && field.centerY()>screen.centerY() &&
                    heading && lists==1 && match && incoming && !outgoing;
        }
        String problem() {
            if (incomplete) return "聊天界面控件不完整";
            if (inputs!=1 || !editor.isEnabled() || field.centerY()<=screen.centerY()) return "未识别到唯一文字输入框";
            if (!heading) return "未核实会话标题";
            if (lists!=1) return "未识别微信消息列表";
            return !match?"最新消息与通知不一致":"无法确认消息来自对方";
        }
        String stats() {
            return "nodes="+count+" inputs="+inputs+" header="+heading+" lists="+lists+
                " row="+lastRow+" match="+match+" incoming="+incoming+" buttons="+buttons+" partial="+incomplete;
        }
    }
}
