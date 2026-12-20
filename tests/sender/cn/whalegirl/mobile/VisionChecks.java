package cn.whalegirl.mobile;

import android.graphics.*;

public class VisionChecks {
    static int count;
    static void check(boolean flag,String msg,VisualCheck v) {
        if (!flag) throw new AssertionError(msg+" "+v.stats);
        count++;
    }
    static void draw(Bitmap image,String text,int x,int baseline,int size,int color) {
        Paint pen=new Paint(0);
        pen.setTextSize(size);pen.setColor(color);
        new Canvas(image).drawText(text,x,baseline,pen);
    }
    static Bitmap sample() {
        Bitmap image=new Bitmap(1080,2400);
        image.box(0,0,1080,2400,0xffededed);
        draw(image,"Demo Friend",384,165,48,0xff191919);
        image.box(170,1975,371,2083,0xffffffff);
        draw(image,"hello",209,2046,48,0xff111111);
        image.box(0,2115,1080,2268,0xfff7f7f7);
        image.box(131,2138,841,2246,0xffffffff);
        image.box(40,2170,80,2213,0xff141414); image.box(868,2170,929,2213,0xff141414);
        return image;
    }
    public static void main(String[] args) {
        Store.Entry item=new Store.Entry();item.chat="Demo Friend";item.input="hello";
        Bitmap b=sample();
        VisualCheck v=new VisualCheck(b,item);
        check(v.verified() && v.inputEmpty && !v.canClick(),"inspect",v);
        item.chat="Demo Group";v=new VisualCheck(b,item);check(!v.verified(),"wrong title",v);
        item.chat="Demo Friend";item.input="sorry";v=new VisualCheck(b,item);check(!v.verified(),"wrong text",v);
        item.input="hello";
        b.box(797,2086,1038,2102,0xff141414);v=new VisualCheck(b,item);check(!v.verified(),"new pixels",v);
        b=sample();draw(b,"hey",163,2206,48,0xff181818);
        v=new VisualCheck(b,item);check(!v.inputEmpty && !v.canClick(),"draft",v);
        b.box(875,2150,1054,2235,0xff07c160);
        draw(b,"Send",900,2207,42,0xffffffff);
        v=new VisualCheck(b,item);check(v.canClick(),"send",v);
        b=sample();b.box(875,2150,1054,2235,0xff07c160);
        draw(b,"Stop",900,2207,42,0xffffffff);v=new VisualCheck(b,item);
        check(!v.canClick(),"different green button",v);
        b=sample();b.box(0,0,1080,2400,0xff000000);
        v=new VisualCheck(b,item);check(!v.canClick() && !v.verified(),"protected",v);
        b=sample();
        b.box(170,1975,371,2083,0xffededed);
        b.box(502,1975,910,2083,0xff95ec69);
        draw(b,"my reply",545,2046,48,0xff111111);
        v=new VisualCheck(b,item,true);
        check(v.rightLatest && !v.canRead() && v.rightId!=0,"outgoing is only an anchor",v);
        long anchor=v.rightId;
        b=sample();
        b.box(502,1825,910,1933,0xff95ec69);
        draw(b,"my reply",545,1896,48,0xff111111);
        v=new VisualCheck(b,item,true);
        check(v.canRead() && !v.rightLatest && v.rightId==anchor,"moved outgoing and new incoming",v);
        long left=v.incomingId;
        check(v.sameIncoming(left) && !v.sameIncoming(0) && !v.sameIncoming(left+1),"bubble recheck",v);
        check(v.lines.size()==1,"one line crop",v);
        b.box(0,1819,1080,1870,0xffededed);
        b.box(0,1870,1080,2246,0xfff7f7f7);
        b.box(131,1885,781,2246,0xffffffff);
        for(int n=0;n<5;n++)draw(b,"long answer for test",157,1943+n*64,45,0xff181818);
        b.box(40,2170,80,2213,0xff141414);b.box(868,2170,929,2213,0xff141414);
        b.box(875,2150,1054,2235,0xff07c160);draw(b,"Send",900,2207,42,0xffffffff);
        b.box(170,1710,371,1818,0xffffffff);draw(b,"hello",209,1781,48,0xff111111);
        v=new VisualCheck(b,item);
        check(v.field.height()>300 && v.buttonScore>=82 && v.canClick(),"tall keyboard input",v);
        check(v.sameIncoming(left),"same bubble above expanded input",v);
        b=sample();b.box(170,1900,621,2083,0xffffffff);
        draw(b,"wrap here",209,1971,48,0xff111111);draw(b,"hello",209,2046,48,0xff111111);
        v=new VisualCheck(b,item,true);
        check(v.canRead() && v.lines.size()==2,"wrapped message",v);
        item.chat="Wrong";
        v=new VisualCheck(b,item,true);
        check(!v.canRead(),"no OCR in a different chat",v);
        System.out.println("PASS: "+count+" screen checks");
    }
}
