package android.graphics;

public class Typeface {
    public static final int NORMAL=0;
    public static final Typeface DEFAULT=new Typeface(),DEFAULT_BOLD=new Typeface();
    public static Typeface create(String unused,int type){return DEFAULT;}
}
