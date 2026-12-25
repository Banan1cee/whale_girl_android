package cn.whalegirl.mobile;

import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;

/** All WeChat UI actions pass this single foreground state machine. */
final class GroupDriver {
    interface Port {
        boolean openNotice(GroupQueue.Lane target);
        boolean click(AccessibilityNodeInfo button);
        boolean fill(AccessibilityNodeInfo editor,String reply);
        boolean retract(GroupPage f,ChatRule rule,String expected);
        void submitted(GroupQueue.Lane lane);
        void echoed(GroupQueue.Lane lane);
        boolean reveal(AccessibilityNodeInfo lastIncoming);
        boolean advance(GroupPage page,ChatRule rule,String draft);
    }
    enum Phase { LIST, STAY, OPEN, FILLED, VERIFY, BACK, STOP }
    final GroupQueue queue;
    final Port port;
    Phase phase=Phase.LIST;
    GroupQueue.Lane selected;
    String problem="", stable="";
    int window=-1;
    long since, observed, missing=-1;
    boolean started,stay;
    String fault="none";
    boolean awaitingClear,waitingPosition,layoutWait,waitingKeyboard;
    int initialTop,initialBottom,resizeWaits,resizeRestores,cancelledDrafts;
    int reanchored,reveals,paired;
    int proofOld,proofCurrent,proofCommon,proofFlags,proofPart,proofTotal;
    private long lastControl,priorControl;
    private void rememberControls(GroupPage f){
        int n=f.bubbles.size();
        lastControl=n<1||f.last()==null?0:f.last().control;
        priorControl=n<2||f.bubbles.get(n-2)==null?0:f.bubbles.get(n-2).control;
    }
    // The editor may lift several old rows. Only accept two distinct, unique
    // consecutive signatures on their original controls and a positive title.
    private boolean pairProof(GroupPage frame,List<String> rows,int end){
        if(previous==null||previous.size()<2||end<2||end>rows.size()||frame.byContinuity
                ||!frame.chat(selected.rule)||frame.window!=stayWindow||lastControl==0||priorControl==0
                ||lastControl==priorControl)return false;
        if(phase==Phase.FILLED&&(!ourEditor(frame)||!resized(frame)))return false;
        List<String> pair=previous.subList(previous.size()-2,previous.size());
        if(pair.contains("")||pair.get(0).equals(pair.get(1))||!pair.equals(rows.subList(end-2,end))
                ||!unique(previous,pair)||!unique(rows,pair))return false;
        return frame.bubbles.get(end-1).control==lastControl&&frame.bubbles.get(end-2).control==priorControl;
    }
    // This claim lasts only from this session's successful fill of an empty
    // editor up to the first attempted Send. Never persist or infer ownership.
    private String ownText="",ownId="";
    private int ownNode;
    private long ownSeen=-1;
    private boolean undoing,abortForNew;
    private List<String> beforeUndo;
    int retractAttempts,retracted,retractSkipped;
    boolean triedReveal,focusGap;
    int advances,restoredBottom;
    private boolean triedAdvance,advanced;
    int suffixRestores;
    // A successful scroll can leave SCROLL_FORWARD advertised. Eligibility
    // already binds part 1 to the incoming message, and all later parts to
    // the previous outgoing echo. Apply the same layout proof to both.
    int scrollFlags;
    private boolean completeSuffix(GroupPage f,List<String> rows){
        int n=rows.size();
        if(!advanced||n<3||n>previous.size()||proofCommon!=n||rows.contains("")
                ||f.lastRow.top>=oldRowTop||f.lastRow.bottom>f.listArea.bottom+2
                ||f.listArea.top!=oldTop||f.listArea.bottom>=oldBottom||f.field.top>=initialTop)return false;
        List<String> end=rows.subList(n-2,n);
        return !end.get(0).equals(end.get(1))&&unique(previous,end)&&unique(rows,end);
    }
    private int oldList,oldTop,oldBottom,oldRowTop,oldRowBottom;
    // On Reno Ace the system clips a row to the list's visible rectangle.
    // It may still expose a nickname where the message body used to be.
    // A shorter list can request ONE forward scroll, never authorize a send.
    private boolean croppedEnd(GroupPage f,List<String> rows){
        int n=previous.size();
        if(n<1||rows.isEmpty()||triedReveal||!ourEditor(f)||!f.canAdvance()||f.buttons!=1||f.send==null
                ||f.messageList.hashCode()!=oldList||f.listArea.top!=oldTop||f.field.top>=initialTop
                ||f.listArea.bottom>=oldBottom||oldRowBottom<=f.listArea.bottom||oldRowBottom>oldBottom+2
                ||Math.abs(oldBottom-f.listArea.bottom-(initialTop-f.field.top))>f.width*.06
                ||f.lastRow.bottom<f.listArea.bottom-2||f.lastRow.bottom>f.listArea.bottom+2)return false;
        // Reject appends, different history, and manual scrolling. The final
        // row can be partially exposed or entirely below the raised footer.
        boolean partial=rows.size()==n&&Math.abs(f.lastRow.top-oldRowTop)<=2;
        boolean covered=rows.size()==n-1&&oldRowTop>=f.listArea.bottom;
        return (partial||covered)&&previous.subList(0,n-1).equals(rows.subList(0,n-1));
    }
    // Losing the active window is not a license to click on return. A fresh
    // pair of observations must verify this exact session's unchanged editor.
    void windowMissing(){
        headingSince=-1;tappedList=false;parkEligible=false;
        stable="";
        if(phase==Phase.FILLED){focusGap=true;waitLayout("chat");}
        if(phase==Phase.STAY&&selected!=null&&selected.part>0)selected.miss("窗口变化，停止分条");
    }
    int windowGrace(){
        return phase==Phase.FILLED||phase==Phase.VERIFY?3600:1100;
    }
    String flow="none";
    String lastBlock="none";
    long obscured=-1,positionSince=-1;
    int titleHolds,titleRestores,positionRestores;
    String waiting(){
        if(obscured>=0)return waitingKeyboard?"请收起键盘":"等标题恢复";
        if(awaitingClear)return undoing?"清理未发草稿":"请检查微信草稿";
        if(phase==Phase.FILLED&&layoutWait){
            if(flow.equals("tail"))return "核对末条来信";
            if(flow.equals("chat"))return "核对聊天窗口";
            if(flow.equals("send"))return "核对发送按钮";
            if(flow.equals("bottom"))return "找回被遮住的消息";
            if(flow.equals("rows"))return "核对聊天记录";
            return "等排版稳定";
        }
        if(waitingPosition)return "请回到最新";
        return "";
    }
    int notices,acceptedNotices,returns,opens,arrived,verified,links,unconfirmed,extraBacks;
    boolean viaLink,secondBack;
    int originWindow=-1;
    GroupQueue.Lane origin,underCard,unwindTo,linkedLane;
    private int linkedWindow=-1;
    private long linkedPost=-1;
    int cardBacks,returnProofs,navMisses;
    private boolean tappedList,parkedOnce;
    private int headingWindow=-1,refreshes;
    private long headingSince=-1;
    private boolean parkEligible;
    // A title can remain cached as invisible after the list switches to chat.
    // Invalidate only this service's WeChat subtree, at most twice per visit.
    // No retry is itself proof of a recipient.
    boolean retryHeading(GroupPage page,long now){
        if(page==null||!(phase==Phase.OPEN||phase==Phase.LIST&&!started)
                ||!page.missingHeading()){
            headingSince=-1;
            if(page!=null&&page.list())refreshes=0;
            return false;
        }
        if(headingWindow!=page.window||headingSince<0){
            if(headingWindow!=page.window){
                if(headingWindow!=-1)tappedList=false;
                refreshes=0;
            }
            headingWindow=page.window;headingSince=now;
        }
        if(refreshes>=2||now-headingSince<(refreshes==0?350:1400))return false;
        refreshes++;return true;
    }
    // Only a failed row click we initiated can return to the dashboard.
    // Manual navigation, an active draft and a failed notification never loop.
    boolean takePanelRecovery(GroupPage page,int sdk,boolean connected){
        boolean allowed=parkEligible&&!parkedOnce&&sdk>=31&&connected&&canRearm()
                &&page!=null&&page.window==headingWindow&&page.safeToPark();
        parkEligible=false;
        if(allowed)parkedOnce=true;
        return allowed;
    }
    // Memory only, per approved card and only for the lifetime of this session.
    // Three ordered rows must include the last positively identified own echo.
    private final Map<GroupQueue.Lane,List<String>> tails=new IdentityHashMap<>();
    private final Map<GroupQueue.Lane,Long> departed=new IdentityHashMap<>();
    private final Map<GroupQueue.Lane,String> echoes=new IdentityHashMap<>();
    private void savePosition(GroupPage f,long now){
        if(selected==null)return;
        tails.remove(selected);departed.remove(selected);
        if(f==null||!f.chat(selected.rule)||previous==null||!previous.equals(snapshot(f)))return;
        int n=previous.size();
        if(n<3||selected.lastOut.isEmpty()||!selected.lastOut.equals(echoes.get(selected)))return;
        List<String> last=new ArrayList<>(previous.subList(n-3,n));
        if(!strong(last)||!last.contains(new GroupQueue.Bubble(selected.lastOut,"",false).signature()))return;
        if(!unique(previous,last))return;
        tails.put(selected,last);departed.put(selected,now);
    }
    private static boolean strong(List<String> row){
        boolean left=false,right=false;
        for(String line:row){
            if(line.isEmpty())return false;
            if(line.startsWith("L"))left=true;else if(line.startsWith("R"))right=true;
        }
        return left&&right;
    }
    private static boolean unique(List<String> all,List<String> part){
        int i=Collections.indexOfSubList(all,part);
        return i>=0&&i==Collections.lastIndexOfSubList(all,part);
    }
    private static List<String> markers(List<GroupQueue.Bubble> visible){
        List<String> result=new ArrayList<>();
        for(GroupQueue.Bubble b:visible)result.add(b==null?"":b.signature());
        return result;
    }
    private void checkReturn(GroupPage f,long now){
        if(f.titles!=0||f.conflicting)return;
        boolean entering=phase==Phase.OPEN||phase==Phase.BACK;
        GroupQueue.Lane dest=phase==Phase.BACK?unwindTo:selected;
        if(dest==null)return;
        if(entering){
            if(!(viaLink||unwindTo==dest)||dest.lastNotice!=linkedPost||!dest.dirty||!dest.notified
                    ||now-dest.hintAt>15000||!tails.containsKey(dest)||now-departed.get(dest)>600000
                    ||f.hasInput()||f.buttons!=0)return;
        }else if(!stay||linkedLane!=dest||f.window!=linkedWindow||previous==null)return;
        List<GroupQueue.Bubble> visible=f.returnRows(dest.rule);
        if(visible==null||visible.size()<3)return;
        List<String> nowVisible=markers(visible);
        if(entering){
            List<String> saved=tails.get(dest);
            if(!unique(nowVisible,saved))return;
            int after=Collections.indexOfSubList(nowVisible,saved)+saved.size();
            if(after>=visible.size()||visible.size()-after>GroupQueue.MAX_BURST)return;
            for(int i=after;i<visible.size();i++){
                GroupQueue.Bubble b=visible.get(i);
                if(b==null||!b.left||Policy.content(b.text).isEmpty())return;
            }
            GroupQueue.Bubble last=visible.get(visible.size()-1);
            if(!(dest.rule.group?GroupQueue.matches(dest.hint,last):GroupQueue.cleanPreview(dest.hint).equals(last.text))
                    ||!dest.rule.reason(dest.rule.group,last.text).isEmpty())return;
        }else{
            // Recheck the live rolling tail even between filling and clicking. A
            // window ID by itself cannot identify a chat in WeChat's LauncherUI.
            if(previous.size()<3)return;
            List<String> tail=previous.subList(previous.size()-3,previous.size());
            if(!strong(tail)||!unique(previous,tail)||!unique(nowVisible,tail))return;
            if(overlap(previous,nowVisible)<0&&!bottomProof(f,nowVisible,Collections.indexOfSubList(nowVisible,tail)+3))return;
        }
        f.confirmReturn(dest.rule,visible);
    }
    boolean signal(String title,boolean group,String body,long posted,long now){
        if(phase==Phase.STOP)return false;
        notices++;
        if(!queue.signal(selected,title,group,body,posted,now))return false;
        acceptedNotices++;return true;
    }
    private boolean idle(){
        for(GroupQueue.Lane lane:queue.groups.values())
            if(lane.pending()||lane.dirty||lane.worker!=null||!lane.answer.isEmpty())return false;
        return true;
    }
    boolean canRearm(){
        return phase==Phase.LIST&&!started&&selected==null&&navMisses>0&&idle();
    }
    void rearm(long now){
        if(!canRearm())return;
        for(GroupQueue.Lane l:queue.groups.values()){
            l.known=false;l.hint="";l.notified=false;l.preview="";
        }
        resetStay();phase(Phase.LIST,now);
    }
    private void resetStay(){
        stay=false;stayWindow=-1;previous=null;awaitingClear=false;selected=null;
        origin=null;originWindow=-1;viaLink=false;secondBack=false;
        linkedLane=null;linkedWindow=-1;underCard=null;unwindTo=null;linkedPost=-1;
    }
    int stayWindow=-1;
    List<String> previous;
    boolean ready(GroupPage f){
        return started && !awaitingClear && !waitingPosition && obscured<0 && f!=null && (phase==Phase.LIST&&f.list() ||
                phase==Phase.STAY&&f.chat(selected.rule)&&previous!=null&&previous.equals(snapshot(f))&&stable.equals(key(previous))&&f.window==stayWindow);
    }
    GroupDriver(GroupQueue q,Port p){queue=q;port=p;}
    void stop(String reason){
        fault=reason.contains("超时")?"timeout":reason.contains("位置")?"anchor":reason.contains("有文字")||reason.contains("有内容")?"draft":
            reason.contains("填字后")?"afterFill":reason.contains("填")?"fill":reason.contains("输入框已改变")?"edit":
            reason.contains("返回")?"back":reason.contains("点击")?"button":reason.contains("同名")?"duplicate":"window";
        releaseDraft();problem=reason;phase=Phase.STOP;
    }
    private void releaseDraft(){
        ownText="";ownId="";ownNode=0;ownSeen=-1;
    }
    void phase(Phase next,long time){
        if(next!=Phase.STAY&&next!=Phase.VERIFY)beforeClick=null;
        releaseDraft();focusGap=false;undoing=false;abortForNew=false;beforeUndo=null;
        tappedList=false;parkEligible=false;
        if(next==Phase.OPEN){headingSince=-1;headingWindow=-1;refreshes=0;}
        phase=next;since=time;stable="";window=-1;obscured=-1;waitingPosition=false;positionSince=-1;
        layoutWait=false;awaitingClear=false;waitingKeyboard=false;
    }
    // A single transient title (e.g. a typing indication) is not evidence that
    // TalkBack stopped. Freeze all actions. Only the same verified window, chat
    // type and stable message sequence can resume. Never write into a draft.
    private void waitTitle(long now){
        if(obscured<0){obscured=now;titleHolds++;}
        if(phase==Phase.STAY&&selected!=null&&selected.part>0)selected.miss("会话变化，停止分条");
        stable="";window=-1;
        if(selected.pending()&&now-obscured>=5000)selected.miss("标题变化，已取消待发");
    }
    private boolean resumeTitle(GroupPage f,long now){
        if(obscured<0)return true;
        if(f.hasInput()&&!awaitingClear){
            if(waitingKeyboard){waitForClear(now,false);return false;}
            stop("输入框中有文字，已暂停");return false;
        }
        if(!settle(key(snapshot(f)),f.window,now))return false;
        long gap=now-obscured;
        if(selected.pending()&&gap>=5000)selected.miss("标题变化，已取消待发");
        if(gap>GroupQueue.MAX_WAIT&&!waitingPosition)previous=null;
        obscured=-1;waitingKeyboard=false;titleRestores++;
        if(!selected.pending())selected.state="等待新消息";
        return true;
    }
    private boolean settle(String key,int w,long now){
        if(!stable.equals(key)||w!=window){stable=key;window=w;observed=now;return false;}
        return now-observed>=160;
    }
    private void leave(GroupPage f,long now){
        if(f.backs!=1||f.back==null||f.hasInput()||!port.click(f.back)){
            stop("无法安全返回列表，已暂停");return;
        }
        savePosition(f,now);
        returns++;originWindow=f.window;secondBack=false;linkedLane=null;linkedWindow=-1;
        if(selected!=null)selected.known=false;
        stay=false;previous=null;phase(Phase.BACK,now);
    }
    private boolean visit(GroupQueue.Lane other,GroupPage f,long now){
        if(other==null||!other.dirty||!other.notified||now-other.hintAt>15000||!port.openNotice(other))return false;
        savePosition(f,now);
        linkedLane=null;linkedWindow=-1;linkedPost=other.lastNotice;unwindTo=null;underCard=null;
        origin=selected;originWindow=f==null?-1:f.window;viaLink=true;links++;started=true;
        if(origin!=null)origin.known=false;
        selected=other;stay=false;stayWindow=-1;previous=null;
        phase(Phase.OPEN,now);return true;
    }
    // Only use the system activity of a current, matched WeChat notification.
    // This stage does not know any message text from the chat and cannot generate.
    boolean firstNotice(long now){
        if(phase!=Phase.LIST||selected!=null||started)return false;
        GroupQueue.Lane next=queue.nextOther(null,now);
        if(next==null||!next.notified)return false;
        if(visit(next,null,now))return true;
        next.miss("通知入口不可用");
        return false;
    }
    private boolean switchIfWaiting(GroupPage f,long now){
        if(selected.pending()||selected.worker!=null)return false;
        GroupQueue.Lane other=queue.nextOther(selected,now);
        if(other==null)return false;
        if(other==underCard&&other.notified&&now-other.hintAt<=15000&&f.raisedCard()
                &&f.back!=null&&!f.hasInput()&&f.buttons==0){
            // A -> raised B -> A. Pop B's own toolbar once instead of stacking
            // another launch on top. No global Back and no idle navigation.
            linkedPost=other.lastNotice;unwindTo=other;underCard=null;
            leave(f,now);
            if(phase==Phase.BACK)cardBacks++;
            return true;
        }
        if(!visit(other,f,now))leave(f,now);
        return true;
    }
    private static String key(List<String> list){
        StringBuilder key=new StringBuilder();
        for(String value:list)key.append(value.length()).append(':').append(value);
        return key.toString();
    }
    private static List<String> snapshot(GroupPage f){
        List<String> markers=new ArrayList<>();
        for(GroupQueue.Bubble b:f.bubbles)markers.add(b==null?"":b.signature());
        return markers;
    }
    // The first row in a RecyclerView can lose its avatar, sender or text
    // when it moves a few pixels. Compare from the last stable row backwards.
    private static int shared(List<String> old,List<String> current,int end){
        int count=0;
        while(count<old.size()&&count<end&&old.get(old.size()-count-1).equals(current.get(end-count-1)))count++;
        return count;
    }
    private static boolean reliable(List<String> old,List<String> current,int end,int count){
        if(count<2)return false;
        int clipped=Math.min(old.size(),end)-count;
        // At most one shared top row may be clipped. Preserve every other row.
        if(clipped>1||end-count>1&&count<old.size()-1)return false;
        List<String> tail=old.subList(old.size()-count,old.size());
        int i=tail.size()-1;
        if(tail.get(i).isEmpty())i--;
        if(i<1||tail.get(i).isEmpty()||tail.get(i-1).isEmpty())return false;
        // A repeated phrase or another copy of the same sequence is ambiguous.
        if(tail.get(i).equals(tail.get(i-1))){
            int k=i-2;
            while(k>=0&&tail.get(i).equals(tail.get(k)))k--;
            if(k<0||tail.get(k).isEmpty())return false;
        }
        return Collections.indexOfSubList(old,tail)==Collections.lastIndexOfSubList(old,tail)
            && Collections.indexOfSubList(current,tail)==Collections.lastIndexOfSubList(current,tail);
    }
    static int overlap(List<String> old,List<String> current){
        if(old==null||old.isEmpty()||current.isEmpty())return -1;
        int n=old.size(),m=current.size();
        if(n<=m&&old.equals(current.subList(0,n))){
            // No scrolling: the full old sequence is intact, including single-row chats.
            if(!old.get(n-1).isEmpty()||reliable(old,current,n,n))return n;
            return -1;
        }
        // When the newer viewport shows extra history, keep the original endpoint.
        // Do not misinterpret the newly revealed first rows as appended text.
        int boundary=-1;
        for(int end=m;end>=Math.max(2,m-GroupQueue.MAX_BURST-1);end--){
            int count=shared(old,current,end);
            if(!reliable(old,current,end,count))continue;
            if(boundary>=0)return -1;
            boundary=end;
        }
        return boundary;
    }
    static boolean sameEnd(List<String> a,List<String> b){
        return a.equals(b)||reliable(a,b,b.size(),shared(a,b,b.size()));
    }
    int corrected,anchorLost,lastOld,lastCurrent,lastShared;
    int recoveredEcho,restartedAtEnd;
    // One in-memory checkpoint per click, invalidated by a new turn, draft,
    // navigation or timeout. Never use it to resend or resume a cancelled part.
    private List<String> beforeClick;
    private int clickedList;
    private void rememberClick(GroupPage f,List<String> rows){
        beforeClick=null;
        if(f.byContinuity||rows.isEmpty()||f.last()==null)return;
        String sent=new GroupQueue.Bubble(selected.answer,"",false).signature();
        if(rows.contains(sent))return;
        beforeClick=rows;
        clickedList=f.messageList.hashCode();
    }
    private int echoIndex(GroupPage f,List<String> current,long now){
        if(beforeClick==null||selected.lastOut.isEmpty()||now-selected.lastSent>GroupQueue.MAX_WAIT
                ||f.byContinuity||f.window!=stayWindow||f.messageList.hashCode()!=clickedList
                ||f.buttons!=0||f.hasInput()||!f.chat(selected.rule))return -1;
        String sent=new GroupQueue.Bubble(selected.lastOut,"",false).signature();
        int i=current.lastIndexOf(sent);
        if(i<1||current.indexOf(sent)!=i||current.size()-i-1>GroupQueue.MAX_BURST)return -1;
        // Recover a late right bubble only immediately after the original
        // ending. A right bubble farther down is a different outgoing turn.
        int n=beforeClick.size();
        String prev=beforeClick.get(n-1);
        if(prev.isEmpty()||!prev.equals(current.get(i-1)))return -1;
        GroupQueue.Bubble row=f.bubbles.get(i-1);
        boolean sameNode=lastControl!=0&&row.control==lastControl
            &&unique(beforeClick,Collections.singletonList(prev))&&unique(current,Collections.singletonList(prev));
        if(!sameNode){
            if(i<2||n<2)return -1;
            List<String> pair=beforeClick.subList(n-2,n);
            if(pair.contains("")||pair.get(0).equals(pair.get(1))||!unique(beforeClick,pair)
                    ||!unique(current,pair)||!pair.equals(current.subList(i-2,i)))return -1;
        }
        for(int j=i+1;j<current.size();j++){
            GroupQueue.Bubble b=f.bubbles.get(j);
            if(b==null||!b.left||Policy.content(b.text).isEmpty())return -1;
        }
        return i;
    }
    private void track(GroupPage f,long now){
        GroupQueue.Lane l=selected;
        if(f.hasInput()||f.buttons>0){
            beforeClick=null;
            if(undoing&&now-since>1800){undoing=false;beforeUndo=null;l.state="请检查微信草稿";}
            // No action on a draft. Any previously planned response is discarded;
            // clearing the field can only establish a NEW baseline.
            if(!awaitingClear)waitForClear(now,false);
            stable="";return;
        }
        if(awaitingClear){
            if(!settle(key(snapshot(f)),f.window,now))return;
            List<String> base=undoing&&now-since<4000?beforeUndo:null;
            if(undoing){retracted++;undoing=false;}
            beforeUndo=null;awaitingClear=false;previous=null;l.state="等待新消息";
            if(base!=null){
                List<String> fresh=snapshot(f);
                int from=overlap(base,fresh);
                // Only genuinely new incoming rows after the original tail.
                // The canceled reply itself must never be regenerated.
                if(from>=0&&from<fresh.size()&&fresh.size()-from<=GroupQueue.MAX_BURST){
                    previous=fresh;
                    queue.append(l,f.bubbles,from,now);return;
                }
            }
        }
        List<String> current=snapshot(f);
        if(!settle(key(current),f.window,now))return;
        if(beforeClick!=null&&now-selected.lastSent>GroupQueue.MAX_WAIT)beforeClick=null;
        if(previous==null){
            if(switchIfWaiting(f,now))return;
            if(f.last()==null&&overlap(current,current)<0){l.state="等文字气泡";return;}
            previous=current;l.state="等待新消息";return;
        }
        if(waitingPosition&&current.equals(previous)){
            waitingPosition=false;positionRestores++;positionSince=-1;l.state="等待新消息";
        }
        if(!current.equals(previous)){
            int from=overlap(previous,current);
            lastOld=previous.size();lastCurrent=current.size();lastShared=shared(previous,current,current.size());
            if(from<0&&beforeClick!=null&&!f.canAdvance()&&!l.pending()&&!l.dirty&&l.worker==null){
                int echo=echoIndex(f,current,now);
                if(echo>=0){from=echo+1;recoveredEcho++;beforeClick=null;}
            }
            if(from<0){
                // A new system notification from an approved peer is independent
                // of this viewport. Never send based on a lost or scrolled anchor.
                if(!waitingPosition){
                    anchorLost++;waitingPosition=true;positionSince=now;
                    if(l.pending())l.miss("消息位置变化，已取消待发");
                }
                // At a positively identified bottom, do not ask the user to
                // restore a layout that no longer exists. Establish a baseline
                // only. Never process any row visible during this reset.
                if(now-positionSince>=2400&&now-observed>=600&&f.atBottom()&&!f.byContinuity
                        &&f.last()!=null&&!l.pending()&&!l.dirty&&l.worker==null){
                    previous=current;beforeClick=null;waitingPosition=false;positionSince=-1;
                    restartedAtEnd++;l.state="已定位，等待新消息";
                }
                switchIfWaiting(f,now);
                return;
            }
            if(waitingPosition){
                if(now-positionSince>GroupQueue.MAX_WAIT)from=current.size();
                waitingPosition=false;positionRestores++;positionSince=-1;l.state="等待新消息";
            }
            if(from==current.size()||from!=previous.size())corrected++;
            previous=current;
            if(from<current.size()){
                beforeClick=null;
                queue.append(l,f.bubbles,from,now);
            }
            return;
        }
        if(switchIfWaiting(f,now))return;
        if(l.part>0&&now-l.first>GroupQueue.MAX_WAIT){l.miss("分条已过期");return;}
        if(!queue.eligible(l,f.last(),now))return;
        rememberControls(f);
        oldList=f.messageList.hashCode();oldTop=f.listArea.top;oldBottom=f.listArea.bottom;
        oldRowTop=f.lastRow.top;oldRowBottom=f.lastRow.bottom;triedAdvance=false;advanced=false;
        proofPart=l.part+1;proofTotal=l.parts.size();
        proofOld=previous.size();proofCurrent=proofCommon=proofFlags=scrollFlags=0;
        int source=f.editor.hashCode();
        String id=String.valueOf(f.editor.getViewIdResourceName());
        if(!port.fill(f.editor,l.answer)){stop("微信未接受控件填字，请检查输入框");return;}
        phase(Phase.FILLED,now);window=f.window;initialTop=f.field.top;initialBottom=f.field.bottom;triedReveal=false;flow="none";
        ownText=l.answer;ownNode=source;ownId=id;
    }
    private boolean ourEditor(GroupPage f){
        return phase==Phase.FILLED&&selected!=null&&selected.pending()&&!ownText.isEmpty()
            &&selected.answer.equals(ownText)&&f!=null&&f.window==stayWindow&&f.window==window
            &&f.chat(selected.rule)&&!f.byContinuity&&f.writable&&f.editors==1
            &&ownNode==f.editor.hashCode()&&ownId.equals(String.valueOf(f.editor.getViewIdResourceName()))
            &&f.draftEquals(ownText);
    }
    // One write at most, and only for an unchanged draft observed twice on the
    // original verified editor. Never clear an inferred title or an old session.
    private void cancelUnsent(GroupPage f,long now){
        boolean acted=false;
        if(ourEditor(f)&&ownSeen>=0&&now-ownSeen>=160&&now-since<=9500){
            retractAttempts++;
            String expected=ownText;
            releaseDraft();
            acted=port.retract(f,selected.rule,expected);
        }
        if(!acted)retractSkipped++;
        List<String> anchor=acted?previous:null;
        waitForClear(now,false);
        undoing=acted;beforeUndo=anchor;
        if(acted)selected.state="清理未发草稿";
    }
    // A personal draft, an unverified window, or a click without an echo must
    // always be left for the user. Never replay an abandoned answer.
    private void waitForClear(long now,boolean afterClick){
        if(selected.pending()||selected.worker!=null)selected.miss("本条已取消");
        if(afterClick)unconfirmed++;
        if(phase==Phase.FILLED){cancelledDrafts++;lastBlock=flow;}
        // Keep the original proof solely for the title-hidden return path. It
        // cannot produce another answer on manual draft clear.
        List<String> resume=selected==linkedLane?previous:null;
        phase(Phase.STAY,now);stay=true;previous=resume;awaitingClear=true;
        selected.state="请检查微信草稿";
    }
    // A tall input can remove multiple OLD rows and rebind the clipped first
    // rows. Accept only an unchanged, unique sequence including both sides
    // right at the bottom, never an arbitrary occurrence in the middle.
    private boolean resized(GroupPage f){
        return f.field.top!=initialTop||f.field.bottom!=initialBottom;
    }
    private boolean bottomProof(GroupPage f,List<String> rows,int end){
        if(previous==null||previous.size()<3||end<3||end>rows.size())return false;
        List<String> suffix=previous.subList(previous.size()-3,previous.size());
        return strong(suffix)&&unique(previous,suffix)&&unique(rows,suffix)
                &&rows.subList(end-3,end).equals(suffix)
                &&(phase==Phase.FILLED&&resized(f)&&f.draftEquals(selected.answer)
                    ||phase==Phase.VERIFY&&!f.hasInput()&&f.buttons==0);
    }
    private void waitLayout(String reason){
        flow=reason;
        if(!layoutWait)resizeWaits++;
        layoutWait=true;stable="";
    }
    private void checkDraft(GroupPage f,long now){
        GroupQueue.Lane l=selected;
        if(f.window!=window){stop("填字后窗口已改变，请检查输入框");return;}
        if(!f.hasInput()&&now-since<1500&&ownSeen<0){waitLayout("input");return;}
        if(focusGap&&!ourEditor(f)){
            if(!f.hasInput()&&ownSeen<0&&now-since<1500)return;
            waitForClear(now,false);return;
        }
        if(ourEditor(f)){
            if(ownSeen<0)ownSeen=now;
        }else releaseDraft();
        if(!f.draftEquals(l.answer)||!l.pending()||l.answer.isEmpty()||now-l.first>GroupQueue.MAX_WAIT){
            waitForClear(now,false);return;
        }
        if(abortForNew){
            if(ownSeen>=0&&now-ownSeen<160)return;
            cancelUnsent(f,now);return;
        }
        GroupQueue.Bubble tail=f.last();
        List<String> current=snapshot(f);
        proofCurrent=current.size();proofCommon=shared(previous,current,current.size());
        proofFlags=(tail!=null?1:0)|(tail!=null&&tail.left?2:0)|(queue.eligible(l,tail,now)?4:0)
            |(resized(f)?8:0)|(ourEditor(f)?16:0)|(tail!=null&&tail.control==lastControl?32:0)
            |(f.buttons==1?64:0)|(f.byContinuity?128:0);
        boolean eligible=queue.eligible(l,tail,now);
        if(!eligible&&!triedAdvance&&now-since>=400&&now-since<2300&&croppedEnd(f,current)
                &&overlap(previous,current)<0){
            triedAdvance=true;
            waitLayout("bottom");
            advanced=port.advance(f,l.rule,l.answer);
            if(advanced)advances++;
            return;
        }
        // Recheck the original message control and the unmodified draft
        // after the scroll. Even a full suffix cannot override a new message.
        boolean needsSuffix=false;
        if(triedAdvance){
            boolean forward=f.canAdvance(),changedList=f.messageList.hashCode()!=oldList;
            needsSuffix=forward||changedList;
            boolean original=eligible&&lastControl!=0&&tail.control==lastControl&&ourEditor(f);
            boolean recovered=original&&(!needsSuffix||completeSuffix(f,current));
            scrollFlags=(advanced?1:0)|(forward?2:0)|(changedList?4:0)|(original?8:0)
                    |(f.lastRow.top<oldRowTop?16:0)|(proofCommon==current.size()?32:0)
                    |(current.contains("")?64:0)|(recovered?128:0);
            if(!recovered){
                if(now-since>=3400&&ownSeen>=0&&now-ownSeen>=160){cancelUnsent(f,now);return;}
                waitLayout("bottom");return;
            }
            flow="size";
        }
        if(tail==null){
            waitLayout("tail");
            if(now-since>=(ownText.length()>120?4000:2700)&&ownSeen>=0&&now-ownSeen>=160){cancelUnsent(f,now);return;}
            // Ask Android once to show the specific clipped text view. Do not
            // press, scroll by a guessed distance, or act on that same frame.
            if(!triedReveal&&resized(f)&&now-since>=650&&f.buttons==1&&f.send!=null&&ourEditor(f)){
                AccessibilityNodeInfo target=f.revealTarget(l.tail);
                if(target!=null){
                    triedReveal=true;
                    if(port.reveal(target))reveals++;
                }
            }
            return;
        }
        boolean endMatches=sameEnd(previous,current);
        boolean viaBottom=!endMatches&&bottomProof(f,current,current.size());
        int boundary=endMatches||viaBottom?-1:overlap(previous,current);
        boolean viaPair=!endMatches&&!viaBottom&&boundary<0&&pairProof(f,current,current.size());
        if(!eligible||!(endMatches||viaBottom||viaPair)){
            if(boundary>=0&&boundary<current.size()){
                // A real append is not a reflow. Never submit the old answer.
                flow="new";abortForNew=true;
                if(ownSeen<0||now-ownSeen>=160)cancelUnsent(f,now);
                return;
            }
            if(now-since>=2700&&ownSeen>=0&&now-ownSeen>=160){cancelUnsent(f,now);return;}
            waitLayout("rows");return;
        }
        if(f.buttons!=1||f.send==null){waitLayout("send");return;}
        if(!layoutWait&&resized(f))waitLayout("size");
        // Layout stability depends on the verified bottom and the editor, not
        // on the animation of unrelated rows at the top of the viewport.
        List<String> anchor=current.subList(Math.max(0,current.size()-(viaPair?2:3)),current.size());
        if(layoutWait&&!settle(f.field.top+"/"+f.field.bottom+"/"+(needsSuffix?f.lastRow.top+"/"+key(current):key(anchor)),f.window,now))return;
        if(now-since<180)return;
        releaseDraft();
        if(!port.click(f.send)){stop("微信未接受点击，已暂停");return;}
        if(layoutWait)resizeRestores++;
        if(viaBottom)reanchored++;
        if(viaPair)paired++;
        if(triedAdvance)restoredBottom++;
        if(needsSuffix)suffixRestores++;
        rememberClick(f,current);
        rememberControls(f);
        flow="none";
        previous=current;
        phase(Phase.VERIFY,now);
        port.submitted(l);queue.posted(l,now);
    }
    void step(GroupPage f,long now){
        if(phase==Phase.STOP)return;
        if(tappedList&&headingWindow!=-1&&(f==null||f.incomplete||f.editors!=1))tappedList=false;
        if(tappedList&&f!=null&&f.editors>0&&!f.safeToPark())tappedList=false;
        if(phase!=Phase.LIST && phase!=Phase.STAY && now-since>7500){
            if((phase==Phase.FILLED||phase==Phase.VERIFY)&&f!=null&&f.window==stayWindow&&!f.duplicate
                    &&(f.titles==0||f.identity(selected.rule))){
                if(phase==Phase.FILLED)cancelUnsent(f,now);else waitForClear(now,true);
                if(!f.chat(selected.rule))waitTitle(now);
                return;
            }
            if((phase==Phase.OPEN||phase==Phase.BACK)&&f!=null&&!f.incomplete&&f.visible>0&&!f.duplicate){
                // A navigation timeout is local to this attempt. Never fall through
                // and send to the previous window, or click the same row again.
                for(GroupQueue.Lane lane:queue.groups.values()){
                    if(lane.dirty||lane.pending())lane.miss("切页未确认，已跳过");
                    lane.known=false;
                }
                boolean recover=tappedList&&phase==Phase.OPEN&&!viaLink&&headingSince>=0
                        &&now-headingSince>=1000&&f.window==headingWindow&&f.safeToPark();
                navMisses++;resetStay();started=false;phase(Phase.LIST,now);
                parkEligible=recover;return;
            }
            String code=phase.name();
            String stage=phase==Phase.BACK?"返回列表":phase==Phase.OPEN?"核对目标聊天":phase==Phase.FILLED?"核对发送按钮":"核对发送回显";
            stop(stage+"超时，已暂停，不会重发");fault="timeout_"+code;return;
        }
        if(phase==Phase.FILLED&&f!=null&&(f.window!=stayWindow||f.duplicate||f.conflicting
                ||f.editors>1||f.hasInput()&&!f.draftEquals(ownText)))releaseDraft();
        if(f==null||f.incomplete||f.visible==0){
            if(f!=null&&f.window==stayWindow&&(phase==Phase.FILLED||phase==Phase.VERIFY)){
                if(phase==Phase.FILLED)waitLayout("chat");else stable="";
                return;
            }
            if(f!=null&&phase==Phase.STAY&&f.window==stayWindow){
                waitTitle(now);return;
            }
            if(missing<0)missing=now;
            if(now-missing>2500)stop("微信已离开或控件不可用，已暂停");
            stable="";return;
        }
        missing=-1;
        if(f.duplicate){stop("可见列表有同名项，已暂停");return;}
        checkReturn(f,now);
        if(phase==Phase.BACK){
            if(!f.list()){
                if(unwindTo!=null&&unwindTo.dirty&&f.chat(unwindTo.rule)){
                    if(!settle(unwindTo.rule.token+key(snapshot(f)),f.window,now))return;
                    selected=unwindTo;viaLink=false;phase(Phase.OPEN,now);return;
                }
                if(unwindTo!=null&&now-since>1450&&f.window!=originWindow&&f.editors==1
                        &&f.titles==0&&f.backs==1&&!f.hasInput()&&f.buttons==0){
                    // WeChat may have gone to an unrelated underlying surface.
                    // Use only the still-active verified notification, once.
                    if(visit(unwindTo,f,now))return;
                }
                // Returning from a notification may uncover a different WeChat chat
                // underneath. Never go back blindly, or repeat on the same window.
                GroupQueue.Lane there=queue.groups.get(f.group);
                if(f.window==originWindow||there==null||!f.chat(there.rule)||f.hasInput()
                        ||now-since<450||!settle(there.rule.token+key(snapshot(f)),f.window,now))return;
                if(there.dirty){
                    selected=there;viaLink=false;phase(Phase.OPEN,now);return;
                }
                if(!secondBack&&queue.nextOther(there,now)!=null&&f.backs==1&&f.back!=null&&port.click(f.back)){
                    extraBacks++;returns++;secondBack=true;originWindow=f.window;there.known=false;
                }
                return;
            }
            resetStay();phase(Phase.LIST,now);
        }
        if(phase==Phase.OPEN&&viaLink&&f.list()&&now-since>=950){
            resetStay();phase(Phase.LIST,now);
        }
        if(phase==Phase.STAY&&!awaitingClear&&idle()&&f.list()){
            resetStay();phase(Phase.LIST,now);
        }
        if(phase==Phase.LIST){
            if(!f.list()){
                GroupQueue.Lane candidate=queue.groups.get(f.group);
                // Accept an already open, confirmed conversation even with other cards
                // selected. Only switch when the entire queue is idle.
                if(candidate!=null&&f.chat(candidate.rule)&&candidate.dirty){
                    selected=candidate;started=true;phase(Phase.OPEN,now);return;
                }
                if(candidate!=null&&f.chat(candidate.rule)&&(idle()||queue.nextOther(candidate,now)!=null)){
                    selected=candidate;stay=true;stayWindow=f.window;
                    started=true;phase(Phase.STAY,now);track(f,now);return;
                }
                // An unnamed WeChat window is never a destination. A distinct,
                // newly approved notification is still allowed to open its own
                // activity when the current visible editor is empty.
                if(!started&&f.titles==0&&!f.conflicting&&f.lists==1&&f.backs==1&&f.editors==1
                        &&f.editor.isEnabled()&&!f.hasInput()&&f.buttons==0){
                    GroupQueue.Lane next=queue.nextOther(null,now);
                    if(next!=null&&next.notified&&visit(next,f,now))return;
                }
                if(started&&f.editors>0)stop("检测到手动切换，已暂停");
                else if(started&&now-since>9000&&f.lists!=1)stop("请保持已选会话在列表可见");
                return;
            }
            started=true;since=now;
            for(Map.Entry<String,GroupPage.Tile> e:f.tiles.entrySet()){
                GroupPage.Tile t=e.getValue();
                queue.list(queue.groups.get(e.getKey()),t.preview,t.badge,now);
            }
            GroupQueue.Lane queued=queue.nextOther(null,now);
            if(queued!=null&&queued.notified&&visit(queued,f,now))return;
            GroupQueue.Lane next=queue.next(f.tiles.keySet());
            if(next==null){stable="";return;}
            GroupPage.Tile row=f.tiles.get(next.rule.name);
            if(!settle(next.rule.token+"\n"+row.preview+"\n"+row.badge,f.window,now))return;
            if(row.target==null||!port.click(row.target)){stop("未找到唯一可点击的会话行，已暂停");return;}
            opens++;viaLink=false;selected=next;phase(Phase.OPEN,now);tappedList=true;return;
        }
        GroupQueue.Lane l=selected;
        if(!f.chat(l.rule)||stay&&f.window!=stayWindow){
            stable="";
            if(phase==Phase.STAY&&f.window==stayWindow&&f.identity(l.rule)&&f.editors<=1){
                waitingKeyboard=true;waitTitle(now);return;
            }
            if((phase==Phase.FILLED||phase==Phase.VERIFY)&&f.window==stayWindow
                    &&(f.titles==0||f.identity(l.rule))&&f.editors<=1){
                if(phase==Phase.FILLED)waitLayout("chat");
                return;
            }
            if(phase==Phase.STAY&&f.window==stayWindow&&f.titles==0&&f.editors<=1
                    &&(awaitingClear||f.buttons==0&&!f.hasInput())){
                waitTitle(now);return;
            }
            if(phase==Phase.OPEN&&viaLink&&origin!=null&&f.window==originWindow&&f.chat(origin.rule)){
                if(now-since>1800&&!f.hasInput()&&l.dirty){
                    selected=origin;viaLink=false;leave(f,now);
                }
                return;
            }
            if(phase==Phase.OPEN&&viaLink&&origin==null&&now-since<1200)return;
            if(phase!=Phase.OPEN||f.editors>0&&f.titles>0&&!l.rule.name.equals(f.group))
                stop("聊天窗口或会话类型已变，已暂停");
            return;
        }
        GroupQueue.Bubble tail=f.last();
        if(phase==Phase.STAY){if(resumeTitle(f,now))track(f,now);return;}
        if(phase==Phase.VERIFY){
            if(f.hasInput()||f.buttons>0){stable="";return;}
            List<String> current=snapshot(f);
            int from=overlap(previous,current),echo=-1;
            if(from<0&&previous.size()>=3){
                int index=Collections.indexOfSubList(current,previous.subList(previous.size()-3,previous.size()));
                if(index>=0&&bottomProof(f,current,index+3))from=index+3;
            }
            if(from<0&&current.size()>=3&&pairProof(f,current,current.size()-1))from=current.size()-1;
            if(from<0&&!f.canAdvance()){
                int i=echoIndex(f,current,now);
                if(i>=0){from=i;recoveredEcho++;}
            }
            if(from>=0)for(int i=from;i<current.size();i++){
                GroupQueue.Bubble b=f.bubbles.get(i);
                if(b!=null&&!b.left&&b.text.equals(l.lastOut)){echo=i;break;}
            }
            if(echo>=0){
                echoes.put(l,l.lastOut);port.echoed(l);
                boolean uninterrupted=echo==from&&echo==current.size()-1&&f.window==stayWindow;
                previous=current;phase(Phase.STAY,now);l.state="等待新消息";verified++;
                queue.afterEcho(l,f.bubbles.get(echo),uninterrupted,now);
                if(echo+1<current.size()){
                    beforeClick=null;
                    queue.append(l,f.bubbles,echo+1,now);
                }
                return;
            }
            // The field cleared in this exact chat but WeChat did not expose an
            // identifiable outgoing bubble. Do not retry or mark it delivered.
            // A stable new baseline permits only subsequent changes to trigger.
            if(!settle(key(current),f.window,now)||now-since<2300)return;
            // A partial last row can turn into a visible copy of the just
            // posted bubble when a new message lifts it above the footer.
            if(!current.isEmpty()&&!current.get(current.size()-1).isEmpty()
                    &&!current.equals(beforeClick))beforeClick=null;
            previous=current.isEmpty()||overlap(current,current)<0?null:current;
            if(l.awaitingEcho)l.miss("回显未确认，停止分条");
            phase(Phase.STAY,now);l.state="回显未确认";unconfirmed++;
            return;
        }
        if(phase==Phase.FILLED){checkDraft(f,now);return;}
        if(f.hasInput()||f.buttons>0){
            l.miss("已有草稿，跳过本条");stayWindow=f.window;waitForClear(now,false);return;
        }
        if(!settle(key(snapshot(f)),f.window,now))return;
        if(l.dirty&&!queue.receive(l,f.bubbles,now)){
            if(now-since<2000)return;
            l.miss("无法核对新来信");
        }
        underCard=viaLink?origin:null;
        if(f.byContinuity){linkedLane=l;linkedWindow=f.window;returnProofs++;}
        else{linkedLane=null;linkedWindow=-1;}
        tails.remove(l);departed.remove(l);
        unwindTo=null;arrived++;viaLink=false;origin=null;stay=true;stayWindow=f.window;
        previous=tail==null?null:snapshot(f);
        phase(Phase.STAY,now);
    }
}
