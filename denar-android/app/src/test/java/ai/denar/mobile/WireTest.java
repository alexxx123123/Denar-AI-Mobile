package ai.denar.mobile;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class WireTest {
    private JSONObject fixture() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/desktop-wire.json")) {
            return new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
    @Test public void readsDesktopRecordsAndProjects() throws Exception {
        JSONObject f = fixture(), file = f.getJSONObject("chat");
        byte[] key = Wire.derive(f.getString("email"), f.getString("passphrase"));
        assertEquals(f.getString("key"), Wire.hex(key));
        String body = f.getString("body");
        Wire.verifyBody(file, Wire.utf8(body), Wire.CHAT_LIMIT);
        JSONObject data = Wire.chat(key, file.getString("name"), body, file.getString("description"));
        assertEquals(f.getJSONObject("payload").getString("title"), data.getString("title"));
        assertEquals("Hello / café Македонски", data.getJSONArray("messages").getJSONObject(0).getString("text"));
        Catalog catalog = Catalog.read(key, new JSONArray().put(file), f.getJSONArray("metadata"));
        assertEquals(1, catalog.recent(false, "22222222-2222-4222-8222-222222222222").size());
        assertEquals(2000, catalog.chats.get(0).time);
        assertEquals("Private project", catalog.projects.get("22222222-2222-4222-8222-222222222222"));
    }
    @Test public void rejectsWrongKeyAndTampering() throws Exception {
        JSONObject f = fixture(), file = f.getJSONObject("chat");
        byte[] key = Wire.derive(f.getString("email"), f.getString("passphrase"));
        assertThrows(Exception.class, () -> Wire.chat(new byte[32], file.getString("name"), f.getString("body"), file.getString("description")));
        JSONObject damaged = new JSONObject(f.getString("body")).put("tag", "00000000000000000000000000000000");
        assertThrows(Exception.class, () -> Wire.chat(key, file.getString("name"), damaged.toString(), file.getString("description")));
        assertThrows(Exception.class, () -> Wire.verifyBody(file, Wire.utf8("wrong"), Wire.CHAT_LIMIT));
    }
}
