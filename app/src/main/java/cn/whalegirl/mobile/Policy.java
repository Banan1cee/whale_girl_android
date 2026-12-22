package cn.whalegirl.mobile;

import java.net.URI;
import java.util.*;
import java.util.regex.Pattern;

/** 纯 Java 规则，手机与主机回归测试共用。 */
final class Policy {
    static final String WECHAT = "com.tencent.mm";
    static final int MAX_AGE = 120_000;
    private static final Pattern COUNTER = Pattern.compile("^\\[\\d+条(?:消息)?\\]\\s*");
    private static final Pattern HIDDEN = Pattern.compile(
        "(?i)(?:你收到(?:了)?(?:一|\\d+)?条?新消息|\\d+条新消息|\\d+个联系人发来\\d+条消息|收到一条消息|新消息|消息内容已隐藏|内容已隐藏|(?:you have )?\\d*\\s*new messages?|\\[.{1,18}\\])(?:[。.!！])?");
    private static final Pattern RISK = Pattern.compile("验证码|动态口令|动态码|校验码|登录码|支付密码|取件码|收款通知|转账通知|(?i)verification code|one.time password|\\bOTP\\b");

    static String clean(CharSequence s) {
        return s == null ? "" : s.toString().replace('\u2005',' ').replace('\u00a0',' ').trim();
    }
    static Set<String> names(String lines) {
        Set<String> result = new LinkedHashSet<>();
        for (String line : lines.split("\n")) if (!clean(line).isEmpty()) result.add(clean(line));
        return result;
    }
    static boolean generic(String title) {
        return title.isEmpty() || title.matches("(?i)(?:微信|WeChat|Weixin)(?:\\s*[(（]\\d+[)）])?") ||
            title.length() > 128 || title.contains("\n") || title.contains("\r");
    }
    static String content(String raw) {
        String s = COUNTER.matcher(clean(raw)).replaceFirst("");
        if (s.isEmpty() || s.length() > 1800 || RISK.matcher(s).find() || HIDDEN.matcher(s).matches() ||
            s.matches("(?s)^.{1,48}[:：]\\s*\\[.{1,18}\\]$") || s.contains("撤回了一条消息") ||
            s.matches("(?i)^(?:我|你|me|you)[:：].*") || s.matches("(?s).*\\d+个联系人发来\\d+条消息.*")) return "";
        return s;
    }
    static boolean mentioned(String text, String nickname) {
        String name = clean(nickname);
        if (name.isEmpty()) return false;
        return Pattern.compile("(?<![\\p{L}\\p{N}._])[@＠]" + Pattern.quote(name) +
            "(?=$|[\\s，。！？、：,:!?])").matcher(clean(text)).find();
    }
    static String blocked(String title, String body, boolean group, String persons, String groups, String name) {
        if (generic(title)) return "通知未给出明确的会话标题";
        if (body.isEmpty()) return "内容隐藏、非文本或已被隐私规则过滤";
        if (names(groups).contains(title)) return mentioned(body, name) ? "" : "群消息没有 @ 你";
        if (group) return "请把此标题加入群聊列表";
        return names(persons).contains(title) ? "" : "会话未加入名单";
    }
    static String endpoint(String url) {
        String base = url.trim().replaceAll("/+$", "");
        URI u;
        try { u = URI.create(base); }
        catch (Exception e) { throw new IllegalArgumentException("接口地址格式不正确"); }
        if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null ||
            u.getRawUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null)
            throw new IllegalArgumentException("请填写 HTTPS 接口地址，不要附带账号、参数或密钥");
        return base.endsWith("/chat/completions") ? base : base + "/chat/completions";
    }
    static String answer(String raw) { return checked(raw,500); }
    // Only the foreground, echo-verified driver may accept more than one bubble.
    static String conversationAnswer(String raw) { return checked(raw,1200); }
    private static String checked(String raw,int max) {
        String text = clean(raw);
        if (text.contains("<think>") || text.contains("</think>") || text.equalsIgnoreCase("null") ||
            RISK.matcher(text).find() || text.length() > max) return "";
        return text;
    }
    static boolean current(int revision, int nowRevision, long age, boolean enabled, boolean same) {
        return enabled && same && revision == nowRevision && age >= 0 && age <= MAX_AGE;
    }
    // 以监听服务的实际检测期限为准，取消后不能继续显示等待提示。
    static String probeText(long now, long deadline, String result) {
        if (deadline > 0) return now < deadline ? "请在两分钟内接收一条微信通知" : "检测超时，未收到微信通知";
        return result.isEmpty() ? "仅检查下一条微信通知是否有正文和快捷回复入口，不调用模型。" : result;
    }
    static boolean sameNotification(String chat, String body, long posted,
                                    String currentChat, String currentBody, long currentPosted) {
        return posted == currentPosted && chat.equals(currentChat) && body.equals(currentBody);
    }

    static final class Gate {
        private final Map<String,Long> seen = new HashMap<>(), last = new HashMap<>(), echoes = new HashMap<>();
        private final Deque<Long> minute = new ArrayDeque<>();
        String accept(long time, String chat, String text) {return accept(time,chat,text,false);}
        String accept(long time,String chat,String text,boolean confirmedNewBubble) {
            String id = chat + '\0' + text;
            seen.values().removeIf(t -> time - t > 90_000);
            echoes.values().removeIf(t -> time - t > 180_000);
            last.values().removeIf(t -> time - t > 15_000);
            while (!minute.isEmpty() && time - minute.peek() >= 60_000) minute.remove();
            if ((!confirmedNewBubble && seen.containsKey(id)) || echoes.containsKey(id)) return "忽略重复通知或自己的回复";
            if (!confirmedNewBubble && last.containsKey(chat)) return "同一会话冷却 15 秒";
            if (minute.size() >= 8) return "每分钟最多处理 8 条";
            seen.put(id, time);
            minute.add(time);
            last.put(chat,time);
            return "";
        }
        void sent(long time, String chat, String outgoing) {
            echoes.put(chat + '\0' + outgoing, time);
            last.put(chat,time);
        }
    }
}
