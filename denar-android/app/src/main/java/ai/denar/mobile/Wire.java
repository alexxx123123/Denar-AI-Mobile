package ai.denar.mobile;

import org.bouncycastle.crypto.generators.SCrypt;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class Wire {
    static final String CHAT = "denar-autochat-v2-";
    static final String META = "denar-sync-meta-v1-";
    static final int CHAT_LIMIT = 3 * 1024 * 1024;
    static final String UUID = "[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}";

    static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    static byte[] unhex(String s) {
        if (s.length() % 2 != 0 || !s.matches("[a-f0-9]+")) throw new IllegalArgumentException("Invalid hex");
        byte[] bytes = new byte[s.length() / 2];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return bytes;
    }
    static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) s.append(String.format(Locale.ROOT, "%02x", value & 255));
        return s.toString();
    }
    static byte[] hash(String type, byte[] bytes) throws Exception {
        return MessageDigest.getInstance(type).digest(bytes);
    }
    static byte[] derive(String email, String passphrase) throws Exception {
        if (passphrase.length() < 12 || passphrase.length() > 256 || !email.contains("@"))
            throw new IllegalArgumentException("Invalid account or passphrase");
        byte[] secret = utf8(passphrase);
        try {
            return SCrypt.generate(secret, hash("SHA-256", utf8("denar-chat-sync-v1:" + email.toLowerCase(Locale.ROOT))), 32768, 8, 1, 32);
        } finally { Arrays.fill(secret, (byte) 0); }
    }
    static String digest(byte[] key, String domain, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return hex(mac.doFinal(utf8(domain + "\0" + data)));
    }
    static boolean chatName(String name) { return name.matches(CHAT + "[a-f0-9]{64}-[a-f0-9]{64}\\.json"); }
    static boolean metaName(String name) { return name.matches(META + "[a-f0-9]{64}\\.json"); }
    static void keys(JSONObject obj, String... fields) throws Exception {
        Set<String> expected = new HashSet<>(Arrays.asList(fields));
        Iterator<String> it = obj.keys();
        while (it.hasNext()) if (!expected.remove(it.next())) throw new IllegalArgumentException("Unknown record field");
        if (!expected.isEmpty()) throw new IllegalArgumentException("Missing record field");
    }
    static String open(byte[] key, String aad, String sealed, int limit) throws Exception {
        if (utf8(sealed).length > limit) throw new IllegalArgumentException("Record too large");
        JSONObject e = new JSONObject(sealed);
        keys(e, "nonce", "tag", "ciphertext");
        byte[] nonce = unhex(e.getString("nonce")), tag = unhex(e.getString("tag"));
        if (nonce.length != 12 || tag.length != 16) throw new IllegalArgumentException("Bad envelope");
        byte[] ct = Base64.getDecoder().decode(e.getString("ciphertext"));
        byte[] joined = Arrays.copyOf(ct, ct.length + tag.length);
        System.arraycopy(tag, 0, joined, ct.length, tag.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(utf8(aad));
        return new String(cipher.doFinal(joined), StandardCharsets.UTF_8);
    }
    static String title(byte[] key, String name, String description) throws Exception {
        if (!chatName(name)) throw new IllegalArgumentException("Bad chat name");
        String title = open(key, name + ":title", description, 4000);
        if (title.isEmpty() || title.length() > 255) throw new IllegalArgumentException("Bad title");
        return title;
    }
    static JSONObject chat(byte[] key, String name, String body, String description) throws Exception {
        String text = open(key, name, body, CHAT_LIMIT);
        JSONObject obj = new JSONObject(text);
        keys(obj, "origin", "title", "messages");
        String origin = obj.getString("origin");
        String expected = CHAT + digest(key, "origin", origin) + "-" + digest(key, "version", text) + ".json";
        if (!origin.matches(UUID) || !name.equals(expected) || !obj.getString("title").equals(title(key, name, description)))
            throw new IllegalArgumentException("Conversation identity mismatch");
        JSONArray messages = obj.getJSONArray("messages");
        if (messages.length() < 1 || messages.length() > 5000) throw new IllegalArgumentException("Bad message count");
        for (int i = 0; i < messages.length(); i++) {
            JSONObject m = messages.getJSONObject(i);
            keys(m, "role", "text");
            String role = m.getString("role"), value = m.getString("text");
            if ((!role.equals("user") && !role.equals("assistant")) || value.isEmpty() || value.length() > 1000000)
                throw new IllegalArgumentException("Bad message");
        }
        return obj;
    }
    static JSONObject meta(byte[] key, JSONObject file) throws Exception {
        String name = file.getString("name"), body = file.getString("description");
        if (!metaName(name)) throw new IllegalArgumentException("Bad metadata name");
        verifyBody(file, utf8(body), 4000);
        String plaintext = open(key, name, body, 4000);
        if (!name.equals(META + digest(key, "sync-meta-v1", plaintext) + ".json"))
            throw new IllegalArgumentException("Metadata identity mismatch");
        JSONObject obj = new JSONObject(plaintext);
        if ("project".equals(obj.getString("kind"))) {
            keys(obj, "kind", "id", "name");
            if (!obj.getString("id").matches(UUID) || obj.getString("name").isEmpty() || obj.getString("name").length() > 64)
                throw new IllegalArgumentException("Bad project");
        } else if ("topic".equals(obj.getString("kind"))) {
            keys(obj, "kind", "origin", "version", "createdAt", "lastActivityAt", "projectId");
            long created = obj.getLong("createdAt"), activity = obj.getLong("lastActivityAt");
            String origin = obj.getString("origin"), version = obj.getString("version");
            if (!origin.matches(UUID) || !chatName(version) || !version.startsWith(CHAT + digest(key, "origin", origin) + "-")
                    || created < 0 || activity < created || activity > 8640000000000000L
                    || (!obj.isNull("projectId") && !obj.getString("projectId").matches(UUID)))
                throw new IllegalArgumentException("Bad topic metadata");
        } else throw new IllegalArgumentException("Unknown metadata");
        return obj;
    }
    static void verifyBody(JSONObject file, byte[] bytes, int limit) throws Exception {
        if (bytes.length > limit || bytes.length != file.getLong("size")
                || !hex(hash("MD5", bytes)).equalsIgnoreCase(file.getString("md5Checksum")))
            throw new IllegalArgumentException("Cloud checksum mismatch");
    }
    static long cloudTime(JSONObject file) throws Exception {
        long time = Instant.parse(file.getString("createdTime")).toEpochMilli();
        if (time < 0) throw new IllegalArgumentException("Invalid cloud timestamp");
        return time;
    }
}
