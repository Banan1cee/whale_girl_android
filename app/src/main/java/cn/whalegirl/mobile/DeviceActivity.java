package cn.whalegirl.mobile;

import android.app.AlertDialog;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

/** The first-run page contains no names, messages or secrets. Log preview has its own secure window. */
public final class DeviceActivity extends LogUi {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView forward;
    private int lastState=-1;
    private final Runnable poll=new Runnable(){
        public void run(){
            refresh(false);
            handler.postDelayed(this,1000);
        }
    };
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        shell();setupChrome(true);
        topAction.setText("日志");
        topAction.setContentDescription("导出诊断日志");
        topAction.setOnClickListener(v->previewLog());
        LinearLayout actions=stack(true);
        actions.setBackgroundColor(WHITE);actions.setPadding(dp(14),dp(8),dp(14),dp(8));
        actions.addView(button("重新检测",false,v->{
            if(WeChatListener.granted(this)&&!WeChatListener.connected())WeChatListener.reconnect(this,true);
            refresh(true);
        }));
        actions.addView(new Space(this),dp(10),1);
        forward=button("下一步",true,v->{
            if(!SetupDevice.read(this).setupReady()){refresh(true);return;}
            setResult(RESULT_OK);finish();
        });
        forward.setEnabled(false);
        grow(actions,forward);append(root,actions,0);
    }
    @Override protected void onResume(){
        super.onResume();
        WeChatListener.reconnect(this,false);
        refresh(true);handler.postDelayed(poll,1000);
    }
    @Override protected void onPause(){handler.removeCallbacks(poll);super.onPause();}
    @Override void showGuide(){
        new AlertDialog.Builder(this).setTitle("三项检查通过后继续")
            .setMessage("1　通知使用权\n允许「鲸鲸 · 微信通知助手」，并等待服务连接。\n\n2　微信自动发送\n在无障碍服务中打开「鲸鲸 · 微信自动发送」。\n\n3　Google TalkBack\n系统能识别即可。配置时请保持关闭，最后确认回复名单后再开启。绑定音量键快捷方式后，同时长按音量＋和音量－约 3 秒可启停。\n\n有一项未就绪就不能进入下一步。遇到兼容性问题，点右上角「日志」反馈。")
            .setPositiveButton("知道了",null).show();
    }
    private void checkCard(int symbol,String name,String state,boolean ready,String detail,
                           String action,View.OnClickListener click){
        LinearLayout box=card(10);
        box.setPadding(dp(15),dp(14),dp(15),dp(14));
        LinearLayout title=stack(true);
        ImageView mark=icon(symbol,ready?GREEN:BLUE);
        mark.setBackground(shape(ready?0xffe4f6f0:LIGHT,11));
        mark.setPadding(dp(8),dp(8),dp(8),dp(8));
        title.addView(mark,dp(34),dp(34));
        TextView text=label(name,16,INK,true);
        text.setPadding(dp(10),0,dp(5),0);grow(title,text);
        TextView badge=label(state,12,ready?GREEN:0xff934319,true);
        badge.setBackground(shape(ready?0xffe5f6ee:0xfffff0e5,12));
        badge.setPadding(dp(9),dp(5),dp(9),dp(5));title.addView(badge);
        append(box,title,0);
        if(!detail.isEmpty())line(box,detail,13,SUB,false,8);
        if(click!=null)append(box,button(action,false,click),10);
    }
    private void refresh(boolean force){
        SetupPlan s=SetupDevice.read(this);
        boolean senderOn=SetupDevice.senderSwitch(this),tb=false;
        try{tb=GroupDesk.on(this);}catch(RuntimeException ignored){}
        int flags=(s.grant?1:0)|(s.listener?2:0)|(s.access?4:0)|(s.reader?8:0)
                |(s.wechat?16:0)|(s.portrait?32:0)|(senderOn?64:0)|(tb?128:0);
        if(!force&&lastState==flags)return;
        lastState=flags;
        int position=scroll.getScrollY();
        page.removeAllViews();
        int n=s.readyCount();
        stepHeader(0,"设备检查");
        checkCard(R.drawable.ic_bell,"通知使用权",s.notifications()?"已连接":s.grant?"等待连接":"未授权",
            s.notifications(),s.notifications()?"":s.grant?
            "权限已开，通知服务还没连上。可点底部「重新检测」重试。":"请允许「鲸鲸 · 微信通知助手」读取通知。",
            s.grant?"检查通知使用权":"去授权",s.notifications()?null:v->permission(false));
        checkCard(R.drawable.ic_spark,"微信自动发送",s.access?"已连接":senderOn?"等待连接":"未开启",
            s.access,s.access?"":senderOn?
            "开关已打开，正在等待服务连接。":"请开启「鲸鲸 · 微信自动发送」。",
            senderOn?"检查无障碍服务":"去开启无障碍服务",s.access?null:v->permission(true));
        checkCard(R.drawable.ic_person,"Google TalkBack",s.reader?"已识别":"未识别",s.reader,
            !s.reader?"请在系统设置中搜索 TalkBack。":
            tb?"当前已开启，建议配置期间先关闭。":"配置时保持关闭即可。",
            "查看读屏设置",s.reader?null:v->GroupDesk.settings(this));
        if(!s.wechat)notice(page,"未找到微信。可以先配置 AI，启用回复前请安装微信。",true,10);
        if(!s.portrait)notice(page,"请切换到竖屏，微信使用单栏布局。",true,10);
        if(Build.VERSION.SDK_INT<31)hint(page,"当前系统不支持通知直达，首次测试请停在已选聊天。");
        forward.setText(s.setupReady()?"下一步":"下一步   "+n+" / 3 已就绪");
        forward.setEnabled(s.setupReady());
        forward.setClickable(s.setupReady());
        forward.setTextColor(s.setupReady()?WHITE:SUB);
        forward.setBackground(shape(s.setupReady()?BLUE:0xffe2eaf2,10));
        scroll.post(()->scroll.scrollTo(0,position));
    }
    private void permission(boolean sender){
        new AlertDialog.Builder(this).setTitle(sender?"开启微信自动发送服务？":"允许鲸鲸读取通知？")
            .setMessage(sender?"系统无障碍服务可以查看和操作屏幕。鲸鲸在你同意后核对微信聊天、填写并点击发送。此处只连接服务，请选择「鲸鲸 · 微信自动发送」。"
                :"系统会授予读取各应用通知的权限。鲸鲸只解析当前用户的微信通知。请选择「鲸鲸 · 微信通知助手」。")
            .setNegativeButton("取消",null).setPositiveButton("去系统设置",(d,i)->{
                if(!sender&&Build.VERSION.SDK_INT>=30){
                    try{
                        startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                                new ComponentName(this,WeChatListener.class).flattenToString()));return;
                    }catch(RuntimeException unavailable){}
                }
                open(sender?Settings.ACTION_ACCESSIBILITY_SETTINGS:Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            }).show();
    }
    private void open(String action){
        try{startActivity(new Intent(action));}
        catch(RuntimeException unavailable){Toast.makeText(this,"请从系统设置中搜索对应权限",Toast.LENGTH_LONG).show();}
    }
}
