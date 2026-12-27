package ai.denar.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.AtomicFile;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private TextView status;
    private EditText passphrase;
    private byte[] key;
    private String email, token, project;
    private Catalog catalog;
    private boolean busy, history, showingChat;
    private int generation, limit = 50;
    private static final int AUTH = 41;
    private static final int BG = Color.rgb(16, 24, 25), FG = Color.rgb(232, 242, 239), TEAL = Color.rgb(81, 212, 196);
    private final Runnable autoRefresh = new Runnable() {
        @Override public void run() {
            if (!busy && key != null && token != null && !showingChat) refresh(false);
            handler.postDelayed(this, 120000);
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        email = getPreferences(MODE_PRIVATE).getString("cached_account", null);
        showWelcome();
    }
    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(autoRefresh);
        handler.postDelayed(autoRefresh, 120000);
    }
    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(autoRefresh);
    }
    @Override protected void onDestroy() {
        generation++;
        handler.removeCallbacks(autoRefresh);
        if (key != null) Arrays.fill(key, (byte) 0);
        worker.shutdownNow();
        super.onDestroy();
    }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private void layout(String title) {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        scroll.addView(root, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            scroll.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        setContentView(scroll);
        text(title, 29, TEAL);
        status = text("", 14, FG);
    }
    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size); view.setTextColor(color);
        view.setPadding(0, dp(8), 0, dp(8));
        root.addView(view);
        return view;
    }
    private Button button(String title, Runnable action) {
        Button b = new Button(this);
        b.setText(title); b.setAllCaps(false);
        b.setOnClickListener(v -> { if (!busy) action.run(); });
        root.addView(b);
        return b;
    }
    private void lock() {
        generation++;
        if (key != null) Arrays.fill(key, (byte) 0);
        key = null; catalog = null; project = null; showingChat = false; busy = false;
        showWelcome();
    }
    private void showWelcome() {
        showingChat = false;
        layout("Denar AI");
        text("Android sync preview", 17, FG);
        text("Read your encrypted conversations and projects. This preview does not write or delete cloud data.", 15, FG);
        button("Source and licence", () -> startActivity(new Intent(Intent.ACTION_VIEW,
                android.net.Uri.parse("https://github.com/alexxx123123/Denar-AI-Mobile/tree/denar-dev/denar-android"))));
        if (email != null) text(email + (token == null ? " · cached account" : " · connected"), 15, FG);
        button(token == null ? "Continue with Google" : "Reconnect Google", this::connect);
        if (email != null) {
            passphrase = new EditText(this);
            passphrase.setHint("Existing sync passphrase");
            passphrase.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            passphrase.setSaveEnabled(false);
            root.addView(passphrase);
            button(token == null ? "Unlock cached chats" : "Unlock and sync", this::unlock);
            button("Disconnect account on this device", () -> {
                token = null; email = null;
                getPreferences(MODE_PRIVATE).edit().remove("cached_account").apply();
                lock();
            });
        }
    }
    private void connect() {
        setBusy(true, "Connecting to Google…");
        AuthorizationRequest request = AuthorizationRequest.builder()
                .setRequestedScopes(Collections.singletonList(new Scope(Drive.SCOPE))).build();
        Identity.getAuthorizationClient(this).authorize(request)
                .addOnSuccessListener(result -> {
                    if (result.hasResolution()) {
                        try { startIntentSenderForResult(result.getPendingIntent().getIntentSender(), AUTH, null, 0, 0, 0); }
                        catch (Exception e) { failed("Cannot open Google account selection."); }
                    } else authorized(result);
                })
                .addOnFailureListener(e -> failed("Google authorization failed. Check that this APK's signing fingerprint is registered."));
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != AUTH) return;
        if (result != RESULT_OK || data == null) { failed("Google sign-in cancelled."); return; }
        try { authorized(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data)); }
        catch (Exception e) { failed("Google authorization failed."); }
    }
    private void authorized(AuthorizationResult result) {
        String access = result.getAccessToken();
        if (access == null || !result.getGrantedScopes().contains(Drive.SCOPE)) {
            failed("Google Drive permission was not granted."); return;
        }
        int request = generation;
        worker.execute(() -> {
            try {
                String account = new Drive(access).email();
                if (!account.contains("@")) throw new IllegalStateException("No account");
                runOnUiThread(() -> {
                    if (request != generation || isDestroyed()) return;
                    if (key != null) Arrays.fill(key, (byte) 0);
                    key = null; catalog = null; project = null;
                    email = account; token = access; busy = false;
                    getPreferences(MODE_PRIVATE).edit().putString("cached_account", account).apply();
                    showWelcome();
                    status.setText("Google connected. Enter your existing Denar sync passphrase.");
                });
            } catch (Exception e) { onFailure(request, "Could not verify the Google account."); }
        });
    }
    private File cacheFolder(String account) throws Exception {
        File dir = new File(getNoBackupFilesDir(), "sync-" + Wire.hex(Wire.hash("SHA-256", Wire.utf8(account.toLowerCase(Locale.ROOT)))));
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Cache unavailable");
        return dir;
    }
    private static void write(File file, byte[] bytes) throws Exception {
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream out = atomic.startWrite();
        try { out.write(bytes); atomic.finishWrite(out); }
        catch (Exception e) { atomic.failWrite(out); throw e; }
    }
    private static byte[] read(File file, int max) throws Exception {
        if (!file.exists() || file.length() > max) throw new IllegalStateException("No verified cached data");
        byte[] data = new AtomicFile(file).readFully();
        if (data.length > max) throw new IllegalStateException("Cache too large");
        return data;
    }
    private void unlock() {
        String pass = passphrase.getText().toString();
        passphrase.setText("");
        if (pass.length() < 12 || pass.length() > 256) { status.setText("Use your original 12–256 character sync passphrase."); return; }
        final String account = email, access = token;
        final int request = generation;
        setBusy(true, "Unlocking and verifying encrypted records…");
        worker.execute(() -> {
            byte[] derived = null;
            try {
                derived = Wire.derive(account, pass);
                Catalog loaded = load(account, access, derived);
                byte[] verified = derived;
                derived = null;
                runOnUiThread(() -> {
                    if (request != generation || isDestroyed()) { Arrays.fill(verified, (byte) 0); return; }
                    key = verified; catalog = loaded; busy = false;
                    showList(access == null ? "Offline cache" : "Verified cloud catalogue");
                });
            } catch (Exception e) { onFailure(request, "Unable to unlock. Check your passphrase, Google account and connection."); }
            finally { if (derived != null) Arrays.fill(derived, (byte) 0); }
        });
    }
    private Catalog load(String account, String access, byte[] secret) throws Exception {
        File index = new File(cacheFolder(account), "catalog.json");
        if (access != null) {
            Drive drive = new Drive(access);
            if (!account.equalsIgnoreCase(drive.email())) throw new IllegalStateException("Google account changed");
            JSONArray chats = drive.files(Wire.CHAT), metadata = drive.files(Wire.META);
            Catalog verified = Catalog.read(secret, chats, metadata);
            byte[] encoded = Wire.utf8(new JSONObject().put("chats", chats).put("meta", metadata).toString());
            if (encoded.length <= 40 * 1024 * 1024) write(index, encoded);
            return verified;
        }
        JSONObject cached = new JSONObject(new String(read(index, 40 * 1024 * 1024), StandardCharsets.UTF_8));
        return Catalog.read(secret, cached.getJSONArray("chats"), cached.getJSONArray("meta"));
    }
    private void refresh(boolean manual) {
        if (token == null) { if (manual) status.setText("Reconnect Google to refresh online."); return; }
        byte[] secret = key.clone();
        String account = email, access = token;
        int request = generation;
        setBusy(true, "Checking for changes…");
        worker.execute(() -> {
            try {
                Catalog next = load(account, access, secret);
                runOnUiThread(() -> {
                    if (request != generation || isDestroyed()) return;
                    catalog = next; busy = false; showList("Up to date");
                });
            } catch (Exception e) { onFailure(request, "Refresh unavailable. Cached conversations are still available; reconnect Google to retry."); }
            finally { Arrays.fill(secret, (byte) 0); }
        });
    }
    private void showList(String hint) {
        showingChat = false; layout("Denar AI");
        status.setText(email + "\n" + hint);
        LinearLayout controls = new LinearLayout(this);
        Button sync = new Button(this); sync.setText("Sync"); sync.setAllCaps(false);
        sync.setOnClickListener(v -> { if (!busy) refresh(true); });
        Button lock = new Button(this); lock.setText("Lock"); lock.setAllCaps(false); lock.setOnClickListener(v -> lock());
        controls.addView(sync, new LinearLayout.LayoutParams(0, -2, 1));
        controls.addView(lock, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(controls);
        String label = project == null ? "All chats" : catalog.projects.getOrDefault(project, "Project");
        button("Projects · " + label, () -> {
            java.util.ArrayList<String> ids = new java.util.ArrayList<>();
            java.util.ArrayList<String> names = new java.util.ArrayList<>();
            ids.add(null); names.add("All chats");
            catalog.projects.entrySet().stream().sorted(Map.Entry.comparingByValue()).forEach(entry -> {
                ids.add(entry.getKey()); names.add(entry.getValue());
            });
            new AlertDialog.Builder(this).setTitle("Projects").setItems(names.toArray(new String[0]), (d, n) -> {
                project = ids.get(n); limit = 50; showList("Projects");
            }).show();
        });
        button(history ? "Show latest chats only" : "Show older versions too", () -> { history = !history; limit = 50; showList("Verified versions"); });
        java.util.List<Catalog.Entry> entries = catalog.recent(history, project);
        text(entries.size() + " conversations / versions", 14, FG);
        for (int i = 0; i < Math.min(entries.size(), limit); i++) {
            Catalog.Entry entry = entries.get(i);
            String date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(entry.time));
            Button row = button(entry.title + "\n" + date, () -> open(entry));
            row.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        }
        if (entries.size() > limit) button("Show more", () -> { limit += 50; showList(hint); });
        if (entries.isEmpty()) text("No conversation in this view. Check that desktop sync has completed.", 15, FG);
    }
    private void open(Catalog.Entry entry) {
        setBusy(true, "Verifying conversation…");
        final byte[] secret = key.clone();
        final String account = email, access = token;
        final int request = generation;
        worker.execute(() -> {
            try {
                File file = new File(cacheFolder(account), entry.name);
                byte[] body;
                if (file.exists()) {
                    try {
                        body = read(file, Wire.CHAT_LIMIT);
                        Wire.verifyBody(entry.file, body, Wire.CHAT_LIMIT);
                    } catch (Exception badCache) {
                        if (access == null) throw badCache;
                        body = new Drive(access).download(entry.file);
                        write(file, body);
                    }
                } else {
                    if (access == null) throw new IllegalStateException("Not cached");
                    body = new Drive(access).download(entry.file);
                }
                JSONObject verified = Wire.chat(secret, entry.name, new String(body, StandardCharsets.UTF_8), entry.file.getString("description"));
                if (!file.exists()) {
                    File[] files = file.getParentFile().listFiles();
                    if (files != null) {
                        long total = 0;
                        for (File stored : files) if (Wire.chatName(stored.getName())) total += stored.length();
                        if (total + body.length <= 64L * 1024 * 1024) write(file, body);
                    }
                }
                runOnUiThread(() -> {
                    if (request != generation || isDestroyed()) return;
                    busy = false;
                    try { showChat(entry, verified.getJSONArray("messages")); }
                    catch (Exception e) { showList("Conversation could not be displayed."); }
                });
            } catch (Exception e) { onFailure(request, "Conversation could not be verified or is not cached. Reconnect and retry."); }
            finally { Arrays.fill(secret, (byte) 0); }
        });
    }
    private void showChat(Catalog.Entry entry, JSONArray messages) throws Exception {
        showingChat = true;
        layout(entry.title);
        button("Back to chats", () -> showList("Verified conversations"));
        status.setText("Read-only · encrypted sync");
        for (int i = 0; i < messages.length(); i++) {
            JSONObject item = messages.getJSONObject(i);
            text("user".equals(item.getString("role")) ? "You" : "Denar", 14, TEAL);
            TextView message = text(item.getString("text"), 16, FG);
            message.setTextIsSelectable(true);
        }
    }
    @Override public void onBackPressed() {
        if (showingChat && !busy) showList("Verified conversations");
        else if (key != null && !busy) lock();
        else super.onBackPressed();
    }
    private void setBusy(boolean value, String message) {
        busy = value; status.setText(message);
    }
    private void failed(String message) { busy = false; status.setText(message); }
    private void onFailure(int request, String message) {
        runOnUiThread(() -> { if (request == generation && !isDestroyed()) failed(message); });
    }
}
