package cn.whalegirl.mobile;

import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import java.security.cert.Certificate;

public class HostChecks {
    private static int count;
    static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        count++;
    }
    interface Block { void run() throws Exception; }
    static void rejects(Block block,String label) {
        try { block.run(); throw new AssertionError(label); }
        catch (Exception ok) { count++; }
    }
    private static String blocked(String title, String text, boolean group) {
        return Policy.blocked(title,Policy.content(text),group,"小海\n阿白","鲸鱼测试群","鲸鲸");
    }
    static void rules() {
        check(Policy.probeText(100,200,"").equals("请在两分钟内接收一条微信通知"),"probe waiting");
        check(!Policy.probeText(110,0,"").contains("两分钟"),"cancelled probe must not show countdown");
        check(Policy.probeText(201,200,"").contains("超时"),"expired before delayed callback");
        check(Policy.probeText(300,0,"有正文").equals("有正文"),"retain completed check");
        check(Policy.probeText(300,400,"旧结果").startsWith("请在"),"new check supersedes old result");
        check(blocked("小海","在吗",false).isEmpty(),"exact contact");
        check(!blocked("小海同学","你好",false).isEmpty(),"no fuzzy match");
        check(!blocked("小海","你好",true).isEmpty(),"known groups cannot pass as private");
        check(!blocked("鲸鱼测试群","早",false).isEmpty(),"manually tagged group");
        check(blocked("鲸鱼测试群","小海: @鲸鲸\u2005吃了吗",true).isEmpty(),"at mention");
        check(blocked("鲸鱼测试群","小海：＠鲸鲸，早",false).isEmpty(),"full width mention");
        check(!blocked("鲸鱼测试群","@鲸鲸同学 你好",true).isEmpty(),"no partial mention");
        check(!blocked("鲸鱼测试群","a@鲸鲸 你好",true).isEmpty(),"not email");
        check(!blocked("微信","内容",false).isEmpty(),"generic title");
        check(!Policy.blocked("小海","你好",false,"","","").isEmpty(),"empty list");
        check(Policy.names(" \n 小海 \n小海").size()==1,"deduplicate contact");
        check(Policy.content("[3条]早安").equals("早安"),"notification counter");
        for (String s:new String[]{"", "你收到了一条新消息","你收到一条新消息","[语音]","[图片]","张三: [图片]",
                "1个联系人发来8条消息","验证码 123456","OTP: 000000","我: 好的","You: okay","小海撤回了一条消息","内容已隐藏"}) {
            check(Policy.content(s).isEmpty(),"ignored: "+s);
        }
        check(Policy.current(1,1,200,true,true),"can send");
        check(!Policy.current(1,2,200,true,true),"settings changed");
        check(!Policy.current(1,1,200,false,true),"paused");
        check(!Policy.current(1,1,200,true,false),"replaced");
        check(!Policy.current(1,1,120001,true,true),"expired");
        check(Policy.sameNotification("a","hello",1,"a","hello",1),"same notification");
        check(!Policy.sameNotification("a","hello",1,"b","hello",1),"notification id reused by different chat");
        check(!Policy.sameNotification("a","hello",1,"a","hello",2),"new update with identical text");
        check(!Policy.sameNotification("a","hello",1,"a","recalled",1),"message changed");
        Policy.Gate gate=new Policy.Gate();
        check(gate.accept(0,"A","hi").isEmpty(),"first");
        check(!gate.accept(1200,"A","hi").isEmpty(),"duplicate");
        check(!gate.accept(2000,"A","new").isEmpty(),"cooldown");
        check(gate.accept(2000,"B","hi").isEmpty(),"isolation");
        check(gate.accept(16000,"A","new").isEmpty(),"cooldown expires");
        gate.sent(17000,"A","hello");
        check(!gate.accept(91000,"A","hello").isEmpty(),"echo");
        check(gate.accept(92000,"A","hi").isEmpty(),"repeat after expiry");
        Policy.Gate flood=new Policy.Gate();
        for (int i=0;i<8;i++) check(flood.accept(0,"c"+i,"hi").isEmpty(),"quota");
        check(!flood.accept(1,"c9","hi").isEmpty(),"quota full");
        check(flood.accept(60001,"c9","hi").isEmpty(),"recovery");
    }

    static class Fake extends HttpsURLConnection {
        final ByteArrayOutputStream sent = new ByteArrayOutputStream();
        int status = 200;
        Fake(URL u) { super(u); }
        @Override public String getCipherSuite() { throw new UnsupportedOperationException(); }
        @Override public Certificate[] getLocalCertificates(){ return null; }
        @Override public Certificate[] getServerCertificates(){ return null; }
        @Override public void connect() {}
        @Override public void disconnect() {}
        @Override public boolean usingProxy(){ return false; }
        @Override public OutputStream getOutputStream(){ return sent; }
        @Override public int getResponseCode(){ return status; }
        @Override public InputStream getInputStream() {
            return new ByteArrayInputStream("{\"choices\":[{\"message\":{\"content\":\"早上好\"},\"finish_reason\":\"stop\"}]}".getBytes(StandardCharsets.UTF_8));
        }
    }
    static Fake connection;
    static int next=200;
    static void chat() {
        check(ChatMatch.header("小林","小林",false),"exact");
        check(!ChatMatch.header("小林","小林同学",false),"recipient prefix");
        check(!ChatMatch.header("小林","小林(3)",false),"private mismatch");
        check(ChatMatch.header("小组","小组（31）",true),"group count");
        check(!ChatMatch.header("微信","微信",false),"generic");
        check(ChatMatch.bubble("小白: @小鱼 早","@小鱼 早",true),"group body");
        check(!ChatMatch.bubble("小白: 早","早",false),"private prefix");
        check(!ChatMatch.bubble("早","早安",false),"new bubble");
        check(!ChatMatch.bubble("验证码 1234","验证码 1234",false),"risk");
        check(ChatMatch.incoming(1080,182,712),"incoming left");
        check(!ChatMatch.incoming(1080,444,920),"outgoing right");
        check(!ChatMatch.incoming(1080,0,1080),"undecidable");
        check(!ChatMatch.sendLabel("发送给朋友") && ChatMatch.sendLabel("发送"),"click target");
        check(!ChatMatch.editorSafe(" ","回复",false),"whitespace draft");
        check(ChatMatch.editorSafe("","回复",false),"empty field");
        check(!ChatMatch.editorSafe("改了","回复",true),"changed after insert");
        check(ChatMatch.editorSafe("回复","回复",true),"match after insert");
        check(ChatMatch.eligible(true,true,1,1,500,true,false),"allowed");
        check(!ChatMatch.eligible(false,true,1,1,500,true,false),"stopped");
        check(!ChatMatch.eligible(true,false,1,1,500,true,false),"manual");
        check(!ChatMatch.eligible(true,true,1,2,500,true,false),"settings changed");
        check(!ChatMatch.eligible(true,true,1,1,500,true,true),"locked");
        check(!ChatMatch.eligible(true,true,1,1,500,false,false),"screen off");
    }
    static void cards() throws Exception {
        Map<String,ChatRule> legacy=ChatRule.fromLegacy("小鱼\n小林","小组","鲸鲸",ChatRule.DEFAULT);
        check(legacy.size()==3,"legacy");
        rejects(() -> ChatRule.fromLegacy("小鱼","小鱼","a","b"),"duplicate legacy");
        Map<String,ChatRule> rules=ChatRule.unpack(ChatRule.pack(legacy.values()));
        check(rules.size()==3 && rules.get("小鱼").token.equals(legacy.get("小鱼").token),"preserve cards");
        check(rules.get("小组").mode==ChatRule.MENTION && rules.get("小鱼").mode==ChatRule.ALL,"default modes");
        check(rules.get("小组").reason(true,"小白: @鲸鲸 早").isEmpty(),"explicit ping");
        check(!rules.get("小组").reason(true,"小白: @鲸鲸鱼 早").isEmpty(),"different ping");
        check(!rules.get("小鱼").reason(true,"早").isEmpty(),"group with personal name");
        check(rules.get("小鱼").reason(false,"早").isEmpty(),"personal all");
        check(!rules.get("小鱼").reason(false,"验证码是 1234").isEmpty(),"filtered all");
        ChatRule key=new ChatRule("小组",true,"小羊",2,"晚安，Hello\n来过","a","少用表情");
        check(key.reason(true,"王: helloKitty").isEmpty(),"keyword case");
        check(!key.reason(true,"王: 明天").isEmpty(),"keyword miss");
        check(!key.reason(true,"晚安: 无关").isEmpty(),"speaker isn't keyword");
        check(!new ChatRule("小组",true,"",3,"","a","").reason(true,"消息").isEmpty(),"inactive");
        rejects(()->new ChatRule("小组",true,"",1,"","a",""),"missing mention");
        rejects(()->new ChatRule("小组",true,"",2," , ，","a",""),"missing keyword");
        rejects(()->new ChatRule("微信",false,"",0,"","a",""),"generic name");
        check(ChatRule.matches("FISH小组","fish") && !rules.containsKey("小"),"search isn't routing");
        check(Providers.catalog("https://a.test/v1/chat/completions").equals("https://a.test/v1/models"),"catalog URL");
        rejects(()->Providers.catalog("http://a.test"),"insecure catalog");
        check(Providers.parse("{\"data\":[{\"id\":\"chat\"},{\"id\":\"chat\"},{\"id\":\"bad key\"},{\"id\":\"text-embedding\"},{\"id\":\"Qwen/v3\"}]}").equals(Arrays.asList("Qwen/v3","chat")),"catalog cleanup");
        for (Providers.Service service:Providers.ALL) if (!service.custom()) {
            check(service.models.size()>1,"multiple models");
            check(Providers.service(service.base)==service,"provider selection");
            check(Providers.service(service.base+".example")==Providers.OTHER,"exact provider");
            check(Policy.endpoint(service.base).startsWith("https://"),"https");
        }
        HashMap<String,ChatRule.Role> roles=new HashMap<>();
        for (String file:new String[]{"roles.json"}) {
            java.nio.file.Path path=java.nio.file.Paths.get(System.getProperty("whale.assets"),file);
            ChatRule.Role.load(roles,new String(java.nio.file.Files.readAllBytes(path),StandardCharsets.UTF_8));
        }
        check(roles.size()==7,"seven included roles");
        check(roles.containsKey("persona-tieba") && roles.containsKey("persona-fight"),"group presets present");
        for (ChatRule.Role r:roles.values()) {
            check(!r.prompt.isEmpty() && r.instruction("专属").contains("专属"),"role prompt");
            String body=new String(Model.payload(Providers.GLM.base,"glm-4.7-flash",r.instruction("专属"),"你好",true,r.group,Collections.emptyList()),StandardCharsets.UTF_8);
            check(body.contains("专属") && body.contains(r.group+"字") && body.contains("disabled"),"glm role");
        }
    }
    static void turnTests() throws Exception {
        TurnTracker.Header header=new TurnTracker.Header();
        check(header.ready(0,true),"initial title");
        check(!header.ready(300,false) && !header.ready(2900,false) && !header.expired(3600),"suspend while typing");
        check(header.ready(5200,true) && !header.expired(24000),"resume with same title");
        check(!header.ready(25000,false) && header.expired(46000),"no permanent lookup");
        TurnTracker t=new TurnTracker();
        check(t.inspect(0,0,false,7,true)==TurnTracker.State.WAIT_SENT,"no starting from history");
        check(t.inspect(500,99,true,0,false)==TurnTracker.State.READY,"anchor right");
        check(t.inspect(1000,99,false,12,true)==TurnTracker.State.UNSTABLE,"wait for motion");
        check(t.inspect(1700,99,false,13,true)==TurnTracker.State.UNSTABLE,"newer bubble wins");
        check(t.inspect(2600,99,false,13,true)==TurnTracker.State.NEW,"stable once");
        check(t.inspect(3100,99,false,13,true)==TurnTracker.State.BUSY && t.stillCurrent(13),"one model call");
        check(t.inspect(4000,99,false,14,true)==TurnTracker.State.UNSTABLE && !t.stillCurrent(13),"stale during request");
        t.done(13);
        check(t.inspect(5100,99,false,14,true)==TurnTracker.State.NEW,"process most recent");
        t.done(14);
        check(t.inspect(5900,99,false,14,true)==TurnTracker.State.OLD,"no replays");
        check(t.inspect(6500,99,false,15,false)==TurnTracker.State.READY,"must be below");
        check(t.inspect(7600,101,false,16,true)==TurnTracker.State.UNSTABLE,"stale right");
        check(t.inspect(9000,101,false,16,true)==TurnTracker.State.LOST,"no adoption of history");
        Policy.Gate guard=new Policy.Gate();
        check(guard.accept(1000,"a","早").isEmpty(),"first notice");
        guard.sent(1500,"a","早呀");
        check(guard.accept(2500,"a","下一句",true).isEmpty(),"no chat cooldown for new screen reply");
        check(!guard.accept(2550,"a","早呀",true).isEmpty(),"no echo");
        check(!guard.accept(2900,"a","下一句").isEmpty(),"late notice");
        for (int i=0;i<6;i++) check(guard.accept(3000+i*100,"a","消息"+i,true).isEmpty(),"rate");
        check(!guard.accept(4800,"a","过快",true).isEmpty(),"rate bound");
        LineText.Result r=LineText.decode(new float[][]{{0,1,0,0},{0,1,0,0},{1,0,0,0},{0,1,0,0},{0,0,1,0}},new String[]{"哈","呀"});
        check(r.text.equals("哈哈呀") && r.confident(),"CTC repeats");
        check(!LineText.decode(new float[][]{{.42f,.58f,0,0}},new String[]{"是","否"}).confident(),"low confidence");
        check(LineText.width(38,42)==320 && LineText.width(703,55)%32==0,"input stride");
    }
    static void model() throws Exception {
        String base="https://example.invalid/v1/";
        String endpoint=base+"chat/completions";
        check(Policy.endpoint(base).equals(endpoint),"suffix");
        check(Policy.endpoint(endpoint).equals(endpoint),"no double suffix");
        for (String url:new String[]{"http://example.invalid", "https://test:pw@example.invalid","https://example.invalid?key=test","x","https://a/#x"})
            rejects(() -> Policy.endpoint(url),"reject insecure URL");
        List<String[]> context=Collections.singletonList(new String[]{"之前问","之前答"});
        byte[] data=Model.payload("model-test","人设","测试消息",true,context);
        JSONObject request=new JSONObject(new String(data,StandardCharsets.UTF_8));
        JSONArray m=request.getJSONArray("messages");
        check(m.length()==4 && m.getJSONObject(0).getString("role").equals("system"),"message roles");
        check(m.getJSONObject(0).getString("content").contains("群聊"),"group instruction");
        check(m.getJSONObject(1).getString("content").equals("之前问"),"memory order");
        check(m.getJSONObject(2).getString("role").equals("assistant"),"assistant");
        check(m.getJSONObject(3).getString("content").equals("测试消息"),"incoming body");
        check(!request.has("apiKey"),"no key in body");
        String longText=String.join("",Collections.nCopies(110,"一段文字。"));
        JSONObject response=new JSONObject().put("message",new JSONObject().put("content",longText)).put("finish_reason","stop");
        JSONObject reply=new JSONObject().put("choices",new JSONArray().put(response));
        check(Model.decode(reply.toString(),true).equals(longText),"complete long conversation answer");
        rejects(()->Model.decode(reply.toString()),"legacy single send still limited");
        response.put("finish_reason","length");
        rejects(()->Model.decode(reply.toString(),true),"never split incomplete output");
        rejects(() -> Model.decode("{}"),"malformed response");
        rejects(() -> Model.decode("{\"choices\":[{\"message\":{\"content\":\"ok\"},\"finish_reason\":\"length\"}]}"),"truncated response");
        for (String raw:new String[]{" ","<think>推理</think>","null","验证码 123456",new String(new char[501]).replace('\0','a')})
            check(Policy.answer(raw).isEmpty(),"filter unsafe output");
        // 所有网络请求在进程内拦截。测试不接触任何真实服务或应用配置。
        URL.setURLStreamHandlerFactory(protocol -> "https".equals(protocol) ? new URLStreamHandler() {
            @Override protected URLConnection openConnection(URL u) {
                connection=new Fake(u); connection.status=next; return connection;
            }
        } : null);
        check(Model.request(base,"mock-only",data).equals("早上好"),"mock round trip");
        check(!connection.getInstanceFollowRedirects(),"no redirects");
        check(connection.getURL().toString().equals(endpoint),"request endpoint");
        check("Bearer mock-only".equals(connection.getRequestProperty("Authorization")),"bearer");
        check("POST".equals(connection.getRequestMethod()),"post");
        check(Arrays.equals(data,connection.sent.toByteArray()),"body transmitted");
        for (int code:new int[]{301,401,429,500}) {
            next=code;
            try { Model.request(base,"mock-only",data); throw new AssertionError("HTTP error not caught"); }
            catch (IOException e) { check(Model.error(e).contains(""+code),"status "+code); }
        }
        check(!Model.error(new IOException("secret")).contains("secret"),"redacted error");
    }
    static JSONObject asset(String ver)throws Exception{
        String name="WhaleGirl-"+ver+"-test.apk";
        return new JSONObject().put("name",name).put("browser_download_url",Release.PAGE+"/download/android-test/"+name);
    }
    private static JSONObject beta(String version)throws Exception{
        String tag="v"+version,name="WhaleGirl-"+version+".apk";
        JSONObject apk=new JSONObject().put("name",name).put("state","uploaded").put("size",500)
                .put("browser_download_url",Release.PAGE+"/download/"+tag+"/"+name);
        return new JSONObject().put("tag_name",tag).put("draft",false).put("prerelease",true)
                .put("assets",new JSONArray().put(apk));
    }
    static void releases() throws Exception {
        JSONObject v=new JSONObject().put("tag_name","android-test");
        JSONArray list=new JSONArray().put(v.put("assets",new JSONArray().put(asset("0.6.1"))
            .put(asset("0.12.0")).put(asset("1.0.0").put("browser_download_url","https://example.org/wrong.apk"))));
        check(Release.select(list.toString()).version.equals("0.12.0"),"numeric release and trusted url");
        check(Release.compare("1.2.0","1.2.0")==0&&Release.compare("0.6.9","0.6.10")<0,"version order");
        v.put("prerelease",true);check(Release.select(list.toString())==null,"skip experimental preview");
        JSONArray feed=new JSONArray().put(beta("0.7.3")).put(beta("0.8.0"));
        Release latest=Release.select(feed.toString());
        check(latest.preview&&"0.8.0".equals(latest.version),"public prerelease is visible");
        check(latest.download.equals(Release.PAGE+"/download/v0.8.0/WhaleGirl-0.8.0.apk"),"exact GitHub download link");
        feed.put(beta("0.10.0").put("draft",true));
        check(Release.select(feed.toString()).version.equals("0.8.0"),"skip drafts even with assets");
        feed.put(beta("0.9.0").put("prerelease",false));
        check(!Release.select(feed.toString()).preview,"newer stable release wins");
        feed.put(beta("0.10.0"));
        check(Release.select(feed.toString()).version.equals("0.10.0"),"numeric ordering across channels");
        feed.put(beta("0.10.0").put("prerelease",false));
        check(!Release.select(feed.toString()).preview,"stable wins at equal version");
        JSONObject bad=beta("0.11.0");
        JSONObject apk=bad.getJSONArray("assets").getJSONObject(0);
        JSONArray broken=new JSONArray().put(bad);
        apk.put("state","starter");
        check(Release.select(broken.toString())==null,"ignore incomplete uploads");
        apk.put("state","uploaded").put("size",0);
        check(Release.select(broken.toString())==null,"ignore empty assets");
        apk.put("size",100).put("browser_download_url","https://example.org/WhaleGirl-0.11.0.apk");
        check(Release.select(broken.toString())==null,"untrusted preview target");
        for(String suffix:new String[]{"-internal.apk","-arm64-v8a.apk",".exe"}){
            String badName="WhaleGirl-0.11.0"+suffix;
            apk.put("name",badName).put("browser_download_url",Release.PAGE+"/download/v0.11.0/"+badName);
            check(Release.select(broken.toString())==null,"not a universal public build");
        }
        JSONObject mismatch=beta("0.9.0").put("tag_name","v0.8.0");
        mismatch.getJSONArray("assets").getJSONObject(0).put("browser_download_url",Release.PAGE+"/download/v0.8.0/WhaleGirl-0.9.0.apk");
        check(Release.select(new JSONArray().put(mismatch).toString())==null,"tag does not match apk");
        v.put("prerelease",false).put("draft",true);check(Release.select(list.toString())==null,"skip draft");
        v.put("draft",false).put("assets",new JSONArray().put(asset("1.0.0").put("name","desktop.exe")));
        check(Release.select(list.toString())==null,"skip desktop bundles");
        check(Release.select("[]")==null,"no releases yet");
        check("https://wgirl.zyyc.cc/".equals(Release.SITE),"official website");
        check("Banan1cee/whale_girl_android".equals(Release.REPO),"independent Android repository");
        check("0.8.2".equals(Release.VERSION)&&Release.compare("0.8.1",Release.VERSION)<0,"upgrade from 0.8.1");
        Release current=Release.select(new JSONArray().put(beta("0.8.1")).put(beta("0.8.2")).toString());
        check(current!=null&&current.preview&&current.version.equals(Release.VERSION)
                &&current.download.equals("https://github.com/Banan1cee/whale_girl_android/releases/download/v0.8.2/WhaleGirl-0.8.2.apk"),
                "public 0.8.2 under the new owner");
        JSONObject transferred=beta("0.8.2");
        transferred.getJSONArray("assets").getJSONObject(0).put("browser_download_url",
                "https://github.com/whalegirl12/whale_girl_android/releases/download/v0.8.2/WhaleGirl-0.8.2.apk");
        check(Release.select(new JSONArray().put(transferred).toString())==null,"reject assets on the former path");
        String name="WhaleGirl-"+Release.VERSION+".apk";
        v.put("assets",new JSONArray().put(new JSONObject().put("name",name).put("browser_download_url",Release.PAGE+"/download/android-test/"+name)));
        check(Release.VERSION.equals(Release.select(new JSONArray().put(v).toString()).version),"recognize universal artifact");
    }
    static void personas() throws Exception {
        String[] fields={"星星","星星","18","作家","理性","银发","海边","短句","用口语"};
        Persona o=new Persona(null,fields,true,true,true);
        Persona v=Persona.unpack(Persona.pack(Arrays.asList(o))).get(o.id);
        check(Arrays.equals(v.fields,fields)&&v.extend&&v.playful&&v.opinions,"saved personal settings");
        check(v.role().prompt.contains("银发")&&v.role().prompt.contains("用口语")&&v.role().prompt.contains("延伸话题"),"custom instructions");
        ChatRule own=new ChatRule("主人卡",false,"",0,"",v.id,"");
        ChatRule group=new ChatRule("测试群",true,"",0,"",v.id,"");
        check(Persona.relationship(own,own.token,"小鲸",true).contains("小鲸"),"owner address only on specific card");
        check(!Persona.relationship(group,own.token,"小鲸",true).contains("小鲸"),"no owner address in group");
        check(!Persona.relationship(own,group.token,"小鲸",true).contains("小鲸"),"other private");
        check(Persona.relationship(null,own.token,"小鲸",true).isEmpty(),"no owner address in model check");
        rejects(()->new Persona("persona-standard",fields,false,false,false),"no editing builtin");
        rejects(()->new Persona(null,new String[]{"空息","","","","","","","",""},false,false,false),"empty personality");
        check(Persona.inQuietHours(1380,420,1410)&&Persona.inQuietHours(1380,420,80)&&!Persona.inQuietHours(1380,420,420),"overnight quiet");
        check(Persona.inQuietHours(500,600,500)&&!Persona.inQuietHours(500,600,499)&&!Persona.inQuietHours(500,600,600),"day quiet");
    }
    static void diagnostics(){
        long t=2*DiagnosticEvents.MAX_AGE;
        DiagnosticEvents d=new DiagnosticEvents((t-1)+" START 2\n"+(t+1)+" STANDBY\n"+(t-86400001)+" TB_ON\n"+
                t+" FILL 1 PRIVATE_NAME\n"+t+" UNKNOWN_TYPE 77\n"+t+" NO_TITLE -10\n"+t+" LIST 1234567\n",t);
        check(d.encode().equals((t-1)+" START 2"),"log rejects strings, unknown codes, invalid metrics and dates");
        check(!d.display().contains("PRIVATE_NAME")&&d.display().contains("开始自动回复"),"preview contains only allowed fields");
        d.add(t,DiagnosticEvents.Kind.FRAME,1,2,3,4,5,6,7,8,9);
        check(!d.encode().contains("FRAME"),"bound event arity");
        for(int i=0;i<180;i++)d.add(t+i,DiagnosticEvents.Kind.HTTP,i);
        check(d.encode().split("\n").length==100&&d.encode().startsWith((t+80)+" HTTP 80\n"),"keep newest 100 events only");
        check(new DiagnosticEvents(d.encode(),t+180).encode().equals(d.encode()),"survives relaunch");
        check(new DiagnosticEvents(d.encode(),t+180+DiagnosticEvents.MAX_AGE).encode().isEmpty(),"expire even with no new traffic");
        check(DiagnosticEvents.lengthBand(40)==1&&DiagnosticEvents.lengthBand(41)==2&&
                DiagnosticEvents.lengthBand(121)==3&&DiagnosticEvents.lengthBand(251)==4,"coarse length only");
    }
    static void setup(){
        SetupPlan blank=new SetupPlan(true,true,true,false,false,false,false,0,false);
        check(blank.readyCount()==1,"a preinstalled reader alone does not pass setup");
        check(blank.afterDevice()==SetupPlan.DEVICE&&!blank.canReview(),"blank device cannot skip permission checks");
        for(int flags=0;flags<64;flags++){
            SetupPlan p=new SetupPlan((flags&1)==0,(flags&2)==0,(flags&4)==0,(flags&8)==0,
                (flags&16)==0,(flags&32)==0,true,1,true);
            check(p.environment()==(flags==0)&&p.canReview()==(flags==0),"check all prerequisites");
            check(!p.needsCheck(false,true),"installed user keeps access to home after a service disconnects");
            check(!p.needsCheck(false,false),"never reset an approved configuration");
            int n=((flags&4)==0?1:0)+((flags&24)==0?1:0)+((flags&32)==0?1:0);
            check(p.readyCount()==n&&p.setupReady()==(n==3),"three independent cards");
            check(p.afterDevice()==(n==3?SetupPlan.DONE:SetupPlan.DEVICE),"no skip on return");
            for(int dest=SetupPlan.MODEL;dest<=SetupPlan.REVIEW;dest++)
                check(p.route(dest)==(n==3?dest:SetupPlan.DEVICE),"no bypass via restored tab or home");
        }
        for(int n=0;n<=6;n++){
            SetupPlan p=new SetupPlan(true,true,true,true,true,true,true,n,false);
            boolean count=n>0&&n<=5;
            check(p.canReview()==count&&p.afterDevice()==(count?SetupPlan.REVIEW:SetupPlan.CHATS),"bounded chat count");
            check(!p.approved&&p.mayFinish()==count,"selected is not approved");
        }
        SetupPlan justGranted=new SetupPlan(true,true,true,true,false,true,false,0,false);
        check(!justGranted.notifications()&&justGranted.readyCount()==2&&!justGranted.setupReady(),"grant without service");
        for(int flags=0;flags<16;flags++){
            boolean stage=(flags&1)!=0,key=(flags&2)!=0,cards=(flags&4)!=0,roles=(flags&8)!=0;
            boolean keep=SetupPlan.keepHome(stage,key,cards,roles);
            check(keep==(flags!=0&&!stage),"keep existing data without skipping an in-progress wizard");
        }
        SetupPlan readyToSave=new SetupPlan(true,true,true,true,true,true,true,1,false);
        check(readyToSave.mayFinish()&&!readyToSave.approved,"finish independently of sending");
        check(readyToSave.needsCheck(false,false),"fresh setup requires all three checks");
        check(!readyToSave.needsCheck(true,false),"verified prerequisites admit the next step");
        check(!justGranted.mayFinish()&&justGranted.needsCheck(true,false),"lost service blocks incomplete setup");
        check(!justGranted.needsCheck(true,true),"finished setup returns to original home when services disconnect");
        check(!blank.needsCheck(true,true),"changing settings never restarts a completed guide");
        check(!blank.mayFinish(),"no finish without config");
        check(readyToSave.offerShortcut(true,false,false,false,true),"first finish presents the volume tip");
        check(!readyToSave.offerShortcut(false,false,false,false,true),"no early tip");
        check(!readyToSave.offerShortcut(true,true,false,false,true),"home re-entry is quiet");
        check(readyToSave.offerShortcut(true,true,true,false,true),"restore the visible dialog after rotation");
        check(!readyToSave.offerShortcut(true,false,false,true,true),"no busy overlay");
        check(!readyToSave.offerShortcut(true,false,false,false,false),"no overlay on other tabs");
        check(!blank.offerShortcut(true,false,false,false,true),"do not prompt on missing config");
        check(readyToSave.shortcutHint(false,false)==SetupPlan.Hint.CONFIRM,"never claim approval before review");
        check(justGranted.shortcutHint(false,false)==SetupPlan.Hint.MISSING,"unbound listener blocks startup");
        SetupPlan enabled=new SetupPlan(true,true,true,true,true,true,true,1,true);
        check(enabled.shortcutHint(false,false)==SetupPlan.Hint.READY,"approved, waiting for key chord");
        check(enabled.shortcutHint(false,true)==SetupPlan.Hint.QUIET,"do not promise start during quiet hours");
        check(enabled.shortcutHint(true,false)==SetupPlan.Hint.RESTART,"reader already running");
        SetupPlan noKey=new SetupPlan(true,true,true,true,true,true,false,1,false);
        check(!noKey.canReview()&&noKey.afterDevice()==SetupPlan.MODEL,"saved card without key");
        check(ChatRule.defaultMode(false)==ChatRule.ALL&&ChatRule.defaultMode(true)==ChatRule.MENTION,"wizard reply defaults");
    }
    public static void main(String[] args) throws Exception {
        setup();
        diagnostics();
        rules(); chat(); cards(); releases(); personas(); turnTests(); model(); System.out.println("PASS: "+count+" checks");
    }
}
