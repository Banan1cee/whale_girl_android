package cn.whalegirl.mobile;

import android.app.*;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;

public class SenderChecks {
    static int count;
    static void check(boolean ok,String label) {
        if (!ok) throw new AssertionError(label);
        count++;
    }
    static class Sample {
        final ChatSender service=new ChatSender();
        final Store.Entry item=new Store.Entry();
        final PendingIntent pending=new PendingIntent();
        final AccessibilityNodeInfo root=new AccessibilityNodeInfo("Container","",0,0,1080,2400);
        final AccessibilityNodeInfo header=root.add(new AccessibilityNodeInfo("TextView","测试好友",170,90,480,194));
        final AccessibilityNodeInfo list=root.add(new AccessibilityNodeInfo("ListView","",0,234,1080,2120));
        final AccessibilityNodeInfo bubble=list.add(new AccessibilityNodeInfo("TextView","早啊",175,1524,566,1657));
        final AccessibilityNodeInfo editor=root.add(new AccessibilityNodeInfo("EditText","",165,2158,800,2300));
        final AccessibilityNodeInfo send=root.add(new AccessibilityNodeInfo("Button","发送",843,2158,1042,2300));
        Sample() {
            ChatSender.cancel();
            Store.active=new Store();
            KeyguardManager.locked=false;
            PowerManager.awake=true;
            service.root=root;
            send.clickable=true;
            service.onServiceConnected();
        }
        boolean begin(){return ChatSender.begin(pending,item,3);}
        void start(){check(begin(),"begin");}
        void fill(){start();Handler.next();Handler.next();check(editor.acts==1 && send.acts==0,"fill only");}
        void stopped(String label){Handler.drain();check(send.acts==0 && !item.submitted,label);}
        void blocked(String label){start();stopped(label);check(editor.acts==0,label+" no typing");}
    }
    public static void main(String[] args) {
        Sample a=new Sample();
        a.start(); Handler.drain();
        check(a.item.submitted && a.send.acts==1 && a.pending.opens==1,"one click");
        check(!a.begin() && a.send.acts==1,"no replay");
        a=new Sample(); a.header.name="测试好友1"; a.blocked("wrong chat");
        a=new Sample(); a.bubble.name="更新"; a.blocked("updated message");
        a=new Sample(); a.editor.name="我的草稿"; a.blocked("user draft");
        a=new Sample(); a.list.add(new AccessibilityNodeInfo("ImageView","",190,1700,590,2000)); a.blocked("later image");
        a=new Sample(); a.bubble.bounds.left=650; a.bubble.bounds.right=945; a.blocked("own bubble");
        a=new Sample(); a.fill(); a.header.name="别的好友"; a.stopped("changed header after typing");
        a=new Sample(); a.fill(); a.editor.name="修改"; a.stopped("user typed");
        a=new Sample(); a.fill(); a.root.window=8; a.stopped("window changed");
        a=new Sample(); a.fill(); Store.active.enabled=false; a.stopped("paused");
        a=new Sample(); a.fill(); Store.active.revision++; a.stopped("changed settings");
        a=new Sample(); a.fill(); ChatSender.supersede(a.item.chat,"有新消息"); a.stopped("superseded");
        a=new Sample(); a.fill(); a.service.onInterrupt(); a.stopped("interrupt");
        a=new Sample(); a.fill(); a.send.name="转发"; a.stopped("wrong control");
        a=new Sample(); a.fill(); a.service.root=null; a.stopped("left chat");
        a=new Sample(); a.fill(); KeyguardManager.locked=true; a.stopped("screen locked");
        a=new Sample(); a.fill(); a.send.enabled=false; a.stopped("disabled control");
        a=new Sample(); a.fill(); a.root.add(new AccessibilityNodeInfo("Button","发送",833,2150,1010,2299)).clickable=true;
        a.stopped("ambiguous send");
        a=new Sample(); a.root.pkg="other"; a.blocked("not WeChat");
        a=new Sample(); KeyguardManager.locked=true; check(!a.begin() && a.pending.opens==0,"locked");
        a=new Sample(); PowerManager.awake=false; check(!a.begin() && a.pending.opens==0,"sleep");
        a=new Sample(); a.pending.owner="other"; check(!a.begin(),"wrong intent creator");
        a=new Sample(); a.pending.user="work"; check(!a.begin(),"different profile");
        a=new Sample(); Store.active.config.auto=false; check(!a.begin(),"draft mode");
        a=new Sample(); a.start(); check(!ChatSender.begin(new PendingIntent(),new Store.Entry(),3),"no overlap");
        Handler.drain(); check(a.send.acts==1,"original job");
        a=new Sample(); Store.active.enabled=false; ChatSender.probe(); Handler.drain(); check(a.editor.acts==0 && a.send.acts==0,"dry run");
        a=new Sample(); Build.VERSION.SDK_INT=35; a.item.chat="测试群"; a.item.group=true;
        a.item.input="甲: 早啊"; a.header.name="测试群(5)"; a.start(); Handler.drain();
        check(a.send.acts==1 && a.item.submitted,"group path");
        a=new Sample(); 
        check(!ChatSender.startReading(),"read check requires pause");
        Store.active.enabled=false;
        check(ChatSender.startReading()&&ChatSender.reading(),"read check while paused");
        check(!ChatSender.startReading(),"only one reader");
        ChatSender.probe();
        check(!a.begin(),"sending disabled");
        KeyguardManager.locked=true;
        Handler.next(); Handler.drain();
        check(!ChatSender.reading() && a.editor.acts==0 && a.send.acts==0,"stop on lock");
        a=new Sample(); Store.active.enabled=false;
        check(ChatSender.startReading(),"start timeout test");
        SystemClock.now+=ChatReadTest.LIMIT;
        Handler.drain();
        check(!ChatSender.reading()&&a.editor.acts==0&&a.send.acts==0,"timer no taps");
        a=new Sample(); Store.active.enabled=false;
        ChatSender.startReading();
        Store.active.revision++;
        Handler.drain();
        check(!ChatSender.reading(),"configuration invalidation");
        a=new Sample(); a.bubble.name="蓝鲸361"; a.editor.name="蓝鲸694";
        ChatReadTest probe=new ChatReadTest(1);
        probe.accept(a.root,0);
        check(probe.seen==1 && probe.newlySeen==0 && probe.editors==1,"baseline no editor content");
        a.list.add(new AccessibilityNodeInfo("TextView","蓝鲸472",189,1680,518,1750));
        a.list.add(new AccessibilityNodeInfo("TextView","蓝鲸583",690,1780,962,1840));
        a.list.add(new AccessibilityNodeInfo("TextView","蓝鲸694",122,1860,498,1920)).password=true;
        a.list.add(new AccessibilityNodeInfo("TextView","不是蓝鲸705",180,1925,650,1960));
        a.list.add(new AccessibilityNodeInfo("TextView","蓝鲸816",180,1965,650,2010)).pkg="other";
        a.list.add(new AccessibilityNodeInfo("TextView","蓝鲸927",180,2015,640,2060)).visible=false;
        a.list.add(new AccessibilityNodeInfo("TextView","蓝鲸038",180,2065,644,2100)).sensitive=true;
        Build.VERSION.SDK_INT=35;
        probe.accept(a.root,SystemClock.now-87);
        check(probe.seen==3 && probe.newlySeen==2 && probe.lastMs==87,"new left side only");
        probe.accept(a.root,SystemClock.now-9);
        check(probe.delayed==1 && probe.lastMs==87,"duplicates ignored");
        a.list.children.remove(1);
        probe.accept(a.root,0);
        check(probe.current==1 && probe.seen==3,"history still counted only once");
        check(!probe.stats().contains("蓝鲸")&&!probe.display().contains("蓝鲸")&&!probe.display().contains("测试好友"),"diagnostic has no text");
        a=new Sample();
        a.root.children.remove(a.editor);
        a.bubble.name="蓝鲸583";
        AccessibilityNodeInfo badge=a.list.add(new AccessibilityNodeInfo("TextView","2",95,1000,130,1050));
        probe.accept(a.root,0);
        check(probe.preview==4 && probe.two==0,"badge on unrelated row");
        a.list.children.remove(badge);
        a.bubble.add(badge);
        probe.accept(a.root,0);
        check(probe.two==4 && probe.one==0,"badge on same row");
        int total=probe.samples;
        SystemClock.now+=ChatReadTest.LIMIT;
        probe.accept(a.root,0);
        check(probe.samples==total,"probe expires");
        a=new Sample(); Store.active.enabled=false;
        check(ChatSender.startReading(),"start service sampling");
        a.bubble.name="蓝鲸361";
        Handler.next();
        check(ChatSender.readReport().contains("左侧测试文字 1 种"),"first sample from the service");
        a.list.add(new AccessibilityNodeInfo("TextView","蓝鲸472",189,1680,518,1750));
        a.service.onAccessibilityEvent(new android.view.accessibility.AccessibilityEvent());
        Handler.next(); Handler.next();
        check(ChatSender.readReport().contains("首次出现 1 种"),"second sample with no focus");
        ChatSender.stopReading();
        Handler.drain();
        check(!ChatSender.reading()&&a.editor.acts==0&&a.send.acts==0,"read never types or clicks");
        a=new Sample();
        a.bubble.name="蓝鲸\u200b ５８３";
        probe=new ChatReadTest(2);
        probe.accept(a.root,0);
        check(probe.seen==4&&probe.original==0,"space and full width digits");
        a.bubble.name="「蓝鲸694」";
        probe.accept(a.root,SystemClock.now-72);
        check(probe.seen==12&&probe.newlySeen==8,"test quotation");
        a.bubble.name="消息中包含蓝鲸705";
        probe.accept(a.root,0);
        check(probe.seen==12&&probe.any==28,"partial match diagnostics only");
        a.bubble.name="蓝鲸816";a.bubble.bounds.left=622;a.bubble.bounds.right=973;
        probe.accept(a.root,0);
        check(probe.seen==12&&probe.fullMatch==44&&probe.onLeft==28,"right excluded");
        a.editor.name="蓝鲸927";
        probe.accept(a.root,0);
        check((probe.any&64)==0&&probe.shapeCount==1,"no input inspection");
        System.out.println("PASS: "+count+" sender checks");
    }
}
