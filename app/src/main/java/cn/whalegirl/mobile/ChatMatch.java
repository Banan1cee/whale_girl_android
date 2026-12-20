package cn.whalegirl.mobile;

import java.util.regex.Pattern;

/** 通知与当前窗口的双重核对。既不模糊匹配收件人，也不按联系人搜索后发送。 */
final class ChatMatch {
    static boolean header(String expected, String visible, boolean group) {
        if (Policy.generic(expected)) return false;
        String name=Policy.clean(visible);
        return expected.equals(name) || (group && name.matches(Pattern.quote(expected)+"\\s*[（(][0-9]{1,5}[）)]"));
    }

    static String body(String notification, boolean group) {
        String s=Policy.clean(notification);
        if (group) s=s.replaceFirst("^(?:\\[有人@我\\]|\\[有人@你\\])\\s*", "");
        return s;
    }

    static boolean bubble(String notification, String visible, boolean group) {
        String text=Policy.clean(visible);
        if (text.isEmpty() || Policy.content(notification).isEmpty()) return false;
        String body=body(notification,group);
        return body.equals(text) || (group && body.replaceFirst("^[^:：\\n]{1,48}[:：]\\s*","").equals(text));
    }

    static boolean incoming(int width, int left, int right) {
        return width>0 && left>=0 && right>left && right<=width &&
                left < width*.27 && left+right < width*.98;
    }

    static boolean sendLabel(String s) { return "发送".equals(s) || "Send".equalsIgnoreCase(s) || "傳送".equals(s); }

    static boolean eligible(boolean enabled,boolean automatic,int revision,int current,long age,
                            boolean interactive,boolean locked) {
        return automatic && interactive && !locked && Policy.current(revision,current,age,enabled,true);
    }

    static boolean editorSafe(String current, String draft, boolean filled) {
        return !draft.isEmpty() && (filled ? draft.equals(current) : current.isEmpty());
    }
}
