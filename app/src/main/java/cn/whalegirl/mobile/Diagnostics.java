package cn.whalegirl.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.DisplayMetrics;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import cn.whalegirl.mobile.DiagnosticEvents.Kind;

/** Only the fixed event schema is persisted. No notification, exception or UI strings. */
final class Diagnostics {
    private static final String KEY="events";
    private static DiagnosticEvents cache;
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("diagnostics_v1",Context.MODE_PRIVATE);
    }
    static synchronized void record(Context c,Kind kind,int... values) {
        try {
            long now=System.currentTimeMillis();
            SharedPreferences p=prefs(c);
            if(cache==null)cache=new DiagnosticEvents(p.getString(KEY,""),now);
            cache.add(now,kind,values);
            p.edit().putString(KEY,cache.encode()).apply();
        } catch(RuntimeException ignored) { /* A logging failure must not interrupt a send. */ }
    }
    static synchronized void clear(Context c) { cache=null;prefs(c).edit().clear().apply(); }
    private static synchronized String events(Context c) {
        SharedPreferences p=prefs(c);
        String stored=p.getString(KEY,"");
        DiagnosticEvents log=new DiagnosticEvents(stored,System.currentTimeMillis());
        if(!stored.equals(log.encode()))p.edit().putString(KEY,log.encode()).apply();
        cache=log;
        return log.display();
    }
    static void prune(Context c) {
        try { events(c); } catch(RuntimeException ignored) {}
    }
    private static String version(Context c,String name) {
        try {
            return field(c.getPackageManager().getPackageInfo(name,0).versionName);
        } catch(Exception ignored) { return "未识别"; }
    }
    private static String field(String value) {
        if(value==null)return "未知";
        return value.substring(0,Math.min(60,value.length())).replaceAll("[\\p{C}]"," ");
    }
    private static String yes(boolean b) { return b?"是":"否"; }
    static String report(Context c) {
        DisplayMetrics m=c.getResources().getDisplayMetrics();
        int groups=0,peers=0;
        for(ChatRule r:TalkBackLink.selected(c))if(r.group)groups++;else peers++;
        Store.Config model=Store.get(c).config;
        String time=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.ROOT).format(new Date());
        String reader;
        try { reader=GroupDesk.on(c)?"已开启":GroupDesk.readerStatus(c); }
        catch(RuntimeException unavailable) { reader="系统状态不可用"; }
        return "鲸鲸 Android "+version(c,c.getPackageName())+" · 诊断日志 v1\n"+
            "导出时的状态  "+time+"（设备当地时间）\n"+
            "设备  "+field(Build.MANUFACTURER)+" "+field(Build.MODEL)+"\n"+
            "Android "+field(Build.VERSION.RELEASE)+"  API "+Build.VERSION.SDK_INT+"\n"+
            "应用窗口  "+m.widthPixels+" × "+m.heightPixels+"  "+m.densityDpi+" dpi  "+
            (m.widthPixels>=m.heightPixels?"横屏或方形，请改竖屏单栏":"竖屏")+"\n"+
            "微信  "+version(c,Policy.WECHAT)+"\nTalkBack  "+version(c,"com.google.android.marvin.talkback")+"  "+reader+"\n"+
            "鲸鲸无障碍已连接  "+yes(ChatSender.connected())+"\n"+
            "通知已授权  "+yes(WeChatListener.granted(c))+"    已连接  "+yes(WeChatListener.connected())+"\n"+
            "支持通知直达  "+yes(Build.VERSION.SDK_INT>=31)+"\n"+
            "联动  "+yes(TalkBackLink.enabled(c))+"    已确认名单  "+yes(TalkBackLink.approved(c))+"\n"+
            "监听  私聊 "+peers+"  群 "+groups+"\n"+
            "模型配置就绪  "+yes(model.ready())+"    免打扰中  "+yes(model.resting())+"\n"+
            "当前  "+GroupDesk.label()+"    悬浮窗可见  "+yes(GroupDesk.floating())+"\n\n"+
            "运行记录（近 24 小时，最多 100 条，旧 → 新）\n"+
            "长度档  1 ≤40，2 为 41–120，3 为 121–250，4 >250。焦点 1 表示有输入焦点。\n"+
            "本机回显仅代表微信显示了气泡，无法确认对方是否收到。\n\n"+events(c);
    }
}
