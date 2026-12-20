package android.view.accessibility;

public class AccessibilityWindowInfo {
    public static final int TYPE_APPLICATION=1;
    public int getType(){return TYPE_APPLICATION;}
    public String getTitle(){return "";}
    public int getId(){return 7;}
    public boolean isActive(){return true;}
    public boolean isFocused(){return true;}
    public AccessibilityNodeInfo getRoot(){return null;}
}
