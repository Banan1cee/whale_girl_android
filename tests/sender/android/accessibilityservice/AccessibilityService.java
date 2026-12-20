package android.accessibilityservice;

import android.view.accessibility.*;
import android.content.*;
import java.io.*;
public class AccessibilityService {
    public AccessibilityNodeInfo root;
    public java.util.List<AccessibilityWindowInfo> getWindows() { return java.util.Collections.singletonList(new AccessibilityWindowInfo(){ @Override public AccessibilityNodeInfo getRoot(){return root;} }); }
    public void onServiceConnected(){}
    public void onInterrupt(){}
    public boolean onUnbind(Intent in){return true;}
    public void onDestroy(){}
    public void onAccessibilityEvent(AccessibilityEvent event){}
    protected void dump(FileDescriptor fd,PrintWriter out,String[] args){}
    public AccessibilityNodeInfo getRootInActiveWindow(){return root;}
    public <T> T getSystemService(Class<T> type) {
        try { return type.getConstructor().newInstance(); }
        catch(Exception e) { throw new AssertionError(e); }
    }
}
