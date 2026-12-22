package cn.whalegirl.mobile;

import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public final class MainActivity extends LibraryUi {
    private static final String REVIEW_PRIVATE="cn.whalegirl.mobile.REVIEW_PRIVATE";
    private static final int DEVICE_REQUEST=752,AI_PAGE=8,PEOPLE_PAGE=9,REVIEW_PAGE=10;
    private int tab;
    private boolean checkingDevice;
    private Dialog shortcutTip;
    private boolean restoreTip;
    private static final String SEEN_TIP="volumeTipV1";
    private boolean requireChecks(){
        if(checkingDevice)return true;
        if(busy())return false;
        if(!SetupDevice.read(this).needsCheck(setupPrefs().getBoolean("passedChecksV2",false),
                setupPrefs().getBoolean("finishedV2",false)))return false;
        startStep(SetupPlan.DEVICE);return true;
    }
    private SharedPreferences setupPrefs(){return getSharedPreferences("quick_setup",MODE_PRIVATE);}
    private boolean busy(){return GroupDesk.active()||store.enabled||ChatSender.reading()||TouchTrial.active();}
    private boolean modelPage(){return tab==2||tab==AI_PAGE;}
    private void startStep(int step){
        if(busy()){show(0);toast("请先暂停正在运行的任务");return;}
        if(checkingDevice)return;
        step=SetupDevice.read(this).route(step);
        if(step==SetupPlan.DONE){finishSetup();return;}
        setupPrefs().edit().putInt("stage",step).apply();
        if(step==SetupPlan.DEVICE){
            checkingDevice=true;
            startActivityForResult(new Intent(this,DeviceActivity.class),DEVICE_REQUEST);
        }else show(AI_PAGE+step-1);
    }
    private void finishSetup(){
        setupPrefs().edit().putInt("stage",SetupPlan.DONE).putBoolean("finishedV2",true).apply();show(0);
    }
    private void backStep(){
        if(tab==AI_PAGE)startStep(SetupPlan.DEVICE);
        else if(tab==PEOPLE_PAGE)startStep(SetupPlan.MODEL);
        else if(tab==REVIEW_PAGE)startStep(SetupPlan.CHATS);
    }
    private boolean legacy,updating;
    private TextView uptimeView,liveDetails,liveCounts;
    private final Runnable pulse=new Runnable(){
        public void run(){
            if(tab!=0||uptimeView==null)return;
            uptimeView.setText(uptime());
            if(liveDetails!=null)liveDetails.setText(GroupDesk.result());
            if(liveCounts!=null)liveCounts.setText(GroupDesk.counts());
            main.postDelayed(this,1000);
        }
    };
    private boolean testing;
    private EditText url,secret;
    private TextView serviceView,modelView,hostView;
    private LinearLayout customView;
    private Providers.Service provider;
    private String choice="",chosenBase="";
    private final List<String> available=new ArrayList<>();
    private final Handler main=new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store=Store.get(this);
        SharedPreferences setup=setupPrefs();
        if(SetupPlan.keepHome(setup.contains("stage"),!store.config.sealed.isEmpty(),
                !store.config.rules.isEmpty(),!store.customRoles.isEmpty())){
            // Returning users go straight to the console. Model and cards are preserved.
            setup.edit().putInt("stage",SetupPlan.DONE).putBoolean("finishedV2",true)
                    .putBoolean(SEEN_TIP,true).apply();
        }
        Diagnostics.prune(this);
        checkingDevice=state!=null&&state.getBoolean("checkingDevice");
        restoreTip=state!=null&&state.getBoolean("shortcutTip");
        shell();
        show(state==null?(DraftAlert.ACTION.equals(getIntent().getAction()) ? 1 : 0):state.getInt("tab",0));
        if(requireChecks())return;
        if(state==null&&REVIEW_PRIVATE.equals(getIntent().getAction()))main.post(this::reviewPrivate);
        if(state==null&&tab==0&&!busy()&&!TalkBackLink.approved(this)&&!setupPrefs().getBoolean("finishedV2",false)
                &&(getIntent().getAction()==null||Intent.ACTION_MAIN.equals(getIntent().getAction()))){
            int saved=setupPrefs().getInt("stage",SetupPlan.DEVICE);
            if(saved>=0&&saved<SetupPlan.DONE)startStep(saved);
        }
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if(tab>=AI_PAGE||requireChecks())return;
        if(REVIEW_PRIVATE.equals(intent.getAction())){
            if(tab==2){toast("请先保存设置");return;}
            show(0);main.post(this::reviewPrivate);return;
        }
        if(GroupDesk.ACTION.equals(intent.getAction())){
            if(tab!=2)show(0);
            else toast("请先保存设置再回概览");
            return;
        }
        if (DraftAlert.ACTION.equals(intent.getAction())) {
            if (tab==2) {
                new AlertDialog.Builder(this).setTitle("查看新草稿？")
                    .setMessage("离开设置会丢失尚未保存的改动。")
                    .setPositiveButton("查看",(d,i) -> show(1)).setNegativeButton("留在设置",null).show();
            } else show(1);
        }
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab",tab);
        state.putBoolean("checkingDevice",checkingDevice);
        state.putBoolean("shortcutTip",shortcutTip!=null&&shortcutTip.isShowing());
    }
    @Override protected void onResume() {
        super.onResume();
        WeChatListener.reconnect(this,false);
        if(isFinishing()||requireChecks())return;
        store.ui=() -> {
            if(shortcutTip!=null&&busy())shortcutTip.dismiss();
            if(tab>=AI_PAGE&&busy()){finishSetup();return;}
            if(tab==0||tab==1||tab==5||tab==6||tab==REVIEW_PAGE)render(true);
        };
        if(tab==0||tab==1||tab==5||tab==6||tab==REVIEW_PAGE)render(true);
    }
    @Override protected void onPostResume(){
        super.onPostResume();
        if((tab==0&&!checkingDevice&&Intent.ACTION_MAIN.equals(getIntent().getAction()))||restoreTip)
            offerShortcut();
    }
    @Override protected void onDestroy(){
        if(shortcutTip!=null)shortcutTip.dismiss();
        super.onDestroy();
    }
    @Override protected void onPause() { store.ui=null;main.removeCallbacks(pulse);super.onPause(); }
    @Override public void onBackPressed(){
        if(tab>=AI_PAGE)backStep();else if(tab==0)super.onBackPressed();else show(0);
    }
    @Override void show(int index) {
        if(getCurrentFocus()!=null)getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
        if(index>0&&index!=6&&index!=7&&requireChecks())return;
        if(index!=0&&shortcutTip!=null)shortcutTip.dismiss();
        tab=index;
        setupChrome(tab>=AI_PAGE);
        guideBar.setVisibility(tab==0?View.VISIBLE:View.GONE);
        nav.removeAllViews();
        topAction.setVisibility(tab>=AI_PAGE?View.GONE:View.VISIBLE);
        if(tab>=AI_PAGE){
            render(false);return;
        }
        topAction.setText(tab==7?"返回":"关于");
        topAction.setOnClickListener(v->show(tab==7?0:7));
        String[] titles={"状态","回复箱","设置","会话","人设","微信桥接","诊断","关于"};
        for(int i:new int[]{0,3,4,2,5,6}){
            int target=i;
            TextView slot=button(titles[i],tab==i,v->{if(tab!=target)show(target);else scroll.smoothScrollTo(0,0);});
            slot.setSelected(i==tab);
            if(tab==i)slot.setBackground(shape(NAVY,10));
            LinearLayout.LayoutParams p=lp(-2,-2);
            if(i!=0)p.leftMargin=dp(6);nav.addView(slot,p);
            if(tab==i)slot.post(()->{
                int offset=rail.getScrollX();
                int edge=rail.getWidth()-dp(32);
                if(target==0||slot.getLeft()<offset)rail.scrollTo(Math.max(0,slot.getLeft()-dp(6)),0);
                else if(slot.getRight()>offset+edge)rail.scrollTo(slot.getRight()-edge+dp(6),0);
            });
        }
        render(false);
    }
    @Override void showGuide() {
        // The guide can be opened from Settings without recreating its form.
        ScrollView body=new ScrollView(this);
        LinearLayout steps=stack(false);
        steps.setPadding(dp(20),dp(12),dp(20),dp(12));
        steps.setBackgroundColor(WHITE);
        body.addView(steps,-1,-2);
        line(steps,"先检查设备",16,INK,true,0);
        notice(steps,"平板请锁定竖屏，微信用单栏。横屏、双栏暂不支持。",false,7);
        hint(steps,"先在系统设置搜索 TalkBack。部分 nova 5 Pro、红魔机型反馈没有预装。找不到时，先确认系统是否支持安装或启用 TalkBack。");
        hint(steps,"本机读屏 · "+(GroupDesk.on(this)?"TalkBack 已开启":GroupDesk.readerStatus(this)));
        hint(steps,"有用户在 Redmi K60 Pro（澎湃 OS 3.05）上运行成功，其他机型以实测为准。");
        line(steps,"1　连接服务",16,INK,true,12);
        hint(steps,"允许通知使用权，开启「鲸鲸 · 微信自动发送」。等两项连接，并确认能识别 Google TalkBack。配置时先关掉 TalkBack。");
        line(steps,"2　连接 AI，选择会话",16,INK,true,12);
        hint(steps,"选择服务商和模型，填入 API Key。再输入微信好友备注或完整群名。群聊默认仅回复 @，需要填自己的群昵称。");
        line(steps,"3　确认回复名单",16,INK,true,12);
        hint(steps,"完成引导后点「核对回复名单」，或在状态页点「启用自动回复」。核对后确认启用，会真实发送并可能产生模型费用。");
        line(steps,"4　用音量键启停 TalkBack",16,INK,true,12);
        notice(steps,"同时长按音量＋和音量－约 3 秒。再次长按约 3 秒可关闭。",false,7);
        hint(steps,"没反应？在系统「无障碍 → TalkBack → 快捷方式」绑定音量键。读屏时单击选中、双击执行、双指滚动。");
        hint(steps,Build.VERSION.SDK_INT>=31
                ?"保持竖屏亮屏解锁。在状态页启动，看到「等待微信通知」后，请对方发一条新文字。点悬浮窗 × 可暂停。"
                :"此系统缺少通知直达功能。请保持竖屏亮屏解锁，在已选聊天内测试。点悬浮窗 × 可暂停。");
        hint(steps,"遇到问题先记下时间，关闭 TalkBack，再到「诊断」导出日志。没有 TalkBack 也能导出。");
        new AlertDialog.Builder(this).setTitle("鲸鲸使用教程").setView(body)
                .setNeutralButton("导出诊断日志",(d,i)->previewLog())
                .setNegativeButton("音量键图解",(d,i)->showShortcut(false))
                .setPositiveButton("知道了",null).show();
    }
    private void render(boolean keep) {
        main.removeCallbacks(pulse);uptimeView=liveDetails=liveCounts=null;
        int y=keep?scroll.getScrollY():0;
        page.removeAllViews();
        switch(tab){
            case 0:home();break;
            case 1:inbox();break;
            case 2:settings();break;
            case 3:chatPage();break;
            case 4:library();break;
            case 5:bridge();break;
            case 6:diagnostics();break;
            case 7:about();break;
            case AI_PAGE:setupModel();break;
            case PEOPLE_PAGE:setupPeople();break;
            case REVIEW_PAGE:setupReview();break;
            default:home();
        }
        page.requestFocus();
        scroll.post(()->scroll.scrollTo(0,y));
        if(tab==0&&GroupDesk.active())main.postDelayed(pulse,1000);
    }
    private boolean granted() {
        return WeChatListener.granted(this);
    }
    private void permission() {
        new AlertDialog.Builder(this).setTitle("允许读取通知")
            .setMessage("安卓会授予读取各应用通知的权限。鲸鲸只解析本用户的微信通知。授权后请返回这里，可先检测通知。你随时可以在系统设置撤销授权。")
            .setPositiveButton("打开系统设置",(d,i) -> {
                try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
                catch (Exception e) { toast("请在系统设置搜索「通知使用权」"); }
            }).setNegativeButton("取消",null).show();
    }
    private void startOrStop() {
        if(GroupDesk.active()){GroupDesk.stop("已手动暂停");return;}
        if (ChatSender.reading()) { ChatSender.stopReading(); return; }
        if (store.enabled) { store.enable(false); return; }
        if(TalkBackLink.enabled(this)){toast("已启用 TalkBack 联动，请使用状态页的内核");return;}
        if (!granted()) { permission(); return; }
        if (!store.config.ready()) {
            if (store.config.active()==0) { show(3); toast("请添加或启用一张卡片"); }
            else { show(2); toast("请先选择模型并保存密钥"); }
            return;
        }
        if (!WeChatListener.connected()) {
            WeChatListener.reconnect(this,true);
            toast("已请求系统重连，稍后再试"); return;
        }
        Store.Config c=store.config;
        String target=java.net.URI.create(c.url).getHost();
        String detail="已启用 "+c.active()+" 张卡片。匹配的微信通知正文"+(c.auto && LiveChat.opted(this)?"、当前聊天页识别出的新来信":"") + c.memoryNotice() +
            "将与人设和适用的主人称呼一起发往 " + target + "。同名会话无法区分，请使用唯一备注名。\n\n" +
            (c.auto?"将直接以你的账号回复。无快捷回复时会打开微信，核对聊天、填字并点击发送。可能误发或影响账号。窗口无法核实时停止。":
                "草稿需要你在回复箱确认后才会提交。没有快捷回复时可以复制。");
        if (c.auto && LiveChat.opted(this)) detail+="\n\n连续回复已选中。画面核对发送后，请让手机亮屏停在原聊天页。离开或锁屏后，下一轮由通知触发。";
        new AlertDialog.Builder(this).setTitle(c.auto?"开启自动发送？":"开启草稿模式？")
            .setMessage(detail).setNegativeButton("取消",null)
            .setPositiveButton(c.auto?"开启自动发送":"开始生成草稿",(d,i) -> store.enable(true)).show();
    }
    private void senderPermission() {
        new AlertDialog.Builder(this).setTitle("微信自动发送")
            .setMessage("微信未提供快捷回复时，鲸鲸会通过系统无障碍服务打开通知对应的微信，核对标题和最新消息，填写并点击发送。\n\n该权限可查看和操作界面。服务只处理微信。另行同意本机画面核对和连续回复后，可本机识别当前聊天的新来信文字。画面不保存也不上传。请只在专用测试手机开启，可随时暂停或撤销权限。")
            .setPositiveButton("去系统设置",(d,i) -> {
                try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                catch (Exception e) { toast("请在设置中搜索无障碍"); }
            }).setNegativeButton("取消",null).show();
    }
    private void touchCard(){
        if(Build.VERSION.SDK_INT<30)return;
        LinearLayout box=card(14);
        line(box,"普通触控测试",17,INK,true,0);
        String result=TouchTrial.result();
        if(!result.isEmpty())line(box,result,14,INK,true,6);
        if(TouchTrial.active()){
            append(box,button("立即结束",true,v->TouchTrial.stop("已手动结束")),8);return;
        }
        hint(box,"保持 TalkBack 关闭。临时申请触摸浏览，尝试保留普通手势。只测 15 秒，随时点悬浮窗结束。");
        append(box,button("测试 15 秒 · 不开 TalkBack",true,v -> {
            if(!ChatSender.connected()){senderPermission();return;}
            new AlertDialog.Builder(this).setTitle("测试普通手势和微信文字？")
              .setMessage("将打开微信并只读核对测试文字。15 秒内，鲸鲸临时请求系统触摸浏览和普通触控直通。部分手机仍可能短暂改变手势。倒计时、退出微信、锁屏或点悬浮窗结束时释放本次请求。不会代你开关 TalkBack、录音、截图、调用模型、填字或发送。")
              .setNegativeButton("取消",null).setPositiveButton("只读测试 15 秒",(d,i)->{
                  if(!GroupDesk.trial())toast("请确认 TalkBack 已关且服务已连接。若系统没有提供触摸浏览能力，请检查无障碍设置。");
              }).show();
        }),8);
    }
    private void startCore(){
        SetupPlan plan=SetupDevice.read(this);
        if(!plan.setupReady()){startStep(SetupPlan.DEVICE);return;}
        if(!plan.environment()){toast(plan.issue());return;}
        if(!ChatSender.connected()){senderPermission();return;}
        List<ChatRule> targets=TalkBackLink.selected(this);
        if(targets.isEmpty()){show(3);toast("请勾选要回复的会话");return;}
        if(!TalkBackLink.approved(this)){approve(targets);return;}
        if(!GroupDesk.on(this)){GroupDesk.settings(this);return;}
        if(!GroupDesk.start(targets,false))toast(store.config.resting()?"目前是免打扰时段":"请检查手机解锁状态和无障碍连接");
    }
    private void stopCore(){
        if(TouchTrial.active())TouchTrial.stop("已手动结束");
        if(GroupDesk.active())GroupDesk.stop("已暂停，下一次开启 TalkBack 时恢复");
        if(ChatSender.reading())ChatSender.stopReading();
        if(store.enabled)store.enable(false);
        render(true);
    }
    // Only review a locally selected private card. An external action can neither
    // supply a name or message, nor authorize or start a responder.
    private void reviewPrivate(){
        if(isFinishing()||isDestroyed()||tab!=0||GroupDesk.active()||store.enabled||ChatSender.reading()||TouchTrial.active()||TalkBackLink.approved(this))return;
        ChatRule target=null;
        for(ChatRule r:TalkBackLink.selected(this))if(!r.group){if(target!=null)return;target=r;}
        if(target!=null)approve(Collections.singletonList(target));
    }
    private void approve(List<ChatRule> targets){
        if(targets.isEmpty()||targets.size()>FollowState.MAX_CHATS){toast("请勾选 1 至 5 个会话");return;}
        if(!store.config.ready()){toast("请先保存模型和密钥");show(2);return;}
        if(!ChatSender.connected()){senderPermission();return;}
        List<ChatRule> original=TalkBackLink.selected(this);
        int rev=store.revision;
        List<String> names=new ArrayList<>();
        for(ChatRule r:targets)names.add((r.group?"群聊 · ":"私聊 · ")+r.name+" · "+r.label());
        String usage=(Build.VERSION.SDK_INT>=31&&WeChatListener.connected()?"在鲸鲸启动时，首条符合规则的通知将打开对应微信聊天。":"")+(targets.size()==1?"停在该聊天的最新消息，等待新来信。":"原地连续回复。其他已选会话收到匹配的微信通知后会自动切换并改变未读状态。");
        String text=String.join("\n",names)+(targets.equals(original)?"":"\n仅保留这张私聊的勾选，群卡不删除。")+
            "\n\n开启 TalkBack 就自动回复，关闭就停止。此选择会记住，可在状态页取消。"+usage+
            "\n\n命中的来信、可见发言人、人设、适用的主人称呼"+store.config.memoryNotice()+
            "会发给 "+java.net.URI.create(store.config.url).getHost()+"，可能计费并以你的微信实际发送。请只用于知情同意且名称唯一的会话。"
            +(store.config.deep?"\n\n增强记忆已开。每个会话的问答在本机加密保存最长 90 天，携带历史会增加模型用量。可在设置中调整或关闭。":"");
        AlertDialog review=new AlertDialog.Builder(this).setTitle(targets.size()==1&&!targets.get(0).group?"只自动回复这个私聊？":"开启自动回复？")
            .setMessage(text).setNegativeButton("取消",null).setPositiveButton("确认并启用",(d,i)->{
                if(!SetupDevice.read(this).canReview()
                        ||rev!=store.revision||!original.equals(TalkBackLink.selected(this))||!ChatSender.connected()
                        ||GroupDesk.active()||store.enabled||TouchTrial.active()||ChatSender.reading()
                        ||!TalkBackLink.authorize(this,targets)){
                    toast("状态已变化，请重新确认");return;
                }
                if(GroupDesk.on(this))startCore();
                else toast("已保存。开启 TalkBack 就会自动回复");
                render(true);
            }).create();
        stretch(review);review.show();
        review.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }
    private void scope(LinearLayout box){
        List<ChatRule> selected=GroupDesk.real()?GroupDesk.targets():TalkBackLink.selected(this);
        boolean busy=GroupDesk.active()||store.enabled;
        LinearLayout row=stack(true);
        grow(row,label("监听范围",19,INK,true));
        row.addView(label(selected.size()+" / "+FollowState.MAX_CHATS,14,BLUE,true));append(box,row,0);
        if(store.config.rules.isEmpty())hint(box,"先添加一个好友或群聊。");
        int shown=0;
        for(ChatRule r:store.config.rules.values()){
            if((busy||store.config.rules.size()>FollowState.MAX_CHATS)&&!selected.contains(r))continue;
            String title=(r.group?"群聊":"私聊")+"  ·  "+r.name+"  ·  "+r.label();
            if(shown++>0)rule(box,3,LINE);
            if(busy)line(box,title,14,BLUE,true,9);
            else pick(box,r,title,()->render(true));
        }
        if(busy)hint(box,"暂停后可修改。");
        else if(Build.VERSION.SDK_INT>=31&&WeChatListener.connected())
            hint(box,"在这里开启 TalkBack，等第一条微信通知自动进入聊天。回复后留在原处，其他已选会话有新通知才切换。");
        else hint(box,selected.size()>1?"留在当前聊天，其他已选会话有匹配通知才切换。请开启微信通知详情。":"只勾一个会话时，可停在聊天页连续回复。");
        append(box,button("管理会话与人设",false,v->show(3)),12);
    }
    private void bridge(){
        heading("微信桥接","本机无障碍服务与 TalkBack 联动");
        LinearLayout box=card(16);
        line(box,"接入状态",19,INK,true,0);
        item(box,R.drawable.ic_spark,"鲸鲸无障碍服务",ChatSender.connected()?"已连接":"点击授权",ChatSender.connected(),v->senderPermission());
        item(box,R.drawable.ic_person,"TalkBack",GroupDesk.on(this)?"已开启":"由你在系统中开启",GroupDesk.on(this),v->GroupDesk.settings(this));
        hint(box,"使用常用键盘即可。发送前若核对失败，只清理本轮自动填入、未被改动且还未点击发送的草稿。");
        LinearLayout control=card(12);
        line(control,"联动与悬浮窗",19,INK,true,0);
        SharedPreferences prefs=GroupDesk.pref(this);
        Switch link=setting(control,"跟随 TalkBack 开关","首次确认后随读屏启停。关掉此联动将取消授权",TalkBackLink.enabled(this));
        link.setEnabled(!store.enabled&&!GroupDesk.active()&&!ChatSender.reading()&&!TouchTrial.active());
        link.setOnCheckedChangeListener((v,on)->{TalkBackLink.configure(this,on);render(true);});
        rule(control,0,LINE);
        Switch overlay=setting(control,"启动时显示悬浮窗","默认开启。悬浮窗的 × 只暂停并收起本轮，下次启动恢复",GroupDesk.wantsPanel(this));
        overlay.setOnCheckedChangeListener((v,on)->{
            prefs.edit().putBoolean(BridgeLink.PANEL_SETTING,on).apply();
            if(!on)GroupDesk.hideForStandby();else if(GroupDesk.active())GroupDesk.restorePanel();
        });
        if(!TalkBackLink.enabled(this)){
            rule(control,0,LINE);
            Switch jump=setting(control,"暂停后打开读屏设置","仅在悬浮窗手动暂停时",prefs.getBoolean("settingsOnStop",true));
            jump.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("settingsOnStop",on).apply());
        }
        scope(card(12));
        append(page,button("返回运行概览",true,v->show(0)),14);
    }
    private void readPanel() {
        LinearLayout panel=card(14);
        boolean running=ChatSender.reading();
        line(panel,"微信文字只读测试",17,INK,true,0);
        String report=ChatSender.readReport();
        if(!report.isEmpty())line(panel,report,14,INK,true,7);
        hint(panel,running
            ?"保持亮屏，打开测试私聊。先让已有的蓝鲸测试短句可见。可从另一端发「蓝鲸705」「蓝鲸816」。无需点气泡。回这里看结果。"
            :"测试 3 分钟。仅在本机匹配微信界面的约定测试文字和同一行角标。可手动开启 TalkBack，它会改变手势并出声读屏。");
        hint(panel,"助手保持暂停。不截图、不保存聊天、不调用模型、不填字、不发送。");
        append(panel,button(running?"结束只读测试":"开始 3 分钟只读测试",!running,v -> {
            if(running){ChatSender.stopReading();return;}
            if(store.enabled)return;
            if(!ChatSender.connected()){senderPermission();return;}
            WeChatListener.invalidateAll();
            if(!ChatSender.startReading())toast("请确认已解锁，且无障碍服务已连接");
        }),10);
    }
    private void senderPanel() {
        LinearLayout sender=card(14);
        line(sender,"微信自动发送",17,INK,true,0);
        boolean connected=ChatSender.connected();
        item(sender,R.drawable.ic_spark,"无障碍服务",connected?"已连接 · 亮屏解锁时可用":"点击授权 · 用于无快捷回复的微信",connected,v -> senderPermission());
        if (store.enabled && store.config.auto && !connected)
            hint(sender,"当前只能通过通知快捷回复。若微信无此入口，请授权上方服务，否则仅留草稿。");
        if (ScreenFlow.opted(this)) {
            boolean follow=LiveChat.opted(this);
            TextView mode=button(follow?"连续回复已开  ·  点此关闭":"开启连续回复",!follow,v -> {
                if (follow) {
                    LiveChat.opt(this,false); store.enable(false);
                    toast("已关闭连续回复并暂停助手"); return;
                }
                new AlertDialog.Builder(this).setTitle("停在聊天页连续回复？")
                    .setMessage("首条微信通知成功触发画面发送后，手机会定时截取当前显示画面，核对同一个微信窗口和标题。只识别上次右侧回复下方最新的左侧文字气泡。\n\n画面只在手机内存中处理。符合会话规则的新来信文字会交给你选的模型并自动发送，可能计费或误发。请保持竖屏、解锁，使用专用输入法。不要翻历史或同时操作。离开聊天、锁屏、暂停或关闭此项即停止本轮识别。")
                    .setNegativeButton("取消",null).setPositiveButton("同意并保持暂停",(d,i) -> {
                        LiveChat.opt(this,true);store.enable(false);
                        toast("已开启连续回复，点启动助手开始");
                    }).show();
            });
            append(sender,mode,8);
            hint(sender,follow?"第一条靠通知，之后停在聊天页继续接收。请保持专用输入法，切换聊天或锁屏将结束本轮。":"仅用通知接收消息。连续回复需要本机识别、亮屏解锁和专用输入法。");
            if (!ScreenFlow.keyboardSelected(this))
                append(sender,button("切换到鲸鲸测试输入法",false,v -> getSystemService(InputMethodManager.class).showInputMethodPicker()),8);
        }
        if (!store.enabled) {
            pair(sender,button("检测聊天页",false,v -> {
                if (ChatSender.connected()) ChatSender.probe(); else senderPermission();
            }),button(store.config.auto?"改用草稿":"启用自动回复",!store.config.auto,v -> {
                boolean on=!store.config.auto;
                store.selectAuto(on);
                if (on && !ChatSender.connected()) senderPermission(); else if (on) startOrStop();
            }));
            if (store.status.contains("检测") || store.status.contains("输入框")) hint(sender,store.status);
            pictureControls(sender);
        }
    }
    private void pictureControls(LinearLayout sender) {
        if (Build.VERSION.SDK_INT<30) return;
        boolean enabled=ScreenFlow.opted(this);
        TextView btn=button(enabled?"关闭本机画面核对":"开启本机画面核对",false,v -> {
            if (enabled) { LiveChat.opt(this,false); ScreenFlow.opt(this,false); store.enable(false); return; }
            new AlertDialog.Builder(this).setTitle("允许手机本地核对微信画面？")
                .setMessage("当微信没有提供控件时，系统无障碍服务可截取显示屏并模拟点击。只在你主动检测、自动发送或另行同意的连续回复期间，微信窗口处于前台时使用。检测会与回复箱最近一次来信比对，只处理当前内存里的画面，不保存、不发给模型。\n\n自动模式会尝试点击已核实的输入区及发送按钮。请保持竖屏、单独使用这台测试机，使用唯一备注名。系统阻止截屏或画面不明确时会停止。")
                .setNegativeButton("取消",null).setPositiveButton("允许并保持暂停",(d,i) -> {
                    ScreenFlow.opt(this,true); store.enable(false);
                }).show();
        });
        append(sender,btn,10);
        if (!enabled) return;
        hint(sender,"请竖屏测试普通文字。检测不填字。实发需要专用输入法。启动后等待第一条通知。");
        pair(sender,button("输入法设置",false,v -> {
            try { startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)); }
            catch (Exception e) { toast("请在系统设置搜索输入法"); }
        }),button("切换键盘",false,v -> getSystemService(InputMethodManager.class).showInputMethodPicker()));
        hint(sender,ScreenFlow.keyboardSelected(this)?"已选择鲸鲸测试输入法":"键盘未切换。专用键盘仅在微信发送任务中填字，点键盘栏可切回。");
    }
    private String uptime(){
        if(!GroupDesk.active())return "—";
        long total=GroupDesk.elapsed()/1000;
        return String.format(Locale.ROOT,"%02d:%02d:%02d",total/3600,(total/60)%60,total%60);
    }
    private static String hour(int minutes){return String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);}
    private String hours(){
        Store.Config c=store.config;
        return c.quiet?hour(c.quietStart)+" – "+hour(c.quietEnd):"关闭";
    }
    private void setupModel(){
        stepHeader(1,"连接 AI");
        modelForm(store.config,true);
    }
    private void setupPeople(){
        stepHeader(2,"选择一个会话");
        LinearLayout box=card(14);
        if(!store.config.rules.isEmpty()){
            for(ChatRule r:store.config.rules.values()){
                if(r.mode==ChatRule.OFF||!store.roles.containsKey(r.role))continue;
                pick(box,r,(r.group?"群聊":"私聊")+"  ·  "+r.name,()->render(true));
            }
            if(!TalkBackLink.selected(this).isEmpty()){
                pair(page,button("上一步",false,v->backStep()),button("下一步",true,v->startStep(SetupPlan.REVIEW)));
                return;
            }
        }
        boolean[] group={false};
        LinearLayout type=stack(true);append(box,type,0);
        EditText title=input(box,"微信会话名称","好友备注或完整群名","",1,128);
        LinearLayout nickBox=stack(false);append(box,nickBox,0);
        EditText nick=input(nickBox,"我的群昵称","用于识别群里的 @ 消息","",1,64);
        Runnable[] redraw=new Runnable[1];
        redraw[0]=()->{
            type.removeAllViews();
            for(int i=0;i<2;i++){
                boolean g=i==1;
                if(g)type.addView(new Space(this),dp(8),1);
                grow(type,button(g?"群聊":"私聊",g==group[0],v->{group[0]=g;redraw[0].run();}));
            }
            title.setHint(group[0]?"完整群名":"微信好友备注");
            nickBox.setVisibility(group[0]?View.VISIBLE:View.GONE);
        };
        redraw[0].run();
        pair(page,button("上一步",false,v->backStep()),button("保存并继续",true,v->{
            if(requireChecks()||busy())return;
            try{
                ChatRule r=new ChatRule(value(title),group[0],group[0]?value(nick):"",
                        ChatRule.defaultMode(group[0]),"",ChatRule.DEFAULT,"");
                Map<String,ChatRule> rules=new LinkedHashMap<>(store.config.rules);
                if(rules.containsKey(r.name)){toast("已存在同名会话，请直接勾选");return;}
                if(TalkBackLink.selected(this).size()>=FollowState.MAX_CHATS){toast("最多同时选择五个会话");return;}
                rules.put(r.name,r);
                store.saveRules(rules.values());
                GroupDesk.pref(this).edit().putBoolean("pick_"+r.token,true).apply();
                TalkBackLink.selectionChanged();
                startStep(SetupPlan.REVIEW);
            }catch(IllegalArgumentException ex){toast(ex.getMessage());}
            catch(Exception ex){toast("未能保存会话，请重试");}
        }));
    }
    private void setupReview(){
        stepHeader(3,"确认配置");
        LinearLayout list=card(14);
        item(list,R.drawable.ic_spark,"AI 模型",store.config.model,true,v->startStep(SetupPlan.MODEL));
        for(ChatRule r:TalkBackLink.selected(this)){
            rule(list,8,LINE);
            ChatRule.Role role=store.roles.get(r.role);
            item(list,R.drawable.ic_person,r.name,(r.group?"群聊":"私聊")+" · "+r.label()+
                (role==null?"":" · "+role.title),true,v->startStep(SetupPlan.CHATS));
        }
        hint(page,"完成后回到首页，不会自动发送消息。");
        pair(page,button("上一步",false,v->backStep()),button("完成",true,v->{
            if(requireChecks())return;
            SetupPlan current=SetupDevice.read(this);
            if(!current.mayFinish()){startStep(current.afterDevice());return;}
            finishSetup();
            offerShortcut();
        }));
    }
    private void offerShortcut(){
        if(isFinishing()||isDestroyed()||checkingDevice||shortcutTip!=null)return;
        boolean restored=restoreTip;restoreTip=false;
        if(!SetupDevice.read(this).offerShortcut(setupPrefs().getBoolean("finishedV2",false),
                setupPrefs().getBoolean(SEEN_TIP,false),restored,busy(),tab==0))return;
        showShortcut(true);
    }
    private TextView keyCap(String text){
        TextView key=label(text,17,WHITE,true);
        key.setGravity(Gravity.CENTER);
        key.setPadding(dp(5),dp(12),dp(5),dp(12));
        key.setBackground(border(0xff244c76,12,0xff7c9fc4));
        key.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return key;
    }
    private void showShortcut(boolean once){
        if(isFinishing()||isDestroyed()||shortcutTip!=null)return;
        SetupPlan plan=SetupDevice.read(this);
        SetupPlan.Hint mode=plan.shortcutHint(GroupDesk.on(this),store.config.resting());
        Dialog tip=new Dialog(this);
        tip.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView viewport=new ScrollView(this);
        LinearLayout box=stack(false);
        box.setPadding(dp(20),dp(20),dp(20),dp(16));
        box.setBackground(shape(WHITE,22));
        viewport.addView(box,-1,-2);
        LinearLayout top=stack(true);
        grow(top,label("用音量键启停鲸鲸",20,INK,true));
        TextView close=button("×",false,v->tip.dismiss());
        close.setContentDescription("关闭提示");close.setTextSize(22);
        close.setPadding(0,0,0,0);close.setBackground(shape(BG,22));
        top.addView(close,dp(44),dp(44));append(box,top,0);
        LinearLayout pad=stack(false);
        pad.setPadding(dp(14),dp(16),dp(14),dp(16));
        pad.setBackground(shape(0xff123558,16));append(box,pad,12);
        LinearLayout keys=stack(true);
        grow(keys,keyCap("音量 ＋"));
        TextView link=label("和",14,PALE,false);link.setGravity(Gravity.CENTER);
        link.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        keys.addView(link,dp(36),-2);
        grow(keys,keyCap("音量 −"));append(pad,keys,0);
        TextView duration=line(pad,"同时长按约 3 秒",19,WHITE,true,13);
        duration.setGravity(Gravity.CENTER);
        duration.setContentDescription("同时长按手机的音量加和音量减键约三秒");
        line(box,"确认名单后，开启 TalkBack 即可自动回复。",15,INK,true,16);
        line(box,"再次长按，关闭 TalkBack 并停止回复。",15,SUB,false,6);
        String action=null;
        switch(mode){
            case MISSING:
                notice(box,plan.issue()+"，请先完成设置。",true,12);break;
            case CONFIRM:
                notice(box,"先确认回复名单，音量键联动才会生效。",true,12);
                if(tab==0&&!busy())action="核对回复名单";break;
            case QUIET:
                notice(box,"当前为免打扰时段，请在结束后再开启。",true,12);break;
            case RESTART:
                notice(box,GroupDesk.real()?"自动回复已启动。":"读屏已开。如已暂停，请先关闭再开启。",false,12);break;
            case READY:
                notice(box,"已授权，请保持手机亮屏解锁。",false,12);break;
        }
        hint(box,"按键没反应？在「无障碍 → TalkBack → 快捷方式」绑定音量键。");
        if(action==null)append(box,button("知道了",true,v->tip.dismiss()),14);
        else{
            TextView go=button(action,true,v->{
                tip.dismiss();
                if(tab==0&&!busy()&&!TalkBackLink.approved(this)){
                    startCore();
                }
            });
            go.setFilterTouchesWhenObscured(true);
            append(box,go,14);
        }
        tip.setContentView(viewport);
        Window w=tip.getWindow();
        if(w==null)return;
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        w.addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(.46f);
        w.setTitle("鲸鲸音量键提示");
        tip.setCanceledOnTouchOutside(true);
        tip.setOnDismissListener(d->{if(shortcutTip==tip)shortcutTip=null;});
        shortcutTip=tip;
        tip.show();
        int width=getResources().getDisplayMetrics().widthPixels;
        w.setLayout(Math.min(dp(406),width-dp(32)),ViewGroup.LayoutParams.WRAP_CONTENT);
        if(once)setupPrefs().edit().putBoolean(SEEN_TIP,true).apply();
    }
    private void home(){
        Store.Config c=store.config;
        boolean tb=GroupDesk.on(this),access=ChatSender.connected(),follow=TalkBackLink.enabled(this);
        boolean desk=GroupDesk.active(),real=GroupDesk.real(),test=ChatSender.reading()||TouchTrial.active();
        boolean busy=desk||store.enabled||test;
        List<ChatRule> picks=real?GroupDesk.targets():TalkBackLink.selected(this);
        int groups=0;for(ChatRule r:picks)if(r.group)groups++;
        LinearLayout heading=stack(true),caption=stack(false);
        line(caption,"运行概览",25,INK,true,0);
        hint(caption,"上次更新 "+new SimpleDateFormat("HH:mm:ss",Locale.CHINA).format(new Date()));
        grow(heading,caption);heading.addView(button("刷新状态",false,v->render(true)));append(page,heading,0);
        boolean saved=TalkBackLink.approved(this);
        String state=desk?GroupDesk.label():test?"手动检测中":store.enabled?(c.auto?"通知自动回复中":"通知草稿中"):
                c.resting()?"免打扰中":saved?(tb?"已暂停":"等待 TalkBack 开启"):"等待启动";
        LinearLayout stats=summary(state,busy,"鲸鲸",Providers.service(c.url).name+"  ·  "+c.model);
        metric(stats,"微信桥接",access?"已连接":"未连接",tb?"TalkBack 已开启":"TalkBack 已关闭",true);
        split(stats);uptimeView=metric(stats,"内核运行时间",uptime(),"Android  "+Release.VERSION,true);
        LinearLayout controls=card(12);
        line(controls,"自动回复",19,INK,true,0);
        String range="私聊 "+(picks.size()-groups)+"  ·  群聊 "+groups;
        hint(controls,store.enabled?"通知助手使用全部启用卡片":picks.isEmpty()?"请在下方勾选会话。":range+
                (saved?"  ·  随 TalkBack 开关":"  ·  确认一次，随 TalkBack 开关"));
        if(busy){
            append(controls,button(real?"暂停回复":"停止",true,v->stopCore()),12);
            if(desk){
                liveDetails=line(controls,GroupDesk.result(),14,SUB,false,10);
                if(real)liveCounts=hint(controls,GroupDesk.counts());
            }
        }else{
            String primary=!access?"连接无障碍服务":picks.isEmpty()?"选择会话":!saved?"启用自动回复":!tb?"打开读屏设置":"恢复自动回复";
            append(controls,button(primary,true,v->startCore()),12);
            if(!saved&&groups>0&&groups==picks.size())hint(controls,"只勾选了群聊，私聊不会回复。");
            if(saved&&!tb)hint(controls,"已授权。绑定快捷方式后，同时长按音量＋和音量－约 3 秒启停 TalkBack。");
            if(saved&&tb&&!GroupDesk.result().isEmpty())
                hint(controls,GroupDesk.result().split("\n",2)[0]);
        }
        if(!WeChatListener.connected()){
            if(!granted())item(controls,R.drawable.ic_bell,"开启通知使用权","从状态页启动和跨会话切换需要微信通知",false,v->permission());
            else{
                item(controls,R.drawable.ic_bell,"通知已授权，服务未连接","正在自动重连，点这里可立即重试",false,v->{
                    WeChatListener.reconnect(this,true);toast("已请求系统重新连接通知服务");
                });
                if(WeChatListener.slow())append(controls,button("打开通知使用权设置",false,v->permission()),8);
            }
        }else hint(controls,"微信通知服务已连接");
        if(real&&!GroupDesk.floating()){
            append(controls,button("恢复悬浮窗",false,v->{
                GroupDesk.pref(this).edit().putBoolean(BridgeLink.PANEL_SETTING,true).apply();
                GroupDesk.restorePanel();render(true);
            }),8);
        }
        if(saved){
            TextView disable=button("取消自动回复授权",false,v->{
                TalkBackLink.revoke(this);stopCore();GroupDesk.hideForStandby();toast("已关闭自动回复");
            });
            disable.setTextColor(RED);append(controls,disable,8);
        }
        scope(card(12));
        LinearLayout host=card(12);
        line(host,"主机",19,INK,true,0);
        LinearLayout first=stack(true);append(host,first,12);
        metric(first,"运行设备",Build.MODEL,"Android "+Build.VERSION.RELEASE,false);
        metric(first,"TalkBack 联动",follow?"已开启":"已关闭",tb?"读屏运行中":GroupDesk.readerStatus(this),false);
        LinearLayout second=stack(true);append(host,second,14);
        metric(second,"会话记忆",c.deep?"增强 · "+c.turns+" 轮":c.memory?"短期 · "+c.turns+" 轮":"关闭",
                store.memoryUnavailable()?"本机存储异常":c.deep?"预算 "+c.budget+" Token":"",false);
        metric(second,"免打扰时段",hours(),"",false);
        LinearLayout third=stack(true);append(host,third,14);
        metric(third,"模型配置",c.sealed.isEmpty()?"待配置":"已配置","",false);
        metric(third,"主人私聊",c.master()==null?"未指定":"已指定","",false);
        pair(host,button("运行设置",false,v->show(2)),button("诊断详情",false,v->show(6)));
        footer();
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=DEVICE_REQUEST)return;
        checkingDevice=false;
        if(result!=RESULT_OK){
            // Back leaves first-time setup entirely. It must never unlock the home tabs.
            if(setupPrefs().getBoolean("finishedV2",false)){finishSetup();return;}
            if(!setupPrefs().getBoolean("passedChecksV2",false)||!SetupDevice.read(this).setupReady())finish();
            return;
        }
        if(busy()){finishSetup();return;}
        SetupPlan live=SetupDevice.read(this);
        if(!live.setupReady()){startStep(SetupPlan.DEVICE);return;}
        setupPrefs().edit().putBoolean("passedChecksV2",true).apply();
        if(setupPrefs().getBoolean("finishedV2",false)){finishSetup();return;}
        startStep(live.afterDevice());
    }
    private void diagnostics(){
        heading("运行诊断","查看本机的运行结果和连接状态。");
        LinearLayout logs=card(12);
        line(logs,"反馈问题",18,INK,true,0);
        hint(logs,"复现后记下时间，关闭 TalkBack 再导出。日志保留最近 24 小时内的 100 条事件。无需连接电脑。");
        pair(logs,button("导出诊断日志",true,v->previewLog()),button("清空日志",false,v->{
            new AlertDialog.Builder(this).setTitle("清空本机诊断日志？")
                .setMessage("只清除运行事件。已保存的文件、聊天记忆和设置都会保留。")
                .setNegativeButton("取消",null).setPositiveButton("清空",(d,i)->{
                    Diagnostics.clear(this);toast("诊断日志已清空");
                }).show();
        }));
        LinearLayout status=card(16);line(status,"最近一次运行",19,INK,true,0);
        String last=GroupDesk.result();
        hint(status,last.isEmpty()?store.status:last);
        hint(status,GroupDesk.active()?GroupDesk.counts():"查看微信桥接最近一次的运行结果。");
        append(status,button("刷新诊断",false,v->render(true)),10);
        if(!store.entries().isEmpty())append(status,button("查看本机回复记录",false,v->show(1)),10);
        if(!store.enabled&&!GroupDesk.active()&&TalkBackLink.enabled(this)){
            append(status,button("只读诊断 · 5 分钟",false,v->{
                if(!GroupDesk.on(this)||TalkBackLink.selected(this).isEmpty()){toast("请先开启读屏并选中会话");return;}
                if(!GroupDesk.start(TalkBackLink.selected(this),true))toast("当前不能开始诊断");
            }),10);
        }
        if(GroupDesk.active()||TalkBackLink.enabled(this)){
            hint(page,"旧通知助手和手动测试与联动互斥。需要使用时先停止内核，再到微信桥接关闭联动。");
            append(page,button("微信桥接",false,v->show(5)),12);return;
        }
        if(TouchTrial.active()){touchCard();return;}
        append(page,button(legacy?"收起旧版工具":"原通知助手与只读测试",false,v->{legacy=!legacy;render(true);}),12);
        if(!legacy&&!store.enabled&&!ChatSender.reading())return;
        if(!store.enabled){
            readPanel();if(ChatSender.reading())return;
            touchCard();
        }
        LinearLayout old=card(12);line(old,"原通知助手",19,INK,true,0);
        hint(old,store.enabled?"通知助手正在运行":"单独处理启用的全部卡片。画面核对仅用于这个模式。");
        append(old,button(store.enabled?"暂停助手":!granted()?"授权通知":"启动助手",true,v->startOrStop()),10);
        senderPanel();
        if(!store.enabled)probeCard();
        activityCard();
    }
    private void probeCard() {
        LinearLayout test=card(14);
        line(test,"微信通知检测",17,INK,true,0);
        hint(test,WeChatListener.probeText(store));
        append(test,button("检测下一条通知",false,v -> {
            if (store.enabled) { toast("请先暂停助手"); return; }
            if (!granted()) { permission(); return; }
            if (!WeChatListener.connected()) { toast("通知服务尚未连接"); return; }
            WeChatListener.probe();
        }),12);
    }
    private void activityCard() {
        LinearLayout status=card(14);
        line(status,"最近动态",17,INK,true,0);
        String detail=store.status;
        if (store.enabled && "微信未提供快捷回复".equals(detail))
            detail="草稿已生成。微信未提供快捷回复，可在回复箱复制。";
        else if (store.enabled && WeChatListener.connected() && "暂无处理记录".equals(detail))
            detail="等待名单中的新通知";
        hint(status,detail);
        append(status,button("查看回复箱",false,v -> show(1)),12);
    }

    private void inbox() {
        DraftAlert.cancel(this);
        heading("回复箱","本机最多保留 20 条，读取时清理超过 24 小时的记录。");
        List<Store.Entry> entries=store.entries();
        if (entries.isEmpty()) {
            LinearLayout blank=card(20);
            ImageView image=new ImageView(this); image.setImageResource(R.drawable.jingjing);
            LinearLayout.LayoutParams p=lp(dp(106),dp(106)); p.gravity=Gravity.CENTER; p.topMargin=dp(18);
            blank.addView(image,p);
            line(blank,"还没有草稿",19,INK,true,14).setGravity(Gravity.CENTER);
            hint(blank,"助手启动后，匹配名单的微信文字通知会在这里生成回复。").setGravity(Gravity.CENTER);
            append(blank,button("返回概览",false,v -> show(0)),18);
            return;
        }
        SimpleDateFormat fmt=new SimpleDateFormat("MM-dd HH:mm",Locale.CHINA);
        for (Store.Entry e : entries) {
            LinearLayout card=card(14);
            LinearLayout top=stack(true);
            grow(top,label(e.chat,17,INK,true));
            top.addView(label(fmt.format(new Date(e.time)),12,SUB,false));
            append(card,top,0);
            if (!e.roleName.isEmpty()) line(card,e.roleName,12,BLUE,true,5);
            TextView incoming=line(card,e.input,14,SUB,false,8);
            incoming.setMaxLines(4); incoming.setEllipsize(android.text.TextUtils.TruncateAt.END);
            incoming.setOnClickListener(v -> incoming.setMaxLines(incoming.getMaxLines()==4 ? 2000 : 4));
            TextView draft=line(card,e.output,16,INK,false,12);
            draft.setBackground(shape(LIGHT,14));
            draft.setPadding(dp(13),dp(12),dp(13),dp(12));
            draft.setTextIsSelectable(true);
            boolean can=WeChatListener.canSend(e);
            line(card,!can && "待确认".equals(e.note)?"快捷回复已失效，可复制":e.note,13,e.submitted?GREEN:SUB,false,9);
            TextView copy=button("复制",false,v -> copy(e.output));
            if (can) {
                pair(card,copy,button("确认发送",true,v -> {
                    if (WeChatListener.canSend(e)) WeChatListener.send(e);
                    else { toast("通知已失效，请复制"); render(true); }
                }));
            } else if (!e.submitted) {
                pair(card,copy,button("复制并打开微信",false,v -> {
                    copy(e.output);
                    Intent launch=getPackageManager().getLaunchIntentForPackage(Policy.WECHAT);
                    if (launch!=null) {
                        try { startActivity(launch); return; } catch (Exception ignored) {}
                    }
                    toast("已复制，请手动打开微信");
                }));
            } else append(card,copy,10);
        }
        append(page,button("清空回复箱",false,v -> new AlertDialog.Builder(this)
            .setTitle("清空所有记录？").setMessage("将同时清除全部会话的增强记忆和短期上下文，并取消尚未提交的回复。")
            .setNegativeButton("取消",null).setPositiveButton("清空",(d,i) -> store.clear()).show()),16);
    }
    private void copy(String text) {
        ClipData clip=ClipData.newPlainText("鲸鲸",text);
        PersistableBundle b=new PersistableBundle();
        b.putBoolean("android.content.extra.IS_SENSITIVE",true);
        clip.getDescription().setExtras(b);
        getSystemService(ClipboardManager.class).setPrimaryClip(clip);
        if (Build.VERSION.SDK_INT<33) toast("回复已复制");
    }
    private void save(boolean test) {
        if(requireChecks())return;
        try {
            String base=baseUrl();
            if (!base.equals(chosenBase) || choice.isEmpty()) { toast("请先从列表选择模型"); return; }
            boolean quick=tab==AI_PAGE;
            if(!quick||!value(secret).isEmpty()||!base.equals(store.config.url)||!choice.equals(store.config.model)
                    ||store.config.sealed.isEmpty())store.save(base,choice,value(secret),store.config.memory);
            secret.setText("");
            if(!test&&quick){startStep(SetupPlan.CHATS);return;}
            if (!test) { show(0); toast("已保存，请到状态页启动内核"); return; }
            secret.setHint("已保存，留空沿用");
            testing=true;
            Store.Config c=store.config;
            toast("已保存并暂停，正在测试模型…");
            new Thread(() -> {
                String result;
                try { result="模型回复\n\n"+c.call("你好，请用一句话介绍自己。",null,new Store.History()); }
                catch (Exception ex) { result=Model.error(ex); }
                String display=result;
                main.post(() -> {
                    testing=false;
                    if(!isFinishing()&&!isDestroyed()&&store.config==c&&modelPage()){
                        AlertDialog resultWindow=new AlertDialog.Builder(this).setTitle("模型测试").setMessage(display)
                            .setPositiveButton("知道了",null).create();
                        stretch(resultWindow);resultWindow.show();
                    }
                });
            },"WhaleModelTest").start();
        } catch (IllegalArgumentException e) { toast(e.getMessage()); }
        catch (Exception e) { toast("保存失败，请检查本机密钥存储"); }
    }
    private String baseUrl() { return provider.custom()?value(url):provider.base; }
    private void resetModel(String base) {
        secret.setText("");
        secret.setHint(store.hasKey(base)?"已保存，留空沿用":"输入当前服务商的密钥");
        available.clear();
        available.addAll(provider.models);
        choice=store.cachedModel(base);
        if (choice.isEmpty() && !available.isEmpty()) choice=available.get(0);
        if (!choice.isEmpty() && !available.contains(choice)) available.add(0,choice);
        chosenBase=base;
        refreshChoice();
    }
    private void refreshChoice() {
        modelView.setText((choice.isEmpty()?"请先获取列表":choice)+"    ˅");
        serviceView.setText(provider.name+"    ˅");
        hostView.setText(provider.base);
        hostView.setVisibility(provider.custom()||tab==AI_PAGE?View.GONE:View.VISIBLE);
        customView.setVisibility(provider.custom()?View.VISIBLE:View.GONE);
    }
    private void selectModel() {
        if (available.isEmpty()) { toast("请先获取服务商的模型列表"); return; }
        List<String> names=new ArrayList<>(available);
        String base=baseUrl();
        options("选择对话模型",names,null,choice,i -> {
            if (base.equals(baseUrl())) { choice=names.get(i); chosenBase=base; refreshChoice(); }
        });
    }
    private void fetchModels() {
        if (testing) { toast("请等待上个请求完成"); return; }
        String base=baseUrl();
        try {
            String key=store.modelKey(base,value(secret));
            testing=true;
            TextView field=modelView;
            toast("正在获取当前接口的模型列表…");
            new Thread(() -> {
                try {
                    List<String> list=Model.catalog(base,key);
                    main.post(() -> {
                        testing=false;
                        if (isFinishing() || isDestroyed() || !modelPage() || field!=modelView || !base.equals(baseUrl())) return;
                        if (list.isEmpty()) { toast("没有可选模型，已保留原列表"); return; }
                        available.clear(); available.addAll(list);
                        if (!list.contains(choice)) choice="";
                        chosenBase=base; refreshChoice(); selectModel();
                    });
                } catch (Exception e) {
                    main.post(() -> {
                        testing=false;
                        if (!isDestroyed() && modelPage() && field==modelView && base.equals(baseUrl()))
                            toast("未能获取模型，保留原列表。"+Model.error(e));
                    });
                }
            },"WhaleCatalog").start();
        } catch (IllegalArgumentException e) { toast(e.getMessage()); }
        catch (Exception e) { toast("请先重新填写当前服务商密钥"); }
    }
    private void openSite(String url){
        try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));}
        catch(Exception e){toast("没有可用的浏览器");}
    }
    private void checkUpdate(TextView action){
        if(updating)return;
        updating=true;action.setText("正在检查…");action.setEnabled(false);
        new Thread(()->{
            Release result=null;String failure=null;
            try{result=Release.latest();}
            catch(Release.RateLimit busy){failure="GitHub 当前限制了检查次数。请稍后重试，或点「发布页」直接查看。";}
            catch(java.io.IOException unavailable){failure="暂时连不上 GitHub 更新接口。请检查网络，或点「发布页」直接查看。";}
            catch(Exception invalid){failure="无法读取 GitHub 版本信息，请点「发布页」核对安装包。";}
            final Release release=result;final String error=failure;
            main.post(()->{
                updating=false;action.setEnabled(true);action.setText("检查更新");
                if(isDestroyed()||isFinishing()||tab!=7)return;
                boolean newer=release!=null&&Release.compare(release.version,Release.VERSION)>0;
                AlertDialog.Builder d=new AlertDialog.Builder(this)
                    .setTitle(newer?"发现 Android "+release.version+(release.preview?" · 公开测试版":""):"版本更新")
                    .setMessage(error!=null?error:release==null?
                        "发布页暂无可用的安卓通用安装包，请稍后再试。":newer?
                        (release.preview?"此版本仍在测试中，尚非正式版。\n\n":"")+
                        "更新前请保存设置并暂停助手。下载后直接覆盖安装，请勿卸载。":
                        "当前版本 "+Release.VERSION+"，未发现更高版本。已检查公开测试版和正式版。")
                    .setNegativeButton("关闭",null).setNeutralButton("发布页",(x,i)->openSite(Release.PAGE));
                if(newer)d.setPositiveButton("一键下载",(x,i)->openSite(release.download));
                d.show();
            });
        },"WhaleRelease").start();
    }
    private void about(){
        heading("关于鲸鲸","鲸鲸 Android · 手机独立运行");
        LinearLayout box=card(16);
        LinearLayout title=stack(true);
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.console_icon);
        icon.setBackground(shape(WHITE,14));icon.setClipToOutline(true);title.addView(icon,dp(54),dp(54));
        LinearLayout caption=stack(false);caption.setPadding(dp(12),0,0,0);
        String build="";
        try{build="（"+getPackageManager().getPackageInfo(getPackageName(),0).getLongVersionCode()+"）";}
        catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        line(caption,"鲸鲸",19,INK,true,0);
        hint(caption,"Android "+Release.VERSION+" · 公开测试版"+build);
        grow(title,caption);
        append(box,title,0);
        append(box,button("检查更新",true,v->checkUpdate((TextView)v)),15);
        hint(box,"目前仍在测试阶段，尚非正式版。「检查更新」包含 GitHub 上的公开测试版和正式版。");
        LinearLayout site=card(12);line(site,"项目与支持",19,INK,true,0);
        pair(site,button("项目官网",false,v->openSite(Release.SITE)),button("赞助团队",false,v->openSite(Release.SPONSOR)));
        hint(site,"赞助会打开项目团队的爱发电页面，完全自愿。");
        append(site,button("查看 GitHub 发布页",false,v->openSite(Release.PAGE)),12);
        footer();
    }
    private void chooseTime(TextView view,int[] values,int index){
        int value=values[index];
        new TimePickerDialog(this,(v,h,m)->{values[index]=h*60+m;view.setText(hour(values[index]));},
                value/60,value%60,true).show();
    }
    private void numberChoice(TextView label,String title,int[] values,int[] current,String unit){
        String[] labels=new String[values.length];int selected=-1;
        for(int i=0;i<values.length;i++){
            labels[i]=values[i]+unit;
            if(values[i]==current[0])selected=i;
        }
        new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(labels,selected,(dialog,i)->{
            current[0]=values[i];label.setText(title+"   ·   "+labels[i]);dialog.dismiss();
        }).setNegativeButton("取消",null).show();
    }
    private void importConversation(){
        if(busy()){toast("请先暂停助手，再带入对话");return;}
        if(!store.config.deep){toast("请先保存增强记忆设置");return;}
        List<ChatRule> choices=new ArrayList<>();
        List<String> labels=new ArrayList<>();
        for(ChatRule r:store.config.rules.values()){
            int count=store.recentForImport(r).size();
            if(count==0)continue;
            choices.add(r);
            labels.add((r.group?"群聊 · ":"私聊 · ")+r.name+"　"+count+" 轮");
        }
        if(choices.isEmpty()){toast("24 小时内没有可带入的已确认回复");return;}
        options("选择一个会话",labels,null,"",i->{
            ChatRule rule=choices.get(i);
            List<DialogueMemory.Turn> turns=store.recentForImport(rule);
            if(turns.isEmpty()||busy()){toast("记录或运行状态已变化，请重新选择");return;}
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("带入「"+rule.name+"」的近期对话？")
                    .setMessage("只处理鲸鲸在过去 24 小时保存的 "+turns.size()+" 轮已确认问答，自动跳过重复项。"
                        +"不会读取微信历史，也不会立即调用模型或发消息。\n\n"
                        +"内容在本机加密保留最长 90 天。以后回复此会话时，历史可能发给所选模型并增加费用。")
                    .setNegativeButton("取消",null).setPositiveButton("确认带入",(d,w)->{
                        if(busy()){toast("请先暂停助手");return;}
                        final java.util.concurrent.Future<Integer> job;
                        try{job=store.importRecent(rule,turns);}
                        catch(IllegalArgumentException ex){toast(ex.getMessage());return;}
                        new Thread(()->{
                            int result;
                            try{result=job.get();}catch(Exception e){result=-1;}
                            final int count=result;
                            main.post(()->{
                                if(isFinishing()||isDestroyed())return;
                                toast(count<0?"带入失败，请检查本机记忆存储":count==0?"已核对，没有新增问答":"已带入 "+count+" 轮问答");
                            });
                        },"whale-memory-import").start();
                    }).create();
            dialog.show();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
        });
    }
    private void forgetConversation(){
        if(store.enabled||GroupDesk.active()){toast("请先暂停，再清除会话记忆");return;}
        List<ChatRule> rules=new ArrayList<>(store.config.rules.values());
        if(rules.isEmpty()){toast("还没有添加会话");return;}
        List<String> names=new ArrayList<>();
        for(ChatRule r:rules)names.add((r.group?"群聊 · ":"私聊 · ")+r.name);
        options("选择要清除的会话",names,null,"",i->new AlertDialog.Builder(this)
            .setTitle("清除这一张卡的记忆？")
            .setMessage(names.get(i)+"\n将删除对应的增强记忆和回复记录。微信中的聊天记录不受影响。")
            .setNegativeButton("取消",null).setPositiveButton("清除",(d,b)->{
                if(store.enabled||GroupDesk.active()){toast("请先暂停");return;}
                try{store.forgetChat(rules.get(i));toast("已请求清除该会话的本机记忆");}
                catch(IllegalArgumentException e){toast(e.getMessage());}
            }).show());
    }
    private void runtimeOptions(Store.Config c){
        LinearLayout box=card(16);
        line(box,"对话与回复",19,INK,true,0);
        EditText nick=input(box,"默认群昵称","新增群聊的 @ 名称",c.nickname,1,64);
        hint(box,"只用于新建群卡。已有群各自保留原来的昵称。");
        int[] mode={c.deep?2:c.memory?1:0},turns={c.turns},budget={c.budget},output={c.outputTokens};
        int[] delay={c.merge},times={c.quietStart,c.quietEnd};
        String[] modes={"关闭","短期记忆","增强记忆"};
        String[] memoryChoices={"关闭　只用本次来信","短期　从回复记录取最近几轮","增强　近期对话和相关旧事"};
        TextView memory=button("",false,null);append(box,memory,12);
        TextView desc=hint(box,"");
        TextView advanced=button("高级对话设置   ˅",false,null);

        LinearLayout detail=stack(false);detail.setVisibility(View.GONE);
        TextView depth=button("",false,v->numberChoice((TextView)v,"最近轮数",
                mode[0]==2?new int[]{1,3,5,10,20,30,50,60,100}:new int[]{1,3,5,10},turns," 轮"));
        append(box,depth,4);
        TextView cost=button("对话预算   ·   "+budget[0]+" Token",false,v->numberChoice((TextView)v,"对话预算",
                new int[]{2000,5500,10000,20000},budget," Token"));
        append(box,cost,8);
        TextView note=hint(box,"对话预算按本轮来信和历史估算，优先保留最近的完整问答。人设和生成上限另计。");
        TextView bring=button("带入近期对话",false,v->importConversation());
        append(box,bring,8);
        append(box,advanced,10);append(box,detail,6);
        append(detail,button("生成上限   ·   "+output[0]+" Token",false,v->numberChoice((TextView)v,"生成上限",
                new int[]{256,512,768,1024},output," Token")),10);
        hint(detail,"TalkBack 联动会把长回复按句分条，逐条核对。超过 1200 个字符或 24 条的回复会跳过。");
        append(detail,button("清除单个会话的记忆",false,v->forgetConversation()),8);
        advanced.setOnClickListener(v->{
            boolean open=detail.getVisibility()!=View.VISIBLE;
            detail.setVisibility(open?View.VISIBLE:View.GONE);advanced.setText(open?"收起高级设置   ˄":"高级对话设置   ˅");
        });
        Runnable reflect=()->{
            memory.setText("会话记忆   ·   "+modes[mode[0]]+"   ˅");
            depth.setText("最近轮数   ·   "+turns[0]+" 轮");
            depth.setVisibility(mode[0]==0?View.GONE:View.VISIBLE);
            cost.setVisibility(mode[0]==2?View.VISIBLE:View.GONE);note.setVisibility(cost.getVisibility());
            bring.setVisibility(mode[0]==2&&c.deep?View.VISIBLE:View.GONE);
            desc.setText(mode[0]==0?"不附带历史对话。回复记录仍在本机短期保留。":mode[0]==1?
                "从 24 小时内的回复记录里取同一会话已提交的问答，随下次来信发给模型。":
                "每个会话单独加密保留新对话，最长 90 天。近期问答和相关旧对话可能发给所选模型，增加用量。"
                +(c.deep?"":"保存后可选择带入近期对话。"));
        };
        memory.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("会话记忆")
            .setSingleChoiceItems(memoryChoices,mode[0],(dialog,i)->{
                if(mode[0]!=i)turns[0]=i==2?(c.deep?c.turns:60):(!c.deep?c.turns:3);
                mode[0]=i;reflect.run();dialog.dismiss();
            }).setNegativeButton("取消",null).show());
        reflect.run();
        if(store.memoryUnavailable())hint(box,"部分记忆暂时无法读写，本轮可能缺少上下文。");
        rule(box,12,LINE);
        line(box,"连续消息合并",15,INK,true,12);
        hint(box,"收到一条后稍等片刻，把连续发来的几句合起来回复。只用于微信桥接。");
        append(box,button(delay[0]+" 毫秒   ˅",false,v->{
            int[] values={250,750,1500,3000};
            List<String> choices=Arrays.asList("250 毫秒","750 毫秒","1500 毫秒","3000 毫秒");
            options("合并等待时间",choices,Arrays.asList("优先速度","默认","适合短句连发","等对方多说几句"),delay[0]+" 毫秒",i->{
                delay[0]=values[i];((TextView)v).setText(choices.get(i)+"   ˅");
            });
        }),9);
        rule(box,15,LINE);
        Switch quiet=setting(box,"桥接免打扰","到点停止自动回复。下次开启读屏时恢复，旧通知助手不受影响。",c.quiet);
        LinearLayout hours=stack(true);
        grow(hours,button(hour(times[0]),false,v->chooseTime((TextView)v,times,0)));
        hours.addView(label("  至  ",14,SUB,false));
        grow(hours,button(hour(times[1]),false,v->chooseTime((TextView)v,times,1)));
        append(box,hours,2);hours.setVisibility(c.quiet?View.VISIBLE:View.GONE);
        quiet.setOnCheckedChangeListener((v,on)->hours.setVisibility(on?View.VISIBLE:View.GONE));
        Runnable save=()->{
            if(c!=store.config){toast("设置已变化，请重新打开");return;}
            try{
                store.saveOptions(value(nick),mode[0],turns[0],budget[0],output[0],delay[0],quiet.isChecked(),times[0],times[1]);
                toast("已保存。请在状态页重新确认自动回复范围");show(0);
            }catch(IllegalArgumentException ex){toast(ex.getMessage());}
        };
        append(box,button("保存运行设置",true,v->{
            if(c.deep&&mode[0]!=2)new AlertDialog.Builder(this)
                .setTitle("关闭增强记忆并删除存档？").setMessage("保存后将删除所有会话的本机增强记忆，短期回复记录仍保留。")
                .setNegativeButton("取消",null).setPositiveButton("关闭并删除",(d,i)->save.run()).show();
            else save.run();
        }),12);
    }
    private void settings() {
        Store.Config c=store.config;
        heading("设置","更改运行参数或聊天模型后，内核会暂停。");
        runtimeOptions(c);
        modelForm(c,false);
        otherSettings();
    }
    private void modelForm(Store.Config c,boolean quick){
        LinearLayout a=card(quick?12:16);
        if(!quick)line(a,"API 接入 · 聊天",19,INK,true,0);
        line(a,"服务商",15,INK,true,quick?0:12);
        provider=Providers.service(c.url);
        serviceView=button("",false,v -> {
            List<String> names=new ArrayList<>(),notes=new ArrayList<>();
            for (Providers.Service s:Providers.ALL) {
                names.add(s.name);
                notes.add(s.custom()?"填写 HTTPS 地址，从接口获取模型":s.models.size()+" 个预设  ·  "+java.net.URI.create(s.base).getHost());
            }
            options("选择服务商",names,notes,provider.name,i -> {
                Providers.Service p=Providers.ALL[i];
                if (p==provider) return;
                provider=p; resetModel(baseUrl());
            });
        });
        append(a,serviceView,7);
        hostView=hint(a,"");
        customView=stack(false); append(a,customView,0);
        url=input(customView,"兼容接口地址","https://…/v1",provider.custom()?c.url:"",1,512);
        url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        line(a,"对话模型",15,INK,true,14);
        modelView=button("",false,v -> selectModel());
        append(a,modelView,7);
        secret=input(a,"API Key","","",1,2048);
        secret.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        resetModel(c.url);
        changing(url,s -> { if (provider.custom()) resetModel(baseUrl()); });
        if(quick){
            append(customView,button("获取接口模型列表",false,v->fetchModels()),8);
            hint(customView,"只向可信的自定义地址发送密钥。");
            pair(page,button("上一步",false,v->backStep()),button("保存并继续",true,v->{
                if(!testing)save(false);else toast("正在获取模型列表");
            }));
            return;
        }
        append(a,button("获取接口模型列表",false,v -> fetchModels()),10);
        hint(a,"模型名只能从列表点选。获取列表会向当前地址的 /models 发送对应密钥，请确认地址可信。实际可用模型取决于账号。");
        pair(a,button("保存并测试",false,v -> { if (!testing) save(true); else toast("测试进行中"); }),
                button("保存聊天模型",true,v -> save(false)));
        hint(a,"测试仅发送标准人设和固定问候，不发微信。更换接口后密钥单独保存。");
        TextView forget=button("删除当前接口密钥",false,v -> {
            String base=baseUrl();
            if (!store.hasKey(base)) { toast("该接口没有保存过密钥"); return; }
            new AlertDialog.Builder(this).setTitle("删除当前接口密钥并暂停？")
                .setNegativeButton("取消",null)
                .setPositiveButton("删除",(d,i) -> { store.forgetKey(base); show(2); }).show();
        });
        forget.setTextColor(RED); append(a,forget,10);
    }
    private void otherSettings(){
        LinearLayout d=card(16);
        line(d,"通知助手",19,INK,true,0);
        CheckBox notify=toggle(d,"有新草稿时通知我",DraftAlert.enabled(this));
        notify.setOnCheckedChangeListener((box,on) -> {
            DraftAlert.enable(this,on);
            if (on && Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    !=android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},31);
            } else if (on && !getSystemService(NotificationManager.class).areNotificationsEnabled()) {
                toast("请先在系统设置开启鲸鲸的通知");
                box.setChecked(false);
            }
        });
        notify.setTag("draft-alert");
        hint(d,"提醒开关立即生效。提醒不显示联系人或正文。");
        append(d,button("回复记录",false,v->show(1)),10);
        append(page,button("版本更新、官网与赞助",false,v->show(7)),14);
        footer();
    }
    private void footer(){
        line(page,"基于鲸鲸 / Whale Girl 修改 · AGPL-3.0-only\n@Banan1cee · @xmuzhou · @Muzi0336\n图标原创角色作者  上善无形",12,SUB,false,20).setGravity(Gravity.CENTER);
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(request,permissions,grants);
        if (request==31 && (grants.length==0 || grants[0]!=android.content.pm.PackageManager.PERMISSION_GRANTED)) {
            DraftAlert.enable(this,false);
            CheckBox box=page.findViewWithTag("draft-alert");
            if (box!=null) box.setChecked(false);
        }
    }
}
