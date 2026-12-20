package cn.whalegirl.mobile;

final class ScreenFlow {
    ScreenFlow(ChatSender service,Store.Entry target,int window,boolean probe,long bubble) {}
    static boolean opted(ChatSender service){return false;}
    void cancel(){}
    void start(){throw new AssertionError("no screenshots without opt-in");}
}

final class LiveChat {
    LiveChat(ChatSender service,Store.Entry item,int window) {}
    boolean owns(String title){ return false; }
    void start(){throw new AssertionError("not opted in");}
    void close(String reason){}
    static boolean opted(ChatSender service){return false;}
}
final class ScreenCapture {
    static boolean focused(ChatSender service,int window){return false;}
}
