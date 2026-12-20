package cn.whalegirl.mobile;
import static cn.whalegirl.mobile.FollowState.Action.*;
import java.util.*;

public final class LinkChecks {
    static int count;
    static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
        count++;
    }
    static void connectivity(){
        BridgeLink bind=new BridgeLink();
        check(!bind.due(false,false,0)&&bind.attempts==0,"never bind without permission");
        check(bind.due(true,false,1)&&bind.retryAt==1501,"permission alone is not a connection");
        check(!bind.due(true,false,10),"one request while service starts");
        check(bind.due(true,false,1501)&&bind.due(true,false,5501)&&bind.slow(),"backoff and manual fallback");
        check(bind.due(true,false,14501)&&!bind.retryAutomatically(),"stop autonomous burst");
        check(!bind.due(true,false,16500),"no busy poll after repeated failures");
        check(!bind.due(true,true,16600)&&bind.attempts==0,"bind callback resets retry state");
        check(bind.due(true,false,16700),"later disconnect requests a fresh bind");
        check(!bind.due(false,false,16800)&&!bind.slow(),"revocation resets");
        check(BridgeLink.waitAtHome(false,false,true,31),"Android 12 dashboard stays put before listener connection");
        check(BridgeLink.waitAtHome(false,false,true,35),"Android 15 dashboard");
        check(!BridgeLink.waitAtHome(false,true,true,31),"never navigate away from existing chat");
        check(!BridgeLink.waitAtHome(true,false,true,31),"manual check keeps its own route");
        check(!BridgeLink.waitAtHome(false,false,false,31),"no standby outside app");
        check(BridgeLink.waitLabel(true,false,false).equals("通知重连中"),"honest bind state");
        check(BridgeLink.waitLabel(true,true,false).equals("等待微信通知"),"ready only after callback");
        check(!BridgeLink.waitLabel(false,false,false).equals("等待微信通知"),"prompt for missing permission");
        BridgeLink.Panel panel=new BridgeLink.Panel();
        panel.reset(0);
        check(!panel.retry(true,false,180),"attachment grace");
        check(panel.retry(true,false,1900)&&!panel.retry(true,false,2100),"repair once, then wait");
        check(panel.retry(true,false,5700)&&!panel.retry(true,false,12000),"bounded attempts");
        check(!panel.retry(true,true,13000)&&panel.retry(true,false,16000),"recover another detachment");
        check(!panel.retry(false,false,40000),"respect explicit opt-out");
        check(!BridgeLink.PANEL_SETTING.equals("show"),"legacy close button does not disable all future sessions");
    }
    public static void main(String[] args){
        connectivity();
        FollowState s=new FollowState();
        check(s.update(true,false,true,true,0)==NONE,"off at startup");
        check(s.update(false,true,true,true,1)==NONE,"disabled");
        check(s.update(true,true,true,true,10)==NONE,"wait until ready");
        check(s.update(true,false,true,true,50)==NONE,"short switch");
        check(s.update(true,true,true,true,100)==NONE,"reset");
        check(s.update(true,true,true,true,449)==NONE,"wait");
        check(s.update(true,true,true,true,450)==START_APPROVED,"explicit approved start");
        check(s.update(true,true,true,true,600)==NONE,"no repeated start");
        s.acknowledge();
        check(s.update(true,true,true,true,1200)==NONE,"pause is sticky");
        check(s.update(true,false,true,true,1205)==STOP,"off tears down");
        check(s.update(true,false,true,true,1210)==NONE,"no duplicate off");
        check(s.update(true,true,false,true,1300)==NONE,"locked on");
        check(s.update(true,true,false,true,1800)==NONE,"still locked");
        check(s.update(true,true,true,false,2200)==NONE,"no selected group");
        check(s.update(true,true,true,true,2600)==START_APPROVED,"unlock with approval");
        check(s.update(false,true,true,true,2900)==STOP,"stop when unlinked");
        check(s.update(false,true,true,true,3900)==NONE,"disabled stays off");
        // A submitted call from an old explicit session may not re-appear after the reader restarts.
        GroupQueue q=new GroupQueue(GroupChecks.ALL);
        GroupQueue.Lane one=q.groups.get(GroupChecks.A.name);
        q.append(one,Arrays.asList(new GroupQueue.Bubble("@鲸鲸 晚上好","甲",true)),0,0);
        GroupQueue.Call call=q.issue(900).get(0);
        s.acknowledge();
        if(s.update(true,false,true,true,4300)==STOP)q.close();
        check(!q.finish(call,"过期消息",4500)&&!one.pending(),"no reply after off");
        check(s.update(true,true,true,true,4900)==NONE,"on again");
        check(s.update(true,true,true,true,5300)==START_APPROVED,"new edge with authorized scope");
        GroupChecks.Robot bot=new GroupChecks.Robot();
        GroupChecks.Screen page=bot.openReady();
        bot.stable(page.r);
        check(bot.fills==1&&bot.clicks==0,"fake editor prepared");
        if(s.update(true,false,true,true,5900)==STOP)bot.q.close();
        bot.show(page.r);
        check(bot.clicks==0,"reader off before click");
        check(FollowState.Action.values().length==3,"only authorized branch");
        List<ChatRule> privateOnly=Arrays.asList(GroupChecks.friend);
        String consent=FollowState.scope(privateOnly);
        check(!FollowState.authorized("",privateOnly),"never assume consent");
        check(FollowState.authorized(consent,privateOnly),"confirmed private");
        check(!FollowState.authorized(consent,Arrays.asList(GroupChecks.friend,GroupChecks.A)),"adding group invalidates");
        check(!FollowState.authorized(consent,Arrays.asList(new ChatRule(GroupChecks.friend.name,false,"",0,"",ChatRule.DEFAULT,""))),"new same-name card invalidates");
        check(!FollowState.authorized(consent,Collections.emptyList()),"no selection no send");
        s.reset();
        check(s.update(true,true,true,false,5000)==NONE&&s.update(true,true,true,false,6200)==NONE,"unapproved reader never starts");
        check(s.update(true,true,true,true,6500)==START_APPROVED,"direct on confirmed plan");
        check(s.update(true,false,true,true,6900)==STOP,"off cancels outbox");
        check(s.update(true,true,true,true,8000)==NONE&&s.update(true,true,true,true,8400)==START_APPROVED,"restart existing plan on next edge");
        System.out.println("PASS: "+count+" TalkBack link checks");
    }
}
