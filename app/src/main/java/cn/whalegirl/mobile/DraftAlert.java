package cn.whalegirl.mobile;

import android.app.*;
import android.content.*;

final class DraftAlert {
    static final String ACTION="cn.whalegirl.mobile.OPEN_INBOX";
    private static final String CHANNEL="drafts";
    private static final int ID=101;

    static boolean enabled(Context c) {
        return c.getSharedPreferences("whale",Context.MODE_PRIVATE).getBoolean("alerts",false);
    }
    static void enable(Context c,boolean on) {
        c.getSharedPreferences("whale",Context.MODE_PRIVATE).edit().putBoolean("alerts",on).apply();
        if (!on) cancel(c);
    }
    static void cancel(Context c) { c.getSystemService(NotificationManager.class).cancel(ID); }
    static void show(Context c) {
        if (!enabled(c)) return;
        NotificationManager mgr=c.getSystemService(NotificationManager.class);
        if (!mgr.areNotificationsEnabled()) return;
        try {
            mgr.createNotificationChannel(new NotificationChannel(CHANNEL,"待处理草稿",NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent inbox=PendingIntent.getActivity(c,ID,new Intent(c,MainActivity.class).setAction(ACTION)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            mgr.notify(ID,new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_box)
                .setContentTitle("鲸鲸写好了新草稿").setContentText("点此打开回复箱")
                .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(inbox).setAutoCancel(true)
                .setTimeoutAfter(120_000L).build());
        } catch (SecurityException ignored) { /* 系统权限可在生成草稿时被撤回。 */ }
    }
}
