package android.graphics;

import java.awt.Font;
public class Paint {
    public static final int ANTI_ALIAS_FLAG=1,SUBPIXEL_TEXT_FLAG=2;
    int color;
    Font font;
    public Paint(int f){}
    public void setColor(int c){color=c;}
    public void setTextSize(float size){font=new Font("SansSerif",Font.PLAIN,(int)size);}
    public void setTypeface(Typeface t){}
    public void getTextBounds(String s,int start,int end,Rect r){
        java.awt.font.FontRenderContext ctx=new java.awt.font.FontRenderContext(null,true,true);
        java.awt.Rectangle b=font.createGlyphVector(ctx,s).getPixelBounds(ctx,0,0);
        r.set(b.x,b.y,b.x+b.width,b.y+b.height);
    }
}
