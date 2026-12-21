package cn.whalegirl.mobile;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import static android.view.ViewGroup.LayoutParams.*;

abstract class Ui extends Activity {
    static final int BG=0xfff2f6fb, WHITE=0xffffffff, INK=0xff16283f, SUB=0xff516680,
        BLUE=0xff184f87, LIGHT=0xffedf4fb, LINE=0xffdbe5ef, GREEN=0xff17695e, RED=0xffa03339,
        NAVY=0xff101e32, SECONDARY=0xff254463, OUTLINE=0xffcbdbe9, PALE=0xffd0e3f7;
    HorizontalScrollView rail;
    TextView topAction;
    LinearLayout guideBar;
    abstract void showGuide();
    private TextView guideButton(boolean dark) {
        TextView t=button(dark?"教程":"使用教程",false,v->showGuide());
        t.setContentDescription("打开鲸鲸使用教程");
        t.setMinHeight(dp(48));
        t.setPadding(dp(12),dp(8),dp(12),dp(8));
        if(dark){
            t.setTextColor(WHITE);
            t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44ffffff),
                    border(0xff224b74,10,0xff587999),shape(WHITE,10)));
        }
        return t;
    }
    LinearLayout root, page, nav;
    ScrollView scroll;

    int dp(int n) { return Math.round(getResources().getDisplayMetrics().density*n); }
    LinearLayout.LayoutParams lp(int w,int h) { return new LinearLayout.LayoutParams(w,h); }
    void append(ViewGroup parent, View child, int gap) {
        LinearLayout.LayoutParams p=lp(MATCH_PARENT,WRAP_CONTENT);
        p.topMargin=dp(gap);
        parent.addView(child,p);
    }
    void grow(LinearLayout row, View child) { row.addView(child,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1)); }
    LinearLayout stack(boolean horizontal) {
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (horizontal) box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }
    GradientDrawable shape(int color, int round) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(round)); return g;
    }
    GradientDrawable border(int color,int round,int edge) {
        GradientDrawable g=shape(color,round);g.setStroke(dp(1),edge);return g;
    }
    void rule(LinearLayout parent,int gap,int color){
        View divider=new View(this);divider.setBackgroundColor(color);
        LinearLayout.LayoutParams p=lp(-1,dp(1));p.topMargin=dp(gap);parent.addView(divider,p);
    }
    TextView notice(LinearLayout parent,String text,boolean error,int gap){
        TextView t=line(parent,text,14,error?0xff783923:0xff214b46,false,gap);
        t.setPadding(dp(13),dp(10),dp(13),dp(10));
        t.setBackground(border(error?0xfffff3ec:0xffe9f4f1,10,error?0xfff3d5c5:0xffc5e2db));
        return t;
    }
    void press(View view,int color,int radius, View.OnClickListener click) {
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x223058ae),color==WHITE?border(color,radius,radius==10?OUTLINE:LINE):shape(color,radius),shape(WHITE,radius)));
        view.setOnClickListener(click);
        view.setFocusable(true);
    }
    LinearLayout card(int gap) {
        LinearLayout card=stack(false);
        card.setBackground(border(WHITE,18,LINE));
        card.setPadding(dp(18),dp(18),dp(18),dp(18));
        append(page,card,gap);
        return card;
    }
    TextView label(String text,int size,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(text); t.setTextColor(color); t.setTextSize(size);
        if (bold) t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        t.setIncludeFontPadding(false);t.setLineSpacing(dp(3),1);
        return t;
    }
    TextView line(LinearLayout parent,String text,int size,int color,boolean bold,int gap) {
        TextView t=label(text,size,color,bold); append(parent,t,gap); return t;
    }
    TextView hint(LinearLayout parent,String text) { return line(parent,text,13,SUB,false,6); }
    void heading(String title,String caption) {
        line(page,title,25,INK,true,0);
        if (!caption.isEmpty()) hint(page,caption);
    }
    TextView button(String text,boolean primary,View.OnClickListener click) {
        TextView t=label(text,15,primary?WHITE:SECONDARY,true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(44));
        t.setPadding(dp(14),dp(9),dp(14),dp(9));
        press(t,primary?BLUE:WHITE,10,click);
        t.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host,info);
                info.setClassName("android.widget.Button");
            }
        });
        return t;
    }
    void pair(LinearLayout box,View a,View b) {
        LinearLayout row=stack(true);
        grow(row,a); row.addView(new Space(this),dp(10),1); grow(row,b);
        append(box,row,12);
    }
    ImageView icon(int res,int tint) {
        ImageView i=new ImageView(this); i.setImageResource(res); i.setColorFilter(tint);
        return i;
    }
    void item(LinearLayout box,int res,String title,String value,boolean ok, View.OnClickListener click) {
        LinearLayout row=stack(true);
        ImageView i=icon(res,ok ? GREEN : BLUE);
        i.setBackground(shape(ok ? 0xffe3f7f2 : LIGHT,13));
        i.setPadding(dp(10),dp(10),dp(10),dp(10));
        row.addView(i,dp(41),dp(41));
        LinearLayout text=stack(false);
        text.setPadding(dp(12),dp(8),dp(4),dp(8));
        line(text,title,15,INK,true,0);
        line(text,value,13,ok?GREEN:SUB,false,1);
        grow(row,text);
        row.addView(icon(R.drawable.ic_chevron,SUB),dp(19),dp(19));
        press(row,WHITE,10,click);
        append(box,row,3);
    }
    EditText input(LinearLayout box,String title,String hint,String value,int lines,int limit) {
        TextView label=line(box,title,14,INK,true,12);
        EditText f=new EditText(this);
        f.setId(View.generateViewId());
        label.setLabelFor(f.getId());
        f.setSaveEnabled(false);
        f.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        f.setSingleLine(lines==1);
        f.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|
                (lines>1?InputType.TYPE_TEXT_FLAG_MULTI_LINE:0));
        f.setMinLines(lines); f.setMaxLines(lines>1?12:1);
        f.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        f.setTextSize(16); f.setTextColor(INK); f.setHintTextColor(SUB);
        f.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        f.setHint(hint); f.setText(value);
        f.setBackground(border(0xfff5f8fc,10,OUTLINE));
        f.setPadding(dp(12),dp(11),dp(12),dp(11));
        f.setMinimumHeight(dp(46));
        append(box,f,6);
        return f;
    }
    CheckBox toggle(LinearLayout card,String title,boolean checked) {
        CheckBox b=new CheckBox(this);b.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{BLUE,SUB}));
        b.setText(title); b.setTextColor(INK); b.setTextSize(15); b.setChecked(checked);
        b.setMinHeight(dp(48)); append(card,b,6); return b;
    }
    void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_SHORT).show(); }

    Switch setting(LinearLayout box,String name,String note,boolean checked){
        LinearLayout row=stack(true);row.setMinimumHeight(dp(61));
        LinearLayout copy=stack(false);copy.setPadding(0,dp(9),dp(9),dp(9));
        line(copy,name,15,INK,true,0);
        if(!note.isEmpty())line(copy,note,12,SUB,false,3);
        grow(row,copy);
        Switch sw=new Switch(this);sw.setChecked(checked);sw.setContentDescription(name+(note.isEmpty()?"":"。"+note));
        sw.setShowText(false);sw.setSwitchMinWidth(dp(44));sw.setMinHeight(dp(48));
        sw.setThumbTintList(ColorStateList.valueOf(WHITE));
        sw.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{BLUE,0xff657890}));
        copy.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        copy.setOnClickListener(v->sw.performClick());row.addView(sw);append(box,row,0);
        return sw;
    }
    boolean setupMode;
    void setupChrome(boolean enabled){
        setupMode=enabled;
        rail.setVisibility(enabled?View.GONE:View.VISIBLE);
        if(enabled)guideBar.setVisibility(View.GONE);
    }
    void stepHeader(int step,String name){
        LinearLayout title=stack(true);
        grow(title,label(name,23,INK,true));
        title.addView(label((step+1)+" / 4",15,BLUE,true));
        append(page,title,20);
        LinearLayout meter=stack(true);append(page,meter,12);
        for(int i=0;i<4;i++){
            View bar=new View(this);
            bar.setBackground(shape(i<=step?BLUE:0xffd4e1ee,3));
            LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,dp(4),1);
            if(i>0)size.leftMargin=dp(5);
            meter.addView(bar,size);
        }
    }
    void shell() {
        root=stack(false);root.setBackgroundColor(BG);
        // Only the dedicated, non-exported device checklist has no personal content.
        if(!(this instanceof DeviceActivity))getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        View status=new View(this);status.setBackgroundColor(NAVY);root.addView(status,-1,0);
        LinearLayout bar=stack(true);
        bar.setBackgroundColor(NAVY);bar.setMinimumHeight(dp(68));
        bar.setPadding(dp(16),dp(8),dp(16),dp(8));
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.console_icon);
        logo.setClipToOutline(true);logo.setBackground(shape(WHITE,11));bar.addView(logo,dp(38),dp(38));
        TextView brand=label("鲸鲸",18,WHITE,true);brand.setPadding(dp(10),0,dp(10),0);bar.addView(brand);
        bar.addView(guideButton(true));grow(bar,new Space(this));
        topAction=button("设置",false,v->{});topAction.setTextColor(WHITE);
        topAction.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44ffffff),
                border(0xff1c314a,10,0xff3a506a),shape(WHITE,10)));bar.addView(topAction);
        append(root,bar,0);
        rail=new HorizontalScrollView(this);rail.setHorizontalScrollBarEnabled(false);rail.setClipToPadding(false);
        rail.setPadding(dp(16),dp(18),dp(16),dp(14));
        nav=stack(true);rail.addView(nav,-2,-2);append(root,rail,0);
        if (Build.VERSION.SDK_INT>=30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,insets) -> {
                Insets pad=insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(pad.left,0,pad.right,pad.bottom);
                if(status.getLayoutParams().height!=pad.top)status.setLayoutParams(lp(-1,pad.top));
                boolean typing=insets.isVisible(WindowInsets.Type.ime());
                rail.setVisibility(typing||setupMode?View.GONE:View.VISIBLE);
                bar.setVisibility(typing?View.GONE:View.VISIBLE);
                return insets;
            });
        }
        scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        page=stack(false);page.setPadding(dp(16),dp(1),dp(16),dp(32));
        page.setFocusableInTouchMode(true);
        scroll.addView(page,new FrameLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        // Keep both actions outside the scrolling content, above system insets.
        guideBar=stack(true);
        guideBar.setBackgroundColor(WHITE);
        guideBar.setPadding(dp(16),dp(4),dp(16),dp(4));
        grow(guideBar,label("测试阶段 · 尚非正式版",13,SUB,true));
        guideBar.addView(guideButton(false));
        append(root,guideBar,0);
        setContentView(root);
    }
    TextView metric(LinearLayout row,String title,String value,String detail,boolean dark){
        LinearLayout cell=stack(false);
        int tone=dark?PALE:SUB;
        line(cell,title,12,tone,false,0);
        TextView text=line(cell,value,dark?16:15,dark?WHITE:INK,true,3);
        if(!detail.isEmpty())line(cell,detail,12,tone,false,3);
        grow(row,cell);return text;
    }
    LinearLayout summary(String state,boolean running,String name,String model){
        LinearLayout box=stack(false);
        GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff122942,0xff194675});
        gradient.setCornerRadius(dp(20));box.setBackground(gradient);
        box.setPadding(dp(19),dp(19),dp(19),dp(19));append(page,box,16);
        LinearLayout pill=stack(true);pill.setPadding(dp(10),dp(4),dp(10),dp(4));pill.setBackground(border(0,20,0xff7995b1));
        View dot=new View(this);dot.setBackground(shape(running?0xff76e6b5:0xffbbcad9,5));pill.addView(dot,dp(7),dp(7));
        pill.addView(new Space(this),dp(7),1);pill.addView(label(state,13,0xffe4edf7,false));
        box.addView(pill,lp(-2,-2));
        line(box,name,26,WHITE,true,8);
        TextView caption=line(box,model,14,PALE,false,3);caption.setMaxLines(2);caption.setEllipsize(TextUtils.TruncateAt.END);
        rule(box,16,0xff5c7a99);
        LinearLayout metrics=stack(true);append(box,metrics,14);
        return metrics;
    }
    void split(LinearLayout metrics){
        View divider=new View(this);divider.setBackgroundColor(0xff6785a4);
        LinearLayout.LayoutParams space=lp(dp(1),-1);space.setMargins(dp(6),0,dp(14),0);metrics.addView(divider,space);
    }
}
