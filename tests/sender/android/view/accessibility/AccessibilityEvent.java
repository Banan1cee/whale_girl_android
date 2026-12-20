package android.view.accessibility;

public class AccessibilityEvent {
    public static final int TYPE_VIEW_ACCESSIBILITY_FOCUSED=32768;
    public String pkg="com.tencent.mm";
    public int type;
    public String getPackageName(){return pkg;}
    public int getEventType(){return type;}
    public long getEventTime(){return android.os.SystemClock.now;}
}
