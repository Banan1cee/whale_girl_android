package cn.whalegirl.mobile;

import android.graphics.*;
import java.util.*;

/**
 * 只定位已选聊天的标题、输入区和最下方的气泡。连续模式的文字识别只使用确认后的左侧新气泡。
 * 横向位置与尺寸均按当前屏幕及已测到的区域计算。
 */
final class VisualCheck {
    final int w,h;
    final int[] image;
    final Rect field=new Rect(),send=new Rect(),bubble=new Rect(),heading=new Rect();
    int headerScore,bodyScore,buttonScore,marks;
    final Rect glyph=new Rect(),rightBubble=new Rect();
    final List<Rect> lines=new ArrayList<>();
    long incomingId,rightId;
    boolean rightLatest;

    boolean inputEmpty,left,last,landscape,fromNotification;
    String stats;

    VisualCheck(Bitmap frame,Store.Entry wanted) { this(frame,wanted,false); }
    VisualCheck(Bitmap frame,Store.Entry wanted,boolean follow) {this(frame,wanted,follow,false);}
    VisualCheck(Bitmap frame,Store.Entry wanted,boolean follow,boolean titleVerifiedInThisFrame) {
        w=frame.getWidth(); h=frame.getHeight(); image=new int[w*h];
        frame.getPixels(image,0,w,0,0,w,h);
        try {
            if (h<w*1.4 || w<480 || w>2000) {landscape=true;stats="orientation";return;}
            locateFooter();
            matchHeader(wanted);
            if (titleVerifiedInThisFrame && !heading.isEmpty()) headerScore=100;
            if (!field.isEmpty() && (!follow || headerScore>=85)) {
                if (follow) locateOutgoing();
                locateIncoming(follow?null:wanted);
                matchSend();
            }
            stats="head="+heading.toShortString()+" score="+headerScore+" input="+field.toShortString()+
                " empty="+inputEmpty+" marked="+(marks>0)+" bubble="+bubble.toShortString()+" left="+left+" latest="+last+
                " ink="+glyph.toShortString()+" text="+bodyScore+" button="+send.toShortString()+" label="+buttonScore;
        } finally { Arrays.fill(image,0); }
    }
    private int x(double ratio) { return (int)Math.round(w*ratio); }
    private int at(int x,int y) { return image[y*w+x]; }
    static int light(int color) { return (((color>>16)&255)*30 + ((color>>8)&255)*59 + (color&255)*11)/100; }
    private static int dist(int a,int b) {
        return Math.max(Math.abs((a&255)-(b&255)),Math.max(Math.abs(((a>>8)&255)-((b>>8)&255)),
                Math.abs(((a>>16)&255)-((b>>16)&255))));
    }
    private static boolean green(int c) {
        int g=(c>>8)&255,r=(c>>16)&255,b=c&255;
        return g>120 && g-r>65 && g-b>25;
    }
    private static boolean plain(int c) {
        int r=(c>>16)&255,g=(c>>8)&255,b=c&255;
        return Math.abs(r-g)<9 && Math.abs(b-g)<9 && (g>=238 || g>=30 && g<94);
    }
    private boolean barRow(int y) {
        // 使用文字左右未占用的边缘。多行长回复会盖住中间的白色背景。
        int c=at(x(.135),y);
        return plain(c) && dist(c,at(x(.014),y))>=6 && dist(c,at(x(.983),y))>=6 &&
                (dist(c,at(x(.712),y))<=6 || dist(c,at(x(.764),y))<=6 || dist(c,at(x(.70),y))<=6);
    }
    private void locateFooter() {
        for (int y=h-x(.028);y>h*.51;y--) {
            if (!barRow(y)) continue;
            int bottom=y+1;
            while (y>h*.46 && barRow(y)) y--;
            int top=y+1;
            if (bottom-top<x(.050) || bottom-top>x(.48)) continue;
            int mid=(top+bottom)/2;
            int line=Math.min(bottom-2,top+x(.013));
            int bg=at(x(.135),line),l=x(.135),r=l;
            while (l>0 && dist(at(l-1,line),bg)<=6) l--;
            while (r<w && dist(at(r,line),bg)<=6) r++;
            if (l<x(.066) || l>x(.17) || r<x(.60) || r>x(.91)) continue;
            int controls=bottom-Math.min(x(.05),(bottom-top)/2);
            if ((!inkOutside(0,l,controls) || !inkOutside(r,w,controls)) &&
                    (!inkOutside(0,l,mid) || !inkOutside(r,w,mid))) continue;
            field.set(l,top,r,bottom);
            marks=0;
            for (int yy=top+x(.009); yy<bottom-x(.009); yy++)
                for (int xx=l+x(.014);xx<r-x(.013);xx++) if (dist(bg,at(xx,yy))>72 && !green(at(xx,yy))) marks++;
            inputEmpty=marks<3;
            return;
        }
    }
    private boolean inkOutside(int from,int to,int cy) {
        int count=0;
        for (int y=Math.max(0,cy-x(.035));y<Math.min(h,cy+x(.035));y+=2) {
            int bg=at(from==0?0:w-1,y);
            for (int i=from;i<to;i+=2) if (dist(bg,at(i,y))>65 && ++count>x(.040)) return true;
        }
        return false;
    }
    private void matchHeader(Store.Entry item) {
        int l=x(.14),r=x(.86);
        int top=x(.065),bottom=x(.222);
        int bg=at(x(.30),bottom-x(.037));
        if (Math.abs(light(bg)-light(at(x(.68),bottom-x(.037))))>28) return;
        // 标题在导航区独占一行，必须完整可见。
        int best=0;
        for (int y=top;y<bottom;y++) {
            if (!lineInk(l,r,y,bg,6)) continue;
            int t=y;
            while (y<bottom && lineInk(l,r,y,bg,2)) y++;
            if (y-t<x(.016) || y-t>x(.075)) continue;
            Rect ink=bounds(new Rect(l,t,r,y),bg);
            if (ink.isEmpty() || ink.centerX()<x(.22) || ink.centerX()>x(.72)) continue;
            int score=item==null?0:match(ink,bg,item.chat,true);
            if (heading.isEmpty() || score>best) { heading.set(ink); best=score; }
        }
        headerScore=best;
    }
    private boolean lineInk(int l,int r,int y,int bg,int n) {
        for (int i=l;i<r;i++) if (dist(at(i,y),bg)>75 && --n<=0) return true;
        return false;
    }
    private boolean bubblePixel(int color,int background) {
        int v=light(color);
        return plain(color) && (v>=250 || v<=88) && dist(color,background)>10;
    }
    // 随气泡平移的短期标记，绝不写入回复箱或诊断信息。
    private long pattern(Rect rect,int bg) {
        long key=(long)rect.width()*131+rect.height();
        for (int y=rect.top+6;y<rect.bottom-6;y+=2)
            for (int xx=rect.left+6;xx<rect.right-6;xx+=2)
                key=key*31+(dist(at(xx,y),bg)>80?1:0);
        return key==0?1:key;
    }
    private boolean clearBelow(int bottom) {
        int changes=0,limit=field.top-x(.028);
        for (int yy=bottom+x(.004);yy<limit;yy+=2) {
            int color=at(x(.012),yy);
            for (int i=x(.026);i<x(.974);i+=3)
                if (dist(color,at(i,yy))>32 && ++changes>x(.065)) return false;
        }
        return true;
    }
    private void locateOutgoing() {
        // 以最近一条右侧的绿色文字气泡为界。旧聊天、自己发的话都不能触发。
        for (double ratio:new double[]{.821,.814,.828,.804}) {
            int column=x(ratio);
            for (int y=field.top-x(.023);y>x(.222);y--) {
                int c=at(column,y);
                if (!green(c)) continue;
                int b=y+1;
                while (y>x(.20) && dist(c,at(column,y))<10) y--;
                int t=y+1;
                if (b-t<x(.07) || b-t>x(.94)) continue;
                int row=t+x(.013),l=column,r=column;
                while (l>0 && dist(at(l-1,row),c)<=9) l--;
                while (r<w && dist(at(r,row),c)<=9) r++;
                if (r<x(.80) || r>x(.868) || l<x(.13) || r-l<x(.065)) continue;
                if (b>rightBubble.bottom) {
                    rightBubble.set(l,t,r,b);
                    rightId=pattern(rightBubble,c);
                    rightLatest=clearBelow(b);
                }
                break;
            }
        }
    }
    private void splitLines(Rect text,int bg) {
        if (text.isEmpty()) return;
        int start=-1,end=0;
        for (int y=text.top;y<text.bottom;y++) {
            if (lineInk(text.left,text.right,y,bg,1)) {
                if (start<0) start=y;
                end=y+1;
            }
            if (start>=0 && (y-end>x(.010) || y==text.bottom-1)) {
                Rect part=bounds(new Rect(text.left,start,text.right,end),bg);
                if (part.height()<x(.018) || part.height()>x(.075) || lines.size()>=5) {
                    lines.clear(); return;
                }
                lines.add(part);start=-1;
            }
        }
    }
    boolean canRead() {
        return headerScore>=85 && !field.isEmpty() && left && last && !lines.isEmpty() && incomingId!=0;
    }
    boolean sameIncoming(long expected) { return expected!=0 && canRead() && incomingId==expected; }
    private void locateIncoming(Store.Entry item) {
        // 最新一行必须是左侧普通文字气泡。行内底色需与背景有可测的差异。
        int floor=field.top-x(.024);
        for (int y=floor;y>x(.226);y--) {
            int base=at(x(.008),y),c=at(x(.185),y);
            if (!bubblePixel(c,base)) continue;
            int b=y+1;
            while (y>x(.20) && dist(c,at(x(.185),y))<=9) y--;
            int t=y+1;
            if (b-t<x(.071) || b-t>x(.44)) continue;
            int line=t+x(.012),l=x(.185),r=l;
            while (l>0 && dist(c,at(l-1,line))<7) l--;
            while (r<w && dist(c,at(r,line))<7) r++;
            if (l<x(.14) || l>x(.20) || r>x(.86) || r-l<x(.072)) continue;
            bubble.set(l,t,r,b);
            left=true;
            // 气泡下方若仍有图像、文字、其他气泡等，不把较早一行当作最新来信。
            if (!clearBelow(b)) return;
            last=true;
            Rect body=bounds(new Rect(l+x(.007),t+x(.007),r-x(.007),b-x(.007)),c);
            if (!body.isEmpty()) {
                glyph.set(body); incomingId=pattern(bubble,c); splitLines(body,c);
            }
            if (item!=null && !body.isEmpty()) {
                String text=ChatMatch.body(item.input,item.group);
                if (item.group) text=text.replaceFirst("^[^:：\\n]{1,48}[:：]\\s*","");
                bodyScore=match(body,c,text,false);
            }
            return;
        }
    }
    private void matchSend() {
        // 只识别输入框同行右侧独立的绿色发送按钮，文字必须能核对。
        for (int y=Math.max(field.top,field.bottom-x(.125));y<Math.min(h,field.bottom);y++) {
            int r=x(.98); while (r>x(.80) && !green(at(r,y))) r--;
            if (r<x(.88)) continue;
            int l=r;
            while (l>x(.67) && green(at(l-1,y))) l--;
            if (r-l<x(.115) || r-l>x(.26) || l<field.right) continue;
            int column=l+x(.016),t=y,b=y;
            while (t>0 && green(at(column,t-1))) t--;
            while (b<h && green(at(column,b))) b++;
            if (b-t<x(.052) || b-t>x(.135)) continue;
            int bg=at(column,(b+t)/2);
            Rect letters=bounds(new Rect(l+x(.01),t+x(.007),r-x(.01),b-x(.007)),bg);
            if (letters.isEmpty()) continue;
            send.set(l,t,r+1,b);
            buttonScore=Math.max(match(letters,bg,"发送",true),match(letters,bg,"Send",true));
            return;
        }
    }
    private Rect bounds(Rect area,int bg) {
        int l=area.right,t=area.bottom,r=area.left,b=area.top;
        for (int y=area.top;y<area.bottom;y++) for (int xx=area.left;xx<area.right;xx++)
            if (dist(at(xx,y),bg)>78) {
                l=Math.min(l,xx); t=Math.min(t,y); r=Math.max(r,xx+1); b=Math.max(b,y+1);
            }
        return new Rect(l,t,r,b);
    }

    // 按实际笔画边界对齐本机字体，仅验证已知的一行文字。每个局部区域也要通过。
    private int match(Rect ink,int bg,String expected,boolean bold) {
        if (expected==null || expected.isEmpty() || expected.length()>42 || expected.contains("\n") ||
                ink.width()<2 || ink.height()<3 || ink.height()>x(.09)) return 0;
        int best=0;
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        p.setColor(Color.WHITE);
        for (int font=0;font<(bold?3:2);font++) {
            p.setTypeface(font==0?Typeface.DEFAULT:font==1?Typeface.create("sans-serif-medium",Typeface.NORMAL):Typeface.DEFAULT_BOLD);
            p.setTextSize(60);
            Rect rect=new Rect();
            p.getTextBounds(expected,0,expected.length(),rect);
            if (rect.isEmpty()) continue;
            float scale=ink.height()/(float)rect.height();
            if (Math.abs(ink.width()-rect.width()*scale)>Math.max(ink.width()*.17,7)) continue;
            for (int i=-2;i<=2;i++) {
                int size=Math.round(60*scale)+i;
                if (size<12 || size>160) continue;
                p.setTextSize(size);
                p.getTextBounds(expected,0,expected.length(),rect);
                if (rect.isEmpty() || rect.width()>w*1.1) continue;
                int width=rect.width()+12,height=rect.height()+12;
                Bitmap sample=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
                new Canvas(sample).drawText(expected,6-rect.left,6-rect.top,p);
                int[] pixels=new int[width*height];
                sample.getPixels(pixels,0,width,0,0,width,height); sample.recycle();
                int l=width,r=0,t=height,b=0;
                for (int y=0;y<height;y++) for (int xx=0;xx<width;xx++) if ((pixels[y*width+xx]>>>24)>96) {
                    l=Math.min(l,xx);r=Math.max(r,xx+1);t=Math.min(t,y);b=Math.max(b,y+1);
                }
                if (r<=l || b<=t || Math.abs((r-l)*ink.height()/(float)(b-t)-ink.width())>Math.max(ink.width()*.095,5)) continue;
                int same=0,total=0,worst=100;
                int segment=Math.max(10,ink.height());
                for (int k=0;k<ink.width();k+=segment) {
                    int common=0,occupied=0;
                    for (int y=0;y<ink.height();y++) for (int xx=k;xx<Math.min(ink.width(),k+segment);xx++) {
                        boolean a=dist(at(ink.left+xx,ink.top+y),bg)>78;
                        int sx=l+(2*xx+1)*(r-l)/(2*ink.width()),sy=t+(2*y+1)*(b-t)/(2*ink.height());
                        boolean ref=(pixels[sy*width+sx]>>>24)>96;
                        if (a) occupied++;
                        if (ref) occupied++;
                        if (a && ref) common+=2;
                    }
                    if (occupied>segment*2) worst=Math.min(worst,100*common/occupied);
                    total+=occupied; same+=common;
                }
                if (total>0) best=Math.max(best,Math.min(100*same/total,worst+12));
                Arrays.fill(pixels,0);
            }
        }
        return best;
    }
    boolean verified() { return headerScore>=85 && (bodyScore>=82 || fromNotification) && last && left && !field.isEmpty(); }
    boolean canClick() { return verified() && !inputEmpty && buttonScore>=82 && !send.isEmpty(); }

    String reason() {
        if (landscape) return "请竖屏打开普通微信聊天页";
        if (field.isEmpty()) return "未定位微信文字输入区域";
        if (headerScore<85) return "未核对到完整的会话标题";
        if (!last || !left || bodyScore<82) return "未核对到最新的单行文字来信";
        if (!inputEmpty && buttonScore<82) return "未核对到微信发送按钮";
        return "已核实标题与最新来信";
    }
}
