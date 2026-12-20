package cn.whalegirl.mobile;

import ai.onnxruntime.*;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import java.io.*;
import java.nio.FloatBuffer;
import java.util.*;

/** 单线程按需加载模型，图片不落盘，解码仅限已确认会话的最新左侧文字气泡。 */
final class LocalOcr {
    private static LocalOcr instance;
    private final OrtEnvironment env;
    private final OrtSession session;
    private final String[] dictionary;
    private final String input;
    private LocalOcr(Context context) throws Exception {
        env=OrtEnvironment.getEnvironment();
        try (InputStream in=context.getAssets().open("ch_PP-OCRv4_rec_mobile.onnx");
             OrtSession.SessionOptions opt=new OrtSession.SessionOptions()) {
            byte[] data=new byte[10857958];
            new DataInputStream(in).readFully(data);
            opt.setIntraOpNumThreads(2); opt.setInterOpNumThreads(1);
            session=env.createSession(data,opt);
        }
        dictionary=session.getMetadata().getCustomMetadata().get("character").split("\n",-1);
        if (dictionary.length!=6623) throw new IOException("bad model dictionary");
        input=session.getInputNames().iterator().next();
    }
    static VisualCheck inspect(Context c,Bitmap frame,Store.Entry e,boolean follow,boolean allow) throws Exception {
        VisualCheck check=new VisualCheck(frame,e,follow);
        if (!allow || !e.group || check.headerScore>=85 || check.heading.isEmpty()) return check;
        if (instance==null) instance=new LocalOcr(c.getApplicationContext());
        Rect ink=check.heading;
        int margin=Math.max(4,check.w/115);
        int w=ink.width()+margin*2,h=ink.height()+margin*2;
        int[] crop=new int[w*h];
        frame.getPixels(crop,0,w,ink.left-margin,ink.top-margin,w,h);
        int width=LineText.width(w,h);
        LineText.Result text=instance.infer(LineText.pixels(crop,w,h,width),width);
        if (text.confident() && text.mean>=.93f && ChatMatch.header(e.chat,text.text,true))
            return new VisualCheck(frame,e,follow,true);
        return check;
    }
    static String read(Context c,Bitmap frame,VisualCheck check) throws Exception {
        if (!check.canRead()) return "";
        if (instance==null) instance=new LocalOcr(c.getApplicationContext());
        StringBuilder result=new StringBuilder();
        for (Rect line:check.lines) {
            int pad=Math.max(4,check.w/115);
            int l=Math.max(line.left-pad,check.bubble.left+2);
            int t=Math.max(line.top-pad,check.bubble.top+2);
            int w=Math.min(line.right+pad,check.bubble.right-2)-l;
            int h=Math.min(line.bottom+pad,check.bubble.bottom-2)-t;
            if (w<=0 || h<=0 || w>h*20) return "";
            int[] crop=new int[w*h];
            frame.getPixels(crop,0,w,l,t,w,h);
            int width=LineText.width(w,h);
            float[] pixels=LineText.pixels(crop,w,h,width);
            LineText.Result decoded=instance.infer(pixels,width);
            if (!decoded.confident()) return "";
            result.append(decoded.text);
        }
        return Policy.content(result.toString());
    }
    private LineText.Result infer(float[] pixels,int width) throws Exception {
        try (OnnxTensor tensor=OnnxTensor.createTensor(env,FloatBuffer.wrap(pixels),new long[]{1,3,48,width});
             OrtSession.Result out=session.run(Collections.singletonMap(input,tensor))) {
            float[][][] probabilities=(float[][][])out.get(0).getValue();
            return LineText.decode(probabilities[0],dictionary);
        } finally { Arrays.fill(pixels,0f); }
    }
}
