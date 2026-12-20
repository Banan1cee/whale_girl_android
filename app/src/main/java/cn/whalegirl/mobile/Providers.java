package cn.whalegirl.mobile;

import java.util.*;
import org.json.*;

final class Providers {
    static class Service {
        final String name,base;
        final List<String> models;
        Service(String name,String base,String... models) {
            this.name=name;
            this.base=base;
            this.models=Collections.unmodifiableList(Arrays.asList(models));
        }
        boolean custom() { return base.isEmpty(); }
    }
    static final Service DEEP=new Service("DeepSeek", Model.BASE,Model.DEFAULT,"deepseek-v4-pro");
    static final Service GLM=new Service("智谱 GLM","https://open.bigmodel.cn/api/paas/v4",
        "glm-4.7-flash","glm-4.7","glm-4.5-air","glm-4.5-flash","glm-5","glm-5.3-flash","glm-5.4");
    static final Service QWEN=new Service("通义千问","https://dashscope.aliyuncs.com/compatible-mode/v1",
        "qwen-plus","qwen-flash","qwen-max","qwen3.7-plus","qwen3.8-flash","qwen4-max");
    static final Service SILICON=new Service("硅基流动","https://api.siliconflow.cn/v1",
        "Qwen/Qwen3-8B","Qwen/Qwen3-32B","deepseek-ai/DeepSeek-V3.2");
    static final Service OTHER=new Service("其他兼容接口","");
    static final Service[] ALL={DEEP,GLM,QWEN,SILICON,OTHER};

    static Service service(String base) {
        for (Service s:ALL) if (!s.custom() && s.base.equals(base)) return s;
        return OTHER;
    }
    static String catalog(String base) {
        String endpoint=Policy.endpoint(base);
        return endpoint.substring(0,endpoint.length()-"/chat/completions".length())+"/models";
    }
    static List<String> parse(String response) throws JSONException {
        Set<String> names=new TreeSet<>();
        JSONArray data=new JSONObject(response).getJSONArray("data");
        for (int i=0;i<data.length() && names.size()<500;i++) {
            JSONObject row=data.optJSONObject(i);
            if (row==null || !(row.opt("id") instanceof String)) continue;
            String id=row.getString("id");
            if (id.matches("[A-Za-z0-9][A-Za-z0-9_./:@+~-]{0,179}") &&
                !id.toLowerCase(Locale.ROOT).matches(".*(embedding|rerank|text-to-image|text-to-speech|whisper|image-gen|tts-|asr-).*"))
                names.add(id);
        }
        return new ArrayList<>(names);
    }
    static void configure(String base,String id,JSONObject obj) throws JSONException {
        Service provider=service(base);
        if (provider==GLM || provider==DEEP && (id.equals("deepseek-flash") || id.equals("deepseek-v4-pro")))
            obj.put("thinking",new JSONObject().put("type","disabled"));
        if (provider==QWEN && !id.equals("qwen-max")) obj.put("enable_thinking",false);
    }
}
