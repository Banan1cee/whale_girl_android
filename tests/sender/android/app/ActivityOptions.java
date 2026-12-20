package android.app;

import android.os.Bundle;
public class ActivityOptions {
    public static final int MODE_BACKGROUND_ACTIVITY_START_ALLOWED=1;
    public static ActivityOptions makeBasic(){return new ActivityOptions();}
    public void setPendingIntentBackgroundActivityStartMode(int n){}
    public Bundle toBundle(){return new Bundle();}
}
