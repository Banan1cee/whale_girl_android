package cn.whalegirl.mobile;

import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;

public final class GroupChecks {
    static int n;
    static void ok(boolean b,String what){
        if(!b)throw new AssertionError("group "+what);n++;
    }
    static ChatRule rule(String name,int mode){
        return new ChatRule(name,true,"鲸鲸",mode,"天气",ChatRule.DEFAULT,"");
    }
    static final ChatRule A=rule("鲸一群",ChatRule.MENTION),B=rule("鲸二群",ChatRule.KEYWORD),C=rule("鲸三群",ChatRule.ALL);
    static final List<ChatRule> ALL=Arrays.asList(A,B,C);
    static AccessibilityNodeInfo node(String type,String s,int l,int t,int r,int b){
        return new AccessibilityNodeInfo(type,s,l,t,r,b);
    }
    static AccessibilityNodeInfo text(String s,int x,int y){
        return node("TextView",s,x,y,x+390,y+76);
    }
    static AccessibilityNodeInfo root(){return node("FrameLayout","",0,0,1080,2400);}
    static AccessibilityNodeInfo list(AccessibilityNodeInfo r){return r.add(node("ListView","",0,220,1080,2080));}
    static AccessibilityNodeInfo tile(AccessibilityNodeInfo list,String name,String s,int badge){
        int t=245+list.children.size()*200;
        AccessibilityNodeInfo r=list.add(node("LinearLayout","",0,t,1080,t+196));r.clickable=true;
        r.add(text(name,190,t+4));r.add(text("云："+s,190,t+90));
        if(badge>0)r.add(node("TextView",Integer.toString(badge),100,t+8,155,t+61));
        return r;
    }
    static String msg(ChatRule r){return r==A?"@鲸鲸 你好一":r==B?"天气二":"你好三";}
    static final class Screen {
        AccessibilityNodeInfo r=root(),list=list(r),editor,title,back,send;
        Screen(String name,String phrase){
            title=r.add(node("TextView",name+" (23)",179,80,811,190));
            back=r.add(node("Button","返回",4,68,120,180));back.clickable=true;
            editor=r.add(node("EditText","",149,2120,780,2300));
            send=r.add(node("Button","发送",820,2121,1030,2300));send.clickable=true;
            left(phrase);
        }
        void left(String value){
            int t=350+list.children.size()*188;
            AccessibilityNodeInfo row=list.add(node("FrameLayout","",0,t,1080,t+180));
            row.add(text("云",177,t));row.add(text(value,177,t+81));
        }
        void echo(String value){list.add(text(value,600,1700));editor.name="";}
    }
    static final class Robot implements GroupDriver.Port {
        final GroupQueue q;
        final GroupDriver d;
        Robot(){this(ALL);}
        Robot(Collection<ChatRule> cards){q=new GroupQueue(cards);d=new GroupDriver(q,this);}
        final List<String> sent=new ArrayList<>();
        boolean linkAvailable;
        int fills,taps,clicks,opened,requests,confirmed;
        int advances;
        public boolean advance(GroupPage f,ChatRule r,String text){
            ok(f.canAdvance()&&f.chat(r)&&f.draftEquals(text),"only scroll our own draft");
            advances++;return true;
        }
        public boolean reveal(AccessibilityNodeInfo node){requests++;return true;}
        public boolean openNotice(GroupQueue.Lane lane){
            if(!linkAvailable)return false;
            linkAvailable=false;opened++;return true;
        }
        long now=100;
        public boolean click(AccessibilityNodeInfo b){
            taps++;if("发送".equals(b.name))clicks++;
            return b.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        int erased;
        boolean refuseErase;
        public boolean retract(GroupPage frame,ChatRule card,String expected){
            ok(d.phase==GroupDriver.Phase.FILLED&&frame.chat(card)&&frame.draftEquals(expected),"exact draft at rollback");
            erased++;
            if(refuseErase)return false;
            frame.editor.name="";return true;
        }
        public boolean fill(AccessibilityNodeInfo e,String body){fills++;e.name=body;return true;}
        public void echoed(GroupQueue.Lane l){confirmed++;}
        public void submitted(GroupQueue.Lane l){sent.add(l.rule.name+"/"+l.answer);}
        void show(AccessibilityNodeInfo r){
            // WeChat replaces the plus button with Send only for a non-empty editor.
            boolean editing=false;
            for(AccessibilityNodeInfo child:r.children)if(child.isEditable()&&!child.name.isEmpty())editing=true;
            for(AccessibilityNodeInfo child:r.children)if("发送".equals(child.name))child.visible=editing;
            d.step(new GroupPage(r,q.groups.keySet()),now);now+=240;
        }
        void stable(AccessibilityNodeInfo r){show(r);show(r);}
        GroupPage page(AccessibilityNodeInfo r){return new GroupPage(r,q.groups.keySet());}
        AccessibilityNodeInfo index(int unread){
            AccessibilityNodeInfo r=root(),list=list(r);
            for(int i=0;i<ALL.size();i++){
                ChatRule c=ALL.get(i);tile(list,c.name,msg(c),(unread&(1<<i))!=0?1:0);
            }
            return r;
        }
        Screen openReady(){
            show(index(0));stable(index(1));Screen s=new Screen(A.name,msg(A));stable(s.r);
            now+=1200;GroupQueue.Call x=q.issue(now).get(0);q.finish(x,"答复一",now);return s;
        }
    }
    static void three(){
        Robot h=new Robot();
        h.show(h.index(0));ok(h.taps==0,"no old unread clicks");
        int unread=7;
        for(ChatRule c:ALL){
            h.stable(h.index(unread));
            ok(h.d.selected.rule==c,"opening right group");
            Screen s=new Screen(c.name,msg(c));h.stable(s.r);
            ok(h.d.phase==GroupDriver.Phase.STAY,"verify group before generating");
            h.now+=1200;GroupQueue.Call job=h.q.issue(h.now).get(0);
            ok(job.prompt.equals("云： "+msg(c))&&job.rule==c&&job.speaker.equals("云"),"no cross-talk");
            ok(h.q.issue(h.now+60).isEmpty(),"one worker per lane");
            ok(h.q.finish(job,"答复"+c.name,h.now),"completed");
            h.stable(s.r);
            ok(s.editor.name.equals("答复"+c.name),"accurate target");
            h.show(s.r);
            ok(h.d.phase==GroupDriver.Phase.VERIFY&&h.confirmed==h.clicks-1,"no memory on click");
            h.show(s.r);ok(s.send.acts==1,"never repeat");
            s.echo("答复"+c.name);h.show(s.r);
            ok(h.d.phase==GroupDriver.Phase.STAY&&h.confirmed==h.clicks,"one memory event per echo");
            unread&=~(1<<ALL.indexOf(c));
            h.stable(s.r);
            ok(unread==0?h.d.stay:h.d.phase==GroupDriver.Phase.BACK,"only back for queued work");
        }
        ok(h.q.issue(h.now).isEmpty()&&h.sent.size()==3&&h.clicks==3,"three exact sends");
        ok(h.d.returns==2&&h.d.arrived==3&&h.d.verified==3,"no idle switch");
        GroupQueue q=new GroupQueue(ALL);
        for(ChatRule r:ALL)q.append(q.groups.get(r.name),Collections.singletonList(new GroupQueue.Bubble(msg(r),"云",true)),0,10);
        List<GroupQueue.Call> jobs=q.issue(1000);
        ok(jobs.size()==3,"independent queue");
        Collections.reverse(jobs);
        for(GroupQueue.Call job:jobs){
            ok(q.finish(job,"答复"+job.rule.name,1300),"out-of-order response");
            ok(q.groups.get(job.rule.name).answer.equals("答复"+job.rule.name),"responses isolated");
        }
    }
    static void safety(){
        Robot h=new Robot();Screen s=h.openReady();
        s.title.name=B.name+"(20)";h.stable(s.r);
        ok(h.fills==0&&h.d.phase==GroupDriver.Phase.STOP,"wrong receiver");
        h=new Robot();s=h.openReady();s.editor.name="草稿";h.stable(s.r);ok(h.fills==0,"existing draft");
        h=new Robot();s=h.openReady();s.title.name=A.name;h.stable(s.r);
        ok(h.fills==0,"private chat with same name");
        h=new Robot();s=h.openReady();h.stable(s.r);s.left("新来信");h.stable(s.r);
        ok(h.clicks==0&&h.d.awaitingClear&&h.d.cancelledDrafts==1&&!h.d.selected.pending(),"updated after typing cancels attempt");
        h=new Robot();s=h.openReady();h.stable(s.r);s.title.name=B.name+" (20)";h.show(s.r);
        ok(h.clicks==0,"title changed before click");
        h=new Robot();s=h.openReady();h.stable(s.r);s.editor.name="用户重写";h.show(s.r);ok(h.clicks==0,"edited");
        h=new Robot();s=h.openReady();h.stable(s.r);h.q.close();h.show(s.r);ok(h.clicks==0,"cancel after typing");
        h=new Robot();s=h.openReady();h.stable(s.r);h.show(s.r);h.now+=10000;h.show(s.r);
        ok(h.clicks==1&&h.d.awaitingClear&&h.d.unconfirmed==1,"missing echo no retry");
        h=new Robot();AccessibilityNodeInfo index=h.index(1);tile(index.children.get(0),A.name,"文字",2);h.show(index);
        ok(h.d.phase==GroupDriver.Phase.STOP&&h.taps==0,"duplicate name");
        h=new Robot();s=h.openReady();s.left("@鲸鲸 补充");h.stable(s.r);
        ok(h.fills==0&&h.d.phase==GroupDriver.Phase.STAY,"append before send");
        h=new Robot();s=h.openReady();s.r.pkg="other";h.stable(s.r);ok(h.taps==1&&h.fills==0,"non WeChat");
        h=new Robot();s=h.openReady();h.stable(s.r);s.send.clickable=false;h.show(s.r);ok(h.clicks==0,"no button");
        h=new Robot();s=h.openReady();h.stable(s.r);s.r.window=9;h.show(s.r);ok(h.clicks==0,"window changed");
        h=new Robot();s=h.openReady();s.echo("别人发的");h.stable(s.r);ok(h.fills==0,"outbound ignored");
    }
    static void merges(){
        GroupQueue q=new GroupQueue(ALL);
        GroupQueue.Lane l=q.groups.get(A.name);
        q.list(l,"旧",2,0);ok(!l.dirty,"first list baseline");
        q.list(l,"云：@鲸鲸 三",5,40);ok(l.dirty&&l.delta==3,"merged unread delta");
        GroupQueue.Bubble one=new GroupQueue.Bubble("@鲸鲸 一","云",true),
                two=new GroupQueue.Bubble("忽略二","云",true),three=new GroupQueue.Bubble("@鲸鲸 三","云",true);
        ok(!q.receive(l,Arrays.asList(one,two),80),"require current preview");
        ok(q.receive(l,Arrays.asList(one,two,three),120)&&l.lines.size()==2,"mention policy per line");
        ok(q.issue(400).isEmpty(),"wait for burst");
        GroupQueue.Call old=q.issue(1200).get(0);
        q.append(l,Arrays.asList(new GroupQueue.Bubble("@鲸鲸 四","林",true)),0,1300);
        ok(!q.finish(old,"旧答案",1600),"outdated response ignored");
        GroupQueue.Call fresh=q.issue(2400).get(0);
        ok(fresh.prompt.contains("四")&&!fresh.prompt.contains("二")&&fresh.prompt.contains("一"),"merged history scoped");
        ok(q.finish(fresh,"新答案",2600),"new answer accepted");
        q.list(l,"云：@鲸鲸 三",5,3000);ok(!l.dirty,"repeat update");
        q.close();ok(q.next(q.groups.keySet())==null&&!q.finish(fresh,"旧",4000)&&l.lines.isEmpty(),"cancel pending");
        q=new GroupQueue(ALL);l=q.groups.get(B.name);
        q.append(l,Arrays.asList(one),0,0);ok(!l.pending(),"unmatched keyword");
        q.append(l,Arrays.asList(new GroupQueue.Bubble("天气怎么样","云",true)),0,0);
        GroupQueue.Call late=q.issue(900).get(0);
        ok(!q.finish(late,"晚到",120000),"expired model");
        l=q.groups.get(C.name);
        q.append(l,Arrays.asList(new GroupQueue.Bubble("验证码","云",true)),0,0);ok(!l.pending(),"private codes dropped");
        q.append(l,Arrays.asList(new GroupQueue.Bubble("文字","云",false)),0,0);ok(!l.pending(),"no own");
        q.append(l,Arrays.asList(new GroupQueue.Bubble("文字","云",true)),0,1000);
        GroupQueue.Call pending=q.issue(2000).get(0);
        q.close();ok(!q.finish(pending,"消息",3000),"pause with worker");
        q=new GroupQueue(ALL);l=q.groups.get(A.name);
        q.list(l,"云：原来",0,30);
        q.list(l,"云：@鲸鲸 新的",0,600);
        ok(l.dirty&&l.delta==1,"silent group with changing preview");
        ok(q.receive(l,Arrays.asList(new GroupQueue.Bubble("@鲸鲸 新的","云",true)),800),"verified muted group");
        q.list(l,"云：@鲸鲸 新的",0,1000);
        ok(!l.dirty,"no extra work for same preview");
        try{new GroupQueue(Arrays.asList(A,A));throw new AssertionError();}catch(IllegalArgumentException expected){n++;}
        try{new GroupQueue(Arrays.asList(rule("暂停",ChatRule.OFF)));throw new AssertionError();}catch(IllegalArgumentException expected){n++;}
        try{new GroupQueue(Arrays.asList(A,B,C,rule("第四",ChatRule.ALL),rule("第五",ChatRule.ALL),rule("第六",ChatRule.ALL)));throw new AssertionError();}catch(IllegalArgumentException expected){n++;}
    }
    static ChatRule friend=new ChatRule("鲸友",false,"",ChatRule.ALL,"",ChatRule.DEFAULT,"");
    static Screen single(){
        Screen s=new Screen(friend.name,"已有文字");s.title.name=friend.name;return s;
    }
    static void direct(){
        Screen header=single();header.title.name="";
        header.r.pane=friend.name;
        ok(new GroupPage(header.r,Collections.singleton(friend.name)).chat(friend),"accessibility pane title");
        header.r.pane="";
        header.r.hits.add(text(friend.name,180,381));
        ok(!new GroupPage(header.r,Collections.singleton(friend.name)).chat(friend),"no message hit as title");
        header.r.hits.add(text(friend.name,330,93));
        ok(new GroupPage(header.r,Collections.singleton(friend.name)).chat(friend),"exact toolbar lookup");
        header.r.hits.clear();
        for(int top:new int[]{214,814}){
            Screen moved=single();moved.title.name="";
            moved.list.bounds.top=top;moved.back.bounds.set(0,top-130,119,top);
            moved.r.hits.add(node("TextView",friend.name,433,top-92,636,top-38));
            GroupPage checked=new GroupPage(moved.r,Collections.singleton(friend.name));
            ok(checked.chat(friend)&&checked.backs==1&&checked.writable,"Reno Ace title above list "+top);
            moved.r.hits.clear();moved.r.hits.add(text(friend.name,212,top+15));
            ok(!new GroupPage(moved.r,Collections.singleton(friend.name)).chat(friend),"message hit blocked "+top);
            moved.r.hits.clear();moved.r.hits.add(text(friend.name,197,top-43));
            ok(!new GroupPage(moved.r,Collections.singleton(friend.name)).chat(friend),"overlap on list blocked");
        }
        Screen separate=single();separate.title.name="";
        AccessibilityNodeInfo wrap=node("LinearLayout","",250,84,800,210);
        AccessibilityNodeInfo nameNode=wrap.add(node("TextView",A.name,360,112,560,187));
        wrap.add(node("TextView","（3）",570,110,668,186));
        separate.r.hits.add(nameNode);
        ok(new GroupPage(separate.r,Collections.singleton(A.name)).chat(A),"adjacent member count");
        wrap.children.get(1).bounds.top=320;wrap.children.get(1).bounds.bottom=384;
        ok(!new GroupPage(separate.r,Collections.singleton(A.name)).chat(A),"no body count");
        header.r.description="当前所在页面,与"+friend.name+"的聊天";
        GroupPage parsed=new GroupPage(header.r,Collections.singleton(friend.name));
        ok(parsed.chat(friend)&&parsed.writable,"exact page accessibility label");
        ok(!parsed.structural().contains(friend.name),"no text in structure counters");
        header.r.description="当前所在页面,与"+friend.name+"同事的聊天";
        ok(!new GroupPage(header.r,Collections.singleton(friend.name)).chat(friend),"partial name is no match");
        header.title.name=friend.name;
        ok(!new GroupPage(header.r,Collections.singleton(friend.name)).chat(friend),"conflicting page announcement");
        header.title.name="";header.r.description="";
        header.left(friend.name);
        ok(!new GroupPage(header.r,Collections.singleton(friend.name)).chat(friend),"bubble never counts as title");
        ok(new GroupPage(header.r,Collections.singleton(friend.name),friend.name).chat(friend),"exact system title");
        header.title.name=A.name;
        ok(!new GroupPage(header.r,new HashSet<>(Arrays.asList(A.name,friend.name)),friend.name).chat(friend),"conflicting titles");
        Robot h=new Robot(Arrays.asList(friend));
        Screen s=single();
        h.stable(s.r);h.now+=16000;h.stable(s.r);
        ok(h.d.started&&h.d.stay&&h.d.ready(h.page(s.r))&&h.q.issue(h.now).isEmpty(),"no historical message");
        ok(h.taps==0,"no extra navigation");
        s.left("新消息一");h.stable(s.r);h.now+=780;
        GroupQueue.Call c=h.q.issue(h.now).get(0);
        ok(!c.rule.group&&c.prompt.equals("新消息一"),"private prompt without avatar or sender");
        ok(h.q.finish(c,"自动答一",h.now),"generation");
        h.stable(s.r);
        ok(h.fills==1&&h.clicks==1&&h.taps==1,"send once without leaving");
        s.echo("自动答一");s.left("新消息二");h.stable(s.r);h.now+=800;
        ok(h.d.stay&&h.taps==1&&h.d.ready(h.page(s.r)),"return to idle without back");
        c=h.q.issue(h.now).get(0);ok(c.prompt.equals("新消息二"),"second without notification");
        h.q.finish(c,"自动答二",h.now);h.stable(s.r);s.echo("自动答二");h.stable(s.r);
        ok(h.clicks==2&&h.taps==2&&h.sent.size()==2&&h.d.stay,"two replies same window");
        h.now+=9000;h.stable(s.r);
        ok(h.q.issue(h.now).isEmpty(),"no loops");
        h=new Robot(Arrays.asList(friend));s=single();s.title.name+="(32)";h.stable(s.r);
        ok(!h.d.started&&h.taps==0,"same-name group rejected");
        h=new Robot(Arrays.asList(friend));s=single();h.stable(s.r);
        s.left("新一");h.stable(s.r);h.now+=1000;c=h.q.issue(h.now).get(0);
        s.left("新二");h.stable(s.r);
        ok(!h.q.finish(c,"旧回复",h.now),"discard in-flight stale reply");
        h.now+=1000;c=h.q.issue(h.now).get(0);
        ok(c.prompt.equals("新一\n新二"),"merge consecutive messages");
        h.q.finish(c,"合并回复",h.now);h.show(s.r);
        s.left("新三");h.show(s.r);ok(h.clicks==0&&h.erased==0,"first sample cannot send or erase");h.show(s.r);
        ok(h.clicks==0&&h.d.awaitingClear&&!h.d.selected.pending(),"cannot send on changed chat");
        h=new Robot(Arrays.asList(friend));s=single();h.stable(s.r);s.editor.name="自己输入";h.show(s.r);
        ok(!h.d.ready(h.page(s.r))&&h.fills==0&&h.d.awaitingClear&&s.editor.name.equals("自己输入"),"never overwrite");
        h=new Robot(Arrays.asList(friend));s=single();h.stable(s.r);s.list.children.clear();s.left("历史");h.stable(s.r);
        ok(h.taps==0&&h.q.issue(8000).isEmpty()&&h.d.waitingPosition&&!h.d.ready(h.page(s.r)),"lost anchor freezes actions");
        h=new Robot(Arrays.asList(friend));s=single();h.stable(s.r);s.title.name="别的聊天";h.stable(s.r);
        ok(h.d.obscured>=0&&!h.d.ready(h.page(s.r))&&h.clicks==0,"unknown title freezes actions");
        h=new Robot(Arrays.asList(friend,A));s=single();h.stable(s.r);
        ok(h.d.started&&h.d.stay&&h.d.selected.rule==friend,"two targets start in private");
        GroupQueue queue=h.q;GroupQueue.Lane person=queue.groups.get(friend.name);
        queue.list(person,"内容",0,0);queue.list(person,"新消息",0,800);
        ok(!person.dirty,"ignore hidden private preview");
        queue.list(person,"下午好呀",0,1000);
        ok(person.dirty&&queue.receive(person,Arrays.asList(new GroupQueue.Bubble("下午好呀","",true)),1040),"private list preview");
        ok(queue.issue(1900).get(0).rule==friend,"mixed list keeps rule type");
    }
    static AccessibilityNodeInfo pairList(String personal,String group,int unread){
        AccessibilityNodeInfo r=root(),items=list(r);
        AccessibilityNodeInfo p=tile(items,friend.name,personal,unread==1?1:0);
        p.children.get(1).name=personal;
        tile(items,A.name,group,unread==2?1:0);
        return r;
    }
    static void switchChats(){
        Robot h=new Robot(Arrays.asList(friend,A));
        Screen chat=single();
        chat.editor.name="草稿";
        h.stable(chat.r);
        ok(h.d.awaitingClear&&h.taps==0&&h.fills==0,"no overwrite at launch");
        chat.editor.name="";h.stable(chat.r);
        ok(!h.d.awaitingClear&&h.d.stay&&h.d.ready(h.page(chat.r)),"automatic recovery after manual clear");
        chat.left("今晚吃面吗");h.stable(chat.r);h.now+=1000;
        GroupQueue.Call one=h.q.issue(h.now).get(0);
        ok(one.rule==friend&&one.prompt.equals("今晚吃面吗"),"already open private first");
        h.q.finish(one,"吃面",h.now);h.stable(chat.r);
        ok(h.clicks==1&&h.taps==1,"one send");
        chat.echo("吃面");h.show(chat.r);
        h.stable(chat.r);h.now+=4000;h.stable(chat.r);
        ok(h.d.phase==GroupDriver.Phase.STAY&&h.taps==1,"stay in chat even with two selections");
        ok(!h.d.signal(friend.name,false,"吃面",1,h.now),"same chat notification ignored");
        ok(!h.d.signal("无关",false,"你好",2,h.now),"unselected notification ignored");
        ok(!h.d.signal(A.name,true,"没提到我",3,h.now),"group trigger not met");
        ok(!h.d.signal(A.name,true,"验证码",4,h.now),"private info never switches");
        h.stable(chat.r);ok(h.taps==1&&h.d.returns==0,"no exit on noise");
        chat.left("多加点醋");h.stable(chat.r);h.now+=1100;
        GroupQueue.Call more=h.q.issue(h.now).get(0);
        ok(more.rule==friend&&more.prompt.equals("多加点醋"),"second private no notification");
        h.q.finish(more,"好的",h.now);h.stable(chat.r);h.show(chat.r);chat.echo("好的");h.stable(chat.r);
        ok(h.clicks==2&&h.taps==2,"second reply stays");
        ok(h.d.signal(A.name,true,"云： "+msg(A),5,h.now),"new group notification");
        ok(!h.d.signal(A.name,true,"云： "+msg(A),5,h.now),"duplicate ignored");
        h.stable(chat.r);
        ok(h.d.phase==GroupDriver.Phase.BACK&&h.d.returns==1,"leave only for other contact");
        h.stable(pairList("好的",msg(A),2));
        ok(h.d.selected.rule==A&&h.d.opens==1,"switch to group");
        Screen group=new Screen(A.name,msg(A));h.stable(group.r);
        h.now+=1200;GroupQueue.Call two=h.q.issue(h.now).get(0);
        ok(two.rule==A&&!two.prompt.contains("吃面"),"isolated group prompt");
        ok(h.d.signal(friend.name,false,"再来一碗",6,h.now),"queue incoming while generating");
        h.stable(group.r);
        ok(h.d.stay&&h.d.returns==1,"pending job can't be stolen");
        h.q.finish(two,"群回复",h.now);h.stable(group.r);h.show(group.r);
        group.echo("群回复");h.show(group.r);
        ok(h.clicks==3&&h.d.phase==GroupDriver.Phase.STAY,"group send before switch");
        h.stable(group.r);h.stable(pairList("再来一碗","群回复",1));
        ok(h.d.selected.rule==friend,"return to private after new notification");
        chat.left("再来一碗");h.stable(chat.r);
        h.now+=1100;GroupQueue.Call three=h.q.issue(h.now).get(0);
        ok(three.rule==friend&&three.prompt.equals("再来一碗"),"new private message only");
        h.q.finish(three,"好呀",h.now);h.stable(chat.r);h.show(chat.r);
        ok(h.sent.equals(Arrays.asList(friend.name+"/吃面",friend.name+"/好的",A.name+"/群回复",friend.name+"/好呀")),"private private group private");
        chat.echo("好呀");h.stable(chat.r);h.stable(chat.r);
        ok(h.d.verified==4&&h.d.arrived==2&&h.d.returns==2&&h.d.stay,"do not go back after final reply");
        h=new Robot(Arrays.asList(friend,A));chat=single();h.stable(chat.r);
        h.d.signal(A.name,true,msg(A),3,h.now);h.stable(chat.r);
        h.stable(pairList("好的",msg(A),2));group=new Screen(A.name,"旧消息");h.stable(group.r);h.now+=2300;h.show(group.r);
        ok(h.q.issue(h.now).isEmpty()&&h.clicks==0,"notification is only a hint until exact bubble");
    }
    static Screen onePlus(){
        Screen s=single();
        s.title.visible=false;s.title.viewId=Policy.WECHAT+":id/obn";
        s.r.views.put(s.title.viewId,Collections.singletonList(s.title));
        s.editor.bounds.bottom=s.editor.bounds.top+118;
        s.send.visible=false;
        s.left("测试新消息");
        return s;
    }
    static AccessibilityNodeInfo friendRow(boolean unread){
        AccessibilityNodeInfo r=root();
        AccessibilityNodeInfo row=tile(list(r),friend.name,"",unread?1:0);
        row.children.get(1).name=unread?"测试新消息":"旧消息";
        return r;
    }
    static Robot openFromList(){
        Robot h=new Robot(Collections.singletonList(friend));
        h.show(friendRow(false));h.stable(friendRow(true));
        ok(h.d.phase==GroupDriver.Phase.OPEN&&h.taps==1,"stable private row clicked once");
        return h;
    }
    static int waitForTitle(Robot h,Screen s){
        int refreshed=0;
        while(h.d.phase==GroupDriver.Phase.OPEN&&h.now<20000){
            if(h.d.retryHeading(h.page(s.r),h.now))refreshed++;
            h.show(s.r);
        }
        return refreshed;
    }
    static void onePlusTitles(){
        int api=android.os.Build.VERSION.SDK_INT;
        android.os.Build.VERSION.SDK_INT=34;
        try{
            Robot h=openFromList();
            Screen s=onePlus();
            GroupPage f=h.page(s.r);
            ok(f.lists==1&&f.editors==1&&f.field.height()==118&&f.headerParts==0&&f.idHits==1&&f.idHidden==1
                    &&f.idShown==0&&f.idFound==0&&f.titles==0&&!f.conflicting&&f.bubbles.isEmpty(),"KB2000 0/1/0/0/0/0");
            ok(waitForTitle(h,s)==2,"bounded 14 refresh after list transition");
            ok(h.d.canRearm()&&h.fills==0&&h.clicks==0&&h.q.issue(h.now).isEmpty(),"list timeout never generates");
            ok(h.d.takePanelRecovery(h.page(s.r),34,true)&&!h.d.takePanelRecovery(h.page(s.r),34,true),"only one dashboard return");
            h.d.rearm(h.now);h.linkAvailable=true;
            ok(!h.d.firstNotice(h.now),"timed out message not replayed");
            ok(h.d.signal(friend.name,false,"新的通知",12,h.now)&&h.d.firstNotice(h.now),"fresh direct route");
            Screen direct=single();direct.left("新的通知");h.stable(direct.r);h.stable(direct.r);h.now+=1000;
            GroupQueue.Call job=h.q.issue(h.now).get(0);
            ok(job.prompt.equals("新的通知"),"do not forward stale preview");
            h.q.finish(job,"模拟答复",h.now);h.stable(direct.r);h.show(direct.r);direct.echo("模拟答复");h.stable(direct.r);
            ok(h.clicks==1&&h.fills==1&&h.d.verified==1&&h.d.stay,"one fresh reply after dashboard recovery");
            for(int mode=0;mode<3;mode++){
                h=openFromList();s=onePlus();
                h.d.retryHeading(h.page(s.r),h.now);h.show(s.r);h.now+=400;
                ok(h.d.retryHeading(h.page(s.r),h.now),"missing title retry");
                if(mode==0)s.title.visible=true;
                else if(mode==1)s.r.containerTitle=friend.name;
                else s.r.description="与"+friend.name+"的聊天";
                h.stable(s.r);h.stable(s.r);h.now+=1000;
                ok(h.d.stay&&h.d.ready(h.page(s.r)),"current screen title confirmed "+mode);
                job=h.q.issue(h.now).get(0);
                ok(job.prompt.equals("测试新消息"),"only matching incoming bubble "+mode);
                h.q.finish(job,"回复",h.now);h.stable(s.r);h.show(s.r);s.echo("回复");h.stable(s.r);
                ok(h.clicks==1&&h.d.verified==1&&!h.d.takePanelRecovery(h.page(s.r),34,true),"verified reply stays "+mode);
            }
            h=new Robot(Collections.singletonList(friend));
            s=onePlus();s.r.containerTitle=friend.name+"同事";
            ok(!h.page(s.r).chat(friend),"longer recipient rejected");
            s.r.containerTitle="";s.list.children.get(0).containerTitle=friend.name;
            ok(!h.page(s.r).chat(friend),"message metadata rejected");
            AccessibilityNodeInfo overlay=s.r.add(node("FrameLayout","",0,0,1080,2400));
            overlay.containerTitle=friend.name;
            ok(!h.page(s.r).chat(friend),"another full-screen panel cannot name this list");
            s.r.containerTitle=friend.name;s.title.sensitive=true;
            ok(!h.page(s.r).chat(friend)&&h.page(s.r).idProtected==1,"protected title not replaced");
            s=onePlus();s.r.containerTitle=friend.name;s.title.name="另一位好友";s.title.visible=true;
            ok(!h.page(s.r).chat(friend),"visible contradiction vetoes container");
            s=onePlus();s.r.containerTitle=friend.name+" (5)";
            ok(!h.page(s.r).chat(friend),"group and private remain distinct");
            s.r.containerTitle=friend.name;android.os.Build.VERSION.SDK_INT=33;
            ok(!h.page(s.r).chat(friend),"no Android 14 metadata on older devices");
            android.os.Build.VERSION.SDK_INT=34;
            s=onePlus();h.stable(s.r);h.now+=9000;h.show(s.r);
            ok(!h.d.takePanelRecovery(h.page(s.r),34,true),"no launch from manually opened chat");
            for(int mode=0;mode<7;mode++){
                h=openFromList();s=onePlus();
                if(mode==0)s.editor.name="本人的草稿";
                if(mode==1)s.editor.focused=true;
                if(mode==2)h.d.windowMissing();
                if(mode==3)s.title.sensitive=true;
                if(mode==6){
                    h.d.retryHeading(h.page(s.r),h.now);h.show(s.r);
                    h.d.retryHeading(h.page(friendRow(false)),h.now);h.show(friendRow(false));
                }
                waitForTitle(h,s);
                ok(!h.d.takePanelRecovery(h.page(s.r),mode==4?30:34,mode!=5)&&h.fills==0&&h.clicks==0,"no unsafe return "+mode);
            }
            h=new Robot(Collections.singletonList(friend));s=onePlus();h.linkAvailable=true;
            ok(h.d.signal(friend.name,false,"测试新消息",21,h.now)&&h.d.firstNotice(h.now),"notification route");
            waitForTitle(h,s);
            ok(!h.d.takePanelRecovery(h.page(s.r),34,true)&&h.fills==0,"direct failure never loops");
        }finally{android.os.Build.VERSION.SDK_INT=api;}
    }
    static void launcher(){
        for(int top:new int[]{214,814}){
            Screen s=single();s.title.name="";s.list.bounds.top=top;
            Set<String> names=new HashSet<>(Arrays.asList(friend.name,A.name));
            String id=Policy.WECHAT+":id/obn",members=Policy.WECHAT+":id/obr";
            AccessibilityNodeInfo label=node("TextView",friend.name,433,top-92,636,top-38);
            label.viewId=id;s.r.views.put(id,Collections.singletonList(label));
            ok(new GroupPage(s.r,names).chat(friend),"standalone chat heading "+top);
            label.visible=false;ok(!new GroupPage(s.r,names).chat(friend),"hidden heading");label.visible=true;
            label.window=8;ok(!new GroupPage(s.r,names).chat(friend),"other window");label.window=7;
            label.pkg="alien";ok(!new GroupPage(s.r,names).chat(friend),"non WeChat");label.pkg=Policy.WECHAT;
            label.password=true;ok(!new GroupPage(s.r,names).chat(friend),"protected label");label.password=false;
            label.name=friend.name+"同事";s.title.name=friend.name;
            ok(!new GroupPage(s.r,names).chat(friend),"wrong actual title cannot be overridden");
            s.title.name="";label.name=A.name;
            ok(!new GroupPage(s.r,names).chat(A),"plain group name cannot prove group");
            AccessibilityNodeInfo count=node("TextView","(18)",646,top-90,722,top-40);count.viewId=members;
            s.r.views.put(members,Collections.singletonList(count));
            GroupPage page=new GroupPage(s.r,names);
            ok(page.chat(A)&&!page.structural().contains(A.name),"separate group proof");
            count.bounds.left=925;ok(!new GroupPage(s.r,names).chat(A),"unrelated group count");
            label.name=friend.name;label.bounds.set(400,top+370,590,top+425);
            ok(!new GroupPage(s.r,names).chat(friend),"name widget inside a message");
        }
        Screen s=single();
        AccessibilityNodeInfo wide=s.list.add(node("FrameLayout","",0,1000,1080,1380));
        wide.add(node("ImageView","",934,1000,1055,1121));
        wide.add(node("TextView","长的回复",161,1000,895,1360));
        GroupQueue.Bubble out=new GroupPage(s.r,Collections.singleton(friend.name)).last();
        ok(out!=null&&!out.left&&out.text.equals("长的回复"),"wide bubble aligned to right avatar");
        wide.add(node("ImageView","",15,1000,136,1121));
        ok(new GroupPage(s.r,Collections.singleton(friend.name)).last()==null,"ambiguous avatars");
    }
    static void reroute(){
        Robot h=new Robot(Arrays.asList(friend,A));Screen chat=single();h.stable(chat.r);
        h.linkAvailable=true;
        ok(!h.d.signal(A.name,true,"不要回复",10,h.now),"irrelevant never navigates");
        h.stable(chat.r);ok(h.opened==0&&h.taps==0,"idle stays in place");
        ok(h.d.signal(A.name,true,msg(A),11,h.now),"approved notification");
        h.show(chat.r);ok(h.opened==1&&h.d.phase==GroupDriver.Phase.OPEN&&h.taps==0,"system chat entry preferred");
        h.show(chat.r);ok(h.d.phase==GroupDriver.Phase.OPEN,"old window during transition");
        Screen group=new Screen(A.name,msg(A));h.stable(group.r);h.now+=1000;
        GroupQueue.Call job=h.q.issue(h.now).get(0);
        ok(job.rule==A&&job.prompt.endsWith(msg(A))&&h.d.arrived==1,"message rechecked after direct open");
        h.q.finish(job,"回复一",h.now);h.stable(group.r);h.show(group.r);
        group.echo("回复一");h.stable(group.r);
        ok(h.d.verified==1&&h.clicks==1&&h.d.returns==0,"direct chat send and stay");
        h.linkAvailable=true;
        h.d.signal(friend.name,false,"私聊新消息",12,h.now);h.stable(group.r);
        chat.left("私聊新消息");h.stable(chat.r);h.now+=1000;
        job=h.q.issue(h.now).get(0);
        ok(h.opened==2&&job.rule==friend&&job.prompt.equals("私聊新消息"),"next trigger routes back");
        h=new Robot(Arrays.asList(friend,A));chat=single();h.stable(chat.r);h.linkAvailable=true;
        h.d.signal(A.name,true,msg(A),14,h.now);h.show(chat.r);
        group=new Screen(A.name,"不同的消息");h.stable(group.r);h.now+=2400;h.stable(group.r);
        ok(h.q.issue(h.now).isEmpty()&&h.fills==0,"navigation is never proof of message");
        h=new Robot(Arrays.asList(friend,A));chat=single();h.stable(chat.r);h.linkAvailable=true;
        h.d.signal(A.name,true,msg(A),15,h.now);h.show(chat.r);h.now+=2000;h.show(chat.r);
        ok(h.d.phase==GroupDriver.Phase.BACK&&h.d.returns==1,"unchanged chat after launch falls back once");
        h.stable(chat.r);ok(h.d.returns==1,"no blind repeated back");
        for(AccessibilityNodeInfo n:Arrays.asList(chat.r,chat.editor,chat.title,chat.back,chat.list))n.window=12;
        h.now+=500;h.stable(chat.r);
        ok(h.d.extraBacks==1&&h.d.returns==2,"verified stacked chat underneath");
        h.stable(pairList("好的",msg(A),2));
        ok(h.d.phase==GroupDriver.Phase.OPEN&&h.d.selected.rule==A,"list fallback target");
        h=new Robot(Arrays.asList(friend,A));chat=single();h.stable(chat.r);
        h.d.signal(A.name,true,msg(A),17,h.now);h.show(chat.r);
        group=new Screen(A.name,msg(A));for(AccessibilityNodeInfo v:Arrays.asList(group.r,group.editor,group.title,group.back,group.list))v.window=17;
        h.now+=500;h.stable(group.r);
        ok(h.d.phase==GroupDriver.Phase.OPEN&&h.d.selected.rule==A&&h.d.returns==1,"back uncovered destination");
        h=new Robot(Arrays.asList(friend,A));h.show(pairList("旧","旧",0));
        h.linkAvailable=true;
        ok(h.d.signal(friend.name,false,"新的",18,h.now),"eligible notification in list");
        h.show(pairList("新的","旧",1));
        ok(h.opened==1&&h.taps==0&&h.d.selected.rule==friend,"list can launch directly");
    }
    static void timedConversations(){
        // Deterministic timing jitter. One in four runs queues a second chat
        // at a random point during the first reply. Stale links must return
        // to the normal list and verify the destination there.
        Random random=new Random(43);
        int fallback=0;
        for(int run=0;run<160;run++){
            Robot h=new Robot(Arrays.asList(friend,C,A));
            Screen s=run%2==0?new Screen(C.name,"旧消息"):single();
            String reply=paragraph(25+random.nextInt(490));
            prepare(h,s,reply);h.linkAvailable=true;
            List<String> parts=ReplyParts.split(reply);
            int notifyAt=run%4==0?random.nextInt(parts.size()):-1;
            for(int j=0;j<parts.size();j++){
                for(int k=0;k<12&&h.clicks<=j;k++){
                    h.show(s.r);h.now+=random.nextInt(350)-100;
                }
                ok(h.clicks==j+1&&h.fills==j+1&&h.confirmed==j
                    &&s.editor.name.equals(parts.get(j))&&h.opened==0,"timed order "+run+"/"+j);
                if(j==notifyAt)ok(h.d.signal(A.name,true,msg(A),4,h.now),"queue another chat");
                String last=s.editor.name;
                s.editor.name="";
                for(int z=random.nextInt(5);z>0;z--){h.show(s.r);h.now+=random.nextInt(140);}
                ok(h.fills==j+1&&h.confirmed==j&&h.opened==0,"wait for delayed bubble");
                if(s.list.children.size()>6)s.list.children.remove(0);
                s.echo(last);h.show(s.r);
            }
            ok(h.confirmed==parts.size()&&h.erased==0,"every part echoed "+run);
            h.stable(s.r);
            if(notifyAt>=0){
                if(h.d.phase==GroupDriver.Phase.BACK&&h.d.returns==1){
                    fallback++;h.stable(h.index(1));
                }
                ok(h.d.phase==GroupDriver.Phase.OPEN&&h.d.selected.rule==A&&h.opened+h.d.returns==1,
                    "switch after final part "+run);
                Screen other=new Screen(A.name,msg(A));h.stable(other.r);h.now+=1000;
                List<GroupQueue.Call> next=h.q.issue(h.now);
                ok(next.size()==1&&next.get(0).rule==A&&next.get(0).prompt.contains(msg(A)),
                    "destination message "+run);
            }else{
                if(s.list.children.size()>6)s.list.children.remove(0);
                s.left("接下来呢");s.left("还有吗");h.stable(s.r);h.now+=1050;
                List<GroupQueue.Call> next=h.q.issue(h.now);
                ok(next.size()==1&&next.get(0).prompt.contains("接下来呢")&&next.get(0).prompt.contains("还有吗"),
                    "two consecutive messages after last reply "+run);
            }
        }
        ok(fallback>0,"include stale notification fallback");
    }
    // A cleared editor is not yet an observable outgoing bubble.
    static void delayedFrames(){
        for(int run=0;run<24;run++){
            boolean group=run%2==1;
            Robot h=new Robot(Arrays.asList(friend,C));
            Screen s=group?new Screen(C.name,"历史"):single();
            List<String> pieces=new ArrayList<>();
            for(int i=0;i<5;i++)pieces.add((run%4>=2?"重复":Integer.toString(i))+paragraph(39)+"。");
            prepare(h,s,String.join("",pieces));
            for(int i=0;i<5;i++){
                for(int j=0;j<12&&h.clicks<=i;j++)h.show(s.r);
                ok(h.clicks==i+1&&h.fills==i+1&&h.confirmed==i,"in-order fill "+run+"/"+i);
                String text=s.editor.name;
                ok(text.equals(pieces.get(i)),"no truncation or reordering");
                for(int j=0;j<(run+i)%3;j++)h.show(s.r);
                s.editor.name="";
                for(int j=0;j<(run+2*i)%6;j++)h.show(s.r);
                ok(h.clicks==i+1&&h.fills==i+1&&h.confirmed==i,"no advance just because editor cleared");
                s.echo(text);h.show(s.r);
                ok(h.confirmed==i+1,"newly appended exact echo");
            }
            h.stable(s.r);s.list.children.remove(0);
            s.left("再说说");s.left("还有吗");h.stable(s.r);h.now+=950;
            List<GroupQueue.Call> next=h.q.issue(h.now);
            ok(h.clicks==5&&h.erased==0&&next.size()==1&&next.get(0).prompt.contains("再说说")
                &&next.get(0).prompt.contains("还有吗"),"five delayed parts then two lines "+run);
        }
    }
    // Real Reno Ace failure: on the first part of nine, the original ten
    // rows become eight exact matches, yet WeChat still offers a forward
    // scroll. Keep the original row and body objects throughout the move.
    static void firstCroppedThenNine(){
        for(int mode=0;mode<12;mode++){
            boolean group=mode==1;
            Robot h=new Robot(Arrays.asList(friend,C));
            Screen s=group?new Screen(C.name,"原记录"):single();
            for(int i=1;i<9;i++)s.left("旧消息"+i);
            for(int i=0;i<9;i++){
                AccessibilityNodeInfo prior=s.list.children.get(i);
                int y=230+160*i;
                prior.bounds.set(0,y,1080,y+159);
                prior.children.get(0).bounds.set(177,y,460,y+50);
                prior.children.get(1).bounds.set(177,y+54,550,y+150);
            }
            s.list.bounds.set(0,214,1080,2115);s.editor.bounds.set(149,2133,861,2251);
            h.stable(s.r);s.left("讲九句故事");
            AccessibilityNodeInfo row=s.list.children.get(9),body=row.children.get(1);
            row.bounds.set(0,1724,1080,2115);row.children.get(0).bounds.set(177,1724,520,1780);
            body.bounds.set(177,1810,560,2090);
            h.stable(s.r);h.now+=960;
            StringBuilder all=new StringBuilder();
            for(int i=0;i<9;i++)all.append(i).append(paragraph(39)).append("。");
            String original=all.toString();
            ok(h.q.finish(h.q.issue(h.now).get(0),original,h.now),"nine part plan");
            h.show(s.r);ok(h.fills==1&&h.d.proofTotal==9,"first fill of nine");
            s.editor.bounds.top=1920;s.list.bounds.bottom=row.bounds.bottom=1897;
            s.list.forward=true;body.visible=false;
            h.stable(s.r);ok(h.advances==1&&h.clicks==0,"request one scroll only");
            s.list.children.remove(0);s.list.children.remove(0);
            row.bounds.set(0,1482,1080,1881);row.children.get(0).bounds.set(177,1482,520,1540);
            body.bounds.set(177,1560,560,1870);body.visible=true;
            if(mode==2)s.editor.name+="改";
            if(mode==3)s.title.name=C.name+" (22)";
            if(mode==4)s.left("新来信");
            if(mode==5){row.children.remove(1);row.add(text("讲九句故事",177,1560));}
            if(mode==6)s.list.children.get(1).children.get(1).name="记录已变";
            if(mode==7)row.bounds.top=1724;
            if(mode==8)s.list.children.get(6).children.get(1).name="讲九句故事";
            if(mode==9){s.list.children.get(1).children.get(1).name="旧消息8";
                s.list.children.get(2).children.get(1).name="讲九句故事";}
            if(mode==10)s.send.clickable=false;
            if(mode==11)s.list.children.get(0).children.clear();
            h.show(s.r);ok(h.clicks==0,"no action on first restored frame");
            if(mode>=2){
                for(int i=0;i<20;i++)h.show(s.r);
                ok(h.clicks==0&&h.advances==1,"unsafe first-part recovery "+mode);continue;
            }
            StringBuilder sent=new StringBuilder();
            for(int i=0;i<25&&h.clicks==0;i++)h.show(s.r);
            ok(h.d.proofOld==10&&h.d.proofCurrent==8&&h.d.proofCommon==8&&h.d.proofFlags==127
                    &&h.d.proofPart==1&&h.d.proofTotal==9,"10/8/8/127/1/9");
            ok(h.clicks==1&&h.erased==0&&h.d.restoredBottom==1,
                    "first of nine: click after bottom recovery; clicks="+h.clicks+" erased="+h.erased+" blocked="+h.d.lastBlock);
            s.editor.bounds.top=2133;s.list.bounds.bottom=2115;s.list.forward=false;
            for(int i=0;i<9;i++){
                if(i>0&&group){
                    for(int k=0;k<9&&h.fills==i;k++)h.show(s.r);
                    AccessibilityNodeInfo out=s.list.children.get(s.list.children.size()-1);
                    String echo=out.name;
                    s.list.forward=true;s.editor.bounds.top=1920;
                    s.list.bounds.bottom=out.bounds.bottom=1897;out.name="";
                    h.stable(s.r);
                    ok(h.advances==i+1&&h.clicks==i,"one reveal per outgoing segment "+i);
                    out.bounds.set(600,1482,990,1881);out.name=echo;
                }
                for(int k=0;k<9&&h.clicks==i;k++)h.show(s.r);
                ok(h.clicks==i+1&&h.confirmed==i,"one click per verified part "+i);
                sent.append(s.editor.name);
                s.editor.bounds.top=2133;s.list.bounds.bottom=2115;s.list.forward=false;
                s.list.children.remove(0);
                s.list.children.get(s.list.children.size()-1).bounds.set(600,1170,990,1450);
                s.echo(s.editor.name);
                s.list.children.get(s.list.children.size()-1).bounds.set(600,1724,990,2115);
                h.show(s.r);
            }
            ok(h.confirmed==9&&h.erased==0&&h.fills==9&&sent.toString().equals(original),
                    "nine parts verified without loss");
            s.list.children.remove(0);s.list.children.remove(0);
            s.left("接下来");s.left("还有呢");h.stable(s.r);h.now+=950;
            List<GroupQueue.Call> next=h.q.issue(h.now);
            ok(next.size()==1&&next.get(0).prompt.contains("接下来")&&next.get(0).prompt.contains("还有呢"),
                    "continue after nine");
        }
    }
    static void fiveThenTwo(){
        for(int mode=0;mode<5;mode++){
            Screen s=new Screen(C.name,"旧消息");
            s.left("旧一");s.left("旧二");
            s.list.bounds.set(0,214,1080,2115);s.editor.bounds.set(149,2133,861,2251);
            Robot h=new Robot(ALL);
            StringBuilder all=new StringBuilder();
            for(int i=1;i<=5;i++)all.append(i).append(paragraph(39)).append("。");
            prepare(h,s,all.toString());
            int posted=0;
            for(int i=0;i<90&&posted<5;i++){
                h.show(s.r);
                if(h.fills==3&&h.advances==0&&h.clicks==2){
                    AccessibilityNodeInfo row=s.list.children.get(s.list.children.size()-1);
                    String text=row.name;
                    s.editor.bounds.top=1975;
                    s.list.bounds.bottom=row.bounds.bottom=1952;
                    row.name="";s.list.forward=true;
                    h.stable(s.r);ok(h.advances==1&&h.clicks==2,"one scroll on third part "+mode);
                    s.list.children.remove(0);row.name=text;
                    if(mode!=1)row.bounds.set(600,1500,990,1936);
                    if(mode==2)s.left("刚来的消息");
                    if(mode==3)s.editor.name+="人工更改";
                    if(mode==4)s.list.children.get(0).children.get(1).name="不同的历史";
                    h.stable(s.r);
                    if(mode>0){
                        for(int j=0;j<20;j++)h.show(s.r);
                        ok(h.clicks==2&&h.d.suffixRestores==0,"stop unsafe third part "+mode);
                        break;
                    }
                    ok(h.d.proofOld==6&&h.d.proofCurrent==5&&h.d.proofCommon==5&&h.d.proofFlags==125,
                        "match original counters 6/5/5/125");
                    ok(h.clicks==3&&h.d.suffixRestores==1,"recover a fully matching outgoing suffix");
                }
                if(h.clicks>posted){
                    s.list.forward=false;s.editor.bounds.top=2133;s.list.bounds.bottom=2115;
                    if(posted>0)s.list.children.get(s.list.children.size()-1).bounds.set(600,1300,990,1700);
                    String sent=s.editor.name;s.echo(sent);
                    s.list.children.get(s.list.children.size()-1).bounds.set(600,1724,990,2115);
                    posted=h.clicks;
                }
            }
            if(mode>0)continue;
            h.stable(s.r);
            ok(posted==5&&h.confirmed==5&&h.erased==0,"all five parts received exactly once");
            s.list.children.remove(0);s.list.children.remove(0);
            s.list.children.get(s.list.children.size()-1).bounds.set(600,1120,990,1450);
            s.left("再说一点");s.left("你觉得呢");h.stable(s.r);h.now+=950;
            List<GroupQueue.Call> jobs=h.q.issue(h.now);
            ok(jobs.size()==1&&jobs.get(0).prompt.contains("再说一点")&&jobs.get(0).prompt.contains("你觉得呢"),
                "next two new messages after five outgoing parts");
        }
    }
    static void lateThenBurst(){
        for(int mode=0;mode<10;mode++){
            Robot h=new Robot(Arrays.asList(friend,A));Screen s=single();
            s.left("上一轮");s.left("前一条");
            prepare(h,s,"第一句。第二句。");h.stable(s.r);
            ok(h.clicks==1&&h.d.phase==GroupDriver.Phase.VERIFY,"submitted once");
            s.editor.name="";
            AccessibilityNodeInfo hidden=s.list.add(node("View","",500,1260,580,1320));
            if(mode!=1){
                h.stable(s.r);h.now+=2450;h.stable(s.r);
                ok(h.d.unconfirmed==1&&h.d.phase==GroupDriver.Phase.STAY,"initial echo concealed");
            }
            s.list.children.remove(hidden);
            // A previously blank outgoing row becomes readable only when the
            // next two messages move it up, cropping unrelated top history.
            s.list.children.remove(0);
            s.list.children.get(0).children.get(1).name="部分记录";
            if(mode==1)s.list.children.get(1).children.get(1).name="第二条重排";
            if(mode==2)s.list.children.get(2).children.get(1).name="其他上下文";
            if(mode==3)s.echo("第一句。第二句。");
            s.echo(mode==4?"无关的右侧气泡":"第一句。第二句。");
            if(mode==5)s.list.forward=true;
            if(mode==6)h.now+=GroupQueue.MAX_WAIT+50;
            if(mode==7)s.editor.name="自己的草稿";
            if(mode==8)s.echo("手动追加的回复");
            if(mode==9)s.title.name=A.name+" (22)";
            s.left("接着说");s.left("然后呢");
            h.stable(s.r);h.stable(s.r);h.now+=900;
            List<GroupQueue.Call> jobs=h.q.issue(h.now);
            if(mode<=1){
                ok(jobs.size()==1&&jobs.get(0).prompt.equals("接着说\n然后呢"),"only two new messages after unique echo "+mode);
                ok(!h.d.waitingPosition&&h.d.recoveredEcho==1,"recovered without asking to scroll");
                ok(h.d.verified==(mode==1?1:0),"do not infer late delivery");
            }else ok(jobs.isEmpty(),"no recovery from unsafe context "+mode);
            ok(h.clicks==1&&h.erased==0,"no replay or draft removal");
        }
        for(int mode=0;mode<3;mode++){
            Robot h=new Robot(Arrays.asList(friend,A));Screen s=single();h.stable(s.r);
            s.list.children.clear();s.left("无法核实的旧消息");
            s.list.backward=mode!=2;s.list.forward=mode==1;
            h.stable(s.r);h.now+=2800;h.stable(s.r);
            ok(h.d.waitingPosition==(mode!=0)&&h.q.issue(h.now).isEmpty(),"bottom reset never queues visible history");
            if(mode==0){
                ok(h.d.restartedAtEnd==1,"adopt positive bottom once");
                s.left("再发一条");h.stable(s.r);h.now+=900;
                List<GroupQueue.Call> jobs=h.q.issue(h.now);
                ok(jobs.size()==1&&jobs.get(0).prompt.equals("再发一条"),"accept only a future append");
            }
        }
    }
    static void uncertain(){
        Robot h=new Robot(Arrays.asList(friend,A));Screen chat=single();h.stable(chat.r);
        chat.left("开始");h.stable(chat.r);h.now+=1000;
        GroupQueue.Call job=h.q.issue(h.now).get(0);
        h.q.finish(job,"本机回显未知",h.now);h.stable(chat.r);
        ok(h.d.phase==GroupDriver.Phase.VERIFY&&h.clicks==1,"click once");
        chat.editor.name="";
        chat.list.add(node("View","",500,1260,580,1320));
        h.stable(chat.r);h.now+=2450;h.stable(chat.r);
        ok(h.d.stay&&h.d.unconfirmed==1&&h.d.verified==0&&h.q.issue(h.now).isEmpty(),"no proof is not success");
        chat.left("下一条");h.stable(chat.r);h.now+=1000;
        job=h.q.issue(h.now).get(0);
        ok(job.prompt.equals("下一条")&&h.clicks==1,"resume without replay after opaque echo");
        h.q.finish(job,"下一条回复",h.now);h.stable(chat.r);h.show(chat.r);
        ok(h.clicks==2&&h.d.phase==GroupDriver.Phase.VERIFY,"continue to second send");
        h.linkAvailable=true;h.d.signal(A.name,true,msg(A),23,h.now);
        chat.editor.name="";h.stable(chat.r);h.now+=2500;h.stable(chat.r);h.show(chat.r);
        ok(h.d.phase==GroupDriver.Phase.OPEN&&h.opened==1&&h.clicks==2,"queued group after uncertain echo");
    }
    static void firstNotice(){
        Robot h=new Robot(Arrays.asList(friend,A));
        h.linkAvailable=true;
        ok(!h.d.firstNotice(h.now)&&h.opened==0&&h.taps==0,"park without old launch");
        ok(!h.d.signal("无关",false,"消息",20,h.now)&&!h.d.firstNotice(h.now),"unselected cannot start");
        ok(!h.d.signal(A.name,true,"没有提及",20,h.now)&&!h.d.firstNotice(h.now),"rule checked on first notice");
        ok(h.d.signal(friend.name,false,"新私聊",21,h.now)&&h.d.firstNotice(h.now),"entry without a prior chat");
        ok(h.d.phase==GroupDriver.Phase.OPEN&&h.opened==1&&h.q.issue(h.now+5000).isEmpty(),"no model until target verified");
        Screen chat=single();chat.left("新私聊");
        h.stable(chat.r);h.stable(chat.r);h.now+=1080;
        GroupQueue.Call job=h.q.issue(h.now).get(0);
        ok(h.d.started&&h.d.ready(h.page(chat.r))&&job.prompt.equals("新私聊"),"read only matching latest bubble");
        h.q.finish(job,"回答",h.now);h.stable(chat.r);h.show(chat.r);chat.echo("回答");h.stable(chat.r);
        ok(h.d.verified==1&&h.clicks==1&&h.d.stay&&h.d.returns==0,"first verified send stays");
        h.linkAvailable=true;
        ok(h.d.signal(A.name,true,msg(A),22,h.now),"new approved peer notification");
        h.show(chat.r);Screen group=new Screen(A.name,msg(A));h.stable(group.r);h.now+=1000;
        job=h.q.issue(h.now).get(0);
        ok(job.rule==A&&h.opened==2,"first notification to group notification");
        h.q.finish(job,"群回答",h.now);h.stable(group.r);h.show(group.r);group.echo("群回答");h.stable(group.r);
        ok(h.clicks==2&&h.d.verified==2&&h.d.stay,"two conversations, two replies");
        h=new Robot(Arrays.asList(friend));
        h.linkAvailable=true;
        ok(h.d.signal(friend.name,false,"单会话首条",1,h.now)&&h.d.firstNotice(h.now),"one private permitted");
        chat=single();chat.title.name="";chat.left("单会话首条");
        h.stable(chat.r);h.now+=8500;h.show(chat.r);
        ok(h.d.phase==GroupDriver.Phase.LIST&&!h.d.started&&h.q.issue(h.now).isEmpty()&&h.fills==0&&!h.q.groups.get(friend.name).dirty,"hidden title cancels navigation without sending");
        h=new Robot(Arrays.asList(friend,A));
        h.linkAvailable=true;chat=single();chat.title.name="";chat.send.visible=false;
        h.stable(chat.r);h.d.signal(A.name,true,msg(A),5,h.now);h.show(chat.r);
        ok(h.opened==1&&h.d.phase==GroupDriver.Phase.OPEN&&h.fills==0,"unidentified chat allows only fresh trusted navigation");
        h=new Robot(Arrays.asList(friend,A));
        h.linkAvailable=true;chat=single();chat.title.name="";chat.send.visible=false;chat.editor.name="草稿";
        h.stable(chat.r);h.d.signal(A.name,true,msg(A),6,h.now);h.show(chat.r);
        ok(h.opened==0&&h.taps==0,"no switch from unknown chat with a draft");
        h=new Robot(Arrays.asList(friend,A));
        h.linkAvailable=true;h.d.signal(friend.name,false,"过期入口",26,h.now);
        ok(!h.d.firstNotice(h.now+16000)&&h.opened==0,"stale first notification discarded");
        h=new Robot(Arrays.asList(friend,A));
        h.d.signal(friend.name,false,"失效入口",26,h.now);
        ok(!h.d.firstNotice(h.now)&&h.taps==0&&h.q.issue(h.now+1000).isEmpty(),"no blind fallback from app");
    }
    static void scrolling(){
        List<String> old=Arrays.asList("a","b","c","d","e","f","g","h","R1");
        List<String> cropped=Arrays.asList("","b","c","d","e","f","g","h","R1");
        ok(GroupDriver.overlap(old,cropped)==9&&GroupDriver.sameEnd(old,cropped),"9 to 9 first row cropped, no new text");
        ok(GroupDriver.overlap(cropped,old)==9,"9 to 9 top row restored");
        ok(GroupDriver.overlap(old,Arrays.asList("","c","d","e","f","g","h","R1","L2"))==8,"top clipped while next arrives");
        ok(GroupDriver.overlap(old,Arrays.asList("x","","b","c","d","e","f","g","h","R1","L2"))==10,"9 to 11 visible rows");
        ok(GroupDriver.overlap(old,Arrays.asList("g","h","R1","L2","L3"))==3,"one jump with two new bubbles");
        ok(GroupDriver.overlap(old,Arrays.asList("R1","L2"))<0,"single phrase is insufficient after a scroll");
        ok(GroupDriver.overlap(old,Arrays.asList("x","y","g","h","R1","L2"))<0,"multiple internal rows changed");
        ok(GroupDriver.overlap(old,Arrays.asList("h","R1","h","R1","L2"))<0,"repeated anchor");
        ok(GroupDriver.overlap(old,Arrays.asList("","b","c","d","e","f","g","h","R2"))<0,"changed outbound is not a crop");
        ok(GroupDriver.overlap(old,Arrays.asList("","b","c","d","x","f","g","h","R1"))<0,"middle replacement blocked");
        ok(GroupDriver.overlap(Arrays.asList("a","b","b"),Arrays.asList("b","b","L2"))<0,"identical short tail blocked");
        for(int size=4;size<=14;size++){
            ArrayList<String> left=new ArrayList<>();
            for(int i=0;i<size;i++)left.add("r"+i);
            for(int dropped=0;dropped<size-2;dropped++){
                ArrayList<String> view=new ArrayList<>(left.subList(dropped,size));
                view.set(0,"");
                int boundary=view.size();
                ok(GroupDriver.overlap(left,view)==boundary,"clipped viewport has no new message");
                view.add("newA");view.add("newB");
                ok(GroupDriver.overlap(left,view)==boundary,"only two appended after cropped row");
            }
        }
        Robot h=new Robot(Arrays.asList(friend,A));
        Screen chat=single();chat.left("历史一");chat.left("历史二");chat.left("历史三");h.stable(chat.r);
        chat.left("第一句");h.stable(chat.r);h.now+=1000;
        GroupQueue.Call job=h.q.issue(h.now).get(0);
        h.q.finish(job,"答第一句",h.now);h.stable(chat.r);h.show(chat.r);chat.echo("答第一句");h.stable(chat.r);
        chat.list.children.get(0).children.clear();
        h.stable(chat.r);
        ok(h.d.phase==GroupDriver.Phase.STAY&&h.clicks==1&&h.d.verified==1&&h.q.issue(h.now).isEmpty(),"cropped after real submit remains idle");
        chat.list.children.remove(0);chat.list.children.get(0).children.clear();
        chat.list.add(node("TextView","上午 10:15",430,1500,650,1600));
        chat.left("第二句");h.stable(chat.r);h.now+=1000;
        job=h.q.issue(h.now).get(0);
        ok(job.prompt.equals("第二句")&&h.taps==1,"time divider does not swallow new text");
        h.q.finish(job,"答第二句",h.now);h.stable(chat.r);h.show(chat.r);chat.echo("答第二句");h.stable(chat.r);
        ok(h.clicks==2&&h.d.verified==2&&h.d.returns==0&&h.d.stay,"two echoes after movement, no list");
        h.linkAvailable=true;h.d.signal(A.name,true,msg(A),77,h.now);
        h.stable(chat.r);Screen group=new Screen(A.name,msg(A));h.stable(group.r);
        h.now+=1000;job=h.q.issue(h.now).get(0);
        ok(job.rule==A&&h.opened==1,"queued group remains available after scroll");
        Screen clock=single();clock.list.add(node("TextView","10:15",190,1670,356,1730));
        ok(h.page(clock.r).last().text.equals("10:15"),"a left-hand time is still a message");
    }
    static void recovery(){
        Robot h=new Robot(Arrays.asList(friend,A));Screen chat=single();h.stable(chat.r);
        h.now+=7200000;h.stable(chat.r);
        ok(h.d.stay&&h.d.ready(h.page(chat.r))&&h.taps==0,"two hours idle has no reply timeout");
        String id=Policy.WECHAT+":id/obn";
        chat.title.viewId=id;chat.r.views.put(id,Collections.singletonList(chat.title));
        chat.title.name="对方正在输入…";h.stable(chat.r);
        ok(h.d.titleHolds==1&&h.d.obscured>=0&&h.d.stay&&h.page(chat.r).conflicting,"visible replacement title");
        ok(!h.d.ready(h.page(chat.r))&&h.d.waiting().equals("等标题恢复"),"no model while waiting");
        h.now+=10500;h.stable(chat.r);
        ok(h.d.phase==GroupDriver.Phase.STAY&&h.taps==0&&h.fills==0,"no expiry in same chat");
        chat.left("等我一下");chat.title.name=friend.name;h.show(chat.r);
        ok(h.d.titleRestores==0&&!h.d.ready(h.page(chat.r)),"one frame cannot resume");
        h.show(chat.r);h.now+=900;
        ok(h.d.ready(h.page(chat.r))&&h.d.titleRestores==1,"two confirmed frames resume");
        GroupQueue.Call job=h.q.issue(h.now).get(0);
        ok(job.prompt.equals("等我一下"),"only new message after transient label");
        h.q.finish(job,"好的",h.now);h.stable(chat.r);h.show(chat.r);chat.echo("好的");h.stable(chat.r);
        ok(h.d.verified==1&&h.clicks==1,"reply after title recovers");
        chat.title.name="";h.stable(chat.r);h.linkAvailable=true;
        ok(h.d.signal(A.name,true,msg(A),31,h.now),"can queue another chat while waiting");
        h.stable(chat.r);ok(h.opened==0&&h.taps==1,"no switching while obscured");
        chat.title.name=friend.name;h.stable(chat.r);
        ok(h.opened==1&&h.d.selected.rule==A&&h.d.titleRestores==2,"start switch only after restore");
        h=new Robot(Arrays.asList(friend,A));chat=single();h.stable(chat.r);
        chat.left("待生成");h.stable(chat.r);h.now+=950;job=h.q.issue(h.now).get(0);
        chat.title.name="未知";h.stable(chat.r);h.now+=6300;h.show(chat.r);
        ok(!h.q.finish(job,"不能发送",h.now)&&h.fills==0,"discard stale job while obscured");
        chat.title.name=friend.name;h.stable(chat.r);h.stable(chat.r);
        ok(h.d.ready(h.page(chat.r))&&h.taps==0&&h.q.issue(h.now).isEmpty(),"do not replay after recovery");
        chat.title.name="暂时看不到";h.show(chat.r);chat.left("旧消息");h.now+=300001;
        chat.title.name=friend.name;h.stable(chat.r);h.now+=1000;
        ok(h.d.stay&&h.q.issue(h.now).isEmpty(),"long gap takes fresh baseline");
        chat.left("真正新消息");h.stable(chat.r);h.now+=1000;
        ok(h.q.issue(h.now).get(0).prompt.equals("真正新消息"),"new messages still work after five minutes");
        h=new Robot(Arrays.asList(friend,A));chat=single();h.stable(chat.r);
        chat.title.name="";h.stable(chat.r);chat.title.name=A.name+" (3)";h.show(chat.r);
        ok(h.d.phase==GroupDriver.Phase.STOP&&h.taps==0,"different confirmed receiver stays blocked");
        h=new Robot(Arrays.asList(friend,A));chat=single();h.stable(chat.r);
        chat.title.name="";h.stable(chat.r);chat.title.name=friend.name;chat.editor.name="手写";h.show(chat.r);
        ok(h.d.phase==GroupDriver.Phase.STOP&&h.fills==0,"draft remains untouched");
        h=new Robot(Arrays.asList(friend,A));chat=single();h.stable(chat.r);
        chat.title.name="";h.stable(chat.r);chat.title.name=friend.name;chat.r.window=19;h.show(chat.r);
        ok(h.d.phase==GroupDriver.Phase.STOP&&h.fills==0,"no resuming on a new window");
        h=new Robot(Arrays.asList(friend,A));chat=single();chat.left("可见二");h.stable(chat.r);
        Screen past=single();past.list.children.clear();past.left("历史一");past.left("历史二");
        h.stable(past.r);h.now+=9500;h.stable(past.r);
        ok(h.d.waitingPosition&&h.d.stay&&h.q.issue(h.now).isEmpty()&&h.d.anchorLost==1,"no generation from history");
        h.stable(chat.r);ok(h.d.ready(h.page(chat.r))&&!h.d.waitingPosition&&h.d.positionRestores==1,"return to last visible bubbles");
        chat.left("回来后的文字");h.stable(chat.r);h.now+=900;
        ok(h.q.issue(h.now).get(0).prompt.equals("回来后的文字"),"only new text after restoring position");
        h=new Robot(Arrays.asList(friend,A));chat=single();h.stable(chat.r);
        GroupPage partial=h.page(chat.r);partial.incomplete=true;h.d.step(partial,h.now);h.now+=4000;h.d.step(partial,h.now);
        ok(h.d.stay&&h.d.obscured>=0&&!h.d.ready(partial),"partial same window does not close activity");
        h.stable(chat.r);ok(h.d.ready(h.page(chat.r))&&h.d.titleRestores==1,"partial window recovered");
    }
    static void reflow(){
        Robot h=new Robot();Screen s=h.openReady();s.editor.bounds.top=2133;
        h.stable(s.r);ok(h.d.phase==GroupDriver.Phase.FILLED&&h.fills==1,"fill once");
        AccessibilityNodeInfo leaf=s.list.children.get(0).children.get(1);
        s.editor.bounds.top=2085;leaf.bounds.set(177,2016,567,2124);
        h.show(s.r);
        ok(h.d.layoutWait&&h.d.phase==GroupDriver.Phase.FILLED&&h.clicks==0&&h.page(s.r).last()==null,"48px reflow hides last bubble");
        h.now+=800;h.show(s.r);ok(h.clicks==0,"never send through occluded bubble");
        leaf.bounds.set(177,1922,567,2030);h.show(s.r);ok(h.clicks==0,"one restored frame insufficient");
        h.show(s.r);
        ok(h.clicks==1&&h.fills==1&&h.d.resizeRestores==1,"send after two stable frames");
        s.echo("答复一");h.stable(s.r);
        ok(h.d.phase==GroupDriver.Phase.STAY&&h.d.verified==1,"back to listening after resize");
        h=new Robot();s=h.openReady();h.stable(s.r);s.editor.bounds.top-=48;h.show(s.r);
        ok(h.clicks==0&&h.d.layoutWait,"notice height change before clicking");
        s.editor.bounds.top-=48;h.show(s.r);ok(h.clicks==0,"moving footer cannot be clicked");
        h.show(s.r);ok(h.clicks==1&&h.fills==1,"one click once settled");
        h=new Robot();s=h.openReady();h.stable(s.r);
        s.title.name="";h.show(s.r);ok(h.d.layoutWait&&h.clicks==0,"title missing while text present");
        s.title.name=A.name+" (23)";h.stable(s.r);
        ok(h.d.phase==GroupDriver.Phase.VERIFY&&h.clicks==1,"title reload requires recheck");
        s.title.name="";s.echo("答复一");h.show(s.r);
        ok(h.d.phase==GroupDriver.Phase.VERIFY&&h.clicks==1,"title absence after click does not retry");
        s.title.name=A.name+" (23)";h.stable(s.r);
        ok(h.d.verified==1&&h.clicks==1,"verify after title recovery");
        h=new Robot();s=h.openReady();h.stable(s.r);s.editor.bounds.top-=48;h.show(s.r);
        h.refuseErase=true;s.left("@鲸鲸 最新");h.show(s.r);
        ok(h.d.awaitingClear&&h.erased==1&&h.clicks==0&&s.editor.name.equals("答复一"),"refused rollback leaves exact draft, do not submit");
        h.now+=120000;h.stable(s.r);
        ok(h.d.awaitingClear&&h.d.stay&&h.taps==1&&h.q.issue(h.now).isEmpty(),"manual review has no timeout");
        s.editor.name="";h.stable(s.r);
        ok(!h.d.awaitingClear&&h.d.stay&&h.q.issue(h.now+1000).isEmpty(),"manual clear takes fresh baseline");
        s.left("@鲸鲸 新一轮");h.stable(s.r);h.now+=1000;
        GroupQueue.Call job=h.q.issue(h.now).get(0);
        ok(job.prompt.endsWith("新一轮")&&!job.prompt.contains("最新"),"no replay after manual clear");
        h.q.finish(job,"新的答复",h.now);h.stable(s.r);h.show(s.r);
        ok(h.fills==2&&h.clicks==1,"send new message only");
        h=new Robot();s=h.openReady();h.stable(s.r);leaf=s.list.children.get(0).children.get(1);
        leaf.bounds.set(177,2070,567,2178);h.stable(s.r);h.now+=11000;h.show(s.r);
        ok(h.d.awaitingClear&&h.d.cancelledDrafts==1&&h.clicks==0,"irrecoverable reflow cancels only this attempt");
        leaf.bounds.set(177,431,567,510);h.stable(s.r);
        ok(h.clicks==0&&h.d.stay&&s.editor.name.equals("答复一"),"late reappearance cannot submit stale draft");
        h=new Robot();s=h.openReady();h.stable(s.r);s.editor.name+=" ";h.show(s.r);
        ok(h.d.awaitingClear&&h.clicks==0&&s.editor.name.endsWith(" "),"space edit cannot be trimmed into a match");
        h=new Robot();s=h.openReady();h.stable(s.r);s.editor.bounds.top-=48;h.show(s.r);
        s.title.name=B.name+" (23)";h.stable(s.r);
        ok(h.d.phase==GroupDriver.Phase.STOP&&h.clicks==0,"no click in different contact during reflow");
        h=new Robot(Arrays.asList(friend,A));s=single();s.editor.name=" ";h.stable(s.r);
        ok(h.d.awaitingClear&&h.fills==0,"space-only draft respected");
    }
    static void rollback(){
        for(int variant=0;variant<12;variant++){
            Robot h=new Robot();Screen s=h.openReady();
            s.editor.bounds.top=2133;h.stable(s.r);
            if(variant==9){
                h.show(s.r);h.now+=8100;h.show(s.r);
                ok(h.clicks==1&&h.erased==0&&h.d.unconfirmed==1,"never erase after any send attempt");continue;
            }
            s.editor.bounds.top=2085;
            AccessibilityNodeInfo incoming=s.list.children.get(0).children.get(1);
            incoming.bounds.set(177,2016,567,2124);
            h.stable(s.r);ok(h.erased==0&&h.clicks==0,"give resize time to recover");
            switch(variant){
                case 1:s.editor.name+=" ";break;
                case 2:s.editor.name="自己重写";break;
                case 3:s.title.name=B.name+" (23)";break;
                case 4:s.title.visible=false;break;
                case 5:s.editor.viewId="changed";break;
                case 6:h.q.close();break;
                case 7:h.refuseErase=true;break;
                case 8:s.editor.enabled=false;break;
                case 10:s.r.window=38;break;
                case 11:s.editor.name="";break;
                default:break;
            }
            String old=s.editor.name;h.now+=2800;h.show(s.r);
            if(variant==0){
                ok(h.erased==1&&s.editor.name.isEmpty()&&h.clicks==0&&h.d.awaitingClear,"clear only unchanged owned text");
                ok(h.d.retracted==0&&!h.d.ready(h.page(s.r)),"wait for real empty field");
                s.editor.bounds.top=2133;
                incoming.bounds.set(177,1820,567,1920);h.stable(s.r);
                ok(h.d.retracted==1&&h.erased==1&&!h.d.awaitingClear&&h.q.issue(h.now+1200).isEmpty(),"confirmed clean, no old replay");
                s.left("@鲸鲸 下一条");h.stable(s.r);h.now+=1000;
                List<GroupQueue.Call> work=h.q.issue(h.now);
                ok(work.size()==1&&work.get(0).prompt.endsWith("下一条"),"accept next message after cleanup");
                h.q.finish(work.get(0),"继续",h.now);h.stable(s.r);h.show(s.r);
                ok(h.clicks==1&&h.erased==1&&h.fills==2,"next answer can send normally");
            }else{
                h.now+=8500;h.stable(s.r);
                ok(h.erased==(variant==7?1:0)&&h.clicks==0&&s.editor.name.equals(old),"never touch uncertain draft "+variant);
            }
        }
        Robot h=new Robot();Screen s=h.openReady();h.stable(s.r);
        s.left("@鲸鲸 其他问题");h.stable(s.r);h.stable(s.r);h.now+=1200;
        List<GroupQueue.Call> updated=h.q.issue(h.now);
        ok(h.erased==1&&h.clicks==0&&updated.size()==1&&updated.get(0).prompt.endsWith("其他问题")
                &&!updated.get(0).prompt.contains(msg(A)),"new arrival while filled, retain only the new message");
        h=new Robot();s=h.openReady();s.editor.name="答复一";h.stable(s.r);h.now+=20000;h.stable(s.r);
        ok(h.fills==0&&h.erased==0&&s.editor.name.equals("答复一"),"same content before filling not owned");
        h=new Robot();s=h.openReady();h.stable(s.r);s.editor.bounds.top-=48;h.show(s.r);
        s.editor.name+="，我改了";h.show(s.r);s.editor.name="答复一";h.now+=8300;h.show(s.r);
        ok(h.erased==0&&h.clicks==0,"once edited the draft remains unowned even after reverting");
    }
    // Bypass the splitter in these two legacy tests only. Even a single line can
    // still expand the editor on very large fonts, so exercise oversized layouts.
    static void forceOneBubble(Robot h,GroupQueue.Call job,String text){
        ok(h.q.finish(job,text,h.now),"fixture has a validated answer");
        GroupQueue.Lane lane=h.d.selected;
        lane.answer=text;lane.parts=Collections.singletonList(text);
    }
    static void longDraft(){
        String answer=String.join("，",Collections.nCopies(15,"这里是一段多行回复测试"));
        for(int variation=0;variation<7;variation++){
            Robot h=new Robot(Arrays.asList(friend,A));Screen s=single();
            s.left("很久前");s.left("旧气泡");s.left("第一件事");s.echo("第一件答复");
            h.stable(s.r);s.left("第二件事");h.stable(s.r);h.now+=910;
            GroupQueue.Call job=h.q.issue(h.now).get(0);forceOneBubble(h,job,answer);h.show(s.r);
            ok(h.fills==1&&s.editor.name.equals(answer),"long draft complete before resizing");
            s.editor.bounds.top=1600;s.list.bounds.bottom=1580;
            s.list.children.get(4).bounds.set(600,1070,990,1146);
            if(variation==5||variation==6){
                AccessibilityNodeInfo last=s.list.children.get(s.list.children.size()-1).children.get(1);
                last.bounds.set(177,1510,567,1632);
                if(variation==6)last.name="不同内容";
                h.now+=700;h.stable(s.r);
                ok(h.requests==(variation==5?1:0)&&h.clicks==0,"only request the original partly clipped row once");
                if(variation==5){
                    last.bounds.set(177,1370,567,1470);h.stable(s.r);
                    ok(h.clicks==1&&h.fills==1,"re-shown tail permits just one submit");
                }
                continue;
            }
            // Two previously visible headers are recycled. The bottom three
            // rows including our earlier response still match exactly.
            s.list.children.get(0).children.get(1).name="上边界甲";
            s.list.children.get(1).children.get(1).name="上边界乙";
            if(variation==1)s.left("新消息");
            if(variation==2)s.list.children.get(s.list.children.size()-2).name="不同回显";
            if(variation==3)s.editor.name+="字";
            if(variation==4)s.title.name=A.name+" (3)";
            h.show(s.r);ok(h.clicks==0,"first frame cannot click");
            s.list.children.get(0).children.get(1).name="上边界再次变化";
            h.show(s.r);
            if(variation==0){
                ok(h.clicks==1&&h.d.reanchored==1&&h.fills==1,"recover long text despite reflow above");
                s.editor.bounds.top=2120;s.list.bounds.bottom=2080;
                s.list.children.get(0).children.get(1).name="还原甲";
                s.list.children.get(1).children.get(1).name="还原乙";
                s.echo(answer);h.stable(s.r);
                ok(h.d.verified==1&&h.clicks==1,"verify long echo after rows expand");
            }else ok(h.clicks==0&&h.fills==1,"never send on conflict "+variation);
        }
    }
    static void paragraphs(){
        String paragraph=String.join("，",Collections.nCopies(29,"这是一个排版回归测试"));
        Robot h=new Robot(Arrays.asList(friend,A));Screen s=single();
        h.stable(s.r);
        AccessibilityNodeInfo row=s.list.add(node("FrameLayout","",0,548,1080,2078));
        row.add(node("ImageView","",15,548,136,669));
        row.add(node("TextView",paragraph,180,548,907,2078));
        h.stable(s.r);h.now+=940;
        ok(h.page(s.r).last().left&&h.q.issue(h.now).get(0).prompt.equals(paragraph),"tall and wide message with left avatar");
        row.children.get(0).visible=false;
        ok(h.page(s.r).last()==null,"never guess centred paragraph direction without avatar");
        for(int variation=0;variation<5;variation++){
            h=new Robot(Arrays.asList(friend,A));s=single();
            h.stable(s.r);s.left("新的来信");h.stable(s.r);h.now+=910;
            GroupQueue.Call job=h.q.issue(h.now).get(0);forceOneBubble(h,job,paragraph);h.show(s.r);
            ok(h.fills==1&&h.d.windowGrace()>1600,"short focus gap during fill");
            h.d.windowMissing();h.now+=1600;
            s.editor.bounds.top=1600;s.list.bounds.bottom=1580;
            AccessibilityNodeInfo tail=s.list.children.get(1).children.get(1);
            tail.bounds.set(177,1540,567,1900);
            if(variation==1)s.editor.name+="字";
            if(variation==2)s.editor.viewId="other";
            if(variation==3)s.title.name=A.name+" (2)";
            if(variation==4)tail.name="另一条";
            h.stable(s.r);
            ok(h.requests==(variation==0?1:0)&&h.clicks==0,"reveal only same editor and original clipped row, centre behind draft");
            tail.bounds.set(177,1350,567,1470);
            h.show(s.r);ok(h.clicks==0,"settle again after gap");
            h.stable(s.r);
            ok(h.clicks==(variation==0?1:0)&&h.fills==1,"one submit only for unchanged focused-window return");
            if(variation==0){
                s.editor.bounds.top=2120;s.list.bounds.bottom=2080;
                s.echo(paragraph);h.stable(s.r);s.left("下一条");h.stable(s.r);
                ok(h.q.issue(h.now+950).get(0).prompt.equals("下一条")&&h.d.verified==1,"listen after long reply");
            }else if(variation==4)ok(h.erased==1,"changed incoming row cancels our unmodified draft");
            else ok(h.erased==0,"uncertain drafts remain untouched");
        }
    }
    static void keyboard(){
        Robot h=new Robot(Arrays.asList(friend,A));Screen s=single();
        h.stable(s.r);
        s.list.bounds.bottom=1006;s.editor.bounds.set(130,1029,842,1137);
        h.stable(s.r);
        ok(h.d.phase==GroupDriver.Phase.STAY&&h.d.waitingKeyboard&&h.d.waiting().equals("请收起键盘"),"keyboard no longer stops the session");
        ok(h.fills==0&&h.clicks==0&&!h.d.ready(h.page(s.r)),"untagged high editor is never approved");
        s.editor.viewId="com.tencent.mm:id/bkk";h.stable(s.r);
        ok(h.d.ready(h.page(s.r))&&!h.d.waitingKeyboard,"confirmed raised footer");
        s.editor.bounds.top=830;h.stable(s.r);
        ok(h.d.waitingKeyboard&&!h.d.ready(h.page(s.r)),"even correct ID must align with list");
        s.editor.bounds.set(130,2133,842,2241);s.list.bounds.bottom=2115;h.stable(s.r);
        ok(h.d.ready(h.page(s.r))&&h.q.issue(h.now+1000).isEmpty(),"collapse keyboard no replay");
        s.left("来信");h.stable(s.r);h.now+=900;GroupQueue.Call job=h.q.issue(h.now).get(0);
        h.q.finish(job,"答复",h.now);h.show(s.r);
        s.list.bounds.bottom=1006;s.editor.bounds.set(130,1029,842,1137);
        s.send.bounds.set(888,1020,1060,1140);
        h.show(s.r);ok(h.d.layoutWait&&h.clicks==0,"re-check raised footer on send");
        h.show(s.r);ok(h.clicks==1&&h.fills==1,"raised keyboard single click");
        h=new Robot(Arrays.asList(friend,A));s=single();h.stable(s.r);
        s.list.bounds.bottom=1006;s.editor.bounds.set(130,1029,842,1137);h.show(s.r);
        s.editor.name="我的输入";h.stable(s.r);
        s.editor.bounds.set(130,2133,842,2241);s.list.bounds.bottom=2115;h.stable(s.r);
        ok(h.d.awaitingClear&&h.clicks==0&&s.editor.name.equals("我的输入"),"draft kept on keyboard collapse");
        s.editor.name="";h.stable(s.r);
        ok(h.d.stay&&!h.d.awaitingClear&&h.q.issue(h.now+1200).isEmpty(),"no late auto-send");
        h=new Robot(Arrays.asList(friend,A));s=single();h.stable(s.r);
        h.d.signal(A.name,true,msg(A),5,h.now);h.show(s.r);h.now+=8000;h.show(s.r);
        ok(h.d.phase==GroupDriver.Phase.LIST&&h.taps==1&&h.q.issue(h.now).isEmpty(),"back timeout never repeats the navigation");
        h.stable(s.r);ok(h.d.stay&&h.taps==1&&h.clicks==0,"monitor same chat again without sending");
    }
    static void cards(){
        List<ChatRule> five=Arrays.asList(A,B,C,friend,rule("第五",ChatRule.ALL));
        GroupQueue fiveLanes=new GroupQueue(five);
        ok(fiveLanes.groups.size()==5&&FollowState.authorized(FollowState.scope(five),five),"five selected");
        ok(!FollowState.authorized(FollowState.scope(ALL),five),"a larger selection needs fresh consent");
        ArrayList<ChatRule> six=new ArrayList<>(five);six.add(rule("第六",0));
        ok(FollowState.scope(six).isEmpty(),"sixth selection rejected");
        for(ChatRule c:five)fiveLanes.append(fiveLanes.groups.get(c.name),Arrays.asList(new GroupQueue.Bubble(msg(c),"云",true)),0,5);
        List<GroupQueue.Call> calls=fiveLanes.issue(1000);
        ok(calls.size()==5,"independent generation for five");
        for(GroupQueue.Call job:calls)fiveLanes.finish(job,"答"+job.rule.name,1500);
        for(ChatRule c:five)ok(fiveLanes.groups.get(c.name).answer.equals("答"+c.name),"isolated responses");
        for(int variant=0;variant<9;variant++){
            Robot h=new Robot(Arrays.asList(friend,A));
            Screen first=new Screen(A.name,"历史");h.stable(first.r);
            first.left(msg(A));h.stable(first.r);h.now+=1000;
            GroupQueue.Call job=h.q.issue(h.now).get(0);h.q.finish(job,"群聊答复",h.now);
            h.stable(first.r);h.show(first.r);first.echo("群聊答复");h.stable(first.r);
            h.linkAvailable=true;h.d.signal(friend.name,false,"来私聊",12,h.now);h.stable(first.r);
            Screen card=single();card.left("来私聊");card.list.bounds.top=814;card.title.bounds.set(410,722,620,776);
            card.back.bounds.set(0,684,180,814);
            if(variant==8){card.list.bounds.top=214;card.title.bounds.set(410,122,620,176);card.back.bounds.set(0,84,180,214);}
            h.stable(card.r);h.now+=1000;job=h.q.issue(h.now).get(0);
            h.q.finish(job,"私聊答复",h.now);h.stable(card.r);h.show(card.r);card.echo("私聊答复");h.stable(card.r);
            ok(h.d.verified==2&&h.d.underCard.rule==A&&h.d.returns==0,"no idle card exit");
            h.linkAvailable=true;
            String back="@鲸鲸 该回来了";
            h.d.signal(A.name,true,back,13,h.now);h.show(card.r);
            ok(variant==8?h.d.links==2&&h.d.returns==0:h.d.cardBacks==1&&h.opened==1&&h.d.phase==GroupDriver.Phase.BACK,"pop raised card only");
            first.left(variant==2?"@鲸鲸 这是不同的消息":back);
            if(variant!=0){
                first.title.visible=false;first.title.viewId="com.tencent.mm:id/obn";
                first.r.views.put(first.title.viewId,Collections.singletonList(first.title));
                first.r.hits.add(first.title);
            }
            if(variant==3)first.list.children.get(1).children.get(1).name="气泡不一致";
            if(variant==4)first.title.name="另一个人";
            if(variant==5)first.editor.name="未发草稿";
            if(variant==6)first.list.children.get(2).name="另一段回显";
            if(variant==7)first.r.description="当前所在页面,与另一个人的聊天";
            h.stable(first.r);h.stable(first.r);h.stable(first.r);h.now+=1200;
            List<GroupQueue.Call> jobs=h.q.issue(h.now);
            if(variant>=2&&variant<8){
                ok(jobs.isEmpty()&&h.clicks==2&&h.fills==2,"no return on conflicting evidence "+variant);
                h.now+=8600;h.show(first.r);
                ok(h.d.phase!=GroupDriver.Phase.STOP&&h.clicks==2,"navigation miss leaves monitor armed");continue;
            }
            ok(jobs.size()==1&&jobs.get(0).rule==A&&jobs.get(0).prompt.endsWith(back),"A to B to A only new input "+variant);
            ok(h.d.returnProofs==(variant==0?0:1),"return evidence counted separately");
            h.q.finish(jobs.get(0),"回来啦",h.now);h.stable(first.r);h.show(first.r);
            ok(h.clicks==3&&h.d.phase==GroupDriver.Phase.VERIFY,"return send once");
            first.echo("回来啦");h.stable(first.r);
            ok(h.d.verified==3&&h.d.stay,"wait after rejoining first chat");
            first.left("@鲸鲸 还有呢");h.stable(first.r);h.now+=900;
            ok(h.q.issue(h.now).size()==1&&h.clicks==3,"same chat still accepts subsequent input");
        }
    }
    static final class Touch implements TouchMode.Host {
        boolean enabled,region,deny,failEnable,failRegion,failClear;
        int toggles;
        public boolean exploring(){return enabled;}
        public boolean supported(){return !deny;}
        public void request(boolean on){enabled=on;toggles++;if(on&&failEnable)throw new IllegalStateException();}
        public void direct(boolean on){region=on;if(on?failRegion:failClear)throw new IllegalStateException();}
    }
    static void trial(){
        Touch a=new Touch();a.enabled=true;TouchMode t=new TouchMode(a);
        ok(!t.begin(0)&&a.toggles==0,"never change other readers");
        a.enabled=false;a.deny=true;ok(!t.begin(0)&&a.toggles==0,"missing capability");
        a.deny=false;ok(t.begin(0)&&!t.begin(100),"single request");
        ok(t.tick(120,true)&&a.region,"ordinary touch requested");
        ok(t.tick(14999,true)&&a.enabled,"still owned");
        ok(!t.tick(15000,true)&&!a.region&&!a.enabled&&a.toggles==2,"deadline");
        t.release();ok(a.toggles==2,"idempotent");
        a=new Touch();t=new TouchMode(a);t.begin(0);t.tick(10,true);
        ok(!t.tick(300,false)&&!a.enabled&&!a.region,"leaving app");
        a=new Touch();a.failEnable=true;t=new TouchMode(a);
        ok(!t.begin(0)&&!a.enabled&&!t.owns(),"exception while requesting");
        a=new Touch();a.failRegion=true;t=new TouchMode(a);t.begin(0);
        ok(!t.tick(100,true)&&!a.region&&!a.enabled,"exception in region");
        a=new Touch();a.failClear=true;t=new TouchMode(a);t.begin(0);t.tick(100,true);t.release();
        ok(t.failed&&!a.enabled&&!t.owns(),"always release after error");
        a=new Touch();t=new TouchMode(a);t.begin(0);a.enabled=false;
        ok(!t.tick(3000,true)&&!t.owns(),"timeout before activation");
    }
    static String paragraph(int n){
        StringBuilder b=new StringBuilder();
        for(int i=1;i<=n;i++)b.append(i%20==0?'。':(char)('一'+i));
        return b.toString();
    }
    static void prepare(Robot h,Screen s,String answer){
        h.stable(s.r);s.left("晚饭怎么样");h.stable(s.r);h.now+=900;
        GroupQueue.Call job=h.q.issue(h.now).get(0);
        ok(h.q.finish(job,answer,h.now),"accept complete conversation reply");
    }
    // Regression from the Reno Ace group chat. The last row ends exactly at the
    // visible list boundary, and exposes only a sender label when cropped.
    static void croppedGroup(){
        for(int mode=0;mode<12;mode++){
            Screen s=new Screen(C.name,"旧消息");
            for(String t:new String[]{"甲","乙","丙","丁","前一条","前一条"})s.left(t);
            s.list.bounds.set(0,214,1080,2115);s.list.forward=true;
            s.editor.bounds.set(149,2133,861,2251);
            Robot h=new Robot(ALL);prepare(h,s,paragraph(100));
            AccessibilityNodeInfo row=s.list.children.get(7),body=row.children.get(1);
            row.bounds.set(0,1724,1080,2115);
            row.children.get(0).bounds.set(177,1724,520,1780);
            body.bounds.set(177,1810,560,2090);
            h.show(s.r);ok(h.fills==1,"real group baseline");
            boolean tall=mode==1;
            s.editor.bounds.top=tall?1920:1975;
            s.list.bounds.bottom=row.bounds.bottom=tall?1897:1952;
            body.visible=false;
            if(mode==2)s.list.forward=false;
            if(mode==3)s.editor.name+="手动改动";
            if(mode==4)s.title.name=B.name+" (22)";
            if(mode==5)s.list.children.get(1).children.get(1).name="历史记录不同";
            if(mode==6)row.bounds.top-=100;
            if(mode==7)s.left("新消息");
            h.stable(s.r);
            ok(h.clicks==0,"never send from a partially visible row");
            if(mode>=2&&mode<=7){
                for(int i=0;i<16;i++)h.show(s.r);
                ok(h.clicks==0&&h.advances==0,"no scroll or click on unsafe page "+mode);continue;
            }
            ok(h.advances==1,"one native scroll "+mode);
            if(mode!=8){
                s.list.forward=mode==9;
                s.list.children.remove(0);
                s.list.children.get(0).children.clear();
                row.bounds.set(0,1482,1080,1881);
                row.children.get(0).bounds.set(177,1482,520,1540);
                body.bounds.set(177,1560,560,1870);body.visible=true;
                if(mode==10)s.left("后来的消息");
                if(mode==11){row.children.remove(1);row.add(text("晚饭怎么样",177,1560));}
            }
            h.show(s.r);ok(h.clicks==0,"need more than one post-scroll frame");
            if(mode>=8){
                for(int i=0;i<20;i++)h.show(s.r);
                ok(h.clicks==0&&h.advances==1,"blocked change after scroll "+mode);continue;
            }
            h.show(s.r);
            ok(h.clicks==1&&h.d.restoredBottom==1&&h.erased==0,"recovered exact group message");
            s.editor.bounds.top=2133;s.list.bounds.bottom=2115;
            s.echo(s.editor.name);h.show(s.r);
            ok(h.confirmed==1,"echo after group reflow");
            for(int i=0;i<5&&h.fills<2;i++)h.show(s.r);
            ok(h.fills==2,"continue after echo on group row recovery");
        }
    }
    static void twoStableRows(){
        for(int mode=0;mode<7;mode++){
            Robot h=new Robot(Arrays.asList(friend,A));Screen s=single();
            s.left("旧一");s.left("旧二");s.left("旧三");s.left("前一句");
            prepare(h,s,paragraph(100));h.show(s.r);
            s.editor.bounds.top=1900;s.list.bounds.bottom=1870;
            s.list.children.get(0).children.get(1).name="裁切的行一";
            s.list.children.get(3).children.get(1).name="裁切的行二";
            if(mode==1)s.left("不同新消息");
            if(mode==2)s.title.name=A.name+" (22)";
            if(mode==3)s.editor.name+="我改了";
            if(mode==4)s.list.children.get(4).children.get(1).name="不同的上一条";
            if(mode==5){
                s.list.children.remove(5);s.left("晚饭怎么样");
            }
            if(mode==6){
                s.list.children.get(0).children.get(1).name="前一句";
                s.list.children.get(1).children.get(1).name="晚饭怎么样";
            }
            h.show(s.r);
            ok(h.clicks==0,"no click on first reflow");
            s.list.children.get(3).children.get(1).name="动画换行";
            h.show(s.r);
            if(mode>0){
                for(int i=0;i<20;i++)h.show(s.r);
                ok(h.clicks==0,"reject ambiguous pair, edit, rebound row or new target "+mode);
                continue;
            }
            ok(h.d.proofCommon==2&&h.clicks==1&&h.d.paired==1&&h.erased==0,"two distinct anchored rows in same private chat");
            s.editor.bounds.top=2120;s.list.bounds.bottom=2080;
            s.list.children.get(0).children.get(1).name="恢复行首";
            s.list.children.get(3).children.get(1).name="恢复末行上方";
            s.echo(s.editor.name);h.show(s.r);
            ok(h.confirmed==1&&h.d.selected.part==1,"new right bubble after original anchor pair");
            for(int i=0;i<2;i++){
                for(int k=0;k<6&&h.clicks<i+2;k++)h.show(s.r);
                ok(h.clicks==i+2,"continue only after exact echo");
                s.echo(s.editor.name);h.show(s.r);
            }
            ok(h.confirmed==3&&h.fills==3&&h.erased==0,"deliver complete 100 characters after top changes");
        }
    }
    static void segmented(){
        for(int length:new int[]{40,80,100,120,260,501}){
            Robot h=new Robot(Arrays.asList(friend,A));Screen s=single();
            String original=paragraph(length);prepare(h,s,original);
            StringBuilder sent=new StringBuilder();
            int clicks=0;
            for(int tick=0;tick<150;tick++){
                // Model a small viewport where more than sixty characters cover
                // the bottom text. Changing the height must never bypass checks.
                boolean tall=s.editor.name.length()>60;
                s.editor.bounds.top=tall?1560:2120;
                s.list.bounds.bottom=s.editor.bounds.top-20;
                s.list.children.get(1).children.get(1).bounds.set(177,1510,567,1660);
                h.show(s.r);
                if(h.clicks>clicks){
                    ok(h.confirmed==clicks,"each click waits for prior visible echo");
                    ok(!s.editor.name.isEmpty()&&s.editor.name.length()<=56,"small bubble");
                    if(length<=120)ok(s.editor.name.endsWith("。"),"preserve complete sentence");
                    sent.append(s.editor.name);
                    s.echo(s.editor.name);clicks=h.clicks;
                }
            }
            ok(sent.toString().equals(original),"lossless ordered reply "+length);
            ok(!h.d.selected.pending()&&h.q.issue(h.now).isEmpty(),"drained multi reply");
            ok(h.fills==h.confirmed&&h.erased==0&&h.confirmed==clicks,"no extra fills or erasures");
            if(length<=120)ok(clicks==(length+39)/40,"expected small-screen bubble count");
        }
        for(int mode=0;mode<12;mode++){
            Robot h=new Robot(Arrays.asList(friend,A));Screen s=single();
            prepare(h,s,paragraph(100));h.stable(s.r);
            ok(h.clicks==1&&h.confirmed==0,"only first bubble submitted");
            String first=s.editor.name;
            if(mode==0)s.editor.name="";
            else if(mode==1)s.echo("不是原回复");
            else if(mode==2){s.editor.name="";s.left(first);}
            else if(mode==3){s.echo(first);s.left("插话");}
            else if(mode==4){s.left("插话");s.echo(first);}
            else if(mode==5){s.title.name="另一会话";s.echo(first);}
            else if(mode==6){s.editor.name="手写内容";}
            else{
                s.echo(first);h.show(s.r);
                if(mode==7)s.left("下一句");
                if(mode==8)s.editor.name="新草稿";
                if(mode==9)h.q.close();
                if(mode==10)h.d.windowMissing();
                if(mode==11)h.now+=GroupQueue.MAX_WAIT;
            }
            for(int k=0;k<46;k++)h.show(s.r);
            ok(h.clicks==1&&h.fills==1&&h.erased==0,"never replay or continue when interrupted "+mode);
            if(mode==6||mode==8)ok(!s.editor.name.isEmpty(),"manual draft remains");
            List<GroupQueue.Call> work=h.q.issue(h.now);
            if(mode==3||mode==7)ok(work.size()==1&&work.get(0).prompt.equals(mode==3?"插话":"下一句"),"only fresh prompt");
        }
        Robot h=new Robot(Arrays.asList(friend,A));Screen s=single();
        prepare(h,s,paragraph(100));h.stable(s.r);
        h.linkAvailable=true;
        ok(h.d.signal(A.name,true,msg(A),10,h.now),"queue group while first bubble pending");
        for(int i=0;i<3;i++){
            if(i>0)for(int t=0;t<5&&h.clicks<=i;t++)h.show(s.r);
            ok(h.clicks==i+1&&h.opened==0,"never cross chats during multi reply");
            s.echo(s.editor.name);h.show(s.r);
        }
        h.stable(s.r);
        ok(h.confirmed==3&&h.opened==1&&h.d.selected.rule==A,"switch after final echo only");
        for(String emoji:new String[]{"😀","👩‍💻","👍🏽","🇨🇳","e\u0301"}){
            String prefix=String.join("",Collections.nCopies(55,"哈"));
            List<String> pieces=ReplyParts.split(prefix+emoji+"继续。");
            ok(pieces.get(0).equals(prefix+emoji)&&pieces.get(1).equals("继续。"),"whole emoji cluster");
        }
        String first="别担心，这个问题我记得。";
        ok(ReplyParts.split(first+paragraph(50).replace('。','你')).get(0).equals(first),"complete sentence first");
        ok(ReplyParts.split("甲\n乙\n丙\n丁").size()==2,"limit explicit line breaks");
        ok(ReplyParts.split(paragraph(100)+"验证码").isEmpty(),"validate full answer before splitting");
        ok(ReplyParts.split(paragraph(1201)).isEmpty(),"no partial delivery on overflow");
        ok(ReplyParts.split(paragraph(50)).size()==1,"short text stays together");
    }
    public static void main(String[] args){
        onePlusTitles();firstCroppedThenNine();timedConversations();delayedFrames();lateThenBurst();fiveThenTwo();croppedGroup();twoStableRows();segmented();
        three();safety();merges();trial();direct();switchChats();launcher();reroute();uncertain();firstNotice();scrolling();recovery();reflow();rollback();longDraft();paragraphs();keyboard();cards();System.out.println("PASS: "+n+" multi-group and touch checks");
    }
}
