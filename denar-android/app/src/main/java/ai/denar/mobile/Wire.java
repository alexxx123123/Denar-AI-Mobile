package ai.denar.mobile;

import org.bouncycastle.crypto.generators.SCrypt;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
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
    static final String VAULT = "denar-api-vault-v1-";
    static final String VAULT_DESCRIPTION = "Denar encrypted API key backup";
    static final int VAULT_LIMIT = 1024 * 1024;

    // Match JSON.stringify (including unpaired-surrogate escaping) rather than
    // relying on JSONObject key iteration order or its slash escaping.
    static String quote(String value) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 32 || (Character.isHighSurrogate(c) && (i + 1 == value.length() || !Character.isLowSurrogate(value.charAt(i+1))))
                            || (Character.isLowSurrogate(c) && (i == 0 || !Character.isHighSurrogate(value.charAt(i-1)))))
                        b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.append('"').toString();
    }
    static String serializeChat(JSONObject obj) throws Exception {
        keys(obj, "origin", "title", "messages");
        String origin = obj.getString("origin"), title = obj.getString("title");
        JSONArray messages = obj.getJSONArray("messages");
        if (!origin.matches(UUID) || title.isEmpty() || title.length() > 255 || messages.length() < 1 || messages.length() > 5000)
            throw new IllegalArgumentException("Bad conversation");
        StringBuilder text = new StringBuilder("{\"origin\":").append(quote(origin)).append(",\"title\":").append(quote(title)).append(",\"messages\":[");
        for (int i = 0; i < messages.length(); i++) {
            JSONObject m = messages.getJSONObject(i);
            keys(m, "role", "text");
            String role = m.getString("role"), value = m.getString("text");
            if ((!role.equals("user") && !role.equals("assistant")) || value.isEmpty() || value.length() > 1000000) throw new IllegalArgumentException("Bad message");
            if (i > 0) text.append(',');
            text.append("{\"role\":").append(quote(role)).append(",\"text\":").append(quote(value)).append('}');
        }
        text.append("]}");
        if (utf8(text.toString()).length > 2 * 1024 * 1024) throw new IllegalArgumentException("Conversation too large");
        return text.toString();
    }
    static String serializeMeta(JSONObject obj) throws Exception {
        if ("project".equals(obj.getString("kind"))) {
            keys(obj, "kind", "id", "name");
            return "{\"kind\":\"project\",\"id\":" + quote(obj.getString("id")) + ",\"name\":" + quote(obj.getString("name")) + "}";
        }
        keys(obj, "kind", "origin", "version", "createdAt", "lastActivityAt", "projectId");
        return "{\"kind\":\"topic\",\"origin\":" + quote(obj.getString("origin")) + ",\"version\":" + quote(obj.getString("version")) +
                ",\"createdAt\":" + obj.getLong("createdAt") + ",\"lastActivityAt\":" + obj.getLong("lastActivityAt") +
                ",\"projectId\":" + (obj.isNull("projectId") ? "null" : quote(obj.getString("projectId"))) + "}";
    }
    static String seal(byte[] key, String aad, String text, int limit) throws Exception {
        byte[] nonce = new byte[12];
        new SecureRandom().nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(utf8(aad));
        byte[] joined = cipher.doFinal(utf8(text));
        String envelope = new JSONObject().put("nonce", hex(nonce))
                .put("tag", hex(Arrays.copyOfRange(joined, joined.length-16, joined.length)))
                .put("ciphertext", Base64.getEncoder().encodeToString(Arrays.copyOf(joined, joined.length-16))).toString();
        if (utf8(envelope).length > limit) throw new IllegalArgumentException("Record too large");
        return envelope;
    }
    static final class Record {
        final String name, body, description;
        Record(String name, String body, String description) { this.name = name; this.body = body; this.description = description; }
        JSONObject localFile(long time) throws Exception {
            return new JSONObject().put("name", name).put("id", "local").put("local", true).put("description", description)
                .put("size", utf8(body).length).put("md5Checksum", hex(hash("MD5", utf8(body))))
                .put("createdTime", Instant.ofEpochMilli(time).toString());
        }
    }
    static Record sealChat(byte[] key, JSONObject obj) throws Exception {
        String text = serializeChat(obj), name = CHAT + digest(key, "origin", obj.getString("origin")) + "-" + digest(key, "version", text) + ".json";
        Record r = new Record(name, seal(key, name, text, CHAT_LIMIT), seal(key, name + ":title", obj.getString("title"), 4000));
        chat(key, r.name, r.body, r.description);
        return r;
    }
    static Record sealMeta(byte[] key, JSONObject obj) throws Exception {
        String text = serializeMeta(obj), name = META + digest(key, "sync-meta-v1", text) + ".json";
        String body = seal(key, name, text, 4000);
        Record r = new Record(name, body, body);
        meta(key, r.localFile(System.currentTimeMillis()));
        return r;
    }
    static JSONObject vault(byte[] key, String name, String body) throws Exception {
        if (!name.matches(VAULT + "[a-f0-9]{64}\\.json")) throw new IllegalArgumentException("Bad vault name");
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        byte[] subkey = mac.doFinal(utf8("denar-api-vault-1-key"));
        try {
            String text = open(subkey, name, body, VAULT_LIMIT);
            if (!name.equals(VAULT + digest(subkey, "vault-version", text) + ".json")) throw new IllegalArgumentException("Bad vault identity");
            JSONObject obj = new JSONObject(text);
            keys(obj, "createdAt", "providers");
            JSONArray providers = obj.getJSONArray("providers");
            if (obj.getLong("createdAt") < 0 || providers.length() > 64) throw new IllegalArgumentException("Bad vault");
            Set<String> ids = new HashSet<>();
            for (int i=0; i<providers.length(); i++) {
                JSONObject p = providers.getJSONObject(i);
                keys(p, "id", "name", "binding", "keys");
                if (p.getString("id").isEmpty() || p.getString("id").length() > 256 || !ids.add(p.getString("id")) ||
                        p.getString("name").isEmpty() || p.getString("name").length() > 200 || !p.getString("binding").matches("[a-f0-9]{64}"))
                    throw new IllegalArgumentException("Bad provider");
                JSONArray keys = p.getJSONArray("keys");
                if (keys.length() < 1 || keys.length() > 32) throw new IllegalArgumentException("Bad keys");
                for (int j=0; j<keys.length(); j++) {
                    JSONObject item = keys.getJSONObject(j);
                    if (item.has("label")) { keys(item, "key", "label"); if (item.getString("label").length() > 100) throw new IllegalArgumentException("Bad label"); }
                    else keys(item, "key");
                    String value = item.getString("key");
                    if (value.trim().isEmpty() || value.length() > 4096 || value.matches("(?s).*\\p{Cntrl}.*")) throw new IllegalArgumentException("Bad credential");
                }
            }
            return obj;
        } finally { Arrays.fill(subkey, (byte)0); }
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
