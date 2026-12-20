package cn.whalegirl.mobile;

import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import java.util.regex.Pattern;
import java.text.Normalizer;

/** One local, time-limited diagnostic. Only the agreed test patterns can survive a sample.
 * No notification, IME, clipboard, screenshot, model or send path. */
final class ChatReadTest {
    static final long LIMIT=180_000;
    private static final String[] PROBES={
        "蓝鲸361","蓝鲸472","蓝鲸583","蓝鲸694","蓝鲸705","蓝鲸816","蓝鲸927","蓝鲸038",
        "蓝鲸731","蓝鲸842","蓝鲸953","蓝鲸164"
    };
    final long deadline=SystemClock.elapsedRealtime()+LIMIT;
    final int revision;
    boolean active=true;
    int samples, chatFrames, listFrames, peak, errors, events, focuses, editors;
    int seen, newlySeen, preview, one, two, current, delayed;
    long firstMs=-1, lastMs=-1;
    private int initialWindow=-1;
    private boolean baseline;
    ChatReadTest(int rev) { revision=rev; }
    int any, inBody, onLeft, fullMatch, inRow, original, shapeCount, partial, rejected, unlabelled, labels;
    private static final Pattern GAP=Pattern.compile("[\\p{Z}\\p{Cf}\\s]");
    private static final Pattern FORM=Pattern.compile("^蓝鲸[0-9]{3}$");
    private static String normalize(CharSequence value) {
        if(value==null || value.length()<5 || value.length()>256)return "";
        String s=value.toString();
        if(!s.contains("鲸"))return "";
        s=GAP.matcher(Normalizer.normalize(s,Normalizer.Form.NFKC)).replaceAll("");
        if(s.length()==7 && ("「」『』“”\"\"").contains(s.substring(0,1)+s.substring(6)))s=s.substring(1,6);
        return s;
    }
    private static int contains(String a,String b,String c){
        if(a.isEmpty()&&b.isEmpty()&&c.isEmpty())return 0;
        int m=0;
        for(int i=0;i<PROBES.length;i++)if(a.contains(PROBES[i])||b.contains(PROBES[i])||c.contains(PROBES[i]))m|=1<<i;
        return m;
    }
    private static int marker(CharSequence raw) {
        if(raw==null || raw.length()<5 || raw.length()>15)return 0;
        String t=raw.toString().trim();
        for(int i=0;i<PROBES.length;i++) if (PROBES[i].equals(t)) return 1<<i;
        return 0;
    }
    private static int badge(CharSequence raw, boolean small) {
        if(raw==null || raw.length()>35)return 0;
        String s=raw.toString().trim();
        if(small && ("1".equals(s)||"2".equals(s)))return "1".equals(s)?1:2;
        if(!s.contains("未读")&&!s.contains("新消息"))return 0;
        if(s.matches(".*(?<![0-9])1\\s*[条个]\\s*(未读|新消息).*"))return 1;
        if(s.matches(".*(?<![0-9])2\\s*[条个]\\s*(未读|新消息).*"))return 2;
        return 0;
    }
    private static class Row { int marker, left, badge; }
    private static class Snapshot {
        final Rect screen=new Rect();
        final ArrayList<Row> rows=new ArrayList<>();
        final int window;
        int visible, count, input, lists;
        int any, mid, left, exact, inRow, original, forms, labels;
        boolean partial;
        Snapshot(AccessibilityNodeInfo root) {
            window=root.getWindowId();
            root.getBoundsInScreen(screen);
            if(screen.width()>0 && screen.height()>screen.width()) walk(root,0,null);
        }
        private void walk(AccessibilityNodeInfo n,int depth,Row row) {
            if(n==null||depth>50||count>=800){partial=true;return;}
            count++;
            if(n.getWindowId()!=window||!Policy.WECHAT.equals(String.valueOf(n.getPackageName()))
                    ||n.isPassword()||(Build.VERSION.SDK_INT>=34&&n.isAccessibilityDataSensitive()))return;
            Rect r=new Rect(); n.getBoundsInScreen(r);
            boolean shown=n.isVisibleToUser() && Rect.intersects(r,screen);
            String type=String.valueOf(n.getClassName());
            if(shown)visible++;
            if(n.isEditable()||type.endsWith("EditText")){
                if(shown)input++;
                return;
            }
            int w=screen.width(), h=screen.height();
            boolean list=shown && row==null && r.width()>=w*.70 && r.height()>h*.25 &&
                    (type.endsWith("ListView")||type.endsWith("RecyclerView")||n.getCollectionInfo()!=null
                        ||(n.isScrollable()&&!type.endsWith("ViewPager")));
            if(list)lists++;
            if(shown){
                CharSequence a=n.getText(),b=n.getContentDescription();
                CharSequence c=Build.VERSION.SDK_INT>=30?n.getStateDescription():null;
                if((a!=null&&a.length()>0)||(b!=null&&b.length()>0))labels++;
                String ta=normalize(a),tb=normalize(b),tc=normalize(c);
                int m=marker(ta)|marker(tb);
                int all=contains(ta,tb,tc);
                any|=all;
                exact|=m;
                original|=marker(a)|marker(b);
                if(FORM.matcher(ta).matches()||FORM.matcher(tb).matches())forms++;
                if(r.centerY()>screen.top+h*.07 && r.centerY()<screen.top+h*.93){
                    mid|=all;
                    boolean incoming=ChatMatch.incoming(w,r.left-screen.left,r.right-screen.left);
                    if(incoming)left|=all;
                    if(row!=null) {
                        inRow|=all;
                        row.marker|=m;
                        if(incoming)row.left|=m;
                        boolean small=r.width()>0&&r.width()<w/6&&r.height()>0&&r.height()<h/15&&r.centerX()<screen.left+w/3;
                        row.badge|=badge(a,small)|badge(b,small);
                    }
                }
            }
            int children=n.getChildCount();
            if(children>200){partial=true;return;}
            for(int i=0;i<children;i++) {
                Row next=row;
                if(list){next=new Row();rows.add(next);}
                walk(n.getChild(i),depth+1,next);
            }
        }
    }
    void accept(AccessibilityNodeInfo root,long eventUptime) {
        if(!active || SystemClock.elapsedRealtime()>=deadline || root==null)return;
        Snapshot s=new Snapshot(root);
        samples++;current=0;
        peak=Math.max(peak,s.visible);
        editors=Math.max(editors,s.input);
        any|=s.any;inBody|=s.mid;onLeft|=s.left;fullMatch|=s.exact;inRow|=s.inRow;original|=s.original;
        shapeCount=Math.max(shapeCount,s.forms);labels=Math.max(labels,s.labels);
        if(s.labels==0)unlabelled++;
        if(s.partial){partial++;return;}
        if(s.lists!=1){rejected++;return;}
        if(s.input==1) {
            chatFrames++;
            for(Row row:s.rows)current|=row.left;
            // Seen is a set of distinct test strings, never an unread count. Reappearing history
            // cannot re-add a marker. Only time the first appearance in the same chat window.
            if(!baseline && s.visible>0){
                baseline=true;initialWindow=s.window;
            } else if(baseline&&s.window==initialWindow){
                int addition=current&~seen;
                newlySeen|=addition;
                if(addition!=0 && eventUptime>0){
                    long elapsed=SystemClock.uptimeMillis()-eventUptime;
                    if(elapsed>=0 && elapsed<10000){
                        if(firstMs<0)firstMs=elapsed;
                        lastMs=elapsed; delayed++;
                    }
                }
            }
            seen|=current;
        }else if(s.input==0){
            listFrames++;
            for(Row row:s.rows){
                preview|=row.marker;
                if(row.badge==1)one|=row.marker;
                if(row.badge==2)two|=row.marker;
            }
        }
    }
    private static int size(int bits){return Integer.bitCount(bits);}
    String display(){
        String status=active?"只读检测中":"只读检测已结束";
        if(samples==0)return status+" · 尚未读到微信窗口";
        if(peak==0)return status+" · 未读到可见控件。可在专用测试机手动开启 TalkBack 后重新测试。";
        String text=status+" · 左侧测试文字 "+size(seen)+" 种，首帧后首次出现 "+size(newlySeen)+" 种";
        if((any&~(seen|preview))!=0)text+="\n另有 "+size(any&~(seen|preview))+" 种测试词，尚未核实位置或整句。";
        if(lastMs>=0)text+="\n最近一次界面事件到读到测试文字 "+lastMs+" 毫秒";
        if(listFrames>0)text+="\n列表测试预览 "+size(preview)+" 种 · 同行角标 1 "+(one==0?"未见":"可见")+" / 2 "+(two==0?"未见":"可见");
        return text;
    }
    String stats(){
        return "active="+active+" frames="+samples+"/"+chatFrames+"/"+listFrames+" visible="+peak+
                " editor="+editors+" markers="+seen+" after="+newlySeen+" current="+current+
                " preview="+preview+" badge="+one+"/"+two+" events="+events+" focus="+focuses+
                " stages="+any+"/"+inBody+"/"+onLeft+"/"+inRow+"/"+fullMatch+"/"+original+
                " forms="+shapeCount+" labels="+labels+" filters="+partial+"/"+rejected+"/"+unlabelled+
                " timing="+delayed+"/"+firstMs+"/"+lastMs+" errors="+errors;
    }
}
