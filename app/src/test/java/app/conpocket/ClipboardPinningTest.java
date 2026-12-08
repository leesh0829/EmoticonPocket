package app.conpocket;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ClipboardPinningTest {
    private Context context;
    private ClipboardStore store;

    @Before public void setup() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("clipboard_history", Context.MODE_PRIVATE).edit().clear().commit();
        store = new ClipboardStore(context);
    }

    @Test public void legacyHistoryDefaultsToUnpinned() throws Exception {
        seed(new JSONObject().put("key", "text:legacy").put("text", "legacy").put("file", ""));
        assertFalse(store.list().get(0).pinned);
        store.clearUnpinned();
        assertTrue(store.list().isEmpty());
    }

    @Test public void batchPinsPersistOnlyWhenAppliedAndSurviveRestart() throws Exception {
        store.capture(clip("first", 1)); store.capture(clip("second", 2));
        Map<String, Boolean> draft = new LinkedHashMap<>();
        draft.put("text:first", true); draft.put("text:second", true);
        assertFalse(find("first").pinned); assertFalse(find("second").pinned);
        store.setPinned(draft);
        store = new ClipboardStore(context);
        assertTrue(find("first").pinned); assertTrue(find("second").pinned);
        store.setPinned(Map.of("text:first", false, "missing", true));
        assertFalse(find("first").pinned); assertTrue(find("second").pinned);
    }

    @Test public void individualDeleteUsesStoredPinInsteadOfStaleCaller() throws Exception {
        store.capture(clip("keep", 1));
        ClipboardStore.Entry staleUnpinned = find("keep");
        store.setPinned(Map.of(staleUnpinned.key, true));
        store.delete(staleUnpinned);
        assertEquals(1, store.list().size());
        ClipboardStore.Entry stalePinned = find("keep");
        store.setPinned(Map.of(stalePinned.key, false));
        store.delete(stalePinned);
        assertTrue(store.list().isEmpty());
    }

    @Test public void bulkDeleteRemovesEveryUnpinnedEntryAndTheirImages() throws Exception {
        for (int i = 0; i < 22; i++) store.capture(clip("entry" + i, i + 1));
        File pinnedImage = imageFile("00000000-0000-0000-0000-000000000001.png");
        File removedImage = imageFile("00000000-0000-0000-0000-000000000002.png");
        JSONArray items = new JSONArray(preferences().getString("items", "[]"));
        items.put(imageJson("pinned-image", pinnedImage, true));
        items.put(imageJson("removed-image", removedImage, false));
        preferences().edit().putString("items", items.toString()).commit();
        store.setPinned(Map.of("text:entry0", true));
        store.clearUnpinned();
        assertEquals(2, store.list().size());
        assertTrue(find("entry0").pinned);
        assertTrue(pinnedImage.exists()); assertFalse(removedImage.exists());
        store = new ClipboardStore(context);
        assertEquals(2, store.list().size());
    }

    @Test public void evictionSkipsPinnedOldestEntry() throws Exception {
        for (int i = 0; i < 24; i++) store.capture(clip("entry" + i, i + 1));
        store.setPinned(Map.of("text:entry0", true));
        store.capture(clip("incoming", 25));
        assertEquals(24, store.list().size());
        assertTrue(find("entry0").pinned); assertNotNull(find("incoming"));
        assertNull(find("entry1"));
    }

    @Test public void fullPinnedHistoryIgnoresIncomingWithoutDroppingPins() throws Exception {
        Map<String, Boolean> changes = new LinkedHashMap<>();
        for (int i = 0; i < 24; i++) {
            store.capture(clip("entry" + i, i + 1)); changes.put("text:entry" + i, true);
        }
        store.setPinned(changes);
        store.capture(clip("incoming", 25));
        assertEquals(24, store.list().size()); assertNull(find("incoming"));
        for (ClipboardStore.Entry entry : store.list()) assertTrue(entry.pinned);
    }

    @Test public void capacityBlockedClipCanBeCapturedAfterUnpinningOneEntry() throws Exception {
        Map<String, Boolean> changes = new LinkedHashMap<>();
        for (int i = 0; i < 24; i++) {
            store.capture(clip("entry" + i, i + 1)); changes.put("text:entry" + i, true);
        }
        store.setPinned(changes);
        ClipData incoming = clip("incoming", 25);
        store.capture(incoming);
        assertNull(find("incoming"));
        store.setPinned(Map.of("text:entry0", false));
        store.capture(incoming);
        assertNotNull(find("incoming")); assertNull(find("entry0"));
        assertEquals(24, store.list().size());
        for (int i = 1; i < 24; i++) assertTrue(find("entry" + i).pinned);
    }

    @Test public void duplicateCaptureReordersWithoutLosingPin() throws Exception {
        store.capture(clip("pinned", 1)); store.setPinned(Map.of("text:pinned", true));
        store.capture(clip("other", 2)); store.capture(clip("pinned", 3));
        assertEquals(2, store.list().size());
        assertEquals("pinned", store.list().get(0).text); assertTrue(store.list().get(0).pinned);
        assertTrue(new ClipboardStore(context).list().get(0).pinned);
    }

    @Test public void clearingCurrentClipDoesNotRecaptureOnRefreshOrRestart() throws Exception {
        ClipData current = clip("current", 12);
        store.capture(current); store.clearUnpinned();
        store.capture(current); assertTrue(store.list().isEmpty());
        store = new ClipboardStore(context);
        store.capture(clip("current", 12)); assertTrue(store.list().isEmpty());
        store.capture(clip("current", 13)); assertNotNull(find("current"));
    }

    @Test public void deletedClipIsSuppressedButTimestampZeroDistinguishesContent() throws Exception {
        store.capture(clip("one", 0)); store.delete(find("one"));
        store.capture(clip("one", 0)); assertTrue(store.list().isEmpty());
        store.capture(clip("two", 0)); assertNotNull(find("two"));
        store.capture(clip("one", 0)); assertNotNull(find("one"));
    }

    @Test public void clearingHistoryRemovesClipContentsFromPreferencesButStillSuppressesRefresh() throws Exception {
        String privateText = "private clipboard text to erase";
        ClipData current = clip(privateText, 42);
        store.capture(current);
        store.clearUnpinned();
        for (Object value : preferences().getAll().values()) {
            assertFalse("Cleared clipboard text must not remain in preferences", value.toString().contains(privateText));
        }
        store = new ClipboardStore(context);
        store.capture(clip(privateText, 42));
        assertTrue(store.list().isEmpty());
    }

    @Test public void legacyLiteralIdentityMigratesWithoutResurrectingClearedContent() throws Exception {
        preferences().edit().putString("last_clip_identity", "[42,[\"legacy-private\",null,null,null]]").commit();
        store.capture(clip("legacy-private", 42));
        assertTrue(store.list().isEmpty());
        for (Object value : preferences().getAll().values()) {
            assertFalse(value.toString().contains("legacy-private"));
        }
    }

    @Test public void mixedClipRetainsReadableSiblingsAndPin() throws Exception {
        store.capture(clip("keep", 1)); store.setPinned(Map.of("text:keep", true));
        ClipData mixed = clip("new", 2);
        mixed.addItem(new ClipData.Item("keep"));
        mixed.addItem(new ClipData.Item(android.net.Uri.parse("content://missing/image.png")));
        store.capture(mixed);
        assertEquals(2, store.list().size());
        assertEquals("new", store.list().get(0).text); assertTrue(find("keep").pinned);
    }

    @Test public void sensitiveClipDoesNotReplaceLastProcessedIdentity() throws Exception {
        store.capture(clip("ordinary", 1)); store.clearUnpinned();
        ClipData sensitive = clip("secret", 2);
        android.os.PersistableBundle extras = new android.os.PersistableBundle();
        extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
        sensitive.getDescription().setExtras(extras);
        store.capture(sensitive); store.capture(clip("ordinary", 1));
        assertTrue(store.list().isEmpty());
    }

    @Test public void failedPinCommitRestoresMetadataEvenWhenPreferencesMemoryChanged() throws Exception {
        store.capture(clip("keep", 1));
        FailingContext failure = new FailingContext(context);
        ClipboardStore failing = new ClipboardStore(failure);
        failure.failNext = true;
        assertThrows(IOException.class, () -> failing.setPinned(Map.of("text:keep", true)));
        assertFalse(find("keep").pinned);
    }

    @Test public void failedBulkDeletePreservesMetadataAndImageFile() throws Exception {
        File image = imageFile("00000000-0000-0000-0000-000000000003.png");
        seed(imageJson("image", image, false));
        FailingContext failure = new FailingContext(context);
        ClipboardStore failing = new ClipboardStore(failure);
        failure.failNext = true;
        assertThrows(IOException.class, failing::clearUnpinned);
        assertEquals(1, store.list().size()); assertTrue(image.exists());
    }

    @Test public void failedIndividualDeleteRestoresMetadataAndImageFile() throws Exception {
        File image = imageFile("00000000-0000-0000-0000-000000000004.png");
        seed(imageJson("image", image, false));
        FailingContext failure = new FailingContext(context);
        ClipboardStore failing = new ClipboardStore(failure);
        failure.failNext = true;
        failing.delete(failing.list().get(0));
        assertEquals(1, store.list().size()); assertTrue(image.exists());
    }

    @Test public void failedCaptureCanRetryAndDoesNotChangeRememberedClip() throws Exception {
        store.capture(clip("first", 1));
        FailingContext failure = new FailingContext(context);
        ClipboardStore failing = new ClipboardStore(failure);
        ClipData second = clip("second", 2);
        failure.failNext = true;
        assertThrows(IOException.class, () -> failing.capture(second));
        assertEquals(1, store.list().size()); assertNull(find("second"));
        failing.capture(second);
        assertNotNull(find("second"));
    }

    private ClipboardStore.Entry find(String text) {
        for (ClipboardStore.Entry entry : store.list()) if (entry.text.equals(text)) return entry;
        return null;
    }
    private static ClipData clip(String text, long timestamp) {
        ClipData data = ClipData.newPlainText("clipboard", text);
        ReflectionHelpers.setField(data.getDescription(), "mTimeStamp", timestamp);
        return data;
    }
    private SharedPreferences preferences() {
        return context.getSharedPreferences("clipboard_history", Context.MODE_PRIVATE);
    }
    private void seed(JSONObject item) {
        preferences().edit().putString("items", new JSONArray().put(item).toString()).commit();
    }
    private File imageFile(String name) throws IOException {
        File folder = new File(context.getFilesDir(), "clipboard-images");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot create image fixture");
        File file = new File(folder, name);
        if (!file.createNewFile()) throw new IOException("Image fixture already exists");
        return file;
    }
    private static JSONObject imageJson(String key, File file, boolean pinned) throws Exception {
        return new JSONObject().put("key", key).put("text", "").put("file", file.getName()).put("pinned", pinned);
    }
    // A failed Android commit may still update its process-local map. Keep that real side effect.
    private static final class FailingContext extends ContextWrapper {
        boolean failNext;
        FailingContext(Context base) { super(base); }
        @Override public Context getApplicationContext() { return this; }
        @Override public SharedPreferences getSharedPreferences(String name, int mode) {
            SharedPreferences real = super.getSharedPreferences(name, mode);
            if (!name.equals("clipboard_history")) return real;
            return (SharedPreferences) Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),
                    new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                        if (!method.getName().equals("edit")) return method.invoke(real, args);
                        SharedPreferences.Editor editor = real.edit();
                        return Proxy.newProxyInstance(SharedPreferences.Editor.class.getClassLoader(),
                                new Class<?>[]{SharedPreferences.Editor.class}, (editorProxy, editorMethod, editorArgs) -> {
                                    Object result = editorMethod.invoke(editor, editorArgs);
                                    if (editorMethod.getName().equals("commit") && failNext) {
                                        failNext = false; return false;
                                    }
                                    return result instanceof SharedPreferences.Editor ? editorProxy : result;
                                });
                    });
        }
    }
}
