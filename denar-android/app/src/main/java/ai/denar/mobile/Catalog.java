package ai.denar.mobile;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class Catalog {
    static final class Entry {
        final JSONObject file;
        final String name, title, project;
        final long time, created;
        final boolean approximate;
        Entry(JSONObject file, String name, String title, String project, long time, long created, boolean approximate) {
            this.file = file; this.name = name; this.title = title; this.project = project; this.time = time; this.created=created; this.approximate=approximate;
        }
    }
    final List<Entry> chats = new ArrayList<>();
    final Map<String, String> projects = new HashMap<>();

    static Catalog read(byte[] key, JSONArray chatFiles, JSONArray metaFiles) throws Exception {
        Catalog result = new Catalog();
        Map<String, JSONObject> details = new HashMap<>();
        Map<String, Long> cloudTimes = new HashMap<>();
        for (int i = 0; i < chatFiles.length(); i++) {
            JSONObject file = chatFiles.getJSONObject(i);
            cloudTimes.put(file.getString("name"), Wire.cloudTime(file));
        }
        for (int i = 0; i < metaFiles.length(); i++) {
            JSONObject meta = Wire.meta(key, metaFiles.getJSONObject(i));
            if ("project".equals(meta.getString("kind"))) result.projects.putIfAbsent(meta.getString("id"), meta.getString("name"));
            else {
                String version = meta.getString("version");
                Long cloudTime = cloudTimes.get(version);
                if (cloudTime == null || meta.getLong("lastActivityAt") > cloudTime) continue;
                JSONObject prior = details.get(version);
                if (prior == null || meta.getLong("lastActivityAt") < prior.getLong("lastActivityAt")) details.put(version, meta);
            }
        }
        for (int i = 0; i < chatFiles.length(); i++) {
            JSONObject file = chatFiles.getJSONObject(i);
            String name = file.getString("name"), title = Wire.title(key, name, file.getString("description"));
            JSONObject detail = details.get(name);
            long activity = detail == null ? Wire.cloudTime(file) : detail.getLong("lastActivityAt");
            String project = detail == null || detail.isNull("projectId") ? null : detail.getString("projectId");
            result.chats.add(new Entry(file, name, title, project, activity, detail == null ? activity : detail.getLong("createdAt"), detail == null));
        }
        result.chats.sort(Comparator.comparingLong((Entry entry) -> entry.time).reversed().thenComparing(e -> e.name));
        return result;
    }
    List<Entry> recent(boolean history, String project) {
        List<Entry> result = new ArrayList<>();
        Set<String> origins = new HashSet<>();
        for (Entry entry : chats) {
            String origin = entry.name.substring(Wire.CHAT.length(), Wire.CHAT.length() + 64);
            if (!history && !origins.add(origin)) continue;
            if (project != null && !project.equals(entry.project)) continue;
            result.add(entry);
        }
        return result;
    }
}
