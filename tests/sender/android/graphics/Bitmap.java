package android.graphics;

import java.awt.image.BufferedImage;
public class Bitmap {
    public enum Config { ARGB_8888 }
    final BufferedImage image;
    public Bitmap(int w,int h){image=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);}
    public int getWidth(){return image.getWidth();}
    public int getHeight(){return image.getHeight();}
    public void getPixels(int[] pixels,int offset,int stride,int x,int y,int width,int height) {
        image.getRGB(x,y,width,height,pixels,offset,stride);
    }
    public void recycle() { image.flush(); }
    public static Bitmap createBitmap(int w,int h,Config c){return new Bitmap(w,h);}
    public void box(int l,int t,int r,int b,int color) {
        java.awt.Graphics2D g=image.createGraphics();
        g.setColor(new java.awt.Color(color,true)); g.fillRect(l,t,r-l,b-t); g.dispose();
    }
}
