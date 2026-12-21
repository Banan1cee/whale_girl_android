package cn.whalegirl.mobile;

/** Live prerequisites drive both the wizard and the status page. No cached permission flags. */
final class SetupPlan {
    static final int DEVICE=0, MODEL=1, CHATS=2, REVIEW=3, DONE=4;
    final boolean wechat,portrait,reader,grant,listener,access,model,approved;
    final int count;
    SetupPlan(boolean wechat,boolean portrait,boolean reader,boolean grant,boolean listener,
              boolean access,boolean model,int count,boolean approved){
        this.wechat=wechat;this.portrait=portrait;this.reader=reader;this.grant=grant;
        this.listener=listener;this.access=access;this.model=model;
        this.count=count;this.approved=approved;
    }
    // Only migrate pre-wizard settings. New users also save a key and cards midway through setup.
    static boolean keepHome(boolean hasStage,boolean hasKey,boolean hasCards,boolean customRoles){
        return !hasStage&&(hasKey||hasCards||customRoles);
    }
    boolean notifications(){return grant&&listener;}
    int readyCount(){return (notifications()?1:0)+(access?1:0)+(reader?1:0);}
    boolean setupReady(){return readyCount()==3;}
    boolean environment(){return setupReady()&&wechat&&portrait;}
    int route(int requested){
        return requested>DEVICE&&requested<DONE&&!setupReady()?DEVICE:requested;
    }
    boolean selected(){return count>0&&count<=5;}
    boolean canReview(){return environment()&&model&&selected();}
    boolean mayFinish(){return setupReady()&&model&&selected();}
    boolean needsCheck(boolean passed,boolean finished){
        return !finished&&!approved&&(!passed||!setupReady());
    }
    int afterDevice(){
        if(!setupReady())return DEVICE;
        if(!model)return MODEL;
        if(!selected())return CHATS;
        return approved?DONE:REVIEW;
    }
    enum Hint { MISSING, CONFIRM, QUIET, RESTART, READY }
    Hint shortcutHint(boolean talkBack,boolean quiet){
        if(!canReview())return Hint.MISSING;
        if(!approved)return Hint.CONFIRM;
        if(quiet)return Hint.QUIET;
        return talkBack?Hint.RESTART:Hint.READY;
    }
    boolean offerShortcut(boolean finished,boolean seen,boolean restored,boolean busy,boolean home){
        return home&&!busy&&(restored||finished&&!seen&&model&&selected());
    }
    String issue(){
        if(!reader)return "未识别到 Google TalkBack";
        if(!grant)return "需要通知使用权";
        if(!listener)return "通知已授权，等待连接";
        if(!access)return "连接鲸鲸的无障碍服务";
        if(!wechat)return "没有找到可打开的微信";
        if(!portrait)return "请切到竖屏单栏";
        if(!model)return "连接你的 AI";
        if(!selected())return "选择回复对象";
        if(!approved)return "确认自动回复范围";
        return "已准备就绪";
    }
}
