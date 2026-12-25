package cn.whalegirl.mobile;

import android.graphics.Rect;
import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import java.util.regex.*;

/** One short-lived, visible WeChat window. No node survives a read/decision cycle. */
final class GroupPage {
    static final class Tile {
        final AccessibilityNodeInfo target;
        final String preview;
        final int badge;
        Tile(AccessibilityNodeInfo t,String p,int n){target=t;preview=p;badge=n;}
    }
    static final class Part {
        final AccessibilityNodeInfo node;
        final Rect bounds;
        final String caption,desc,pane,state;
        final boolean text;
        Part(AccessibilityNodeInfo n,Rect b,String type,boolean editor){
            node=n;bounds=b;
            caption=editor||n.isShowingHintText()?"":Policy.clean(n.getText());
            desc=editor?"":Policy.clean(n.getContentDescription());
            pane=editor?"":Policy.clean(n.getPaneTitle());
            state=editor||Build.VERSION.SDK_INT<30?"":Policy.clean(n.getStateDescription());
            text=type.endsWith("TextView")||type.contains("TextView");
        }
        boolean named(String name){return name.equals(caption)||name.equals(desc);}
        String label(){return caption.isEmpty()?desc:caption;}
    }
    static final class Row {
        final AccessibilityNodeInfo root;
        final List<Part> parts=new ArrayList<>();
        Row(AccessibilityNodeInfo n){root=n;}
    }
    final Map<String,Tile> tiles=new LinkedHashMap<>();
    final List<GroupQueue.Bubble> bubbles=new ArrayList<>();
    final Rect screen=new Rect(), field=new Rect();
    private final List<Row> rows=new ArrayList<>();
    private final List<Part> other=new ArrayList<>();
    private final Set<AccessibilityNodeInfo> listParents=new HashSet<>();
    final int window;
    int width,height,nodes,visible,lists,editors,buttons,backs,titles;
    boolean incomplete,duplicate,groupProof,writable;
    int headerParts,matchFlags,bodyParts,bodyLabels,bodySide,tailTypes;
    int textSearch,titleHits,idHits,idShown,idFound,rawToolbar,rawInvisible,ambiguousRows;
    private static final String NAME_ID=Policy.WECHAT+":id/obn",COUNT_ID=Policy.WECHAT+":id/obr";
    private static final Pattern MEMBER_COUNT=Pattern.compile("[（(]\\s*[1-9][0-9]{0,4}\\s*[）)]");
    final Rect listArea=new Rect(),lastRow=new Rect();
    AccessibilityNodeInfo messageList;
    // No forward action alone can also mean an incomplete tree. Only a
    // scrollable list with a backward action positively indicates its end.
    boolean atBottom(){
        return messageList!=null&&messageList.isVisibleToUser()&&messageList.isEnabled()
            &&messageList.isScrollable()&&!canAdvance()
            &&messageList.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }
    boolean canAdvance(){
        return messageList!=null&&messageList.isVisibleToUser()&&messageList.isEnabled()
                &&messageList.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
    }
    boolean conflicting,byContinuity;
    private final Set<String> toolbarQueries=new HashSet<>();
    private final Set<String> candidates=new LinkedHashSet<>();
    int idHidden,idProtected,idWrong,idOutside;
    boolean containerMatched;
    private static final Pattern SHORT_PAGE=Pattern.compile("^与(.+?)的聊天$");
    private static final Pattern PAGE=Pattern.compile("^(?:当前所在页面|当前页面)[,，:：]\\s*与(.+?)的聊天$");
    String group="";
    AccessibilityNodeInfo editor,send,back;
    private AccessibilityNodeInfo clipped;
    private String clippedSignature="";
    // A partial row may only be used to request visibility. It never proves a send.
    AccessibilityNodeInfo revealTarget(String signature){
        return clipped!=null&&!signature.isEmpty()&&signature.equals(clippedSignature)?clipped:null;
    }
    GroupPage(AccessibilityNodeInfo root,Set<String> names){this(root,names,"");}
    GroupPage(AccessibilityNodeInfo root,Set<String> names,String windowTitle){
        window=root.getWindowId();root.getBoundsInScreen(screen);
        width=screen.width();height=screen.height();
        if(!Policy.WECHAT.equals(String.valueOf(root.getPackageName()))||width<=0||height<=width){incomplete=true;return;}
        walk(root,null,0);
        if(incomplete||lists!=1)return;
        if(editors==0)for(Row row:rows)tile(row,names);
        else if(editors==1){
            writable=editor.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT);
            header(names);
            if(!windowTitle.isEmpty()){
                matchFlags|=64;
                checkHeader(windowTitle,names,16,true);
            }

            // Some LauncherUI toolbars are not children of the traversed root.
            // IDs select candidates only. Never authorize by an ID or substring.
            byId(root,names);
            if(containerMatched&&(idProtected>0||idWrong>0||idOutside>0||idHits>1||idFound==1&&(matchFlags&4096)==0
                    ||headerParts>0&&(matchFlags&(2|4))==0))conflicting=true;
            if(candidates.isEmpty()&&!conflicting)searchTitle(root,names);
            titles=candidates.size();
            if(titles==1)group=candidates.iterator().next();
            if(titles==1&&!conflicting)collectBubbles(bubbles);
        }
    }
    private void collectBubbles(List<GroupQueue.Bubble> output){
        for(Row row:rows)if(!row.parts.isEmpty()&&!timeDivider(row)){
            clipped=null;clippedSignature="";
            row.root.getBoundsInScreen(lastRow);
            GroupQueue.Bubble item=bubble(row);
            if(item==null)ambiguousRows++;
            output.add(item);
        }
    }
    boolean raisedCard(){
        return listArea.top-screen.top>height*.26&&field.top>listArea.top&&backs==1;
    }
    // LauncherUI can suppress the visual title from the accessibility tree after
    // a card closes. An Android search hit is only a veto filter. Never read text
    // from a hidden node, start from this hint alone, or resolve a visible conflict.
    List<GroupQueue.Bubble> returnRows(ChatRule rule){
        if(incomplete||duplicate||conflicting||titles!=0||lists!=1||!composer()||!writable||backs!=1
                ||headerParts!=0||idHits!=1||idHidden!=1||rawToolbar!=1||toolbarQueries.size()!=1
                ||!toolbarQueries.contains(rule.name)||groupProof&&!rule.group)return null;
        List<GroupQueue.Bubble> output=new ArrayList<>();
        boolean proof=groupProof;
        groupProof=rule.group;
        try{collectBubbles(output);}finally{groupProof=proof;}
        return output;
    }
    void confirmReturn(ChatRule rule,List<GroupQueue.Bubble> checked){
        group=rule.name;groupProof=rule.group;titles=1;byContinuity=true;bubbles.addAll(checked);
    }
    private void walk(AccessibilityNodeInfo n,Row row,int depth){
        if(n==null||depth>52||++nodes>820){incomplete=true;return;}
        if(n.getWindowId()!=window||!Policy.WECHAT.equals(String.valueOf(n.getPackageName()))||n.isPassword()
                ||(Build.VERSION.SDK_INT>=34&&n.isAccessibilityDataSensitive()))return;
        Rect b=new Rect(); n.getBoundsInScreen(b);
        String type=String.valueOf(n.getClassName());
        boolean shown=n.isVisibleToUser()&&Rect.intersects(b,screen);
        boolean list=shown&&row==null&&b.width()>width*.70&&b.height()>height*.24&&
                (n.getCollectionInfo()!=null||type.endsWith("ListView")||type.endsWith("RecyclerView")||
                    n.isScrollable()&&!type.endsWith("ViewPager"));
        if(list){lists++;messageList=n;listArea.set(b);}
        if(n.isEditable()||type.endsWith("EditText")){
            if(shown){editors++;editor=n;field.set(b);}
            return;
        }
        if(shown){
            visible++;
            Part p=new Part(n,b,type,false);
            if(row!=null)row.parts.add(p);else other.add(p);
        }
        int priorLists=lists;
        int count=n.getChildCount();
        if(count>200){incomplete=true;return;}
        for(int k=0;k<count && !incomplete;k++){
            AccessibilityNodeInfo child=n.getChild(k);Row next=row;
            if(list&&child!=null){next=new Row(child);rows.add(next);}
            walk(child,next,depth+1);
        }
        if(shown&&!list&&lists>priorLists)listParents.add(n);
    }
    private AccessibilityNodeInfo action(AccessibilityNodeInfo n,boolean item){
        Rect r=new Rect();
        for(int d=0;d<5&&n!=null;d++,n=n.getParent()){
            n.getBoundsInScreen(r);
            if(n.getWindowId()!=window||!n.isVisibleToUser()||!n.isEnabled()||!Policy.WECHAT.equals(String.valueOf(n.getPackageName()))
                    ||r.height()>height*.22||!item&&r.width()>width*.39)return null;
            if(n.isClickable()&&(!item||r.width()>width*.55))return n;
        }
        return null;
    }
    private static final Pattern NUMBER=Pattern.compile("(?<![0-9])([1-9][0-9]?)\\s*[条个]\\s*(未读|新消息)");
    private void tile(Row row,Set<String> names){
        String name=null;Part title=null;
        int badge=0;
        for(Part p:row.parts){
            Rect r=p.bounds;
            if(r.centerY()<=screen.top+height*.05||r.centerY()>=screen.bottom-height*.05)continue;
            if(r.left<screen.left+width*.69&&r.right>screen.left+width*.12){
                for(String candidate:names)if(p.named(candidate)){
                    if(title!=null&&!candidate.equals(name)){duplicate=true;return;}
                    if(title==null||r.centerY()<title.bounds.centerY()){title=p;name=candidate;}
                }
            }
        }
        if(title==null)return;
        String preview="";
        for(Part p:row.parts){
            if(p==title)continue;
            Rect r=p.bounds;
            String s=p.label();
            if(s.isEmpty())continue;
            if(r.centerX()<screen.left+width*.31&&r.width()<width*.17&&s.matches("[1-9][0-9]?"))
                badge=Math.max(badge,Integer.parseInt(s));
            Matcher m=NUMBER.matcher(p.desc);
            if(m.find())badge=Math.max(badge,Integer.parseInt(m.group(1)));
            else if(badge==0&&p.desc.contains("未读"))badge=-1;
            if(r.centerY()>title.bounds.centerY()+height*.006 && r.left>=screen.left+width*.10
                   && r.left<screen.left+width*.65 && preview.length()<s.length() && !s.equals(name))preview=s;
        }
        AccessibilityNodeInfo target=action(title.node,true);
        if(target==null)target=action(row.root,true);
        if(tiles.containsKey(name))duplicate=true;
        else tiles.put(name,new Tile(target,preview,badge));
    }
    // Only complete labels on the toolbar, the Android window or the page container.
    // Finding a substring is a diagnostic bit, never an authorization to address someone.
    private void checkHeader(String value,Set<String> names,int source,boolean allowPlain){
        if(value.isEmpty())return;
        for(String name:names)if(value.contains(name))matchFlags|=1;
        String label=Policy.clean(value).replaceFirst("^[\\u200e\\u200f\\ufeff]+","").replaceFirst("[\\u200e\\u200f\\ufeff]+$","");
        label=label.replaceFirst("^[\\u200b\\u2060]+","").replaceFirst("[\\u200b\\u2060]+$","");
        Matcher m=PAGE.matcher(label);
        if(m.matches()){
            label=m.group(1);matchFlags|=128;
            boolean expected=false;
            for(String name:names)if(ChatMatch.header(name,label,true))expected=true;
            if(!expected)conflicting=true;
        }else if(!allowPlain)return;
        for(String name:names)if(ChatMatch.header(name,label,true)){
            matchFlags|=source;
            candidates.add(name);
            if(!label.equals(name))groupProof=true;
        }
    }
    // OPPO may move the entire conversation down. The toolbar stays attached to
    // the upper edge of the message list. Never accept a result inside a message.
    private boolean toolbar(Rect b){
        return b.bottom<=listArea.top && b.bottom<field.top && b.height()>0 &&
            b.centerY()>=listArea.top-Math.min(height*.20,width*.29) &&
            b.centerY()<listArea.top && b.height()<=width*.18;
    }
    private boolean safeNode(AccessibilityNodeInfo n){
        return n!=null&&n.getWindowId()==window&&Policy.WECHAT.equals(String.valueOf(n.getPackageName()))
            &&!n.isEditable()&&!n.isPassword()&&(Build.VERSION.SDK_INT<34||!n.isAccessibilityDataSensitive());
    }
    private boolean centerTitle(Rect b){
        return b.width()>0&&Rect.intersects(b,screen)&&toolbar(b)
            &&b.centerX()>screen.left+width*.18&&b.centerX()<screen.left+width*.82;
    }
    private static boolean nearCount(Rect label,Rect b,int width){
        return b.width()>0&&b.left>=label.right-width*.02&&b.left<=label.right+width*.12
                &&Math.abs(b.centerY()-label.centerY())<=width*.045;
    }
    private void byId(AccessibilityNodeInfo root,Set<String> names){
        List<AccessibilityNodeInfo> hits=root.findAccessibilityNodeInfosByViewId(NAME_ID);
        if(hits==null||hits.isEmpty())return;
        idHits=hits.size();
        if(idHits>12){conflicting=true;return;}
        for(AccessibilityNodeInfo title:hits){
            if(!safeNode(title)){idProtected++;continue;}
            if(!NAME_ID.equals(title.getViewIdResourceName())
                    ||!String.valueOf(title.getClassName()).endsWith("TextView")){idWrong++;continue;}
            if(!title.isVisibleToUser()){idHidden++;continue;}
            idShown++;
            Rect label=new Rect();title.getBoundsInScreen(label);
            if(!centerTitle(label)){idOutside++;continue;}
            if(++idFound>1){conflicting=true;return;}
            String text=Policy.clean(title.getText());
            if(text.isEmpty())text=Policy.clean(title.getContentDescription());
            if(text.isEmpty())continue;
            checkHeader(text,names,4096,true);
            if((matchFlags&4096)==0){conflicting=true;return;}
            checkAdjacentCount(title,label);
            if(groupProof)continue;
            List<AccessibilityNodeInfo> counts=root.findAccessibilityNodeInfosByViewId(COUNT_ID);
            if(counts==null||counts.size()>12)continue;
            for(AccessibilityNodeInfo count:counts){
                if(!safeNode(count)||!count.isVisibleToUser()||!COUNT_ID.equals(count.getViewIdResourceName())
                        ||!String.valueOf(count.getClassName()).endsWith("TextView"))continue;
                Rect b=new Rect();count.getBoundsInScreen(b);
                if(!toolbar(b)||!Rect.intersects(b,screen)||!nearCount(label,b,width))continue;
                if(MEMBER_COUNT.matcher(Policy.clean(count.getText())).matches())groupProof=true;
                else if(!Policy.clean(count.getText()).isEmpty())conflicting=true;
            }
        }
    }
    private void searchTitle(AccessibilityNodeInfo root,Set<String> names){
        for(String name:names){
            List<AccessibilityNodeInfo> hits=root.findAccessibilityNodeInfosByText(name);
            if(hits==null||hits.size()>100)continue;
            for(AccessibilityNodeInfo hit:hits){
                if(!safeNode(hit))continue;
                Rect b=new Rect();hit.getBoundsInScreen(b);
                if(!Rect.intersects(b,screen))continue;
                if(centerTitle(b))rawToolbar++;
                if(!hit.isVisibleToUser()){
                    rawInvisible++;
                    if(centerTitle(b)&&NAME_ID.equals(hit.getViewIdResourceName()))toolbarQueries.add(name);
                    continue;
                }
                textSearch++;
                if(!centerTitle(b))continue;
                titleHits++;
                boolean text=String.valueOf(hit.getClassName()).endsWith("TextView");
                checkHeader(Policy.clean(hit.getText()),names,256,text);
                checkHeader(Policy.clean(hit.getContentDescription()),names,256,text);
                if(text&&candidates.contains(name))checkAdjacentCount(hit,b);

            }
        }
    }
    private void checkAdjacentCount(AccessibilityNodeInfo title,Rect label){
        AccessibilityNodeInfo parent=title.getParent();
        for(int k=0;parent!=null&&k<2;k++,parent=parent.getParent()){
            if(parent.getWindowId()!=window||parent.getChildCount()>10||parent.isPassword()||
                    !Policy.WECHAT.equals(String.valueOf(parent.getPackageName()))||
                    Build.VERSION.SDK_INT>=34&&parent.isAccessibilityDataSensitive())return;
            for(int i=0;i<parent.getChildCount();i++){
                AccessibilityNodeInfo n=parent.getChild(i);
                if(n==null||n.getWindowId()!=window||!n.isVisibleToUser()||n.isEditable()||n.isPassword()||
                        !Policy.WECHAT.equals(String.valueOf(n.getPackageName()))||
                        Build.VERSION.SDK_INT>=34&&n.isAccessibilityDataSensitive())continue;
                Rect b=new Rect();n.getBoundsInScreen(b);
                if(!toolbar(b)||!nearCount(label,b,width))continue;
                if(MEMBER_COUNT.matcher(Policy.clean(n.getText())).matches()){
                    groupProof=true;return;
                }
            }
        }
    }
    private void geometry(Part p){
        if(p.label().isEmpty())return;
        bodyParts++;
        Rect r=p.bounds;
        int x=r.left-screen.left,x2=r.right-screen.left;
        if(ChatMatch.incoming(width,x,x2)||ChatMatch.incoming(width,width-x2,width-x)){
            bodySide++;if(p.text)bodyLabels++;
            tailTypes|=p.text?1:String.valueOf(p.node.getClassName()).endsWith("ImageView")?2:4;
        }
    }
    // Accept only live, visible page metadata. Never use a row label, the editor,
    // an unseen title's text, a stored event, or an approximate recipient match.
    private void pageIdentity(Part p,Set<String> names){
        Rect b=p.bounds;
        boolean full=b.top<=screen.top+height*.14 && b.width()>=width*.5 && b.height()>=height*.5;
        boolean shell=full&&b.top<listArea.top&&b.bottom>=listArea.centerY()
                &&b.left<=listArea.left+width*.08&&b.right>=listArea.right-width*.08;
        if(full)checkHeader(p.desc,names,32,false);
        if(!shell||!listParents.contains(p.node))return;
        if(SHORT_PAGE.matcher(p.desc).matches())
            checkHeader("当前所在页面, "+p.desc,names,8192,false);
        if(Build.VERSION.SDK_INT>=34){
            String title=Policy.clean(p.node.getContainerTitle());
            if(SHORT_PAGE.matcher(title).matches()){
                if(names.contains(title)){conflicting=true;return;}
                title="当前所在页面, "+title;
            }
            checkHeader(title,names,8192,true);
        }
        containerMatched=(matchFlags&8192)!=0;
    }
    boolean missingHeading(){
        return !incomplete&&!duplicate&&!conflicting&&lists==1&&titles==0&&headerParts==0
                &&idHits<=1&&idShown==0&&idProtected==0&&idWrong==0&&composer();
    }
    boolean safeToPark(){
        return missingHeading()&&writable&&!editor.isFocused()&&!hasInput()&&buttons==0;
    }
    private void header(Set<String> names){
        boolean countOnly=false;
        for(Part p:other){
            Rect b=p.bounds;String label=p.label();
            pageIdentity(p,names);
            if(!p.pane.isEmpty()){matchFlags|=512;checkHeader(p.pane,names,1024,true);}
            if(b.top<listArea.top&&b.centerY()<field.top){
                checkHeader(p.state,names,2048,false);
            }
            if(toolbar(b)){
                if(b.centerX()>screen.left+width*.18&&b.centerX()<screen.left+width*.82){
                    if(label.matches("[（(][1-9][0-9]{0,4}[）)]"))countOnly=true;
                    if(!p.label().isEmpty())headerParts++;
                    checkHeader(p.caption,names,2,true);
                    checkHeader(p.desc,names,4,true);
                }
                if(b.centerX()<screen.left+width*.25&&(p.named("返回")||p.named("Back"))){
                    AccessibilityNodeInfo a=action(p.node,false);
                    if(a!=null&&!a.equals(back)){back=a;backs++;}
                }
            }
            if(b.centerX()>screen.left+width*.65&&b.centerX()>=field.right-width*.06&&
                    b.centerY()>field.top-width*.08&&b.centerY()<field.bottom+width*.08&&
                    (ChatMatch.sendLabel(p.caption)||ChatMatch.sendLabel(p.desc))){
                AccessibilityNodeInfo a=action(p.node,false);
                if(a!=null&&!a.equals(send)){send=a;buttons++;}
            }
        }
        groupProof|=countOnly;
    }
    private static final Pattern TIME=Pattern.compile("(?:(?:昨天|前天|星期[一二三四五六日天]|周[一二三四五六日天]|(?:[0-9]{4}年)?[0-9]{1,2}月[0-9]{1,2}日)\\s*)?(?:凌晨|早上|上午|中午|下午|晚上)?\\s*(?:[01]?[0-9]|2[0-3])[:：][0-5][0-9]");
    private boolean timeDivider(Row row){
        boolean found=false;
        for(Part p:row.parts){
            if(String.valueOf(p.node.getClassName()).endsWith("ImageView")||p.node.isClickable())return false;
            if(p.label().isEmpty())continue;
            Rect b=p.bounds;
            if(found||!p.text||Math.abs(b.centerX()-screen.centerX())>width*.055
                    ||b.width()>width*.56||b.height()>width*.17||!TIME.matcher(p.label()).matches())return false;
            found=true;
        }
        return found;
    }
    private GroupQueue.Bubble bubble(Row row){
        Part body=null,who=null;
        boolean left=false,rightAvatar=false,leftAvatar=false;
        for(Part p:row.parts){
            if(!String.valueOf(p.node.getClassName()).endsWith("ImageView"))continue;
            Rect r=p.bounds;
            if(r.width()<width*.06||r.width()>width*.16||Math.abs(r.height()-r.width())>width*.03)continue;
            if(r.left>screen.left+width*.82)rightAvatar=true;
            if(r.right<screen.left+width*.18)leftAvatar=true;
        }
        if(rightAvatar&&leftAvatar)return null;
        for(Part p:row.parts){
            Rect r=p.bounds;
            geometry(p);
            if((p.caption.isEmpty()&&(!p.text||p.desc.isEmpty()))||r.centerY()<screen.top+height*.07)continue;
            // The centre of a multi-line row can move behind the expanding
            // editor. Keep it only as a possible SHOW_ON_SCREEN target below.
            if(r.top>=field.top){
                // A visible nickname above an occluded message is not a body.
                if(p.text)return null;
                continue;
            }
            if(r.height()>height*.6&&(!p.text||r.top<listArea.top||r.bottom>screen.bottom))continue;
            int x=r.left-screen.left,x2=r.right-screen.left;
            boolean in=ChatMatch.incoming(width,x,x2),out=ChatMatch.incoming(width,width-x2,width-x);
            if(rightAvatar){
                if(!p.text||x2<width*.73||x2>width*.91)continue;
                in=false;out=true;
            }else if(leftAvatar){
                // A nearly full-width paragraph is not directional by centre.
                // Resolve it only beside an unambiguous left-hand avatar.
                if(!in&&!out&&p.text&&x>=width*.09&&x<width*.27&&x2<=width*.91&&r.width()>=width*.55){
                    in=true;out=false;
                }else if(out)continue;
            }
            if(in==out||r.width()<2||p.node.getChildCount()>0&&!p.text)continue;
            String kind=String.valueOf(p.node.getClassName());
            if(!p.text && !kind.equals("android.view.View")&&!kind.equals("View"))continue;
            if(!groupProof && Math.min(x,width-x2)<width*.075)continue;
            if(body!=null&&p.bounds.centerY()<body.bounds.centerY()){who=p;continue;}
            if(body!=null&&in!=left)return null;
            if(body!=null&&p.bounds.centerY()>body.bounds.centerY())who=body;
            body=p;left=in;
        }
        if(body==null)return null;
        String sender=groupProof&&left&&who!=null&&who.caption.length()<=48&&who.bounds.bottom<=body.bounds.top+height*.01?who.caption:"";
        GroupQueue.Bubble value=new GroupQueue.Bubble(body.label(),sender,left);
        if(body.bounds.centerY()>=field.top||body.bounds.bottom>field.top+height*.01){
            if(left&&body.bounds.top<field.top&&body.bounds.top>=listArea.top){
                clipped=body.node;clippedSignature=value.signature();
            }
            return null;
        }
        value.control=((long)row.root.hashCode()<<32)|(body.node.hashCode()&0xffffffffL);
        return value;
    }
    String structural(){
        return headerParts+"/"+matchFlags+"/"+titles+"/"+(groupProof?1:0)+"/"+backs+"/"+(writable?1:0)
                +"/"+bodyParts+"/"+bodySide+"/"+bodyLabels+"/"+tailTypes+"/"+bubbles.size()+"/"+(last()==null?0:last().left?1:2)
                +" geometry="+listArea.top+"/"+field.top+" titles="+textSearch+"/"+titleHits+"/"+rawToolbar+"/"+rawInvisible
                +" ids="+idHits+"/"+idShown+"/"+idFound+"/"+(conflicting?1:0)+" ambiguous="+ambiguousRows;
    }
    boolean list(){return !incomplete&&!duplicate&&editors==0&&lists==1&&!tiles.isEmpty();}
    boolean identity(ChatRule rule){
        return rule.group==groupProof && (rule.group||!rule.name.matches(".*[（(][0-9]{1,5}[）)]$"))
                && !conflicting&&!incomplete&&!duplicate&&lists==1&&titles==1&&group.equals(rule.name);
    }
    private boolean composer(){
        if(editors!=1||editor==null||!editor.isEnabled())return false;
        if(field.centerY()>screen.centerY())return true;
        // Reno Ace: the IME may raise the entire chat footer above screen centre.
        // Require WeChat's known input ID AND attachment to this message list.
        return (Policy.WECHAT+":id/bkk").equals(editor.getViewIdResourceName())&&writable
                &&field.width()>=width*.4&&field.left>=screen.left+width*.06
                &&field.left<screen.left+width*.32&&field.right<=screen.right
                &&field.top>=listArea.top+height*.24&&field.bottom<=screen.bottom
                &&field.height()>0&&field.height()<=height*.35
                &&Math.abs(field.top-listArea.bottom)<=width*.13;
    }
    boolean chat(ChatRule rule){return identity(rule)&&composer();}
    boolean chat(String name){return groupProof&&!conflicting&&!incomplete&&!duplicate&&lists==1&&titles==1&&group.equals(name)&&composer();}
    String editorValue(){return editor==null||editor.isShowingHintText()?"":Policy.clean(editor.getText());}
    boolean hasInput(){
        if(editor==null||editor.isShowingHintText())return false;
        CharSequence value=editor.getText();
        return value!=null&&value.length()>0;
    }
    boolean draftEquals(String text){
        return hasInput()&&text.contentEquals(editor.getText());
    }
    GroupQueue.Bubble last(){return bubbles.isEmpty()?null:bubbles.get(bubbles.size()-1);}
}
