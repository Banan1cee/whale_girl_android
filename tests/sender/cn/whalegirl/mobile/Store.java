package cn.whalegirl.mobile;

final class Store {
    static Store active;
    static Store get(Object ignored){return active;}
    static class Entry {
        String input="早啊",output="早上好呀",chat="测试好友",note="";
        boolean group,submitted;
    }
    static class Config { boolean auto=true; java.util.Map<String,Boolean> rules=new java.util.HashMap<>(); }
    Config config=new Config();
    boolean enabled=true;
    int revision=3;
    java.util.List<Entry> entries(){ return java.util.Collections.emptyList(); }
    void update(String msg){}
    void changed(Entry item){}
    void notifyUi(){}
}
class DraftAlert { static void show(Object ignored){} }
class WeChatListener { static void recordSent(Store.Entry e){} }

class GroupDesk {
    static void connect(ChatSender s){}
    static void detach(ChatSender s){}
    static void event(){}
    static void redraw(){}
    static boolean active(){return false;}
    static void stop(String description){}
    static String debug(){return "idle";}
}

class TouchTrial {
    static boolean active(){return false;}
    static void stop(String reason){}
    static String stat(){return "idle";}
}

class TalkBackLink {
    static String status(){return "idle";}
}
