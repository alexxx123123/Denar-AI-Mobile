package ai.denar.mobile;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Explicitly selected HTTPS provider. No hidden requests, tool calls or automatic retry. */
final class Api {
    static final String APIKO = "https://api.apiko.app/v1";
    static final String RESPONSES = "Responses", CHAT = "Chat Completions";
    static final int INPUT_BYTES = 24000, OUTPUT_TOKENS = 2048;
    static final class Config {
        final String base, model, mode, effort, key;
        Config(String base, String model, String mode, String effort, String key) throws Exception {
            URI uri = new URI(base.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null ||
                    uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null ||
                    uri.getRawPath().contains("..") || uri.getRawPath().contains("%") ||
                    uri.getPort() != -1 && uri.getPort() != 443) throw new IllegalArgumentException("Use a trusted HTTPS API base URL");
            if (!model.matches("[A-Za-z0-9_./:+-]{1,200}") || !(mode.equals(RESPONSES) || mode.equals(CHAT)) ||
                    !Arrays.asList("default","low","medium","high").contains(effort) || key.trim().isEmpty() ||
                    key.length() > 4096 || key.matches("(?s).*\\p{Cntrl}.*")) throw new IllegalArgumentException("Invalid provider settings");
            this.base = base.trim().replaceAll("/+$", ""); this.model=model;this.mode=mode;this.effort=effort;this.key=key.trim();
        }
        JSONObject json() throws Exception { return new JSONObject().put("base",base).put("model",model).put("mode",mode).put("effort",effort).put("key",key); }
        static Config from(JSONObject j) throws Exception { return new Config(j.getString("base"),j.getString("model"),j.getString("mode"),j.getString("effort"),j.getString("key")); }
        String target() { return base + (mode.equals(RESPONSES) ? "/responses" : "/chat/completions"); }
    }
    static final class Request {
        final JSONObject body;
        final int included, total, bytes;
        Request(JSONObject body,int included,int total,int bytes){this.body=body;this.included=included;this.total=total;this.bytes=bytes;}
    }
    static Request request(Config config, JSONArray messages) throws Exception {
        if (messages.length()==0 || !"user".equals(messages.getJSONObject(messages.length()-1).getString("role"))) throw new IllegalArgumentException("A user message is required");
        int start=messages.length()-1, bytes=0;
        for (int i=messages.length()-1;i>=0;i--) {
            JSONObject m=messages.getJSONObject(i);
            String value=m.getString("text"), role=m.getString("role");
            if (!role.equals("user")&&!role.equals("assistant")) throw new IllegalArgumentException("Invalid role");
            int length=Wire.utf8(value).length+64;
            if (bytes+length>INPUT_BYTES) {
                if (i==messages.length()-1) throw new IllegalArgumentException("Message exceeds the mobile context limit");
                break;
            }
            bytes+=length;start=i;
        }
        // Do not start a truncated conversation with a detached assistant answer.
        while (start<messages.length()-1 && "assistant".equals(messages.getJSONObject(start).getString("role"))) start++;
        JSONArray input=new JSONArray();
        for (int i=start;i<messages.length();i++) {
            JSONObject m=messages.getJSONObject(i);
            input.put(new JSONObject().put("role",m.getString("role")).put("content",m.getString("text")));
        }
        JSONObject body=new JSONObject().put("model",config.model).put("stream",false);
        if (config.mode.equals(RESPONSES)) {
            body.put("input",input).put("max_output_tokens",OUTPUT_TOKENS).put("store",false);
            if (!config.effort.equals("default")) body.put("reasoning",new JSONObject().put("effort",config.effort));
        } else {
            body.put("messages",input).put("max_completion_tokens",OUTPUT_TOKENS);
            if (!config.effort.equals("default")) body.put("reasoning_effort",config.effort);
        }
        return new Request(body,input.length(),messages.length(),bytes);
    }
    static final class Result {
        final String text, reason;
        final long input, output, cached, reasoning;
        Result(String text,String reason,long input,long output,long cached,long reasoning){this.text=text;this.reason=reason;this.input=input;this.output=output;this.cached=cached;this.reasoning=reasoning;}
        String usage() {
            return input<0 || output<0 ? "Provider usage not reported" : input+" input · "+output+" output"+(cached>=0?" · "+cached+" cached":"")+(reasoning>=0?" · "+reasoning+" reasoning":"");
        }
    }
    static Result parse(String mode, JSONObject data) throws Exception {
        String text="", status="";
        JSONObject usage=data.optJSONObject("usage");
        long input=-1,output=-1,cached=-1,reasoning=-1;
        if (mode.equals(RESPONSES)) {
            status=data.optString("status","");
            if (data.has("error") && !data.isNull("error") || !(status.equals("completed") || status.equals("incomplete"))) throw new IllegalStateException("Provider did not complete the request");
            StringBuilder result=new StringBuilder();
            JSONArray blocks=data.getJSONArray("output");
            for (int i=0;i<blocks.length();i++) {
                JSONObject block=blocks.getJSONObject(i);
                if (!"message".equals(block.optString("type"))) continue;
                JSONArray parts=block.getJSONArray("content");
                for (int j=0;j<parts.length();j++) {
                    JSONObject part=parts.getJSONObject(j);
                    if ("output_text".equals(part.optString("type"))) result.append(part.getString("text"));
                    else if ("refusal".equals(part.optString("type"))) result.append(part.optString("refusal",""));
                }
            }
            text=result.toString();
            if (usage!=null) {
                input=usage.optLong("input_tokens",-1);output=usage.optLong("output_tokens",-1);
                JSONObject a=usage.optJSONObject("input_tokens_details"),b=usage.optJSONObject("output_tokens_details");
                cached=a==null?-1:a.optLong("cached_tokens",-1);reasoning=b==null?-1:b.optLong("reasoning_tokens",-1);
            }
        } else {
            JSONObject choice=data.getJSONArray("choices").getJSONObject(0);
            status=choice.optString("finish_reason","");
            text=choice.getJSONObject("message").optString("content","");
            if (usage!=null) {
                input=usage.optLong("prompt_tokens",-1);output=usage.optLong("completion_tokens",-1);
                JSONObject a=usage.optJSONObject("prompt_tokens_details"),b=usage.optJSONObject("completion_tokens_details");
                cached=a==null?-1:a.optLong("cached_tokens",-1);reasoning=b==null?-1:b.optLong("reasoning_tokens",-1);
            }
        }
        if (text.trim().isEmpty() || text.length()>1000000) throw new IllegalStateException("Provider returned no usable text");
        return new Result(text,status,input,output,cached,reasoning);
    }
    static Result send(Config config, Request request) throws Exception {
        HttpURLConnection conn=(HttpURLConnection)new URL(config.target()).openConnection();
        conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(20000);conn.setReadTimeout(180000);
        conn.setRequestMethod("POST");conn.setRequestProperty("Authorization","Bearer "+config.key);
        conn.setRequestProperty("Content-Type","application/json; charset=UTF-8");
        conn.setDoOutput(true);
        byte[] body=Wire.utf8(request.body.toString());
        conn.setFixedLengthStreamingMode(body.length);
        try {
            try (java.io.OutputStream out=conn.getOutputStream()) {out.write(body);}
            int code=conn.getResponseCode();
            if (code!=200) throw new ApiHttpException(code);
            if (conn.getContentLengthLong()>4*1024*1024) throw new IllegalStateException("Response too large");
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];int n;
                while((n=in.read(b))!=-1){if(out.size()+n>4*1024*1024) throw new IllegalStateException("Response too large");out.write(b,0,n);}
                return parse(config.mode,new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8)));
            }
        } finally {conn.disconnect();}
    }
    static final class ApiHttpException extends Exception {
        final int code;
        ApiHttpException(int code){super("Provider HTTP "+code);this.code=code;}
    }

    // Bind recovery to EXACT known APIKO desktop endpoint profiles, never the display name/id alone.
    static String binding(String preset, String defaultEndpoint) throws Exception {
        String canonical="{\"apiVersion\":null,\"defaultEndpoint\":"+Wire.quote(defaultEndpoint)+",\"endpoints\":{"+
                "\"openai-chat-completions\":{\"adapterFamily\":\"openai-compatible\",\"baseUrl\":\"https://api.apiko.app/v1\"},"+
                "\"openai-responses\":{\"adapterFamily\":\"openai\",\"baseUrl\":\"https://api.apiko.app/v1\"}},\"preset\":"+ (preset==null?"null":Wire.quote(preset))+"}";
        return Wire.hex(Wire.hash("SHA-256",Wire.utf8(canonical)));
    }
    static JSONArray matchingApiko(JSONObject vault) throws Exception {
        Set<String> bindings=new HashSet<>();
        for(String preset:new String[]{"apiko",null}) for(String e:new String[]{"openai-responses","openai-chat-completions"}) bindings.add(binding(preset,e));
        JSONArray found=new JSONArray(),providers=vault.getJSONArray("providers");
        for(int i=0;i<providers.length();i++) {
            JSONObject p=providers.getJSONObject(i);
            if(bindings.contains(p.getString("binding"))) found.put(p);
        }
        return found;
    }
}
