package cn.whalegirl.mobile;

import java.io.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.util.regex.*;
import org.json.*;

/** Manual check only. Accept only the Android package naming scheme in this project's releases. */
final class Release {
    static final String VERSION="0.8.0";
    static final String REPO="whalegirl12/whale_girl_android";
    static final String PAGE="https://github.com/"+REPO+"/releases";
    static final String SITE="https://wgirl.zyyc.cc/", SPONSOR="https://afdian.com/a/Banan1ce";
    private static final Pattern APK=Pattern.compile("WhaleGirl-([0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5})(?:-(?:test|internal))?\\.apk");
    final String version,download;
    final boolean preview;
    private Release(String version,String url,boolean preview){
        this.version=version;download=url;this.preview=preview;
    }
    static final class RateLimit extends IOException {}
    static int compare(String a,String b){
        String[] left=a.split("\\."),right=b.split("\\.");
        for(int i=0;i<3;i++){
            int d=Integer.parseInt(left[i])-Integer.parseInt(right[i]);
            if(d!=0)return d;
        }
        return 0;
    }
    static Release select(String json) throws JSONException {
        JSONArray rows=new JSONArray(json);Release best=null;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null)continue;
            if(row.optBoolean("draft"))continue;
            boolean preview=row.optBoolean("prerelease");
            JSONArray assets=row.optJSONArray("assets");
            String tag=row.optString("tag_name","");
            if(assets==null||!tag.matches("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,79}"))continue;
            for(int k=0;k<assets.length();k++){
                JSONObject asset=assets.optJSONObject(k);
                if(asset==null)continue;
                String name=asset.optString("name","");
                Matcher m=APK.matcher(name);if(!m.matches())continue;
                String version=m.group(1);
                // Public test builds use vX.Y.Z and a matching universal APK.
                // Experimental tags and internal builds never enter the preview feed.
                if(preview&&(!tag.equals("v"+version)||!name.equals("WhaleGirl-"+version+".apk")))continue;
                if(!"uploaded".equals(asset.optString("state","uploaded"))||asset.optLong("size",1)<=0)continue;
                String expected=PAGE+"/download/"+tag+"/"+name;
                if(!expected.equals(asset.optString("browser_download_url","")))continue;
                if(best==null||compare(version,best.version)>0||
                        (!preview&&best.preview&&compare(version,best.version)==0))
                    best=new Release(version,expected,preview);
            }
        }
        return best;
    }
    static Release latest() throws Exception {
        HttpsURLConnection conn=(HttpsURLConnection)new URL("https://api.github.com/repos/"+REPO+"/releases?per_page=30").openConnection();
        try{
            conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(10000);conn.setReadTimeout(14000);
            conn.setRequestProperty("User-Agent","WhaleGirl-Android/"+VERSION);
            conn.setRequestProperty("Accept","application/vnd.github+json");
            int code=conn.getResponseCode();
            if(code==429||(code==403&&"0".equals(conn.getHeaderField("X-RateLimit-Remaining"))))throw new RateLimit();
            if(code!=200)throw new IOException();
            try(InputStream stream=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];int n;
                while((n=stream.read(buffer))!=-1){
                    if(out.size()+n>2*1024*1024)throw new IOException();
                    out.write(buffer,0,n);
                }
                return select(out.toString("UTF-8"));
            }
        }finally{conn.disconnect();}
    }
}
