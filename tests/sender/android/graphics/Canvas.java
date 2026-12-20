package android.graphics;

import java.awt.*;
public class Canvas {
    private final Bitmap bitmap;
    public Canvas(Bitmap b){bitmap=b;}
    public void drawText(String s,float x,float y,Paint p) {
        Graphics2D g=bitmap.image.createGraphics();
        g.setFont(p.font); g.setColor(new java.awt.Color(p.color,true));
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.drawString(s,x,y); g.dispose();
    }
}
