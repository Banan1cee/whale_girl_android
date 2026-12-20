package cn.whalegirl.mobile;

import java.util.*;
import org.json.*;

/** 搜索只影响列表展示，收到通知时必须精确匹配标题。 */
final class ChatRule {
    static final int ALL=0, MENTION=1, KEYWORD=2, OFF=3;
    static final String[] MODES={"全部回复","仅 @ 我","关键词","暂停"};
    static final String DEFAULT="persona-standard";
    final String name,nick,keywords,role,extra,token;
    final int mode;
    final boolean group;
    ChatRule(String name,boolean group,String nick,int mode,String keywords,String role,String extra) {
        this(name,group,nick,mode,keywords,role,extra,UUID.randomUUID().toString());
    }
    private ChatRule(String name,boolean group,String nick,int mode,String keywords,String role,String extra,String token) {
        this.name=Policy.clean(name);
        this.group=group;
        this.nick=Policy.clean(nick).replaceFirst("^[@＠]","").trim();
        this.mode=mode;
        this.keywords=Policy.clean(keywords);
        this.role=role;
        this.extra=extra.trim();
        this.token=token;
        if (Policy.generic(this.name)) throw new IllegalArgumentException("请输入完整的微信通知标题");
        if (mode<ALL || mode>OFF || role.isEmpty() || token.isEmpty()) throw new IllegalArgumentException("请重新选择人设与回复规则");
        if (mode==MENTION && this.nick.isEmpty()) throw new IllegalArgumentException("请填写你在这个聊天里的昵称");
        if (mode==KEYWORD && terms().isEmpty()) throw new IllegalArgumentException("请至少填写一个关键词");
    }
    // Adjusting a keyword or pausing a card must not reset its memory.
    // A changed identity or persona always starts a fresh scope.
    ChatRule keepingScope(ChatRule old){
        if(old==null||old.group!=group||!name.equals(old.name)||!role.equals(old.role)||!extra.equals(old.extra))return this;
        return new ChatRule(name,group,nick,mode,keywords,role,extra,old.token);
    }
    static int defaultMode(boolean group) { return group?MENTION:ALL; }
    static Map<String,ChatRule> fromLegacy(String people,String groups,String nick,String role) {
        Map<String,ChatRule> list=new LinkedHashMap<>();
        for (boolean group:new boolean[]{false,true}) {
            for (String s:Policy.names(group?groups:people)) {
                ChatRule r=new ChatRule(s,group,nick,defaultMode(group),"",role,"");
                if (list.put(s,r)!=null) throw new IllegalArgumentException("同名会话请先设置唯一备注");
            }
        }
        return list;
    }
    JSONObject json() throws JSONException {
        return new JSONObject().put("name",name).put("group",group).put("nick",nick).put("mode",mode)
            .put("keywords",keywords).put("role",role).put("extra",extra).put("token",token);
    }
    static String pack(Collection<ChatRule> rules) throws JSONException {
        JSONArray list=new JSONArray();
        for (ChatRule r:rules) list.put(r.json());
        return list.toString();
    }
    static Map<String,ChatRule> unpack(String text) throws JSONException {
        LinkedHashMap<String,ChatRule> rules=new LinkedHashMap<>();
        JSONArray list=new JSONArray(text);
        for (int i=0;i<list.length();i++) {
            JSONObject o=list.getJSONObject(i);
            ChatRule r=new ChatRule(o.getString("name"),o.getBoolean("group"),o.getString("nick"),
                o.getInt("mode"),o.getString("keywords"),o.getString("role"),o.getString("extra"),o.getString("token"));
            if (rules.put(r.name,r)!=null) throw new JSONException("duplicate chat");
        }
        return rules;
    }
    Set<String> terms() { return Policy.names(keywords.replaceAll("[,，、;；]","\n")); }
    String reason(boolean isGroup,String body) {
        if (mode==OFF) return "此会话已暂停";
        if (isGroup && !group) return "群通知与私聊卡片不匹配";
        if (body.isEmpty() || Policy.content(body).isEmpty()) return "内容隐藏、非文本或已被隐私规则过滤";
        String text=ChatMatch.body(body,group);
        if (group) text=text.replaceFirst("^[^:：\\n]{1,48}[:：]\\s+","");
        if (mode==MENTION && !Policy.mentioned(text,nick)) return "消息没有 @ 你";
        if (mode==KEYWORD) {
            for (String term:terms()) if (matches(text,term)) return "";
            return "消息未命中关键词";
        }
        return "";
    }
    static boolean matches(String text,String query) {
        return text.toLowerCase(Locale.ROOT).contains(Policy.clean(query).toLowerCase(Locale.ROOT));
    }
    String label() {
        if (mode==MENTION) return "仅 @"+nick;
        if (mode==KEYWORD) return "关键词 · "+String.join(" / ",terms());
        return MODES[mode];
    }
    static final class Role {
        final String id,title,summary,prompt;
        final int personal,group;
        Role(String id,String title,String info,String text,int personal,int group) {
            this.id=id; this.title=title; this.summary=info; this.prompt=text;
            this.personal=personal; this.group=group;
        }
        static void load(Map<String,Role> roles,String source) throws JSONException {
            JSONArray list=new JSONArray(source);
            for (int i=0;i<list.length();i++) {
                JSONObject o=list.getJSONObject(i);
                String id=o.getString("id");
                StringBuilder prompt=new StringBuilder(o.getString("text")).append('\n');
                String[] fields={"personaName","age","job","appearance","personality","background","style"};
                String[] labels={"名字","年龄","职业","外表","性格","背景","语气"};
                for (int k=0;k<fields.length;k++) {
                    String s=o.optString(fields[k],"").trim();
                    if (!s.isEmpty()) prompt.append(labels[k]).append("　").append(s).append('\n');
                }
                prompt.append(o.getString("customPrompt"));
                roles.put(id,new Role(id,o.getString("shortName"),o.getString("description"),prompt.toString(),
                    o.optInt("privateMaxChars",140),o.optInt("groupMaxChars",70)));
            }
        }
        String instruction(String extra) {
            return prompt+(extra.isEmpty()?"":"\n这个聊天的补充要求\n"+extra);
        }
    }
}
