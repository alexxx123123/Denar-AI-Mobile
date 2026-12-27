package ai.denar.mobile;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.io.File;
import static org.junit.Assert.*;

public class MobileTest {
    private JSONObject fixture() throws Exception {
        try (InputStream in=getClass().getResourceAsStream("/desktop-mobile-write.json")) {
            return new JSONObject(new String(in.readAllBytes(),StandardCharsets.UTF_8));
        }
    }
    @Test public void sealsSameImmutableIdentityAsDesktop()throws Exception{
        JSONObject f=fixture();byte[] key=Wire.unhex(f.getString("key"));
        Wire.Record chat=Wire.sealChat(key,f.getJSONObject("chat"));
        assertEquals(f.getString("chatName"),chat.name);
        assertEquals("Mobile / café 😄",Wire.chat(key,chat.name,chat.body,chat.description).getString("title"));
        Wire.Record meta=Wire.sealMeta(key,f.getJSONObject("meta"));
        assertEquals(f.getString("metaName"),meta.name);
        assertEquals(3000,Wire.meta(key,meta.localFile(4000)).getLong("lastActivityAt"));
    }
    @Test public void recoversOnlyExactApiKoBindingAndRejectsTampering()throws Exception{
        JSONObject f=fixture(),v=f.getJSONObject("vault");byte[] key=Wire.unhex(f.getString("key"));
        assertEquals(f.getString("binding"),Api.binding("apiko","openai-responses"));
        JSONObject vault=Wire.vault(key,v.getString("name"),v.getString("body"));
        JSONArray match=Api.matchingApiko(vault);
        assertEquals(1,match.length());
        assertEquals("synthetic-mobile-test-key",match.getJSONObject(0).getJSONArray("keys").getJSONObject(0).getString("key"));
        match.getJSONObject(0).put("binding","0".repeat(64));assertEquals(0,Api.matchingApiko(vault).length());
        assertThrows(Exception.class,()->Wire.vault(new byte[32],v.getString("name"),v.getString("body")));
    }
    @Test public void capsContextAndReportsProviderUsage()throws Exception{
        Api.Config cfg=new Api.Config(Api.APIKO,"gpt-6.2-sol",Api.RESPONSES,"medium","fake");
        JSONArray messages=new JSONArray().put(new JSONObject().put("role","user").put("text","x".repeat(24000)))
                .put(new JSONObject().put("role","assistant").put("text","Old answer"))
                .put(new JSONObject().put("role","user").put("text","Latest question"));
        Api.Request request=Api.request(cfg,messages);
        assertEquals(1,request.included);assertEquals(3,request.total);assertFalse(request.body.getBoolean("store"));
        assertEquals(2048,request.body.getInt("max_output_tokens"));
        assertFalse(request.body.toString().contains("fake"));
        JSONObject response=new JSONObject("{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"Hello\"}]}],\"usage\":{\"input_tokens\":10,\"output_tokens\":4,\"input_tokens_details\":{\"cached_tokens\":2},\"output_tokens_details\":{\"reasoning_tokens\":1}}}");
        Api.Result result=Api.parse(Api.RESPONSES,response);assertEquals("Hello",result.text);assertEquals(10,result.input);assertEquals(2,result.cached);assertEquals(1,result.reasoning);
        assertThrows(Exception.class,()->new Api.Config("http://api.apiko.app/v1","gpt-6.2-sol",Api.RESPONSES,"low","fake"));
        assertThrows(Exception.class,()->new Api.Config("https://api.apiko.app@evil.test/v1","gpt-6.2-sol",Api.RESPONSES,"low","fake"));
    }
    @Test public void queuePreservesEncryptedRecordsAndConflicts()throws Exception{
        JSONObject f=fixture();byte[] key=Wire.unhex(f.getString("key"));
        File folder=Files.createTempDirectory("denar-test").toFile();
        Outbox outbox=new Outbox(folder,new Outbox.Disk(){
            public void write(File file,byte[] data)throws Exception{Files.write(file.toPath(),data);}
            public byte[] read(File file,int max)throws Exception{return Files.readAllBytes(file.toPath());}
        });
        Wire.Record chat=Wire.sealChat(key,f.getJSONObject("chat")),meta=Wire.sealMeta(key,f.getJSONObject("meta"));
        outbox.add(chat,4000);outbox.add(chat,4000);outbox.add(meta,4000);
        assertEquals(2,outbox.list(key).size());
        JSONArray chats=new JSONArray(),metas=new JSONArray();outbox.overlay(key,chats,metas);
        assertEquals(1,chats.length());assertEquals(1,metas.length());
        assertEquals(1,Catalog.read(key,chats,metas).recent(false,null).size());
        assertEquals(chat.body,outbox.localBody(chat.name,key));
        for(File file:folder.listFiles())assertFalse(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8).contains("Mobile / café"));
        assertThrows(Exception.class,()->outbox.list(new byte[32]));
    }
}
