package android.app;

public class PendingIntent {
    public String owner="com.tencent.mm",user="self";
    public boolean activity=true;
    public int opens;
    public Object getCreatorUserHandle(){return user;}
    public String getCreatorPackage(){return owner;}
    public boolean isActivity(){return activity;}
    public void send(){opens++;}
    public void send(Object c,int code,Object i,Object r,Object h,Object p,Object b){send();}
}
