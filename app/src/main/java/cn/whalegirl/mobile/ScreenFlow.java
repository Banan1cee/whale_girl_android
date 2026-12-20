package cn.whalegirl.mobile;

import android.accessibilityservice.*;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;

/** API 30+。一帧用完立即释放，任何帧或识别出的文字都不写磁盘或传输到服务端。 */
final class ScreenFlow {
    private final ChatSender service;
    private final Store store;
    private final Store.Entry target;
    private final boolean probe;
    private final int window,revision;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final long start=SystemClock.elapsedRealtime();
    private final long bubble;
    private long checkedBubble;
    private int focusRetries,headerWait;
    private int step,keyboard=-1,retries;
    private boolean closed;
    private static final String PREF="local_picture";
    static boolean opted(Context c) {
        return Build.VERSION.SDK_INT>=30 && c.getSharedPreferences("whale",Context.MODE_PRIVATE).getBoolean(PREF,false);
    }
    static void opt(Context c,boolean enabled) {
        c.getSharedPreferences("whale",Context.MODE_PRIVATE).edit().putBoolean(PREF,enabled).apply();
    }
    static boolean keyboardSelected(Context c) {
        String ime=Settings.Secure.getString(c.getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
        return ime!=null && new ComponentName(c,WhaleKeyboard.class).equals(ComponentName.unflattenFromString(ime));
    }
    ScreenFlow(ChatSender s,Store.Entry item,int id,boolean dry,long bubble) {
        this.bubble=bubble;
        service=s; store=Store.get(s); window=id; probe=dry; target=item; revision=store.revision;
    }
    void start() {
        main.postDelayed(() -> finish("本机核对超时，请检查微信输入框",false),15500);
        request();
    }
    void cancel() { closed=true; main.removeCallbacksAndMessages(null); }
    private void finish(String why,boolean clicked) {
        if (closed) return;
        cancel(); service.visualDone(this,why,clicked);
    }
    private boolean valid() {
        return !closed && opted(service) && store.revision==revision && store.enabled!=probe &&
                (probe || (store.config.auto && WeChatListener.connected())) &&
                SystemClock.elapsedRealtime()-start<=15000 && ScreenCapture.focused(service,window);
    }
    private void request() {
        if (closed) return;
        boolean localRecognition=LiveChat.opted(service);
        long previous=checkedBubble;
        ScreenCapture.once(service,this::valid,frame -> {
            VisualCheck check=LocalOcr.inspect(service,frame,target,false,localRecognition);
            if (localRecognition && bubble==0 && !check.verified() && check.canRead()) {
                if (check.sameIncoming(previous)) {
                    check.fromNotification=true;
                    check.stats+=" notice=samePixels";
                } else {
                    String visible=LocalOcr.read(service,frame,check);
                    check.fromNotification=ChatMatch.bubble(target.input,visible,target.group);
                    check.stats+=" notice="+(check.fromNotification?"confirmed":visible.isEmpty()?"uncertain":"different");
                }
            }
            return check;
        },this::advance,reason -> {
            if (closed) return;
            if (reason==-1 && focusRetries++<4 && store.enabled!=probe && store.revision==revision) {
                // 原窗口暂时失去焦点时不读取画面。重试必须再次核实原窗口和微信包名。
                main.postDelayed(this::request,380);return;
            }
            if (reason==3 && retries++<3) { main.postDelayed(this::request,750); return; }
            service.visualStats+=" stage="+step+" capture_error="+reason;
            finish(reason==-1?"微信窗口已变化，已停止":"系统未提供可用画面，已停止",false);
        });
    }
    private void tap(Rect rect) {
        if (!valid() || rect.isEmpty()) { finish("当前微信窗口失效",false); return; }
        Path point=new Path(); point.moveTo(rect.centerX(),rect.centerY());
        GestureDescription gesture=new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(point,0,65)).build();
        boolean send=step==3;
        if (!service.dispatchGesture(gesture,new AccessibilityService.GestureResultCallback(){
            @Override public void onCompleted(GestureDescription g) {
                if (closed) return;
                if (send) finish("已点击微信发送，送达未知",true);
                else main.postDelayed(ScreenFlow.this::request,1000);
            }
            @Override public void onCancelled(GestureDescription g) { finish("操作已取消，请核对微信",false); }
        },main)) finish("系统拒绝界面操作",false);
    }
    private void advance(VisualCheck check) {
        if (closed) return;
        service.visualStats="step="+step+" "+check.stats;
        if (!valid()) { finish("窗口已变化，已停止",false); return; }
        if (probe) {
            finish(check.verified()?"检测通过 · 本机已核实会话和来信，未填字或发送":"检测结束 · "+check.reason(),false);
            return;
        }
        if (!(bubble!=0?check.sameIncoming(bubble):check.verified())) {
            if (check.headerScore<85 && step<2 && headerWait++<7) {main.postDelayed(this::request,920);return;}
            if ((step==0 || step==2 && check.field.isEmpty()) && retries++<2) { main.postDelayed(this::request,750); return; }
            finish((bubble!=0?"聊天窗口或最新来信有变化":check.reason())+(step==2?"，请检查微信输入框":""),false); return;
        }
        if (step==0) {
            checkedBubble=check.incomingId;
            if (!check.send.isEmpty()) { finish("输入区域已有内容",false); return; }
            if (!keyboardSelected(service)) { finish("请先切换鲸鲸测试输入法",false); return; }
            step=1;
            int current=WhaleKeyboard.active();
            if (current>=0 && WhaleKeyboard.matches(current,"")) {
                main.postDelayed(this::request,660);
            } else tap(check.field);
            return;
        }
        if (step==1) {
            keyboard=WhaleKeyboard.active();
            service.visualStats+=" imeReady="+(keyboard>=0);
            if (keyboard<0 && retries++<3) {main.postDelayed(this::request,700); return;}
            if (!check.send.isEmpty() || !WhaleKeyboard.commit(keyboard,target.output)) {
                finish("微信输入框非空或专用输入法未就绪",false); return;
            }
            step=2; main.postDelayed(this::request,800); return;
        }
        if (step==2) {
            boolean sameText=WhaleKeyboard.matches(keyboard,target.output);
            service.visualStats+=" expectedText="+sameText;
            if (sameText && check.send.isEmpty() && retries++<3) { main.postDelayed(this::request,700);return; }
            if (check.buttonScore<82 || check.send.isEmpty() || check.inputEmpty || !sameText) {
                finish("发送按钮或输入文字未核实，请检查微信草稿",false); return;
            }
            step=3;
            tap(check.send);
        }
    }
}
