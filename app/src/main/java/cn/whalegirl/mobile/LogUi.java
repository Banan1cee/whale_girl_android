package cn.whalegirl.mobile;

import android.app.AlertDialog;
import android.content.*;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Export remains available even on a phone that cannot complete the service checks. */
abstract class LogUi extends Ui {
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null)pendingLog=state.getString("pendingLog");
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        if(pendingLog!=null)state.putString("pendingLog",pendingLog);
    }
    private static final int SAVE_LOG=741;
    private String pendingLog;
    private android.net.Uri savedLog;
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(focus&&savedLog!=null)offerShare();
    }
    private void offerShare(){
        if(isFinishing()||isDestroyed()||!hasWindowFocus()||savedLog==null)return;
        android.net.Uri uri=savedLog;savedLog=null;
        new AlertDialog.Builder(this).setTitle("已保存 TXT")
            .setMessage("可以私发文件给维护者。请补充出错时间及操作步骤，无需提供聊天截图。")
            .setNegativeButton("完成",null).setPositiveButton("分享文件",(d,i)->shareLog(null,uri)).show();
    }
    final void previewLog(){
        if(pendingLog!=null){toast("请先完成当前保存");return;}
        final String report;
        try{report=Diagnostics.report(this);}
        catch(RuntimeException unavailable){toast("暂时无法读取日志，请重新打开鲸鲸后再试");return;}
        ScrollView scroll=new ScrollView(this);
        LinearLayout column=stack(false);
        column.setBackgroundColor(WHITE);
        column.setPadding(dp(20),dp(8),dp(20),dp(12));
        scroll.addView(column,-1,-2);
        notice(column,"含机型、版本、服务状态和时间。无聊天正文、群名、联系人、密钥或截图。不会自动上传。",false,6);
        hint(column,"请先预览。保存后可把 TXT 私发给维护者，附上故障时间和操作步骤。");
        line(column,report,14,INK,false,10);
        AlertDialog preview=new AlertDialog.Builder(this).setTitle("预览诊断日志").setView(scroll)
            .setPositiveButton("保存 TXT",(d,i)->saveLog(report))
            .setNeutralButton("分享文本",(d,i)->shareLog(report,null))
            .setNegativeButton("取消",null).create();
        if(preview.getWindow()!=null)preview.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        preview.show();
    }
    private void saveLog(String report){
        String name="Jingjing-"+new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.ROOT).format(new Date())+".txt";
        Intent pick=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/plain").putExtra(Intent.EXTRA_TITLE,name);
        pendingLog=report;
        try{startActivityForResult(pick,SAVE_LOG);}
        catch(RuntimeException e){pendingLog=null;toast("无法打开文件选择器，可改用分享文本");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=SAVE_LOG)return;
        final String report=pendingLog;pendingLog=null;
        if(result!=RESULT_OK)return;
        final android.net.Uri uri=data==null?null:data.getData();
        if(report==null||uri==null||!"content".equals(uri.getScheme())){
            toast("保存位置不可用，请重新导出");return;
        }
        new Thread(()->{
            try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                if(out==null)throw new java.io.IOException();
                out.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }catch(Exception e){
                runOnUiThread(()->toast("保存失败，请换到本机下载目录或分享文本"));return;
            }
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed()){toast("诊断日志已保存");return;}
                savedLog=uri;offerShare();
            });
        },"save-diagnostics").start();
    }
    private void shareLog(String text,android.net.Uri file){
        Intent send=new Intent(Intent.ACTION_SEND).setType("text/plain");
        if(file==null)send.putExtra(Intent.EXTRA_TEXT,text);
        else{
            send.putExtra(Intent.EXTRA_STREAM,file).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("鲸鲸诊断日志",file));
        }
        try{startActivity(Intent.createChooser(send,"分享鲸鲸诊断日志"));}
        catch(RuntimeException e){toast("无法分享，请使用文件管理器发送已保存的 TXT");}
    }
}
