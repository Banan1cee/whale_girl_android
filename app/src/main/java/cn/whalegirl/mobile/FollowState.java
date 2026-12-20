package cn.whalegirl.mobile;

/** A reader edge may start only the exact plan approved on this phone. */
final class FollowState {
    static final int MAX_CHATS=5;
    enum Action { NONE, START_APPROVED, STOP }
    private boolean running;
    private long since=-1;
    Action update(boolean enabled,boolean talkBack,boolean unlocked,boolean approved,long now){
        if(!enabled||!talkBack){
            since=-1;
            if(!running)return Action.NONE;
            running=false;return Action.STOP;
        }
        if(running)return Action.NONE;
        if(since<0)since=now;
        if(!unlocked||!approved||now-since<350)return Action.NONE;
        running=true;return Action.START_APPROVED;
    }
    static String scope(java.util.Collection<ChatRule> rules){
        if(rules.isEmpty()||rules.size()>MAX_CHATS)return "";
        java.util.TreeSet<String> ids=new java.util.TreeSet<>();
        for(ChatRule r:rules){
            if(r.mode==ChatRule.OFF||!ids.add((r.group?"g":"p")+r.token))return "";
        }
        return String.join("/",ids);
    }
    static boolean authorized(String saved,java.util.Collection<ChatRule> selected){
        return !saved.isEmpty()&&saved.equals(scope(selected));
    }
    void acknowledge(){running=true;}
    void reset(){running=false;since=-1;}
}
