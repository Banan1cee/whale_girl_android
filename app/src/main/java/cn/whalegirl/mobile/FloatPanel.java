package cn.whalegirl.mobile;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** A small user-enabled accessibility control. Never intercept touches outside this bar. */
final class FloatPanel {
    private final ChatSender host;
    private final WindowManager wm;
    private WindowManager.LayoutParams params;
    private LinearLayout root;
    private TextView main;
    FloatPanel(ChatSender h){host=h;wm=h.getSystemService(WindowManager.class);}
    boolean shown(){return root!=null;}
    boolean attached(){return shown()&&root.isAttachedToWindow()&&root.isShown()&&root.getWidth()>0;}
    int dp(int n){return Math.round(n*host.getResources().getDisplayMetrics().density);}
    private TextView key(String label,View.OnClickListener click){
        TextView t=new TextView(host);
        t.setTextColor(Color.WHITE);t.setTextSize(14);t.setText(label);t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12),0,dp(12),0);t.setMinWidth(dp(46));t.setMinHeight(dp(46));t.setFocusable(true);
        t.setOnClickListener(click);root.addView(t);return t;
    }
    private void openPanel(){
        try{host.startActivity(new Intent(host,MainActivity.class).setAction(GroupDesk.ACTION)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP));}
        catch(RuntimeException e){Toast.makeText(host,"请从桌面打开鲸鲸",Toast.LENGTH_SHORT).show();}
    }
    private void pause(){
        TouchTrial.stop("已手动结束");
        if(GroupDesk.active())GroupDesk.stop("已从悬浮窗暂停");
        ChatSender.stopReading();
        if(Store.get(host).enabled)Store.get(host).enable(false);
        refresh();
    }
    void show(){
        if(shown())return;
        try{
            params=new WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    |WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT);
            params.gravity=Gravity.TOP|Gravity.START;params.x=dp(8);params.y=dp(160);
            root=new LinearLayout(host);root.setOrientation(LinearLayout.HORIZONTAL);root.setElevation(dp(6));
            main=key("",v -> {
                if(TouchTrial.active()||GroupDesk.active()||Store.get(host).enabled||ChatSender.reading()){
                    boolean settings=!TalkBackLink.enabled(host)&&GroupDesk.active()&&GroupDesk.on(host)&&GroupDesk.pref(host).getBoolean("settingsOnStop",true);
                    pause();if(settings)GroupDesk.settings(host);
                }else openPanel();
            });
            if(TalkBackLink.enabled(host)){
                key("面板",v->openPanel()).setContentDescription("查看自动回复状态");
            }else key("读屏",v->{pause();GroupDesk.settings(host);}).setContentDescription("暂停并打开 TalkBack 系统设置");
            key("×",v->{pause();GroupDesk.hideForStandby();Store.get(host).notifyUi();})
                    .setContentDescription("暂停并收起本次悬浮窗，下次启动恢复");
            main.setOnTouchListener(new View.OnTouchListener(){
                float x,y;int left,top;boolean moved;
                public boolean onTouch(View v,MotionEvent e){
                    if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
                        x=e.getRawX();y=e.getRawY();left=params.x;top=params.y;moved=false;return true;
                    }
                    int dx=(int)(e.getRawX()-x),dy=(int)(e.getRawY()-y);
                    if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&(moved||Math.abs(dx)+Math.abs(dy)>dp(9))){
                        moved=true;
                        android.util.DisplayMetrics m=host.getResources().getDisplayMetrics();
                        params.x=Math.max(0,Math.min(left+dx,m.widthPixels-root.getWidth()-dp(4)));
                        params.y=Math.max(0,Math.min(top+dy,m.heightPixels-root.getHeight()-dp(54)));
                        if(shown())try{wm.updateViewLayout(root,params);}catch(RuntimeException ignored){}
                    }
                    if(e.getActionMasked()==MotionEvent.ACTION_UP&&!moved)v.performClick();
                    return true;
                }
            });
            refresh();wm.addView(root,params);
        }catch(RuntimeException e){hide();Toast.makeText(host,"系统未允许显示控制条，可在概览操作",Toast.LENGTH_SHORT).show();}
    }
    void refresh(){
        if(root==null)return;
        boolean busy=TouchTrial.active()||GroupDesk.active()||Store.get(host).enabled||ChatSender.reading();
        String hint=GroupDesk.hint();
        String note=hint.isEmpty()?"":hint.length()>8?"详情见面板 · ":hint+" · ";
        main.setText(TouchTrial.active()?TouchTrial.button():GroupDesk.real()?note+"暂停发送":GroupDesk.active()?note+"暂停只读":busy?"鲸 · 暂停":"鲸 · 开始");
        main.setContentDescription(TouchTrial.active()?"立刻结束触控测试":busy?note+"暂停鲸鲸":"打开鲸鲸启动面板");
        GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(23));
        bg.setColor(GroupDesk.real()?0xf2933643:0xf2101e32);root.setBackground(bg);
    }
    void hide(){
        if(root!=null)try{wm.removeViewImmediate(root);}catch(RuntimeException ignored){}
        root=null;main=null;
    }
}
