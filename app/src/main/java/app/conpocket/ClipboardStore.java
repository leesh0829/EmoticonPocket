package app.conpocket;

import android.content.ClipData;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** ConPocket's own history; the Android clipboard does not expose Samsung's history. */
final class ClipboardStore {
    static final int LIMIT = 24;
    static final class Entry {
        final String key, text, file;
        final boolean pinned;
        Entry(String key, String text, String file) { this(key, text, file, false); }
        Entry(String key, String text, String file, boolean pinned) {
            this.key = key; this.text = text; this.file = file; this.pinned = pinned;
        }
        boolean isImage() { return !file.isEmpty(); }
    }
    private final SharedPreferences preferences;
    private final Context context;
    private final StickerStore images;
    ClipboardStore(Context context) {
        this.context = context.getApplicationContext();
        preferences = this.context.getSharedPreferences("clipboard_history", Context.MODE_PRIVATE);
        images = new StickerStore(context, "clipboard-images");
    }
    synchronized List<Entry> list() {
        List<Entry> entries = new ArrayList<>();
        try {
            JSONArray json = new JSONArray(preferences.getString("items", "[]"));
            for (int i = 0; i < json.length(); i++) {
                JSONObject item = json.getJSONObject(i);
                entries.add(new Entry(item.getString("key"), item.optString("text"),
                        item.optString("file"), item.optBoolean("pinned", false)));
            }
        } catch (Exception ignored) { }
        return entries;
    }
    synchronized void capture(ClipData clip) throws IOException {
        if (clip == null || clip.getItemCount() == 0) return;
        if (clip.getDescription().getExtras() != null && clip.getDescription().getExtras()
                .getBoolean("android.content.extra.IS_SENSITIVE", false)) return;
        String identity = clipIdentity(clip);
        String previousIdentity = preferences.getString("last_clip_identity", "");
        if (identity.equals(normalizeIdentity(previousIdentity))) {
            // Migrate pre-release literal identities without recapturing cleared content.
            if (!identity.equals(previousIdentity) && !save(list(), identity)) {
                throw new IOException("Could not save clipboard identity");
            }
            return;
        }
        List<Entry> entries = list();
        List<Entry> imported = new ArrayList<>();
        List<Entry> evicted = new ArrayList<>();
        boolean capacityBlocked = false;
        // Process backwards so a multi-item clip is displayed in the same order.
        for (int i = Math.min(clip.getItemCount(), LIMIT) - 1; i >= 0; i--) {
            try {
            ClipData.Item item = clip.getItemAt(i);
            String text = item.getText() == null ? "" : item.getText().toString();
            Uri uri = item.getUri();
            String mime = uri == null ? null : context.getContentResolver().getType(uri);
            boolean image = uri != null && ((mime != null && mime.startsWith("image/"))
                    || clip.getDescription().hasMimeType("image/*"));
            if (!image && (text.isEmpty() || text.length() > 20000)) continue;
            String key = image ? "image:" + uri + ":" + clip.getDescription().getTimestamp() : "text:" + text;
            Entry previous = null;
            for (Entry entry : entries) if (entry.key.equals(key)) { previous = entry; break; }
            if (previous != null) { entries.remove(previous); entries.add(0, previous); continue; }
            // Do not import images or displace a pin when all history slots are protected.
            if (entries.size() >= LIMIT && oldestUnpinned(entries) < 0) {
                capacityBlocked = true;
                continue;
            }
            Entry added = image ? new Entry(key, "", images.importUri(uri).file.getName()) : new Entry(key, text, "");
            if (image) imported.add(added);
            entries.add(0, added);
            while (entries.size() > LIMIT) {
                int index = oldestUnpinned(entries);
                if (index < 0) break;
                evicted.add(entries.remove(index));
            }
            } catch (IOException | RuntimeException ignored) {
                // Each URI has independent access/lifetime; keep all readable sibling items.
            }
        }
        // A blocked clip must remain eligible when the user later frees a protected slot.
        if (save(entries, capacityBlocked ? null : identity)) {
            for (Entry entry : evicted) discardImage(entry);
        } else {
            for (Entry entry : imported) discardImage(entry);
            throw new IOException("Could not save clipboard history");
        }
    }
    synchronized void delete(Entry entry) {
        List<Entry> entries = list();
        Entry removed = null;
        for (Entry current : entries) {
            if (current.key.equals(entry.key)) {
                if (current.pinned) return;
                removed = current;
                break;
            }
        }
        if (removed == null) return;
        entries.remove(removed);
        if (save(entries, null)) discardImage(removed);
    }
    synchronized void setPinned(Map<String, Boolean> changes) throws IOException {
        List<Entry> entries = list();
        boolean changed = false;
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            Boolean pinned = changes.get(entry.key);
            if (pinned != null && pinned != entry.pinned) {
                entries.set(i, new Entry(entry.key, entry.text, entry.file, pinned));
                changed = true;
            }
        }
        if (changed && !save(entries, null)) throw new IOException("Could not save clipboard pins");
    }
    synchronized void clearUnpinned() throws IOException {
        List<Entry> entries = list();
        List<Entry> removed = new ArrayList<>();
        for (Entry entry : entries) if (!entry.pinned) removed.add(entry);
        if (removed.isEmpty()) return;
        entries.removeAll(removed);
        if (!save(entries, null)) throw new IOException("Could not clear clipboard history");
        for (Entry entry : removed) discardImage(entry);
    }
    StickerStore.Sticker image(Entry entry) throws IOException {
        return images.resolve(new Uri.Builder().scheme("content").authority(StickerStore.AUTHORITY)
                .appendPath("clipboard-images").appendPath(entry.file).build());
    }
    private void discardImage(Entry entry) {
        if (!entry.isImage()) return;
        try { images.delete(image(entry)); } catch (IOException ignored) { }
    }
    private static int oldestUnpinned(List<Entry> entries) {
        for (int i = entries.size() - 1; i >= 0; i--) if (!entries.get(i).pinned) return i;
        return -1;
    }
    private static String clipIdentity(ClipData clip) throws IOException {
        // A timestamp alone is not enough: synthetic and some provider clips use zero.
        JSONArray identity = new JSONArray().put(clip.getDescription().getTimestamp());
        for (int i = 0; i < clip.getItemCount(); i++) {
            ClipData.Item item = clip.getItemAt(i);
            identity.put(new JSONArray()
                    .put(item.getText() == null ? JSONObject.NULL : item.getText().toString())
                    .put(item.getHtmlText())
                    .put(item.getUri() == null ? JSONObject.NULL : item.getUri().toString())
                    .put(item.getIntent() == null ? JSONObject.NULL : item.getIntent().toUri(0)));
        }
        return digest(identity.toString());
    }
    private static String normalizeIdentity(String identity) throws IOException {
        return identity != null && identity.startsWith("[") ? digest(identity) : identity;
    }
    private static String digest(String value) throws IOException {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder("sha256:");
            for (byte item : bytes) {
                result.append(Character.forDigit((item & 0xff) >>> 4, 16));
                result.append(Character.forDigit(item & 0x0f, 16));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException("Could not identify clipboard contents", exception);
        }
    }
    private boolean save(List<Entry> entries, String capturedIdentity) {
        String previousJson = preferences.getString("items", "[]");
        String previousIdentity = preferences.getString("last_clip_identity", null);
        JSONArray json = new JSONArray();
        try {
            for (Entry entry : entries) json.put(new JSONObject().put("key", entry.key)
                    .put("text", entry.text).put("file", entry.file).put("pinned", entry.pinned));
            SharedPreferences.Editor editor = preferences.edit().putString("items", json.toString());
            String identity = capturedIdentity != null ? capturedIdentity : normalizeIdentity(previousIdentity);
            if (identity != null) editor.putString("last_clip_identity", identity);
            if (editor.commit()) return true;
        } catch (Exception ignored) { return false; }
        // A failed commit may still alter Android's process-local preferences map.
        SharedPreferences.Editor rollback = preferences.edit().putString("items", previousJson);
        if (previousIdentity == null) rollback.remove("last_clip_identity");
        else rollback.putString("last_clip_identity", previousIdentity);
        rollback.commit();
        return false;
    }
}
