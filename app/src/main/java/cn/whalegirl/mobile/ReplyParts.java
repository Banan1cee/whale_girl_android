package cn.whalegirl.mobile;

import java.text.BreakIterator;
import java.util.*;

/** Build a complete plan before filling the first editor. Never truncate a reply. */
final class ReplyParts {
    private static final int LIMIT=56, MAX_PARTS=24;
    private static final String END="。！？!?；;…", CLOSE="”’」』】）》〉）)]", PAUSE="，,、：:";
    private static boolean joined(String s,int pos){
        if(pos<=0||pos>=s.length())return false;
        int next=s.codePointAt(pos),prev=s.codePointBefore(pos);
        if(next==0x200d||prev==0x200d||next==0xfe0f||next==0x20e3
                ||next>=0x1f3fb&&next<=0x1f3ff)return true;
        if(next>=0x1f1e6&&next<=0x1f1ff&&prev>=0x1f1e6&&prev<=0x1f1ff){
            int n=0;
            while(pos>0){
                int point=s.codePointBefore(pos);
                if(point<0x1f1e6||point>0x1f1ff)break;
                n++;pos-=Character.charCount(point);
            }
            return n%2==1;
        }
        return false;
    }
    static List<String> split(String input){
        String s=Policy.conversationAnswer(input);
        if(s.isEmpty())return Collections.emptyList();
        List<String> pieces=new ArrayList<>();
        BreakIterator chars=BreakIterator.getCharacterInstance(Locale.ROOT);
        chars.setText(s);
        int start=0;
        while(start<s.length()){
            int end=start,sentence=-1,pause=-1,space=-1,lines=1,units=0;
            boolean ended=false;
            for(int at=chars.following(start);at!=BreakIterator.DONE;at=chars.next()){
                if(joined(s,at))continue;
                int point=s.codePointAt(end);
                if(point=='\n'||point=='\r'){
                    if(++lines>3)break;
                }
                if(++units>LIMIT)break;
                end=at;
                if(END.indexOf(point)>=0||point=='\n'||point=='\r'
                        ||point=='.'&&(end==s.length()||Character.isWhitespace(s.codePointAt(end))))ended=true;
                else if(CLOSE.indexOf(point)<0)ended=false;
                if(ended)sentence=end;
                if(PAUSE.indexOf(point)>=0)pause=end;
                if(Character.isWhitespace(point))space=end;
            }
            if(end<=start)return Collections.emptyList();
            if(end<s.length()){
                if(sentence>start)end=sentence;
                else if(pause>start)end=pause;
                else if(space>start)end=space;
                // Keep a final punctuation run with its sentence, even at the limit.
                while(end<s.length()&&end-start<LIMIT+5){
                    int next=s.codePointAt(end);
                    if(END.indexOf(next)<0&&CLOSE.indexOf(next)<0&&PAUSE.indexOf(next)<0)break;
                    if(joined(s,end+Character.charCount(next)))break;
                    end+=Character.charCount(next);
                }
            }
            String piece=Policy.clean(s.substring(start,end));
            if(!piece.isEmpty()){
                if(pieces.size()>=MAX_PARTS||Policy.answer(piece).isEmpty())return Collections.emptyList();
                pieces.add(piece);
            }
            start=end;
            while(start<s.length()&&Character.isWhitespace(s.codePointAt(start)))
                start+=Character.charCount(s.codePointAt(start));
        }
        return Collections.unmodifiableList(pieces);
    }
}
