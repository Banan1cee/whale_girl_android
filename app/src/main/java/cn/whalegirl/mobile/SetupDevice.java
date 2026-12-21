package cn.whalegirl.mobile;

import android.content.*;
import android.provider.Settings;
import android.util.DisplayMetrics;

final class SetupDevice {
    static boolean senderSwitch(Context c){
        try{
            String ids=Settings.Secure.getString(c.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if(ids==null)return ChatSender.connected();
            ComponentName sender=new ComponentName(c,ChatSender.class);
            for(String id:ids.split(":"))if(sender.equals(ComponentName.unflattenFromString(id)))return true;
            return false;
        }catch(RuntimeException unavailable){return ChatSender.connected();}
    }
    static SetupPlan read(Context c){
        DisplayMetrics m=c.getResources().getDisplayMetrics();
        boolean wechat=false,reader=false;
        try{wechat=c.getPackageManager().getLaunchIntentForPackage(Policy.WECHAT)!=null;}
        catch(RuntimeException ignored){}
        try{reader=GroupDesk.on(c)||GroupDesk.hasReader(c);}
        catch(RuntimeException ignored){}
        Store.Config cfg=Store.get(c).config;
        return new SetupPlan(wechat,m.heightPixels>m.widthPixels,reader,WeChatListener.granted(c),
            WeChatListener.connected(),ChatSender.connected()&&senderSwitch(c),
            !cfg.sealed.isEmpty()&&!cfg.model.isEmpty(),TalkBackLink.selected(c).size(),TalkBackLink.approved(c));
    }
}
