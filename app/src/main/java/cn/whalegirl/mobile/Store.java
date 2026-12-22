package cn.whalegirl.mobile;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class Store {
    private static final String ALIAS = "WhaleGirl.v1";
    private static Store singleton;
    static Store get(Context context) {
        if (singleton == null) singleton = new Store(context.getApplicationContext());
        return singleton;
    }

    static final class Config {
        final String url,model,sealed,nickname,owner,address,ownerRevision;
        final int turns,merge,quietStart,quietEnd,budget,outputTokens;
        final boolean deep;
        final boolean quiet;
        final Set<String> playful=new HashSet<>();
        final Map<String,String> revisions=new HashMap<>();
        final Map<String,ChatRule> rules;
        final Map<String,ChatRule.Role> roles;
        final boolean auto,memory;
        Config(SharedPreferences p,Map<String,ChatRule.Role> roles) {
            this.roles=Collections.unmodifiableMap(new LinkedHashMap<>(roles));
            owner=p.getString("ownerCard","");
            address=p.getString("ownerAddress","主人");
            ownerRevision=p.getString("ownerRevision","");
            memory=p.getBoolean("memory",false);
            deep=memory&&p.getBoolean("deepMemory",false);
            turns=Math.max(1,Math.min(deep?100:10,p.getInt(deep?"recentRounds":"turns",deep?60:3)));
            budget=DialogueMemory.budget(p.getInt("dialogueBudget",DialogueMemory.DEFAULT));
            outputTokens=Math.max(256,Math.min(1024,p.getInt("replyTokens",512)));
            merge=p.getInt("merge",750);
            quietStart=p.getInt("quietStart",1380);quietEnd=p.getInt("quietEnd",420);
            quiet=p.getBoolean("quiet",false);
            for(String id:roles.keySet())if(id.startsWith("user-")){
                if(p.getBoolean("playful_"+id,false))playful.add(id);
                revisions.put(id,p.getString("revision_"+id,""));
            }
            url=p.getString("url",Model.BASE);
            model=p.getString("model",Model.DEFAULT);
            sealed=p.getString("key","");
            nickname=p.getString("nickname","鲸鲸");
            auto=p.getBoolean("auto",false);
            Map<String,ChatRule> parsed;
            try { parsed=ChatRule.unpack(p.getString("cards","[]")); }
            catch (Exception ex) { parsed=Collections.emptyMap(); }
            rules=Collections.unmodifiableMap(parsed);
        }
        boolean resting(){
            Calendar now=Calendar.getInstance();
            return quiet&&Persona.inQuietHours(quietStart,quietEnd,now.get(Calendar.HOUR_OF_DAY)*60+now.get(Calendar.MINUTE));
        }
        String historyKey(ChatRule r){
            return r.token+revisions.getOrDefault(r.role,"")+(r.token.equals(owner)?ownerRevision:"");
        }
        String memoryNotice(){
            if(!memory)return "";
            return deep?"、同会话最近至多 "+turns+" 轮和相关旧对话摘录":"和同会话最近至多 "+turns+" 轮已提交对话";
        }
        ChatRule master(){
            for(ChatRule rule:rules.values())if(!rule.group&&rule.token.equals(owner))return rule;
            return null;
        }
        int count(boolean group) {
            int n=0;
            for (ChatRule r:rules.values()) if (r.group==group) n++;
            return n;
        }
        int active() {
            int n=0;
            for (ChatRule r:rules.values()) if (r.mode!=ChatRule.OFF && roles.containsKey(r.role)) n++;
            return n;
        }
        boolean ready() { return !sealed.isEmpty() && !model.isEmpty() && active()>0; }
        String call(String text,ChatRule rule,History history) throws Exception {
            return call(text,rule,history,false);
        }
        String call(String text,ChatRule rule,History history,boolean conversation) throws Exception {
            ChatRule.Role role=roles.get(rule==null?ChatRule.DEFAULT:rule.role);
            if (role==null) throw new IllegalArgumentException("人设不可用，请重新选择");
            boolean group=rule!=null && rule.group;
            String prompt=role.instruction(rule==null?"":rule.extra)
                    +Persona.relationship(rule,owner,address,playful.contains(role.id))
                    +Persona.scene(group,memory);
            List<String[]> pairs=history.shortTerm;
            if(deep&&rule!=null&&history.snapshot!=null&&history.id.equals(historyKey(rule))){
                DialogueMemory.Frame frame=DialogueMemory.select(history.snapshot.get(),rule,history.speaker,text,
                        turns,budget,System.currentTimeMillis());
                pairs=frame.recent;text=frame.input;
            }
            history.included=pairs.size();
            return Model.request(url,open("key:"+url,sealed),
                Model.payload(url,model,prompt,text,group,group?role.group:role.personal,pairs,outputTokens),conversation);
        }
    }
    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }
    private static String seal(String label, String value) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key());
        c.updateAAD(label.getBytes("UTF-8"));
        return Base64.encodeToString(c.getIV(),Base64.NO_WRAP) + "." +
            Base64.encodeToString(c.doFinal(value.getBytes("UTF-8")),Base64.NO_WRAP);
    }
    private static String open(String label, String value) throws Exception {
        String[] parts = value.split("\\.");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
        c.updateAAD(label.getBytes("UTF-8"));
        return new String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),"UTF-8");
    }

    private final MemoryJournal journal;
    private final SharedPreferences prefs;
    static final class History {
        final List<String[]> shortTerm=new ArrayList<>();
        String id="",speaker="";
        Future<List<DialogueMemory.Turn>> snapshot;
        int included;
    }
    private MemoryJournal journal(Context c){
        SharedPreferences storage=c.getSharedPreferences("dialogue_v1",Context.MODE_PRIVATE);
        return new MemoryJournal(new MemoryJournal.Disk(){
            @Override public Set<String> keys(){return new HashSet<>(storage.getAll().keySet());}
            @Override public String read(String id) throws Exception {
                String data=storage.getString(id,"");
                return data.isEmpty()?"":open("chat:"+id,data);
            }
            @Override public void write(String id,String data) throws Exception {
                if(!storage.edit().putString(id,seal("chat:"+id,data)).commit())throw new IOException();
            }
            @Override public void remove(String id) throws Exception {
                if(!storage.edit().remove(id).commit())throw new IOException();
            }
        },Executors.newSingleThreadExecutor());
    }
    boolean memoryUnavailable(){return journal.unavailable;}
    private void refresh(){
        config=new Config(prefs,roles);
        Set<String> keep=new HashSet<>();
        if(config.deep)for(ChatRule r:config.rules.values())keep.add(config.historyKey(r));
        journal.retain(keep,System.currentTimeMillis());
    }
    private final Context context;
    final Map<String,Persona> customRoles=new LinkedHashMap<>();
    private boolean libraryReadable=true;
    final Map<String,ChatRule.Role> roles=new LinkedHashMap<>();
    private String asset(Context c,String filename) throws IOException {
        StringBuilder text=new StringBuilder();
        try (BufferedReader reader=new BufferedReader(new InputStreamReader(c.getAssets().open(filename),"UTF-8"))) {
            String line;
            while ((line=reader.readLine())!=null) text.append(line).append('\n');
        }
        return text.toString().trim();
    }
    Config config;
    boolean enabled;
    volatile int revision;
    private final List<Entry> items = new ArrayList<>();
    private Store(Context c) {
        context=c;
        journal=journal(c);
        prefs = c.getSharedPreferences("whale",Context.MODE_PRIVATE);
        String preset;
        try { preset=asset(c,"persona.txt"); }
        catch (IOException e) { preset="你是鲸鲸，请简短自然地回复微信文字。"; }
        try { ChatRule.Role.load(roles,asset(c,"roles.json")); }
        catch (Exception e) { roles.put(ChatRule.DEFAULT,new ChatRule.Role(ChatRule.DEFAULT,"鲸鲸标准版","简短自然",preset,140,70)); }
        String old=prefs.getString("persona",preset);
        boolean custom=!old.isEmpty() && !old.equals(preset);
        if (custom) roles.put("previous",new ChatRule.Role("previous","我的原人设","沿用升级前的自定义提示词",old,140,70));
        String savedRoles=prefs.getString("myPresets","");
        if(!savedRoles.isEmpty()){
            try {
                customRoles.putAll(Persona.unpack(open("myPresets",savedRoles)));
                for(Persona x:customRoles.values())roles.put(x.id,x.role());
            } catch(Exception e){libraryReadable=false;status="自定义人设暂时无法打开，已保留原数据";}
        }
        if (!prefs.contains("cards")) {
            try {
                Collection<ChatRule> legacy=ChatRule.fromLegacy(prefs.getString("contacts",""),
                    prefs.getString("groups",""),prefs.getString("nickname","鲸鲸"),custom?"previous":ChatRule.DEFAULT).values();
                String url=prefs.getString("url",Model.BASE);
                prefs.edit().putString("cards",ChatRule.pack(legacy)).putBoolean("enabled",false)
                    .putString("key:"+url,prefs.getString("key","")).putString("model:"+url,prefs.getString("model",Model.DEFAULT))
                    .remove("contacts").remove("groups").apply();
            } catch (Exception e) { status="原有会话没有完成转换，请检查名单"; }
        }
        if (!prefs.contains("stayUpgrade")) {
            // 0.3 首次升级保留所有卡片和配置，用户确认后再开始处理。
            prefs.edit().putBoolean("enabled",false).putBoolean("stayUpgrade",true).apply();
        }
        if (!prefs.contains("senderUpgrade")) {
            prefs.edit().putBoolean("enabled",false).putBoolean("auto",false)
                .putBoolean("senderUpgrade",true).apply();
        }
        if(DialogueMemory.needsEnhancedDefault(prefs.contains("deepMemory"),
                prefs.getBoolean("memory",false),prefs.contains("turns"))){
            // Expanding model context invalidates an old send authorization.
            // No old reply is copied into the journal by this migration.
            TalkBackLink.revoke(c);
            prefs.edit().putBoolean("memory",true).putBoolean("deepMemory",true)
                    .putBoolean("enabled",false).apply();
        }
        refresh();
        enabled = !TalkBackLink.enabled(c)&&config.ready() && prefs.getBoolean("enabled",false);
        if(!enabled&&prefs.getBoolean("enabled",false))prefs.edit().putBoolean("enabled",false).apply();
        String saved = prefs.getString("box","");
        if (!saved.isEmpty()) {
            try {
                JSONArray data = new JSONArray(open("box",saved));
                for (int i=0;i<data.length();i++) items.add(new Entry(data.getJSONObject(i)));
                prune();
            } catch (Exception e) { status = "本机记录无法解密，请清空后再试"; }
        }
    }

    void savePersona(Persona x,boolean remove) throws Exception{
        if(!libraryReadable)throw new IllegalArgumentException("现有人设暂时无法打开，请重试");
        if(remove){
            for(ChatRule r:config.rules.values())if(r.role.equals(x.id))
                throw new IllegalArgumentException("请先给使用这套人设的会话换一个人设");
        }else for(ChatRule.Role r:roles.values())
            if(!r.id.equals(x.id)&&r.title.equalsIgnoreCase(x.fields[0]))
                throw new IllegalArgumentException("此名称已存在，请换一个人设名称");
        Map<String,Persona> next=new LinkedHashMap<>(customRoles);
        if(remove)next.remove(x.id);else next.put(x.id,x);
        SharedPreferences.Editor edit=prefs.edit().putString("myPresets",seal("myPresets",Persona.pack(next.values())));
        if(remove)edit.remove("revision_"+x.id).remove("playful_"+x.id);
        else edit.putString("revision_"+x.id,UUID.randomUUID().toString()).putBoolean("playful_"+x.id,x.playful);
        TalkBackLink.revoke(context);
        edit.apply();
        customRoles.clear();customRoles.putAll(next);
        if(remove)roles.remove(x.id);else roles.put(x.id,x.role());
        refresh();enable(false);
    }
    void saveOwner(ChatRule target,String address){
        if(target!=null&&(target.group||config.rules.get(target.name)!=target))
            throw new IllegalArgumentException("请重新选择一张私聊卡");
        if(target!=null&&address.trim().isEmpty())throw new IllegalArgumentException("请填写主人称呼");
        TalkBackLink.revoke(context);
        prefs.edit().putString("ownerCard",target==null?"":target.token)
            .putString("ownerAddress",target==null?"主人":address.trim())
            .putString("ownerRevision",UUID.randomUUID().toString()).apply();
        refresh();enable(false);
    }
    void saveOptions(String nickname,int mode,int turns,int budget,int output,int merge,boolean quiet,int start,int end){
        if(nickname.isEmpty())throw new IllegalArgumentException("请填写群内默认昵称");
        if(quiet&&start==end)throw new IllegalArgumentException("请设置不同的开始和结束时间");
        TalkBackLink.revoke(context);
        prefs.edit().putString("nickname",nickname).putBoolean("memory",mode!=0)
            .putBoolean("deepMemory",mode==2).putInt(mode==2?"recentRounds":"turns",turns)
            .putInt("dialogueBudget",budget).putInt("replyTokens",output)
            .putInt("merge",merge).putBoolean("quiet",quiet).putInt("quietStart",start).putInt("quietEnd",end).apply();
        refresh();enable(false);
    }
    void saveRules(Collection<ChatRule> rules) throws JSONException {
        SharedPreferences.Editor edit=prefs.edit().putString("cards",ChatRule.pack(rules));
        SharedPreferences picks=GroupDesk.pref(context);
        SharedPreferences.Editor selection=picks.edit();
        for(ChatRule old:config.rules.values()){
            ChatRule same=null;
            for(ChatRule r:rules)if(r.name.equals(old.name)&&r.group==old.group){same=r;break;}
            if(same!=null&&same.token.equals(old.token))continue;
            if(old.token.equals(config.owner)){
                edit.putString("ownerCard",same==null?"":same.token);
                if(same==null)edit.remove("ownerAddress");
            }
            if(same!=null&&same.mode!=ChatRule.OFF&&picks.getBoolean("pick_"+old.token,false))
                selection.putBoolean("pick_"+same.token,true);
            selection.remove("pick_"+old.token);
        }
        TalkBackLink.revoke(context);
        edit.apply();selection.apply();TalkBackLink.selectionChanged();
        refresh();
        enable(false);
    }
    String cachedModel(String url) { return prefs.getString("model:"+url,""); }
    boolean hasKey(String url) { return !prefs.getString("key:"+url,"").isEmpty(); }
    String modelKey(String url,String typed) throws Exception {
        Policy.endpoint(url);
        if (!typed.isEmpty()) {
            if (!typed.matches("[!-~]+")) throw new IllegalArgumentException("密钥格式有误");
            return typed;
        }
        String encrypted=prefs.getString("key:"+url,"");
        if (encrypted.isEmpty()) throw new IllegalArgumentException("请填写当前接口的 API Key");
        return open("key:"+url,encrypted);
    }
    void save(String url,String model,String typed,boolean memory) throws Exception {
        if (model.isEmpty()) throw new IllegalArgumentException("请先选择模型");
        String key=modelKey(url,typed);
        String sealed=seal("key:"+url,key);
        TalkBackLink.revoke(context);
        prefs.edit().putString("url",url).putString("model",model).putString("key",sealed)
            .putString("key:"+url,sealed).putString("model:"+url,model)
            .putBoolean("memory",memory).apply();
        refresh();
        enable(false);
    }
    void selectAuto(boolean on) {
        prefs.edit().putBoolean("auto",on).apply();
        refresh();
        enable(false);
    }
    void forgetKey(String base) {
        TalkBackLink.revoke(context);
        SharedPreferences.Editor change=prefs.edit().remove("key:"+base);
        if (config.url.equals(base)) change.remove("key").putBoolean("auto",false);
        change.apply();
        refresh();
        enable(false);
    }
    void enable(boolean on) {
        enabled = on && config.ready();
        prefs.edit().putBoolean("enabled",enabled).apply();
        revision++;
        WeChatListener.invalidateAll();
        update(enabled ? "等待名单中的新通知" : "已暂停处理微信消息");
    }

    static class Entry {
        final String chat, input, output;
        final long time;
        final boolean group;
        boolean submitted,waitForEcho,archived,echoed;
        String note,token="",roleName="";
        Entry(String chat, String input, String output, boolean group, String note) {
            this.chat=chat; this.input=input; this.output=output; this.group=group;
            this.note=note; time=System.currentTimeMillis();
        }
        Entry(JSONObject o) throws JSONException {
            chat=o.getString("chat"); input=o.getString("input"); output=o.getString("output");
            time=o.getLong("time"); group=o.getBoolean("group"); submitted=o.getBoolean("submitted");
            note=o.getString("note"); echoed=o.optBoolean("echoed",DialogueMemory.legacyEcho(note)); token=o.optString("token",""); roleName=o.optString("roleName","");
        }
        JSONObject json() throws JSONException {
            return new JSONObject().put("chat",chat).put("input",input).put("output",output)
                .put("time",time).put("group",group).put("submitted",submitted).put("echoed",echoed).put("note",note).put("token",token).put("roleName",roleName);
        }
    }
    private void prune() {
        if (items.removeIf(i -> System.currentTimeMillis()-i.time > 86_400_000L)) persist();
    }
    List<Entry> entries() { prune(); return new ArrayList<>(items); }
    History history(ChatRule rule){return history(rule,"");}
    History history(ChatRule rule,String speaker){
        History result=new History();
        if(!config.memory||config.rules.get(rule.name)!=rule)return result;
        result.id=config.historyKey(rule);
        if(config.deep){
            result.speaker=speaker;
            result.snapshot=journal.read(result.id,System.currentTimeMillis());
        }else for(Entry i:entries()){
            if(i.submitted&&result.id.equals(i.token)&&i.group==rule.group&&i.chat.equals(rule.name))
                result.shortTerm.add(0,new String[]{i.input,i.output});
            if(result.shortTerm.size()==config.turns)break;
        }
        return result;
    }
    void remember(Entry e,String speaker){
        if(!config.deep||!e.submitted)return;
        ChatRule r=config.rules.get(e.chat);
        if(r==null||r.group!=e.group||!config.historyKey(r).equals(e.token))return;
        journal.append(e.token,new DialogueMemory.Turn(e.time,e.input,e.output,speaker),System.currentTimeMillis());
    }
    List<DialogueMemory.Turn> recentForImport(ChatRule rule){
        List<DialogueMemory.Turn> result=new ArrayList<>();
        if(!config.deep||config.rules.get(rule.name)!=rule)return result;
        String id=config.historyKey(rule);
        long now=System.currentTimeMillis();
        for(Entry e:entries()){
            if(!DialogueMemory.matchesImport(rule,id,e.token,e.chat,e.group,e.submitted,e.echoed,e.time,now))continue;
            // Do not infer a group member from the text of an older entry.
            DialogueMemory.Turn t=new DialogueMemory.Turn(e.time,e.input,e.output,"");
            if(t.usable(now))result.add(0,t);
        }
        return result;
    }
    Future<Integer> importRecent(ChatRule rule,List<DialogueMemory.Turn> reviewed){
        if(!config.deep||config.rules.get(rule.name)!=rule||enabled||GroupDesk.active())
            throw new IllegalArgumentException("状态已变化，请暂停后重新选择");
        List<DialogueMemory.Turn> current=recentForImport(rule);
        if(reviewed.isEmpty()||current.size()!=reviewed.size())throw new IllegalArgumentException("记录已变化，请重新选择");
        for(int i=0;i<current.size();i++){
            DialogueMemory.Turn t=current.get(i),r=reviewed.get(i);
            if(t.time!=r.time||!t.input.equals(r.input)||!t.output.equals(r.output))
                throw new IllegalArgumentException("记录已变化，请重新选择");
        }
        return journal.importRecent(config.historyKey(rule),current,System.currentTimeMillis());
    }
    void forgetChat(ChatRule r){
        if(config.rules.get(r.name)!=r)throw new IllegalArgumentException("请重新选择会话");
        journal.forget(config.historyKey(r));
        items.removeIf(e->e.group==r.group&&e.chat.equals(r.name));
        persist();enable(false);
    }
    private void persist() {
        try {
            JSONArray data = new JSONArray();
            for (Entry item : items) data.put(item.json());
            prefs.edit().putString("box",seal("box",data.toString())).apply();
        } catch (Exception e) { status = "记录仅在内存中，本机加密不可用"; }
    }
    void add(Entry item) {
        items.add(0,item);
        if (items.size()>20) items.remove(items.size()-1);
        changed(item);
    }
    void changed(Entry item) {
        if(!item.waitForEcho&&item.submitted&&!item.archived){
            item.archived=true;remember(item,"");
        }
        status=item.note;persist();notifyUi();
    }
    void clear() {
        items.clear();
        journal.retain(Collections.emptySet(),System.currentTimeMillis());
        prefs.edit().remove("box").apply();
        revision++;
        WeChatListener.invalidateAll();
        update("已清空回复箱");
    }
    Runnable ui;
    String status="暂无处理记录";
    String probe="", lastTitle="";
    void update(String message) { status=message; notifyUi(); }
    void notifyUi() { if (ui!=null) ui.run(); }
}
