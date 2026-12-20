package cn.whalegirl.mobile;

import java.util.Arrays;

/** PP-OCRv4 的输入和 CTC 解码。仅接收单个左侧气泡里的文字行。 */
final class LineText {
    static final int HEIGHT=48;
    static final class Result {
        final String text;
        final float mean,min;
        Result(String s,float mean,float min){text=s;this.mean=mean;this.min=min;}
        boolean confident(){return !text.isEmpty() && mean>=.86f && min>=.52f;}
    }
    static Result decode(float[][] sequence,String[] dictionary) {
        StringBuilder text=new StringBuilder();
        float sum=0,min=1;
        int n=0,prev=-1;
        for (float[] step:sequence) {
            if (step.length!=dictionary.length+2) throw new IllegalArgumentException("dictionary mismatch");
            int index=0;
            for (int i=1;i<step.length;i++) if (step[i]>step[index]) index=i;
            if (index!=0 && index!=prev) {
                text.append(index==step.length-1?" ":dictionary[index-1]);
                sum+=step[index]; min=Math.min(min,step[index]); n++;
            }
            prev=index;
        }
        return new Result(Policy.clean(text),n==0?0:sum/n,min);
    }

    static int width(int w,int h) {
        int scaled=(w*HEIGHT+h-1)/h;
        return Math.min(960,Math.max(320,((scaled+31)/32)*32));
    }
    static float[] pixels(int[] src,int w,int h,int stride) {
        int target=Math.min(stride,(w*HEIGHT+h-1)/h),plane=HEIGHT*stride;
        float[] out=new float[3*plane];
        int bg=src[0];
        boolean inverted=((bg>>8)&255)<130;
        for (int y=0;y<HEIGHT;y++) {
            int iy=(2*y+1)*h/(2*HEIGHT);
            for (int x=0;x<target;x++) {
                int color=src[iy*w+(2*x+1)*w/(2*target)];
                for (int c=0;c<3;c++) {
                    float sample=((color>>(8*c))&255)/127.5f-1f;
                    out[c*plane+y*stride+x]=inverted?-sample:sample;
                }
            }
        }
        Arrays.fill(src,0);
        return out;
    }
}
