package android.graphics;

public class Rect {
    public Rect(){}
    public Rect(int a,int b,int c,int d){set(a,b,c,d);}
    public void set(int a,int b,int c,int d){left=a;top=b;right=c;bottom=d;}
    public boolean isEmpty(){return left>=right || top>=bottom;}
    public int top,left,bottom,right;
    public int centerX(){return (left+right)/2;}
    public int centerY(){return (top+bottom)/2;}
    public int width(){return right-left;}
    public int height(){return bottom-top;}
    public void set(Rect r){top=r.top;left=r.left;bottom=r.bottom;right=r.right;}
    public String toShortString(){return "["+left+","+top+"]["+right+","+bottom+"]";}
    public static boolean intersects(Rect a,Rect b) {
        return a.left<b.right && b.left<a.right && a.top<b.bottom && b.top<a.bottom;
    }
}
