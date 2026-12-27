package ai.denar.mobile;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

final class Drive {
    static final String SCOPE = "https://www.googleapis.com/auth/drive.appdata";
    private final String token;
    Drive(String token) { this.token = token; }
    private byte[] get(String path, int limit) throws Exception { return request("https://www.googleapis.com/drive/v3/" + path, null, null, limit); }
    private byte[] request(String url, byte[] body, String contentType, int limit) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("Authorization", "Bearer " + token);
        try {
            if (body != null) {
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", contentType);
                conn.setFixedLengthStreamingMode(body.length);
                try (java.io.OutputStream out = conn.getOutputStream()) { out.write(body); }
            }
            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) throw new IllegalStateException("Google Drive HTTP " + status);
            if (conn.getContentLengthLong() > limit) throw new IllegalStateException("Response too large");
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (out.size() + n > limit) throw new IllegalStateException("Response too large");
                    out.write(buffer, 0, n);
                }
                return out.toByteArray();
            }
        } finally { conn.disconnect(); }
    }
    private static String enc(String value) throws Exception { return URLEncoder.encode(value, "UTF-8"); }
    String email() throws Exception {
        return new JSONObject(new String(get("about?fields=user%28emailAddress%29", 32768), StandardCharsets.UTF_8))
                .getJSONObject("user").getString("emailAddress");
    }
    JSONArray files(String prefix) throws Exception {
        String query = "files?spaces=appDataFolder&q=" + enc("name contains '" + prefix + "' and trashed = false")
                + "&fields=" + enc("nextPageToken,files(id,name,createdTime,size,md5Checksum,description)")
                + "&orderBy=createdTime%20desc&pageSize=100";
        JSONArray result = new JSONArray();
        Set<String> names = new HashSet<>(), pages = new HashSet<>();
        String page = "";
        for (int i = 0; i < 50; i++) {
            JSONObject response = new JSONObject(new String(get(query + (page.isEmpty() ? "" : "&pageToken=" + enc(page)), 1024 * 1024), StandardCharsets.UTF_8));
            JSONArray found = response.getJSONArray("files");
            for (int n = 0; n < found.length(); n++) {
                JSONObject f = found.getJSONObject(n);
                String name = f.getString("name");
                if (!name.startsWith(prefix)) throw new IllegalStateException("Unexpected cloud record");
                if (names.add(name)) result.put(f);
            }
            page = response.optString("nextPageToken", "");
            if (page.isEmpty()) return result;
            if (!pages.add(page)) break;
        }
        throw new IllegalStateException("Cloud list too large or incomplete");
    }
    JSONObject upload(Wire.Record record) throws Exception {
        String boundary = "denar_" + java.util.UUID.randomUUID();
        JSONObject meta = new JSONObject().put("name", record.name).put("description", record.description)
                .put("parents", new JSONArray().put("appDataFolder")).put("mimeType", "application/json");
        byte[] bytes = Wire.utf8("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" +
                meta + "\r\n--" + boundary + "\r\nContent-Type: application/json\r\n\r\n" + record.body + "\r\n--" + boundary + "--\r\n");
        JSONObject file = new JSONObject(new String(request("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,createdTime,size,md5Checksum,description",
                bytes, "multipart/related; boundary=" + boundary, 32768), StandardCharsets.UTF_8));
        if (!record.name.equals(file.getString("name")) || !record.description.equals(file.getString("description"))) throw new IllegalStateException("Upload identity mismatch");
        Wire.verifyBody(file, Wire.utf8(record.body), Wire.CHAT_LIMIT);
        return file;
    }
    byte[] download(JSONObject file) throws Exception {
        String id = file.getString("id");
        if (!id.matches("[A-Za-z0-9_-]+") || file.getLong("size") > Wire.CHAT_LIMIT)
            throw new IllegalArgumentException("Invalid cloud conversation");
        byte[] data = get("files/" + id + "?alt=media", Wire.CHAT_LIMIT);
        Wire.verifyBody(file, data, Wire.CHAT_LIMIT);
        return data;
    }
}
