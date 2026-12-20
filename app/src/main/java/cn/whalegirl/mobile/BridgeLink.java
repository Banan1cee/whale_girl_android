package cn.whalegirl.mobile;

/** Reconnection policy for an already granted NotificationListenerService.
 * Requests do not imply success. Only the system connection callback does. */
final class BridgeLink {
    static final String PANEL_SETTING="showPanelOnStartV2";
    private static final int[] DELAYS={1500,4000,9000,30000};
    int attempts;
    long retryAt=-1;
    void reset(){attempts=0;retryAt=-1;}
    boolean due(boolean granted,boolean connected,long now){
        if(!granted||connected){reset();return false;}
        if(retryAt>now)return false;
        retryAt=now+DELAYS[Math.min(attempts,DELAYS.length-1)];
        attempts++;
        return true;
    }
    boolean slow(){return attempts>=3;}
    boolean retryAutomatically(){return attempts<DELAYS.length;}
    static boolean waitAtHome(boolean readOnly,boolean inWechat,boolean atHome,int sdk){
        // Falling back to LauncherUI on a cold bind loses the title and can also
        // suppress the notification that should have opened the right chat.
        return !inWechat&&!readOnly&&atHome&&sdk>=31;
    }
    static String waitLabel(boolean permission,boolean connected,boolean slow){
        if(!permission)return "请开通知使用权";
        if(connected)return "等待微信通知";
        return slow?"通知未连·看面板":"通知重连中";
    }
    static final class Panel{
        long checkAfter;
        int retries;
        void reset(long now){retries=0;checkAfter=now+1800;}
        boolean retry(boolean enabled,boolean attached,long now){
            if(!enabled||attached){reset(now);return false;}
            if(now<checkAfter||retries>=2)return false;
            retries++;
            checkAfter=now+3500;
            return true;
        }
    }
}
