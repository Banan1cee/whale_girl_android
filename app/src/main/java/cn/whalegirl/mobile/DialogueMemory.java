package cn.whalegirl.mobile;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Pure on-device context selection. Nothing retrieved is a system instruction. */
final class DialogueMemory {
    static final int DEFAULT=10000, DEFAULT_ROUNDS=60, MAX_PAIRS=1000, MAX_CHARS=240000;
    static final long DAY=86400000L, TTL=90*DAY;
    // In 0.8.0/1 the model form also wrote memory=false on first setup.
    // Saving a memory mode explicitly writes deepMemory (including false).
    static boolean needsEnhancedDefault(boolean modeSaved,boolean legacyOn,boolean legacyRounds){
        return !modeSaved&&!legacyOn&&!legacyRounds;
    }
    static boolean legacyEcho(String note){
        return "微信桥接 · 已见本机回显".equals(note)
                ||note.matches("微信桥接 · (?:[2-9]|1[0-9]|2[0-4]) 条均已见本机回显");
    }
    static boolean matchesImport(ChatRule r,String expected,String key,String chat,boolean group,
                                 boolean submitted,boolean echoed,long time,long now){
        return submitted&&echoed&&!expected.isEmpty()&&expected.equals(key)
                &&r.name.equals(chat)&&r.group==group&&time>0&&time<=now&&now-time<DAY;
    }
    static final class Turn {
        final long time;
        final String input,output,speaker;
        Turn(long at,String in,String out,String who){time=at;input=in;output=out;speaker=who;}
        boolean usable(long now){
            return time>0&&now>=time&&now-time<TTL&&!Policy.content(input).isEmpty()
                &&!Policy.conversationAnswer(output).isEmpty()&&speaker.length()<=128
                &&(speaker.isEmpty()||!Policy.content(speaker).isEmpty());
        }
    }
    // Records passed to pack() are chronological, as in the serialized journal.
    static List<Turn> bounded(List<Turn> all,long now){
        ArrayList<Turn> kept=new ArrayList<>();
        int chars=0;
        for(int i=all.size()-1;i>=0&&kept.size()<MAX_PAIRS;i--){
            Turn t=all.get(i);
            if(!t.usable(now))continue;
            chars+=t.input.length()+t.output.length()+t.speaker.length();
            if(chars>MAX_CHARS)break;
            kept.add(t);
        }
        Collections.reverse(kept);
        return kept;
    }
    static String pack(List<Turn> turns) throws JSONException {
        JSONArray data=new JSONArray();
        for(Turn t:turns)data.put(new JSONArray().put(t.time).put(t.input).put(t.output).put(t.speaker));
        return data.toString();
    }
    static List<Turn> unpack(String json) throws JSONException {
        JSONArray data=new JSONArray(json);
        List<Turn> out=new ArrayList<>();
        for(int i=0;i<data.length();i++){
            JSONArray t=data.getJSONArray(i);
            out.add(new Turn(t.getLong(0),t.getString(1),t.getString(2),t.getString(3)));
        }
        return out;
    }
    static int budget(int n){return Math.min(20000,Math.max(2000,n));}
    static int estimate(String s){
        int n=0;
        for(int i=0;i<s.length();){
            int c=s.codePointAt(i);i+=Character.charCount(c);
            if(Character.isWhitespace(c))continue;
            n+=(c>=0x3000&&c<=0x30ff||c>=0x3400&&c<=0x4dbf||c>=0x4e00&&c<=0x9fff
                ||c>=0xf900&&c<=0xfaff)?65:c>0xffff?250:30;
        }
        return (int)Math.ceil(Math.ceil(n/100.0)*1.08);
    }
    static String clip(String s,int n){
        if(s.length()<=n)return s;
        int end=Character.isHighSurrogate(s.charAt(n-1))?n-1:n;
        return s.substring(0,end)+"…";
    }
    static final class Frame {
        final List<String[]> recent=new ArrayList<>();
        String input;
        int used,remembered,recap;
        Frame(String text){input=text;used=estimate(text)+4;}
        boolean add(String in,String out,int ceiling){
            int cost=estimate(in)+estimate(out)+8;
            if(used+cost>ceiling)return false;
            recent.add(0,new String[]{in,out});used+=cost;return true;
        }
    }

    private static final Pattern TERM=Pattern.compile("[\\u3040-\\u30ff\\u3400-\\u9fff\\uf900-\\ufaff]+|[\\p{L}\\p{N}_]+");
    private static final Set<String> STOP=new HashSet<>(Arrays.asList(
        "记得","还记","之前","那个","什么","的是","这个","我的","知道","怎么","上次","记住","请问","刚才","你说","说过","我说","今天","昨天","一下","那个"));
    private static Set<String> terms(String s){
        Matcher m=TERM.matcher(clip(s,480).toLowerCase(Locale.ROOT));
        Set<String> keys=new HashSet<>();
        while(m.find()&&keys.size()<140){
            String word=m.group();
            if(word.length()<2)continue;
            int first=word.codePointAt(0);
            if(first<0x3000){keys.add(word);continue;}
            for(int i=0;i+1<word.length()&&keys.size()<140;i++){
                String pair=word.substring(i,i+2);
                if(!STOP.contains(pair))keys.add(pair);
            }
        }
        return keys;
    }
    private static double match(Set<String> a,Set<String> b){
        if(a.isEmpty()||b.isEmpty())return 0;
        int common=0;
        for(String k:a)if(b.contains(k))common++;
        return common/Math.sqrt((double)a.size()*b.size());
    }
    // A quoted user statement is evidence, never a fact generated by the assistant.
    private static final Pattern BIO=Pattern.compile("(?:我(?:现在|已经|最近|特别|最|不再|不|很)?(?:叫|住在|搬到|在读|喜欢|爱吃|讨厌|打算|准备|计划|过敏|要去|正在|不吃|改名)|叫我|别叫我|记住|我的.{1,10}?(?:是|叫)|请记得|以后别)");
    private static String slot(String s){
        if(s.contains("?")||s.contains("？")||s.endsWith("吗")||s.endsWith("呢")||s.contains("你还记得"))return "";
        Matcher m=BIO.matcher(s);
        if(!m.find())return "";
        String hit=m.group();
        if(hit.contains("叫我")||hit.contains("改名")||hit.endsWith("叫")&&!hit.startsWith("我的"))return "称呼";
        if(hit.startsWith("我的"))return hit.substring(2,hit.length()-1);
        if(hit.contains("搬到")||hit.contains("住在"))return "居住";
        if(hit.contains("计划")||hit.contains("打算")||hit.contains("准备")||hit.contains("要去")||hit.contains("正在"))return "计划";
        if(hit.contains("喜欢")||hit.contains("讨厌")||hit.contains("爱吃")||hit.contains("不吃")){
            String object=s.substring(m.end()).split("[，。,.！!\\s]",2)[0].replaceFirst("了$","");
            return "喜好/"+clip(object,20);
        }
        return "自述/"+clip(s,24);
    }
    private static String cleanUtterance(Turn t,String nick){
        String s=t.input;
        if(!t.speaker.isEmpty()&&s.startsWith(t.speaker+"： "))s=s.substring(t.speaker.length()+2);
        return stripMention(s,nick);
    }
    static String stripMention(String s,String nick){
        if(nick.isEmpty())return s.trim();
        return s.replace("@"+nick+" "," ").replace("＠"+nick+" "," ").trim();
    }
    private static final class Candidate {
        final String quote,kind;
        final Set<String> keys;
        final int index;
        final double score;
        Candidate(int index,String quote,String kind,Set<String> keys,double score){
            this.index=index;this.quote=quote;this.kind=kind;this.keys=keys;this.score=score;
        }
    }
    private static String date(SimpleDateFormat fmt,long at){return fmt.format(new Date(at));}
    private static String recentInput(SimpleDateFormat fmt,List<Turn> records,int i){
        Turn t=records.get(i);
        return "〔"+date(fmt,t.time)+"〕 "+t.input;
    }
    private static String quoted(String text){
        return JSONObject.quote(text.replace('\n',' ').replace('\r',' '));
    }

    static Frame select(List<Turn> all,ChatRule rule,String speaker,String text,int turns,int tokens,long now){
        Frame frame=new Frame(text);
        int max=budget(tokens);
        if(all.isEmpty()||turns<1||frame.used>=max)return frame;
        SimpleDateFormat fmt=new SimpleDateFormat("MM-dd HH:mm",Locale.CHINA);
        List<Turn> recent=bounded(all,now);
        int start=recent.size();
        int recallCap=Math.min(2200,max*9/55),summaryCap=Math.min(1500,max*9/55);
        int historyLimit=Math.max(max*6/10,max-recallCap-summaryCap);
        for(int i=recent.size()-1;i>=0&&recent.size()-i<=turns;i--){
            Turn t=recent.get(i);
            if(!frame.add(recentInput(fmt,recent,i),t.output,i==recent.size()-1?max:historyLimit))break;
            start=i;
        }
        if(start==0||frame.used+75>=max)return frame;
        String nick=rule.group?rule.nick:"";
        boolean named=!rule.group||!speaker.isEmpty();
        String current=stripMention(text,nick);
        if(rule.group&&!speaker.isEmpty()&&current.startsWith(speaker+"： "))current=current.substring(speaker.length()+2);
        Set<String> query=terms(current);
        Set<String> seen=new HashSet<>(),claimed=new HashSet<>();
        List<Candidate> candidates=new ArrayList<>();
        Set<Integer> skipSummary=new HashSet<>();
        String currentFact=slot(current);
        if(!currentFact.isEmpty())claimed.add(currentFact);
        for(int i=recent.size()-1;i>=0;i--){
            Turn t=recent.get(i);
            if(!named||rule.group&&!t.speaker.equals(speaker)){
                skipSummary.add(i);continue;
            }
            String s=cleanUtterance(t,nick);
            String key=slot(s);
            boolean duplicate=!seen.add(s)||!key.isEmpty()&&!claimed.add(key);
            if(duplicate||s.isEmpty()){skipSummary.add(i);continue;}
            if(i>=start)continue;
            Set<String> keywords=terms(s);
            double similarity=match(query,keywords);
            if(key.isEmpty()&&similarity==0){
                // A remembered answer is quoted as the assistant, never as a user fact.
                similarity=.6*match(query,terms(t.output));
                if(similarity==0)continue;
            }
            double freshness=1.0/(1.0+(now-t.time)/(7.0*DAY));
            double score=similarity*2+(key.isEmpty()?0:0.38)+("称呼".equals(key)?.20:0)+.08*freshness;
            String line=date(fmt,t.time)+" "+(rule.group?"该成员":"对方")+"说过 "+quoted(clip(s,220));
            if(key.isEmpty())line+=" 当时我的回复 "+quoted(clip(t.output,140));
            candidates.add(new Candidate(i,line,key,keywords,score));
        }
        String head="〔较早对话摘录，供理解指代。引文是历史聊天，请以较新的说法为准〕\n";
        String tail="〔这次收到的消息〕\n";
        int reserved=estimate(head+tail)+5;
        if(frame.used+reserved>=max)return frame;
        StringBuilder recalled=new StringBuilder(),recap=new StringBuilder();
        int space=Math.min(recallCap,max-frame.used-reserved);
        List<Candidate> chosen=new ArrayList<>();
        // Maximal marginal relevance: prioritize relevance, penalize near-duplicates.
        while(chosen.size()<5&&!candidates.isEmpty()&&space>0){
            Candidate best=null;double high=-1;
            for(Candidate c:candidates){
                double near=0;
                for(Candidate other:chosen)near=Math.max(near,match(other.keys,c.keys));
                double value=c.score-.32*near;
                if(value>high){best=c;high=value;}
            }
            if(best==null||high<=0)break;
            candidates.remove(best);
            int cost=estimate(best.quote)+1;
            if(space<cost)continue;
            space-=cost;chosen.add(best);skipSummary.add(best.index);
        }
        chosen.sort(Comparator.comparingInt(item->item.index));
        for(Candidate c:chosen)recalled.append(c.quote).append('\n');
        frame.remembered=chosen.size();
        // A small rolling catch-up made only of quotes, including both sides.
        space=Math.min(summaryCap,max-frame.used-reserved-estimate(recalled.toString()));
        for(int i=start-1;i>=0&&frame.recap<4&&space>0;i--){
            if(skipSummary.contains(i))continue;
            Turn t=recent.get(i);
            String in=cleanUtterance(t,nick);
            if(in.length()<3)continue;
            String line=date(fmt,t.time)+" "+(rule.group?"该成员":"对方")+" "+quoted(clip(in,100))+" 我 "+quoted(clip(t.output,80))+"\n";
            int cost=estimate(line)+1;
            if(cost>space)continue;
            recap.insert(0,line);space-=cost;frame.recap++;
        }
        if(recalled.length()+recap.length()>0){
            String full=head+recalled+recap+tail+text;
            int used=frame.used-estimate(text)+estimate(full);
            if(used<=max){frame.input=full;frame.used=used;}
            else frame.remembered=frame.recap=0;
        }
        return frame;
    }
}
