package android.view.accessibility;

import android.graphics.Rect;
import android.os.Bundle;
import java.util.*;
public class AccessibilityNodeInfo {
    public static final int ACTION_SET_TEXT=1,ACTION_CLICK=2;
    public static final String ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE="value";
    public final Rect bounds=new Rect();
    public String type,name,pkg="com.tencent.mm";
    public int acts,window=7;
    public boolean clickable,enabled=true,visible=true;
    public List<AccessibilityNodeInfo> children=new ArrayList<>();
    public AccessibilityNodeInfo parent;
    public AccessibilityNodeInfo(String type,String name,int l,int t,int r,int b) {
        this.type=type; this.name=name;
        bounds.left=l; bounds.top=t; bounds.right=r; bounds.bottom=b;
    }
    public AccessibilityNodeInfo add(AccessibilityNodeInfo child) { children.add(child); child.parent=this; return child; }
    public boolean refresh(){return true;}
    public String getPackageName(){return pkg;}
    public int getWindowId(){return window;}
    public void getBoundsInScreen(Rect b){b.set(bounds);}
    public String getText(){return name;}
    public String pane="",containerTitle="";
    public boolean focused;
    public boolean isFocused(){return focused;}
    public String getContainerTitle(){return containerTitle;}
    public String getPaneTitle(){return pane;}
    public String viewId="";
    public String getViewIdResourceName(){return viewId;}
    public Map<String,List<AccessibilityNodeInfo>> views=new HashMap<>();
    public List<AccessibilityNodeInfo> findAccessibilityNodeInfosByViewId(String id){
        return views.getOrDefault(id,Collections.emptyList());
    }
    public List<AccessibilityNodeInfo> hits=new ArrayList<>();
    public List<AccessibilityNodeInfo> findAccessibilityNodeInfosByText(String query){
        List<AccessibilityNodeInfo> found=new ArrayList<>();
        for(AccessibilityNodeInfo n:hits)if(n.name.contains(query)||n.description.contains(query))found.add(n);
        return found;
    }
    public String getStateDescription(){return null;}
    public String description="";
    public String getContentDescription(){return description;}
    public static class AccessibilityAction {
        public static final AccessibilityAction ACTION_SCROLL_BACKWARD=new AccessibilityAction();
        public static final AccessibilityAction ACTION_SCROLL_FORWARD=new AccessibilityAction();
        public static final AccessibilityAction ACTION_SET_TEXT=new AccessibilityAction();
    }
    public boolean forward,backward;
    public List<AccessibilityAction> getActionList(){if(forward)return Arrays.asList(AccessibilityAction.ACTION_SCROLL_FORWARD);
        if(backward)return Arrays.asList(AccessibilityAction.ACTION_SCROLL_BACKWARD);return isEditable()?Arrays.asList(AccessibilityAction.ACTION_SET_TEXT):Collections.emptyList();}
    public String getClassName(){return type;}
    public boolean isEditable(){return type.equals("EditText");}
    public boolean isEnabled(){return enabled;}
    public boolean isShowingHintText(){return false;}
    public boolean isVisibleToUser(){return visible;}
    public boolean isClickable(){return clickable;}
    public boolean password,sensitive;
    public boolean isPassword(){return password;}
    public boolean isAccessibilityDataSensitive(){return sensitive;}
    public boolean isScrollable(){return forward||backward;}
    public Object getCollectionInfo(){return null;}
    public AccessibilityNodeInfo getParent(){return parent;}
    public AccessibilityNodeInfo getChild(int i){return children.get(i);}
    public int getChildCount(){return children.size();}
    public boolean performAction(int action,Bundle args) {
        if (action!=ACTION_SET_TEXT || !isEditable()) throw new AssertionError("bad write");
        name=args.text; acts++; return true;
    }
    public boolean performAction(int action) {
        if (action!=ACTION_CLICK || !clickable) throw new AssertionError("bad click");
        acts++; return true;
    }
}
