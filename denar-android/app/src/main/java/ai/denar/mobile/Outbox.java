package ai.denar.mobile;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** An append-only, account-isolated queue; reads cached ciphertext and never deletes cloud data. */
final class Outbox {
    private final File folder;
    interface Disk {
        void write(File file, byte[] bytes) throws Exception;
        byte[] read(File file, int limit) throws Exception;
    }
    private final Disk disk;
    Outbox(File folder, Disk disk) { this.folder = folder; this.disk = disk; }
    static final class Pending {
        final File path;
        final Wire.Record record;
        final long time;
        Pending(File path, Wire.Record record, long time) { this.path = path; this.record = record; this.time = time; }
    }
    void add(Wire.Record record, long time) throws Exception {
        if (!Wire.chatName(record.name) && !Wire.metaName(record.name)) throw new IllegalArgumentException("Invalid record");
        File path = new File(folder, "pending-" + record.name);
        if (path.exists()) return; // identical HMAC identity, even if the nonce differs
        File[] files = folder.listFiles((d,n) -> n.startsWith("pending-"));
        long total = 0;
        if (files != null) { for (File file : files) total += file.length(); if (files.length >= 500) throw new IllegalStateException("Sync queue full"); }
        JSONObject json = new JSONObject().put("time", time).put("body", record.body).put("description", record.description);
        byte[] data = Wire.utf8(json.toString());
        if (total + data.length > 64L*1024*1024) throw new IllegalStateException("Sync queue full");
        disk.write(path, data);
    }
    List<Pending> list(byte[] key) throws Exception {
        File[] files = folder.listFiles((d,n) -> n.startsWith("pending-") && (Wire.chatName(n.substring(8)) || Wire.metaName(n.substring(8))));
        if (files == null || files.length > 500) throw new IllegalStateException("Queue unavailable");
        List<Pending> result = new ArrayList<>();
        for (File file : files) {
            String name = file.getName().substring(8);
            JSONObject json = new JSONObject(new String(disk.read(file, 4 * 1024 * 1024), StandardCharsets.UTF_8));
            Wire.Record record = new Wire.Record(name, json.getString("body"), json.getString("description"));
            long time = json.getLong("time");
            if (Wire.chatName(name)) Wire.chat(key, name, record.body, record.description);
            else Wire.meta(key, record.localFile(time));
            result.add(new Pending(file, record, time));
        }
        result.sort(java.util.Comparator.comparing((Pending p) -> Wire.metaName(p.record.name)).thenComparingLong(p -> p.time));
        return result;
    }
    void overlay(byte[] key, JSONArray chats, JSONArray metas) throws Exception {
        Map<String,Boolean> existing = new HashMap<>();
        for (JSONArray records : Arrays.asList(chats, metas))
            for (int i=0;i<records.length();i++) existing.put(records.getJSONObject(i).getString("name"), true);
        for (Pending p : list(key)) if (!existing.containsKey(p.record.name))
            (Wire.chatName(p.record.name) ? chats : metas).put(p.record.localFile(p.time));
    }
    String localBody(String name, byte[] key) throws Exception {
        for (Pending p : list(key)) if (p.record.name.equals(name)) return p.record.body;
        throw new IllegalStateException("Local record unavailable");
    }
    List<Pending> flush(byte[] key, Drive drive, JSONArray chats, JSONArray metas) throws Exception {
        Map<String,JSONObject> existing = new HashMap<>();
        for (JSONArray records : Arrays.asList(chats, metas))
            for (int i=0;i<records.length();i++) existing.put(records.getJSONObject(i).getString("name"), records.getJSONObject(i));
        List<Pending> verified = new ArrayList<>();
        for (Pending p : list(key)) {
            if (verified.size() >= 25) break;
            JSONObject remote = existing.get(p.record.name);
            byte[] body = null;
            if (remote == null) {
                remote = drive.upload(p.record);
                (Wire.chatName(p.record.name) ? chats : metas).put(remote);
                if(Wire.chatName(p.record.name))body=Wire.utf8(p.record.body);
            } else if (Wire.chatName(p.record.name)) {
                body=drive.download(remote);
                Wire.chat(key, p.record.name, new String(body, StandardCharsets.UTF_8), remote.getString("description"));
            } else Wire.meta(key, remote);
            if (body!=null) cache(new File(folder,p.record.name),body);
            existing.put(p.record.name, remote);
            verified.add(p);
        }
        return verified;
    }
    void retire(List<Pending> verified) throws Exception {
        for (Pending p : verified)
            if (p.path.exists() && !p.path.delete()) throw new IllegalStateException("Queue retirement failed");
    }
    void cache(File path, byte[] raw) throws Exception {
        long total=0;
        File[] files=folder.listFiles((f,n)->Wire.chatName(n));
        if(files!=null)for(File f:files)total+=f.length();
        if(total-path.length()+raw.length<=64L*1024*1024)disk.write(path,raw);
    }
}
