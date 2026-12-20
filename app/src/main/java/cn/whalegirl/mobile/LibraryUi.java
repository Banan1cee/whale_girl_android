package cn.whalegirl.mobile;

import android.app.*;
import android.widget.*;
import android.view.*;
import java.util.*;

/** A single owner binding independent of per-conversation role choices. */
abstract class LibraryUi extends ChatsUi {
    void library(){
        heading("人设与预设","先创建人设，再在会话中分配给好友或群聊。");
        LinearLayout owner=card(16);
        line(owner,"主人设置",19,INK,true,0);
        ChatRule current=store.config.master();
        line(owner,current==null?"尚未指定主人":current.name+"  ·  称呼「"+store.config.address+"」",15,
                current==null?SUB:BLUE,false,8);
        hint(owner,"称呼只用于选中的私聊，不授予控制权限。");
        append(owner,button(current==null?"选择主人私聊":"修改主人与称呼",false,v->ownerDialog()),12);
        LinearLayout library=card(12);
        line(library,"我的人设",19,INK,true,0);
        hint(library,"自定义 "+store.customRoles.size()+" 个  ·  其他预设 "+(store.roles.size()-store.customRoles.size())+" 个");
        pair(library,button("新建人设",true,v->editPersona(null,null)),button("从预设复制",false,v->copyPersona()));
        for(Persona x:store.customRoles.values()){
            int used=0;
            for(ChatRule r:store.config.rules.values())if(x.id.equals(r.role))used++;
            rule(library,12,LINE);
            item(library,R.drawable.ic_person,x.fields[0],used+" 个会话在使用",false,v->editPersona(x,null));
        }
        LinearLayout presets=card(12);
        line(presets,"会话人设",19,INK,true,0);
        for(ChatRule r:store.config.rules.values()){
            ChatRule.Role who=store.roles.get(r.role);
            item(presets,R.drawable.ic_person,r.name,(r.group?"群聊":"私聊")+"  ·  "+(who==null?"请重新选择":who.title),
                    who!=null,v->edit(r,r.name,r.group));
        }
        if(store.config.rules.isEmpty())hint(presets,"还没有会话");
        append(presets,button("管理会话",false,v->show(3)),10);
    }
    private void ownerDialog(){
        List<ChatRule> friends=new ArrayList<>();
        List<String> names=new ArrayList<>();
        for(ChatRule r:store.config.rules.values())if(!r.group){friends.add(r);names.add(r.name);}
        if(friends.isEmpty()){show(3);toast("请先添加一张私聊卡");return;}
        LinearLayout box=inset();
        ChatRule[] chosen={store.config.master()};
        TextView pick=button(chosen[0]==null?"选择私聊  ›":chosen[0].name,false,v->{
            options("选择主人的私聊",names,null,chosen[0]==null?"":chosen[0].name,i->{
                chosen[0]=friends.get(i);((TextView)v).setText(chosen[0].name);
            });
        });
        append(box,pick,12);
        EditText address=input(box,"主人称呼","例如 小林",store.config.address,1,24);
        hint(box,"只按完整私聊标题匹配。请选择唯一备注。保存后暂停内核，重新启动才会生效。");
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("主人设置").setView(box)
            .setPositiveButton("保存",null).setNegativeButton("取消",null);
        if(chosen[0]!=null)b.setNeutralButton("取消指定",(d,i)->{store.saveOwner(null,"");show(4);});
        AlertDialog dialog=b.create();stretch(dialog);dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(chosen[0]==null){toast("请选择主人的私聊");return;}
            try{store.saveOwner(chosen[0],value(address));dialog.dismiss();show(4);toast("已保存主人设置");}
            catch(IllegalArgumentException e){toast(e.getMessage());}
        });
    }
    private void copyPersona(){
        List<String> names=new ArrayList<>(),notes=new ArrayList<>();
        List<ChatRule.Role> presets=new ArrayList<>(store.roles.values());
        for(ChatRule.Role role:presets){names.add(role.title);notes.add(role.summary);}
        options("选一套预设作为起点",names,notes,"",i->editPersona(null,presets.get(i)));
    }
    private void editPersona(Persona source,ChatRule.Role copy){
        ScrollView scroll=new ScrollView(this);
        LinearLayout box=inset();scroll.addView(box);
        Persona base=source!=null?source:copy==null?null:store.customRoles.get(copy.id);
        List<EditText> fields=new ArrayList<>();
        if(copy!=null&&base==null&&copy.prompt.length()>Persona.LIMITS[8]){
            toast("该预设过长，无法完整复制，请新建人设");return;
        }
        for(int i=0;i<Persona.LABELS.length;i++){
            String text=base!=null?base.fields[i]:"";
            if(copy!=null&&i==0)text=copy.title+" 副本";
            if(copy!=null&&base==null&&i==8)text=copy.prompt;
            String placeholder=i==0?"例如 夜班鲸鲸":i==4?"例如 外冷内热，喜欢冷笑话":
                    i==8?"写下角色的行为习惯、对话例子和边界":"选填";
            fields.add(input(box,Persona.LABELS[i],placeholder,text,Persona.LINES[i],Persona.LIMITS[i]));
        }
        Switch playful=setting(box,"主动顶嘴","只在主人私聊生效",base!=null&&base.playful);
        Switch extend=setting(box,"主动延伸话题","",base!=null&&base.extend);
        Switch opinions=setting(box,"主动表达观点","",base!=null&&base.opinions);
        hint(box,source==null?"保存到本机，稍后在会话中选择。":"保存会暂停内核，使用这套人设的会话将重新开始上下文。");
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(source==null?"新建人设":"编辑人设").setView(scroll)
                .setNegativeButton("取消",null).setPositiveButton("保存人设",null);
        if(source!=null)builder.setNeutralButton("删除",null);
        AlertDialog dialog=builder.create();stretch(dialog);dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String[] parts=new String[fields.size()];
            for(int i=0;i<parts.length;i++)parts[i]=value(fields.get(i));
            try{
                Persona x=new Persona(source==null?null:source.id,parts,playful.isChecked(),extend.isChecked(),opinions.isChecked());
                store.savePersona(x,false);dialog.dismiss();show(4);toast("人设已保存，可在会话里选择");
            }catch(IllegalArgumentException e){toast(e.getMessage());}
            catch(Exception e){toast("暂时无法保存，请检查本机存储");}
        });
        if(source!=null)dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->
            new AlertDialog.Builder(this).setTitle("删除这套自定义人设？").setNegativeButton("取消",null)
              .setPositiveButton("删除",(d,i)->{
                  try{store.savePersona(source,true);dialog.dismiss();show(4);}
                  catch(IllegalArgumentException e){toast(e.getMessage());}
                  catch(Exception e){toast("暂时无法删除");}
              }).show());
    }
}
