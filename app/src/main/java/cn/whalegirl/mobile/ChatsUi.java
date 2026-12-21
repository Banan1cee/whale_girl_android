package cn.whalegirl.mobile;

import android.app.*;
import android.graphics.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;

abstract class ChatsUi extends LogUi {
    Store store;
    abstract void show(int target);
    String value(EditText f) { return Policy.clean(f.getText()); }
    void changing(EditText field,Consumer<String> change) {
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence t,int a,int b,int c) {}
            public void onTextChanged(CharSequence t,int a,int b,int c) { change.accept(t.toString()); }
            public void afterTextChanged(Editable v) {}
        });
    }
    void stretch(Dialog d) {
        Window w=d.getWindow();
        if (w==null) return;
        w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }
    LinearLayout inset() {
        LinearLayout section=stack(false);
        section.setPadding(dp(16),dp(4),dp(16),dp(14));
        section.setFocusableInTouchMode(true); section.requestFocus();
        return section;
    }
    void options(String title,List<String> items,List<String> captions,String selected,Consumer<Integer> choose) {
        LinearLayout content=inset();
        EditText search=input(content,"筛选","输入名字或描述","",1,100);
        ListView list=new ListView(this);
        list.setDividerHeight(0);
        content.addView(list,lp(-1,Math.min(dp(395),getResources().getDisplayMetrics().heightPixels*44/100)));
        List<Integer> index=new ArrayList<>();
        BaseAdapter adapter=new BaseAdapter() {
            @Override public int getCount(){return index.size();}
            @Override public Integer getItem(int i){return index.get(i);}
            @Override public long getItemId(int i){return index.get(i);}
            @Override public View getView(int pos,View v,ViewGroup p) {
                int i=index.get(pos);
                LinearLayout cell=stack(false);
                boolean current=items.get(i).equals(selected);
                cell.setPadding(dp(11),dp(12),dp(11),dp(12));
                cell.setBackground(shape(current?LIGHT:WHITE,12));
                cell.setMinimumHeight(dp(52));
                line(cell,(current?"✓   ":"")+items.get(i),16,current?BLUE:INK,true,0);
                if (captions!=null) hint(cell,captions.get(i));
                return cell;
            }
        };
        list.setAdapter(adapter);
        Consumer<String> filter=q -> {
            index.clear();
            for (int i=0;i<items.size();i++) if (ChatRule.matches(items.get(i),q) ||
                    captions!=null && ChatRule.matches(captions.get(i),q)) index.add(i);
            adapter.notifyDataSetChanged();
        };
        changing(search,filter); filter.accept("");
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle(title).setView(content).setNegativeButton("取消",null).create();
        stretch(dlg);
        list.setOnItemClickListener((parent,v,pos,id) -> { dlg.dismiss(); choose.accept(index.get(pos)); });
        dlg.show();
    }

    private TextView chip(String text,int fg,int bg) {
        TextView t=label(text,12,fg,true);
        t.setBackground(shape(bg,12));
        t.setPadding(dp(10),dp(5),dp(10),dp(5));
        return t;
    }
    void chatPage() {
        LinearLayout title=stack(true);
        grow(title,label("会话",25,INK,true));
        title.addView(button("＋ 添加",true,v -> selectChat()));
        append(page,title,4);
        hint(page,"点卡片修改人设和触发规则。勾选要自动回复的会话，最多 5 个。");
        EditText search=input(page,"搜索会话","输入好友、群名、人设或关键词","",1,128);
        LinearLayout results=stack(false);
        append(page,results,0);
        Consumer<String> filter=q -> {
            results.removeAllViews();
            for (ChatRule rule:store.config.rules.values()) {
                ChatRule.Role role=store.roles.get(rule.role);
                String roleName=role==null?"人设缺失":role.title;
                if (!ChatRule.matches(rule.name+" "+roleName+" "+rule.label()+" "+(rule.group?"群聊":"私聊"),q)) continue;
                LinearLayout tile=stack(false);
                tile.setPadding(dp(15),dp(15),dp(15),dp(14));
                press(tile,WHITE,18,v -> edit(rule,rule.name,rule.group));
                LinearLayout top=stack(true);
                TextView avatar=label(rule.name.substring(0,rule.name.offsetByCodePoints(0,1)),18,
                        rule.group?GREEN:BLUE,true);
                avatar.setBackground(shape(rule.group?0xffe1f7f2:LIGHT,14));
                avatar.setGravity(Gravity.CENTER);
                top.addView(avatar,dp(42),dp(42));
                LinearLayout texts=stack(false);
                texts.setPadding(dp(11),0,dp(5),0);
                line(texts,rule.name,17,INK,true,0);
                line(texts,roleName+(rule.extra.isEmpty()?"":"  ·  已定制"),13,SUB,false,2);
                grow(top,texts);
                top.addView(chip(rule.group?"群聊":rule.token.equals(store.config.owner)?"主人":"私聊",SUB,BG));
                append(tile,top,0);
                boolean paused=rule.mode==ChatRule.OFF || role==null;
                LinearLayout mode=stack(true);
                grow(mode,label(role==null?"请重新选择人设":rule.label(),14,paused?RED:BLUE,true));
                mode.addView(icon(R.drawable.ic_chevron,SUB),dp(18),dp(18));
                append(tile,mode,13);
                if (role!=null) {
                    TextView desc=hint(tile,rule.extra.isEmpty()?role.summary:rule.extra);
                    desc.setMaxLines(2); desc.setEllipsize(TextUtils.TruncateAt.END);
                }
                rule(tile,10,LINE);
                pick(tile,rule,"自动回复",null);
                append(results,tile,12);
            }
            if (results.getChildCount()==0) {
                line(results,store.config.rules.isEmpty()?"还没有接入会话":"找不到匹配的会话",17,INK,true,20);
                append(results,button("添加好友或群聊",false,v -> selectChat()),12);
            }
        };
        changing(search,filter); filter.accept("");
        hint(page,"用唯一的微信备注或完整群名。保存卡片将暂停内核，改名或更换类型后需要重新勾选。");
        append(page,button("新建人设或设置主人",false,v->show(4)),12);
        append(page,button("返回概览",false,v -> show(0)),14);
    }

    void pick(LinearLayout box,ChatRule r,String title,Runnable changed){
        android.content.SharedPreferences pref=GroupDesk.pref(this);
        boolean usable=r.mode!=ChatRule.OFF&&store.roles.containsKey(r.role);
        String key="pick_"+r.token;
        CheckBox check=toggle(box,title,usable&&pref.getBoolean(key,false));
        check.setEnabled(usable&&!GroupDesk.active()&&!store.enabled);
        check.setOnCheckedChangeListener((v,on)->{
            if(GroupDesk.active()||store.enabled||!usable||store.config.rules.get(r.name)!=r
                    ||on&&TalkBackLink.selected(this).size()>=FollowState.MAX_CHATS){
                v.setOnCheckedChangeListener(null);v.setChecked(pref.getBoolean(key,false));
                toast(on&&TalkBackLink.selected(this).size()>=FollowState.MAX_CHATS?"最多同时监听五个会话":"请先暂停内核");
                show(3);return;
            }
            TalkBackLink.revoke(this);pref.edit().putBoolean(key,on).apply();TalkBackLink.selectionChanged();
            if(changed!=null)changed.run();
        });
    }
    private void selectChat() {
        Map<String,Boolean> candidates=new LinkedHashMap<>();
        if (!store.lastTitle.isEmpty()) candidates.put(store.lastTitle,false);
        for (Store.Entry entry:store.entries()) candidates.put(entry.chat,entry.group);
        candidates.putAll(WeChatListener.visibleChats());
        for (ChatRule r:store.config.rules.values()) candidates.put(r.name,r.group);
        LinearLayout outer=inset();
        EditText query=input(outer,"好友备注或群名","搜索或输入完整微信标题","",1,128);
        hint(outer,"候选来自当前微信通知、上次检测和本机回复箱。未出现的会话可手动添加。");
        ScrollView list=new ScrollView(this);
        LinearLayout choices=stack(false); list.addView(choices);
        outer.addView(list,lp(-1,Math.min(dp(255),getResources().getDisplayMetrics().heightPixels/3)));
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle("添加会话").setView(outer)
                .setPositiveButton("手动添加",null).setNegativeButton("取消",null).create();
        stretch(dlg);
        Consumer<String> select=name -> {
            if (Policy.generic(name)) { toast("请输入完整的通知标题"); return; }
            dlg.dismiss();
            edit(store.config.rules.get(name),name,Boolean.TRUE.equals(candidates.get(name)));
        };
        Consumer<String> update=s -> {
            choices.removeAllViews();
            for (String name:candidates.keySet()) if (ChatRule.matches(name,s)) {
                boolean known=store.config.rules.containsKey(name);
                item(choices,R.drawable.ic_person,name,known?"已添加 · 点此修改":candidates.get(name)?"群聊 · 待确认":"点此选择聊天类型",known,v -> select.accept(name));
            }
            if (choices.getChildCount()==0) hint(choices,"暂无匹配记录，输入完整标题后点「手动添加」。");
        };
        changing(query,update); update.accept("");
        dlg.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> select.accept(value(query)));
    }

    void edit(ChatRule old,String title,boolean initialGroup) {
        ScrollView scroll=new ScrollView(this);
        LinearLayout box=inset();
        scroll.addView(box);
        EditText name=input(box,"微信会话标题","好友备注或群名",title,1,128);
        final boolean[] group={initialGroup};
        final int[] mode={old==null?ChatRule.defaultMode(initialGroup):old.mode};
        LinearLayout kinds=stack(true); append(box,kinds,9);
        line(box,"这个聊天使用的人设",14,INK,true,13);
        List<ChatRule.Role> people=new ArrayList<>(store.roles.values());
        List<String> names=new ArrayList<>(),notes=new ArrayList<>();
        for (ChatRule.Role r:people) { names.add(r.title); notes.add(r.summary); }
        ChatRule.Role[] selected={store.roles.get(old==null?ChatRule.DEFAULT:old.role)};
        LinearLayout active=stack(false);
        append(box,active,6);
        Runnable drawRole=() -> {
            active.removeAllViews();
            ChatRule.Role role=selected[0];
            line(active,role==null?"请选择人设":role.title+"    ›",16,BLUE,true,0);
            hint(active,role==null?"之前的人设已不可用":role.summary);
        };
        active.setPadding(dp(13),dp(12),dp(13),dp(12)); drawRole.run();
        press(active,LIGHT,14,v -> options("选择人设",names,notes,selected[0]==null?"":selected[0].title,
            i -> { selected[0]=people.get(i); drawRole.run(); }));
        line(box,"什么时候回复",14,INK,true,14);
        LinearLayout modes=stack(false); append(box,modes,0);
        LinearLayout nickname=stack(false),terms=stack(false); append(box,nickname,0); append(box,terms,0);
        EditText nick=input(nickname,"被 @ 的昵称","不带 @，可单独设置",old==null?store.config.nickname:old.nick,1,64);
        EditText keys=input(terms,"命中任意一个就回复","多个词用逗号或换行分隔",old==null?"":old.keywords,2,500);
        Runnable[] redraw=new Runnable[1];
        redraw[0]=() -> {
            kinds.removeAllViews();
            for (int i=0;i<2;i++) {
                boolean g=i==1;
                if (i!=0) kinds.addView(new Space(this),dp(8),1);
                grow(kinds,button(g?"群聊":"私聊",group[0]==g,v -> {
                    if (group[0]!=g) { group[0]=g; mode[0]=ChatRule.defaultMode(g); redraw[0].run(); }
                }));
            }
            modes.removeAllViews();
            for (int i=0;i<4;i+=2) {
                int a=i,b=i+1;
                pair(modes,button(ChatRule.MODES[a],mode[0]==a,v -> {mode[0]=a;redraw[0].run();}),
                    button(ChatRule.MODES[b],mode[0]==b,v -> {mode[0]=b;redraw[0].run();}));
            }
            nickname.setVisibility(mode[0]==ChatRule.MENTION?View.VISIBLE:View.GONE);
            terms.setVisibility(mode[0]==ChatRule.KEYWORD?View.VISIBLE:View.GONE);
        };
        redraw[0].run();
        EditText extra=input(box,"这个会话的额外要求","例如叫我小鹿，少用表情，每次只回一句",old==null?"":old.extra,3,6000);
        hint(box,"仅对本聊天生效。保存后内核会暂停，下次启动时生效。");
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(old==null?"新会话":"编辑会话").setView(scroll)
            .setNegativeButton("取消",null).setPositiveButton("保存卡片",null);
        if (old!=null) builder.setNeutralButton("移除",null);
        AlertDialog dialog=builder.create();
        stretch(dialog);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (selected[0]==null) { toast("请先选择人设"); return; }
            try {
                ChatRule rule=new ChatRule(value(name),group[0],value(nick),mode[0],value(keys),selected[0].id,value(extra)).keepingScope(old);
                LinkedHashMap<String,ChatRule> rules=new LinkedHashMap<>(store.config.rules);
                if (old!=null && !old.name.equals(rule.name)) rules.remove(old.name);
                if (rules.containsKey(rule.name) && rules.get(rule.name)!=old) {
                    toast("这个通知标题已经添加，请修改原卡片"); return;
                }
                rules.put(rule.name,rule);
                store.saveRules(rules.values());
                dialog.dismiss(); show(3); toast("已保存，回概览启动助手");
            } catch (IllegalArgumentException ex) { toast(ex.getMessage()); }
            catch (Exception ex) { toast("未能保存会话"); }
        });
        if (old!=null) {
            TextView remove=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            remove.setTextColor(RED);
            remove.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("移除这张会话卡？")
                .setMessage("删除这张卡的增强记忆。24 小时内的回复箱记录保留，重新添加后从新的上下文开始。")
                .setNegativeButton("取消",null).setPositiveButton("移除",(d,i) -> {
                    Map<String,ChatRule> rules=new LinkedHashMap<>(store.config.rules);
                    rules.remove(old.name);
                    try { store.saveRules(rules.values()); dialog.dismiss(); show(3); }
                    catch (Exception e) { toast("保存失败"); }
                }).show());
        }
    }
}
