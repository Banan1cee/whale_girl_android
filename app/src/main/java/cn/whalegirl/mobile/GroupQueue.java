package cn.whalegirl.mobile;

import cn.whalegirl.mobile.DiagnosticEvents.Kind;

import java.util.*;
import java.util.regex.Pattern;

/** A session has independent lanes for at most five explicitly selected conversation cards.
 * All mutations run on the service thread. Workers only receive immutable Calls. */
final class GroupQueue {
    static final int MERGE=750, MAX_BURST=6;
    static final long MAX_WAIT=90_000L;
    final int delay;
    final LinkedHashMap<String,Lane> groups=new LinkedHashMap<>();
    private final ArrayDeque<Long> calls=new ArrayDeque<>();
    private long sequence;
    private boolean closed;
    private static final Pattern PREFIX=Pattern.compile("^(?:\\[\\d+条(?:消息)?\\]|\\[有人@我\\]|\\[有人@你\\])\\s*");

    static final class Bubble {
        final String text,who;
        final boolean left;
        // Two transient control IDs. No view, text hash or ID leaves this session.
        long control;
        Bubble(String text,String who,boolean left){
            this.text=Policy.clean(text);this.who=Policy.clean(who);this.left=left;
        }
        String signature(){return (left?"L":"R")+who.length()+":"+who+text;}
        String line(){return who.isEmpty()?text:who+"： "+text;}
    }
    static final class Lane {
        final ChatRule rule;
        boolean known,dirty,notified;
        long lastNotice=-1;
        String speaker="",preview="",hint="",tail="",answer="",lastOut="",state="等列表";
        long first,order,due,busyAt,lastSent,hintAt;
        int unread,delta,version,processed,posted,skipped;
        final List<String> lines=new ArrayList<>();
        List<String> parts=Collections.emptyList();
        int part;
        boolean awaitingEcho;
        String whole="";
        boolean multi(){return parts.size()>1;}
        boolean hasNext(){return part+1<parts.size();}
        void discardPlan(){
            parts=Collections.emptyList();part=0;whole="";answer="";awaitingEcho=false;
        }
        String progress(){return multi()?"第 "+(part+1)+"/"+parts.size()+" 条":"";}
        Call worker;
        Lane(ChatRule r){rule=r;}
        boolean pending(){return !lines.isEmpty();}
        void clear(String reason){
            lines.clear();speaker="";worker=null;discardPlan();tail="";first=due=0;state=reason;version++;
        }
        void miss(String reason){skipped++;dirty=false;notified=false;clear(reason);}
        void baseline(String text,int number){
            preview=Policy.clean(text);unread=number;known=true;
        }
    }
    static final class Call {
        final ChatRule rule;
        final String prompt,tail,speaker;
        final int version;
        Call(Lane l){rule=l.rule;speaker=l.speaker;prompt=String.join("\n",l.lines);tail=l.tail;version=l.version;}
    }
    GroupQueue(Collection<ChatRule> selected){this(selected,MERGE);}
    GroupQueue(Collection<ChatRule> selected,int mergeDelay){
        delay=Math.max(250,Math.min(3000,mergeDelay));
        if(selected.isEmpty()||selected.size()>FollowState.MAX_CHATS)throw new IllegalArgumentException("请选择 1 至 5 个会话");
        for(ChatRule rule:selected){
            if(rule.mode==ChatRule.OFF||groups.containsKey(rule.name))throw new IllegalArgumentException("请选择不同的启用会话");
            groups.put(rule.name,new Lane(rule));
        }
    }
    static String cleanPreview(String s){
        String p=Policy.clean(s);
        for(int i=0;i<3;i++)p=PREFIX.matcher(p).replaceFirst("");
        return p;
    }
    static boolean matches(String preview,Bubble b){
        String p=cleanPreview(preview);
        if(p.isEmpty()||b==null||!b.left||b.text.isEmpty())return false;
        if(p.equals(b.text))return true;
        String[] pair=p.split("[:：]",2);
        return pair.length==2 && !pair[0].trim().isEmpty() && pair[1].trim().equals(b.text)
                && (b.who.isEmpty()||pair[0].trim().equals(b.who));
    }
    // A notification only queues a switch. The text that goes to the model must
    // still come from visible, left-hand bubbles in the verified destination.
    Kind noticeResult=Kind.STALE;
    private boolean reject(Kind why){noticeResult=why;return false;}
    boolean signal(Lane source,String name,boolean group,String body,long posted,long now){
        if(closed||Policy.generic(name))return reject(Kind.HIDDEN);
        Lane target=null;
        for(Lane l:groups.values())if(ChatMatch.header(l.rule.name,name,l.rule.group)){
            if(target!=null)return reject(Kind.DUPLICATE);
            target=l;
        }
        if(target==null)return reject(Kind.UNKNOWN);
        if(source==target)return reject(Kind.CURRENT);
        if(posted<=target.lastNotice)return reject(Kind.STALE);
        if(group&&!target.rule.group)return reject(Kind.TYPE);
        String clean=Policy.content(body);
        if(clean.isEmpty())return reject(Kind.FILTER);
        if(!target.rule.reason(group,clean).isEmpty())return reject(Kind.RULE);
        if(!target.lastOut.isEmpty()&&target.lastOut.equals(clean)&&now-target.lastSent<180000)return reject(Kind.SELF);
        if(target.dirty&&target.hint.equals(clean))return reject(Kind.STALE);
        noticeResult=Kind.NOTICE;
        target.lastNotice=posted;
        if(!target.dirty){target.order=++sequence;target.delta=0;target.hintAt=now;}
        target.hint=clean;target.dirty=true;target.notified=true;
        // Do not infer how many previous lines a coalesced notification represented.
        target.delta=1;target.state="其他会话来信";return true;
    }
    Lane nextOther(Lane here,long now){
        if(closed)return null;
        Lane result=null;
        for(Lane l:groups.values())if(l!=here&&l.dirty){
            if(now-l.hintAt>MAX_WAIT){l.miss("过期已取消");continue;}
            if(result==null||l.order<result.order)result=l;
        }
        return result;
    }
    void list(Lane l,String preview,int badge,long now){
        if(closed)return;
        String p=Policy.clean(preview);
        if(l.notified&&l.dirty){l.baseline(p,badge);return;}
        if(!l.known){l.baseline(p,badge);l.state="已就绪";return;}
        boolean changed=!p.isEmpty()&&!p.equals(l.preview);
        int plus=badge>0?badge-Math.max(0,l.unread):0;
        boolean structured=(!l.preview.isEmpty() && cleanPreview(p).matches("^[^:：\\n]{1,48}[:：]\\s*.+")
                && !p.startsWith("[草稿]") && !p.contains("撤回了一条消息"));
        boolean privateChange=!l.rule.group&&!l.preview.isEmpty()&&!p.startsWith("[草稿]")&&!Policy.content(p).isEmpty();
        boolean newHint=plus>0 || (changed && (badge!=0 || privateChange || structured || p.startsWith("[有人@我]")));
        l.baseline(p,badge);
        if(!l.lastOut.isEmpty()&&now-l.lastSent<180000&&plus<=0&&cleanPreview(p).equals(l.lastOut))return;
        if(!newHint)return;
        if(l.dirty && plus==0 && p.equals(l.hint))return;
        if(!l.dirty){l.order=++sequence;l.hintAt=now;l.delta=0;}
        l.dirty=true;l.hint=p;l.delta=Math.min(MAX_BURST,l.delta+Math.max(1,plus));
        l.state="待核对";
    }
    // Only accept the ordered suffix after an exact list preview match. When a badge
    // advances by more than one, never read beyond that verified count or the last own row.
    boolean receive(Lane l,List<Bubble> messages,long now){
        if(closed||!l.dirty||now-l.hintAt>MAX_WAIT||messages.isEmpty())return false;
        int end=messages.size()-1,match=end;
        for(;match>=0 && match>end-MAX_BURST;match--){
            Bubble b=messages.get(match);
            if(b==null||!b.left)return false;
            if(l.rule.group?matches(l.hint,b):cleanPreview(l.hint).equals(b.text))break;
        }
        if(match<0||match<=end-MAX_BURST)return false;
        int from=Math.max(Math.max(0,end-MAX_BURST+1),match-Math.max(1,l.delta)+1);
        for(int i=match-1;i>=from;i--){
            Bubble v=messages.get(i);
            if(v==null||!v.left||v.signature().equals(l.tail)){from=i+1;break;}
        }
        l.dirty=false;l.notified=false;
        // Re-entering a group only for verification must never repeat the previous input.
        if(l.tail.equals(messages.get(end).signature()) && l.pending() && l.delta<=1)return true;
        return append(l,messages,from,now);
    }
    boolean append(Lane l,List<Bubble> msgs,int from,long now){
        if(closed||from<0||from>=msgs.size())return false;
        // Never merge the already-answered prompt into a new turn between bubbles.
        if(l.part>0||l.awaitingEcho)l.clear("新来信，停止分条");
        ArrayList<String> accepted=new ArrayList<>();
        String speaker=l.pending()?l.speaker:null;
        for(int i=from;i<msgs.size();i++){
            Bubble b=msgs.get(i);
            if(b!=null&&b.left&&b.text.length()>1800){l.miss("消息过长");return true;}
            if(b==null||!b.left||Policy.content(b.text).isEmpty()||
                    (!b.who.isEmpty()&&Policy.content(b.who).isEmpty())){l.miss("跳过非普通文字");return true;}
            if(!l.lastOut.isEmpty()&&l.lastOut.equals(b.text)&&now-l.lastSent<180000)continue;
            if(l.rule.reason(l.rule.group,b.text).isEmpty()){
                // Never derive speaker identity from text typed into a message.
                if(l.rule.group)speaker=speaker==null||speaker.equals(b.who)?b.who:"";
                accepted.add(l.rule.group?b.line():b.text);
            }
        }
        if(accepted.isEmpty()){l.miss("未命中规则");return true;}
        if(l.lines.size()+accepted.size()>MAX_BURST){l.miss("连发超出范围");return true;}
        if(!l.pending())l.first=now;
        l.speaker=speaker==null?"":speaker;
        l.lines.addAll(accepted);
        if(String.join("\n",l.lines).length()>1800){l.miss("消息过长");return true;}
        l.tail=msgs.get(msgs.size()-1).signature();l.version++;l.processed+=accepted.size();
        l.due=now+delay;l.discardPlan();l.state="合并来信";
        return true;
    }
    List<Call> issue(long now){
        ArrayList<Call> out=new ArrayList<>();
        if(closed)return out;
        while(!calls.isEmpty()&&now-calls.peekFirst()>=60000)calls.removeFirst();
        for(Lane l:groups.values()){
            if((l.pending()&&now-l.first>MAX_WAIT)||(l.dirty&&now-l.hintAt>MAX_WAIT)){
                l.miss("过期已取消");continue;
            }
            if(!l.pending()||l.worker!=null||l.dirty||now<l.due||!l.answer.isEmpty())continue;
            if(calls.size()>=8){l.state="稍后处理";continue;}
            l.worker=new Call(l);l.busyAt=now;l.state="生成中";calls.addLast(now);out.add(l.worker);
        }
        return out;
    }
    boolean finish(Call job,String answer,long now){
        Lane l=groups.get(job.rule.name);
        if(closed||l==null||l.worker!=job)return false;
        l.worker=null;
        if(l.version!=job.version||!l.pending())return false;
        if(now-l.first>MAX_WAIT){l.miss("生成已过期");return false;}
        List<String> plan=ReplyParts.split(answer);
        if(plan.isEmpty()){l.miss("回复为空、过长或被过滤");return false;}
        l.whole=Policy.conversationAnswer(answer);l.parts=plan;l.part=0;
        l.answer=plan.get(0);l.state="等待发送"+l.progress();l.order=++sequence;return true;
    }
    Lane next(Set<String> visible){
        if(closed)return null;
        Lane best=null;
        for(Lane l:groups.values()){
            if(!visible.contains(l.rule.name)||(!l.dirty&&l.answer.isEmpty()))continue;
            if(best==null||l.order<best.order)best=l;
        }
        return best;
    }
    boolean eligible(Lane l,Bubble last,long now){
        return !closed && !l.dirty && !l.answer.isEmpty() && l.pending() && now-l.first<=MAX_WAIT
                && !l.awaitingEcho&&last!=null&&l.tail.equals(last.signature())
                && (l.part==0?last.left:!last.left&&last.text.equals(l.lastOut)&&now>=l.due);
    }
    void posted(Lane l,long now){
        l.lastOut=l.answer;l.lastSent=now;l.posted++;
        if(l.multi()){l.awaitingEcho=true;l.state="核对"+l.progress();}
        else l.clear("已点击发送");
    }
    // A click alone never authorizes a second bubble. Only the driver can pass an
    // observed right-hand echo directly following the verified previous tail.
    void afterEcho(Lane l,Bubble echo,boolean uninterrupted,long now){
        if(!l.awaitingEcho)return;
        if(closed||!uninterrupted||l.dirty||now-l.first>MAX_WAIT||echo==null
                ||echo.left||!l.lastOut.equals(echo.text)||!l.hasNext()){
            l.clear("等待新消息");return;
        }
        l.awaitingEcho=false;l.tail=echo.signature();
        l.answer=l.parts.get(++l.part);l.due=now+480;
        l.state="准备发送"+l.progress();
    }
    void close(){
        closed=true;
        for(Lane l:groups.values()){
            l.clear("暂停");l.dirty=false;l.notified=false;l.hint=l.preview=l.lastOut="";
        }
    }
}
