package app.conpocket;

import android.app.Activity;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.GridView;
import android.widget.Spinner;
import android.widget.TextView;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowContentResolver;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FolderImportTest {
    static final String AUTHORITY = "app.conpocket.folder-test";
    static final String ROOT_ID = "primary:Pictures/알파벳";
    static final Uri TREE = DocumentsContract.buildTreeDocumentUri(AUTHORITY, ROOT_ID);
    private Context context;
    private FolderProvider provider;
    private ActivityController<MainActivity> controller;

    @Before public void setup() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("update_checks", Context.MODE_PRIVATE).edit()
                .putLong("last_attempt", System.currentTimeMillis()).commit();
        provider = new FolderProvider();
        ProviderInfo info = new ProviderInfo(); info.authority = AUTHORITY;
        provider.attachInfo(context, info);
        ShadowContentResolver.registerProviderInternal(AUTHORITY, provider);
    }

    @After public void close() {
        provider.release.countDown();
        if (controller != null) controller.pause().stop().destroy();
    }

    @Test public void selectedFolderCreatesNamedPackCopiesOriginalPngAndGifAndSelectsIt() throws Exception {
        File png = provider.png("A.PNG", "application/octet-stream");
        File gif = provider.gif("B.gif");
        byte[] pngBytes = Files.readAllBytes(png.toPath()), gifBytes = Files.readAllBytes(gif.toPath());
        MainActivity activity = start();
        Button folder = folderButton(activity); folder.performClick();
        var launched = Shadows.shadowOf(activity).getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, launched.intent.getAction());
        assertTrue((launched.intent.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        activity.onActivityResult(launched.requestCode, Activity.RESULT_OK, new Intent().setData(TREE));
        await(() -> folder.isEnabled() && new StickerStore(context).list().size() == 2);
        StickerStore store = new StickerStore(context);
        StickerPackStore packs = new StickerPackStore(context);
        List<StickerPackStore.Pack> allPacks = packs.listPacks(store.list());
        assertEquals(2, allPacks.size());
        assertEquals("알파벳", allPacks.get(1).title);
        assertEquals(2, packs.members(allPacks.get(1).id, store.list()).size());
        assertTrue(png.delete()); assertTrue(gif.delete());
        for (StickerStore.Sticker sticker : store.list()) {
            assertArrayEquals(sticker.name.equals("A.PNG") ? pngBytes : gifBytes,
                    Files.readAllBytes(sticker.file.toPath()));
        }
        assertTrue(String.valueOf(findType(activity, Spinner.class).getSelectedItem()).startsWith("알파벳"));
        assertEquals(2, findType(activity, GridView.class).getCount());
    }

    @Test public void mixedFilesSkipDirectoriesAndKeepGoodImagesWhenAnotherImageIsBroken() throws Exception {
        provider.png("keep.png", "image/png");
        provider.raw("broken.gif", "image/gif", new byte[]{1, 2, 3});
        provider.raw("notes.txt", "text/plain", new byte[]{4});
        provider.directory("하위 폴더");
        MainActivity activity = start(); selectFolder(activity);
        await(() -> folderButton(activity).isEnabled());
        assertEquals(1, new StickerStore(context).list().size());
        assertEquals(2, new StickerPackStore(context).listPacks(new StickerStore(context).list()).size());
        assertTrue(allText(activity).contains("1개 등록"));
        assertTrue(allText(activity).contains("1개 실패"));
        assertTrue(allText(activity).contains("2개 제외"));
        assertEquals(1, provider.childrenQueries);
        assertEquals(provider.openedCursors, provider.closedCursors);
    }

    @Test public void emptyFolderAndUnusableImagesDoNotCreateEmptyPacks() throws Exception {
        provider.raw("readme.txt", "text/plain", new byte[]{1});
        MainActivity activity = start(); selectFolder(activity);
        await(() -> folderButton(activity).isEnabled());
        assertEquals(1, new StickerPackStore(context).listPacks(new StickerStore(context).list()).size());
        provider.raw("broken.png", "image/png", new byte[]{1});
        selectFolder(activity); await(() -> folderButton(activity).isEnabled());
        assertTrue(new StickerStore(context).list().isEmpty());
        assertEquals(1, new StickerPackStore(context).listPacks(new StickerStore(context).list()).size());
    }

    @Test public void permissionFailureAndLoadingListingAreNotReportedAsSuccessfulEmptyImports() throws Exception {
        provider.denied = true;
        MainActivity activity = start(); selectFolder(activity);
        await(() -> folderButton(activity).isEnabled());
        assertTrue(new StickerStore(context).list().isEmpty());
        assertTrue(allText(activity).contains("폴더"));
        provider.denied = false; provider.loading = true;
        selectFolder(activity); await(() -> folderButton(activity).isEnabled());
        assertTrue(allText(activity).contains("다시"));
        assertTrue(new StickerStore(context).list().isEmpty());
        assertEquals(1, new StickerPackStore(context).listPacks(new StickerStore(context).list()).size());
    }

    private List<String> existingImages(int count) throws Exception {
        File directory = new File(context.getFilesDir(), "stickers"); directory.mkdirs();
        List<String> files = new ArrayList<>();
        SharedPreferences.Editor names = context.getSharedPreferences("sticker_names", Context.MODE_PRIVATE).edit();
        for (int i = 0; i < count; i++) {
            String file = java.util.UUID.randomUUID() + ".png";
            Files.write(new File(directory, file).toPath(), new byte[]{1}); files.add(file);
            names.putString(file, "existing" + i + ".png");
        }
        names.commit(); return files;
    }

    @Test public void folderAllows400PerPackEvenWhenOtherPacksAlreadyContainImages() throws Exception {
        existingImages(5);
        File fixture = provider.png("image0.png", "image/png");
        for (int i = 1; i <= 400; i++) provider.entries.add(new FolderProvider.Entry(
                "item" + i, "image" + i + ".png", "image/png", fixture));
        FolderImporter.Result result = new FolderImporter(context).importFolder(TREE);
        StickerStore store = new StickerStore(context); StickerPackStore packs = new StickerPackStore(context);
        assertEquals(405, store.list().size()); assertEquals(400, packs.members(result.packId, store.list()).size());
        assertTrue(result.message, result.message.contains("1개 실패"));
        assertTrue(result.message, result.message.contains("400개"));
    }

    @Test public void existingPackCapacityImportsOnlyRemainingSlots() throws Exception {
        StickerPackStore packs = new StickerPackStore(context);
        String pack = packs.create("알파벳", existingImages(399));
        provider.png("first.png", "image/png"); provider.gif("second.gif");
        FolderImporter.Result result = new FolderImporter(context).importFolder(TREE);
        assertEquals(pack, result.packId);
        assertEquals(400, packs.members(pack, new StickerStore(context).list()).size());
        assertEquals(2, packs.listPacks(new StickerStore(context).list()).size());
        assertTrue(result.message.contains("1개 실패"));
    }

    @Test public void repeatedFolderImportSkipsRegisteredNamesAndAppendsOnlyNewImages() throws Exception {
        provider.png("A.png", "image/png"); provider.gif("B.gif");
        FolderImporter.Result first = new FolderImporter(context).importFolder(TREE);
        StickerStore store = new StickerStore(context);
        store.rename(store.list().get(0), "표시 이름 변경");
        provider.png("C.png", "image/png");
        FolderImporter.Result second = new FolderImporter(context).importFolder(TREE);
        assertEquals(first.packId, second.packId); assertEquals(3, store.list().size());
        assertEquals(2, new StickerPackStore(context).listPacks(store.list()).size());
        assertTrue(second.message, second.message.contains("2개 중복"));
        assertTrue(second.message, second.message.contains("1개 등록"));
        FolderImporter.Result again = new FolderImporter(context).importFolder(TREE);
        assertEquals(first.packId, again.packId); assertEquals(3, store.list().size());
        assertTrue(again.message.contains("3개 중복"));
    }

    @Test public void renamingLegacyStickerAfterUpgradeKeepsItsOriginalFilenameForDuplicateChecks() throws Exception {
        provider.png("A.png", "image/png");
        new FolderImporter(context).importFolder(TREE);
        StickerStore store = new StickerStore(context); StickerStore.Sticker sticker = store.list().get(0);
        context.getSharedPreferences("sticker_names", Context.MODE_PRIVATE).edit()
                .remove("source:" + sticker.file.getName()).commit();
        store.rename(sticker, "표시 이름 변경");
        FolderImporter.Result result = new FolderImporter(context).importFolder(TREE);
        assertEquals(1, store.list().size()); assertTrue(result.message.contains("1개 중복"));
    }

    @Test public void folderListingFilenamesRemainUsableWhenDocumentNameQueriesAreUnavailable() throws Exception {
        provider.png("A.png", "image/png"); provider.png("B.png", "image/png");
        provider.hideDocumentNames = true;
        FolderImporter.Result first = new FolderImporter(context).importFolder(TREE);
        FolderImporter.Result retry = new FolderImporter(context).importFolder(TREE);
        assertEquals(first.packId, retry.packId); assertEquals(2, new StickerStore(context).list().size());
        assertTrue(retry.message, retry.message.contains("2개 중복"));
        assertTrue(new StickerStore(context).list().stream().anyMatch(sticker -> sticker.name.equals("A.png")));
    }

    @Test public void knownOriginalFilenameCanEqualTheGenericDisplayLabel() throws Exception {
        provider.png("이모티콘", "image/png");
        String id = new FolderImporter(context).importFolder(TREE).packId;
        FolderImporter.Result retry = new FolderImporter(context).importFolder(TREE);
        assertEquals(id, retry.packId); assertEquals(1, new StickerStore(context).list().size());
        assertTrue(retry.message.contains("1개 중복"));
    }

    @Test public void sameFilenameInAnotherPackIsAllowedAndDeletedImagesCanBeRegisteredAgain() throws Exception {
        provider.png("A.png", "image/png");
        StickerStore store = new StickerStore(context);
        StickerStore.Sticker existing = store.importUri(DocumentsContract.buildDocumentUriUsingTree(TREE, "item0"));
        StickerPackStore packs = new StickerPackStore(context);
        packs.create("다른 묶음", List.of(existing.file.getName()));
        FolderImporter.Result result = new FolderImporter(context).importFolder(TREE);
        assertEquals(2, store.list().size()); assertEquals(1, packs.members(result.packId, store.list()).size());
        store.delete(packs.members(result.packId, store.list()).get(0));
        FolderImporter.Result retry = new FolderImporter(context).importFolder(TREE);
        assertEquals(result.packId, retry.packId); assertEquals(2, store.list().size());
    }

    @Test public void duplicateNamesWithinFolderAreSkippedButFailedFilesDoNotReserveTheirName() throws Exception {
        provider.raw("A.png", "image/png", new byte[]{1});
        provider.png("A.png", "image/png"); provider.png("A.png", "image/png");
        FolderImporter.Result result = new FolderImporter(context).importFolder(TREE);
        assertEquals(1, new StickerStore(context).list().size());
        assertTrue(result.message, result.message.contains("1개 실패"));
        assertTrue(result.message, result.message.contains("1개 중복"));
    }

    @Test public void individualImageImportUsesDefaultPackCapacityRatherThanGlobalCount() throws Exception {
        List<String> existing = existingImages(399);
        provider.png("A.png", "image/png"); provider.gif("B.gif");
        List<Uri> selected = List.of(DocumentsContract.buildDocumentUriUsingTree(TREE, "item0"),
                DocumentsContract.buildDocumentUriUsingTree(TREE, "item1"));
        FolderImporter.Result first = new FolderImporter(context).importImages(selected);
        assertEquals(400, new StickerStore(context).list().size()); assertTrue(first.message.contains("1개 실패"));
        new StickerPackStore(context).create("다른 묶음", existing);
        new FolderImporter(context).importImages(selected);
        assertEquals(402, new StickerStore(context).list().size());
        assertEquals(3, new StickerPackStore(context).members(StickerPackStore.DEFAULT, new StickerStore(context).list()).size());
    }

    @Test public void fullPackStillReportsDuplicatesSeparatelyFromCapacityFailures() throws Exception {
        StickerPackStore packs = new StickerPackStore(context);
        String id = packs.create("알파벳", existingImages(400));
        provider.png("existing0.png", "image/png"); provider.gif("new.gif");
        FolderImporter.Result result = new FolderImporter(context).importFolder(TREE);
        assertEquals(id, result.packId); assertEquals(400, new StickerStore(context).list().size());
        assertTrue(result.message, result.message.contains("1개 중복"));
        assertTrue(result.message, result.message.contains("1개 실패"));
    }

    @Test public void failedAppendMetadataCommitRetainsExistingImagesAndAllowsRetry() throws Exception {
        provider.png("A.png", "image/png");
        String id = new FolderImporter(context).importFolder(TREE).packId;
        StickerStore store = new StickerStore(context); StickerStore.Sticker original = store.list().get(0);
        provider.gif("B.gif"); AtomicBoolean failOnce = new AtomicBoolean(true);
        Context failing = packContext(editor -> (SharedPreferences.Editor) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
                    Object value = invoke(editor, method, args);
                    if (method.getName().equals("commit") && failOnce.getAndSet(false)) return false;
                    return value instanceof SharedPreferences.Editor ? proxy : value;
                }));
        assertThrows(java.io.IOException.class, () -> new FolderImporter(failing).importFolder(TREE));
        assertEquals(1, store.list().size()); assertTrue(original.file.exists());
        assertEquals(id, new StickerPackStore(context).packFor(original.file.getName()));
        assertEquals(id, new FolderImporter(context).importFolder(TREE).packId);
        assertEquals(2, store.list().size());
    }

    @Test public void cancellationDoesNotCreatePackOrDisableImports() {
        MainActivity activity = start(); folderButton(activity).performClick();
        var launched = Shadows.shadowOf(activity).getNextStartedActivityForResult();
        activity.onActivityResult(launched.requestCode, Activity.RESULT_CANCELED, null);
        assertTrue(folderButton(activity).isEnabled());
        assertEquals(1, new StickerPackStore(context).listPacks(new StickerStore(context).list()).size());
    }

    @Test public void rotationRetainsImportAndPreventsStartingAnotherImportUntilItFinishes() throws Exception {
        provider.png("A.png", "image/png"); provider.block = true;
        MainActivity first = start(); selectFolder(first);
        assertTrue(provider.entered.await(5, TimeUnit.SECONDS));
        assertFalse(folderButton(first).isEnabled());
        assertFalse(((Button) find(first.getWindow().getDecorView(), "+ 이미지 · GIF 한꺼번에 등록")).isEnabled());
        controller.recreate(); MainActivity second = controller.get();
        assertNotSame(first, second); assertFalse(folderButton(second).isEnabled());
        provider.release.countDown();
        await(() -> folderButton(second).isEnabled());
        assertEquals(1, new StickerStore(context).list().size());
        assertTrue(String.valueOf(findType(second, Spinner.class).getSelectedItem()).startsWith("알파벳"));
        assertEquals(2, new StickerPackStore(context).listPacks(new StickerStore(context).list()).size());
    }

    @Test public void ordinaryImageSelectionStillUsesDefaultPack() throws Exception {
        provider.png("single.png", "image/png");
        MainActivity activity = start();
        ((Button) find(activity.getWindow().getDecorView(), "+ 이미지 · GIF 한꺼번에 등록")).performClick();
        var launched = Shadows.shadowOf(activity).getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, launched.intent.getAction());
        activity.onActivityResult(launched.requestCode, Activity.RESULT_OK,
                new Intent().setData(DocumentsContract.buildDocumentUriUsingTree(TREE, "item0")));
        await(() -> !new StickerStore(context).list().isEmpty() && folderButton(activity).isEnabled());
        StickerStore store = new StickerStore(context);
        assertEquals(StickerPackStore.DEFAULT, new StickerPackStore(context).packFor(store.list().get(0).file.getName()));
        assertEquals(1, new StickerPackStore(context).listPacks(store.list()).size());
    }

    @Test public void failedMetadataCommitRemovesImportedCopiesAndNewPackWithoutLosingExistingPack() throws Exception {
        StickerPackStore packs = new StickerPackStore(context);
        packs.create("기존 묶음");
        provider.png("A.png", "image/png");
        AtomicBoolean fail = new AtomicBoolean(true);
        Context failing = packContext(editor -> (SharedPreferences.Editor) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
                    Object value = invoke(editor, method, args);
                    if (method.getName().equals("commit") && fail.getAndSet(false)) return false;
                    return value instanceof SharedPreferences.Editor ? proxy : value;
                }));
        try { new FolderImporter(failing).importFolder(TREE); fail("Metadata failure should not look successful"); }
        catch (java.io.IOException expected) { assertNotNull(expected.getMessage()); }
        assertTrue(new StickerStore(context).list().isEmpty());
        var remaining = packs.listPacks(new StickerStore(context).list());
        assertEquals(2, remaining.size()); assertEquals("기존 묶음", remaining.get(1).title);
    }

    @Test public void separateStoreInstancesCannotOverwriteEachOthersNewPackOrder() throws Exception {
        CountDownLatch committing = new CountDownLatch(1), releaseCommit = new CountDownLatch(1), secondStarted = new CountDownLatch(1);
        AtomicBoolean blockOnce = new AtomicBoolean(true);
        Context blocking = packContext(editor -> (SharedPreferences.Editor) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
                    if (method.getName().equals("commit") && blockOnce.getAndSet(false)) {
                        committing.countDown();
                        if (!releaseCommit.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Commit timed out");
                    }
                    Object value = invoke(editor, method, args);
                    return value instanceof SharedPreferences.Editor ? proxy : value;
                }));
        var workers = Executors.newFixedThreadPool(2);
        try {
            var first = workers.submit(() -> new StickerPackStore(blocking).create("첫 묶음"));
            assertTrue(committing.await(5, TimeUnit.SECONDS));
            var second = workers.submit(() -> { secondStarted.countDown(); return new StickerPackStore(context).create("둘째 묶음"); });
            assertTrue(secondStarted.await(5, TimeUnit.SECONDS));
            try { second.get(250, TimeUnit.MILLISECONDS); } catch (TimeoutException expected) { }
            releaseCommit.countDown(); first.get(5, TimeUnit.SECONDS); second.get(5, TimeUnit.SECONDS);
            var all = new StickerPackStore(context).listPacks(new StickerStore(context).list());
            assertEquals(3, all.size());
            assertTrue(all.stream().anyMatch(pack -> pack.title.equals("첫 묶음")));
            assertTrue(all.stream().anyMatch(pack -> pack.title.equals("둘째 묶음")));
        } finally { releaseCommit.countDown(); workers.shutdownNow(); }
    }

    private interface EditorWrapper { SharedPreferences.Editor wrap(SharedPreferences.Editor editor); }
    private Context packContext(EditorWrapper wrapper) {
        SharedPreferences real = context.getSharedPreferences("sticker_packs", Context.MODE_PRIVATE);
        SharedPreferences preferences = (SharedPreferences) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
                    Object value = invoke(real, method, args);
                    return method.getName().equals("edit") ? wrapper.wrap((SharedPreferences.Editor) value) : value;
                });
        return new ContextWrapper(context) {
            @Override public Context getApplicationContext() { return this; }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                return name.equals("sticker_packs") ? preferences : super.getSharedPreferences(name, mode);
            }
        };
    }
    private static Object invoke(Object target, java.lang.reflect.Method method, Object[] args) throws Throwable {
        try { return method.invoke(target, args); }
        catch (InvocationTargetException exception) { throw exception.getCause(); }
    }

    private MainActivity start() { controller = Robolectric.buildActivity(MainActivity.class).setup(); return controller.get(); }
    private Button folderButton(MainActivity activity) {
        View button = find(activity.getWindow().getDecorView(), "폴더로 묶음 등록");
        assertNotNull("Folder selection must be available without individual file selection", button);
        return (Button) button;
    }
    private void selectFolder(MainActivity activity) {
        folderButton(activity).performClick();
        var launched = Shadows.shadowOf(activity).getNextStartedActivityForResult();
        activity.onActivityResult(launched.requestCode, Activity.RESULT_OK, new Intent().setData(TREE));
        assertFalse(folderButton(activity).isEnabled());
    }
    private void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (condition.getAsBoolean()) return;
            Thread.sleep(10);
        } while (System.nanoTime() < deadline);
        fail("Import did not finish");
    }
    private View find(View view, String text) {
        if (view instanceof TextView label && text.contentEquals(label.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = find(group.getChildAt(i), text); if (found != null) return found;
        }
        return null;
    }
    private <T extends View> T findType(MainActivity activity, Class<T> type) { return findType(activity.getWindow().getDecorView(), type); }
    private <T extends View> T findType(View view, Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            T found = findType(group.getChildAt(i), type); if (found != null) return found;
        }
        return null;
    }
    private String allText(MainActivity activity) { return allText(activity.getWindow().getDecorView()); }
    private String allText(View view) {
        StringBuilder text = new StringBuilder(view instanceof TextView label ? label.getText() : "");
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) text.append('\n').append(allText(group.getChildAt(i)));
        return text.toString();
    }

    public static class FolderProvider extends ContentProvider {
        final List<Entry> entries = new ArrayList<>();
        final CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        volatile boolean denied, loading, block, hideDocumentNames;
        int childrenQueries, openedCursors, closedCursors;
        record Entry(String id, String name, String mime, File file) { }
        @Override public boolean onCreate() { return true; }
        File png(String name, String mime) throws Exception {
            File file = File.createTempFile("folder-", ".png", getContext().getCacheDir());
            Bitmap bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
            try (FileOutputStream out = new FileOutputStream(file)) { bitmap.compress(Bitmap.CompressFormat.PNG, 100, out); }
            bitmap.recycle(); entries.add(new Entry("item" + entries.size(), name, mime, file)); return file;
        }
        File gif(String name) throws Exception {
            return raw(name, "image/gif", Base64.getDecoder().decode("R0lGODlhCAAIAIEAAP8AAAAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQACgAAACwAAAAACAAIAAAIDwABCBxIsKDBgwgTKkwYEAAh+QQBCgABACwAAAAACAAIAIEAAP8AAAAAAAAAAAAIDwABCBxIsKDBgwgTKkwYEAA7"));
        }
        File raw(String name, String mime, byte[] bytes) throws Exception {
            File file = File.createTempFile("folder-", ".data", getContext().getCacheDir());
            Files.write(file.toPath(), bytes); entries.add(new Entry("item" + entries.size(), name, mime, file)); return file;
        }
        void directory(String name) { entries.add(new Entry("directory", name, Document.MIME_TYPE_DIR, null)); }
        @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
            if (denied) throw new SecurityException("Access revoked");
            String[] columns = projection == null ? new String[]{Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE} : projection;
            MatrixCursor cursor = new MatrixCursor(columns) { @Override public void close() { super.close(); closedCursors++; } };
            openedCursors++;
            String id = DocumentsContract.getDocumentId(uri);
            if ("children".equals(uri.getLastPathSegment())) {
                assertEquals(ROOT_ID, id); childrenQueries++;
                for (Entry entry : entries) row(cursor, columns, entry);
                if (loading) { Bundle extras = new Bundle(); extras.putBoolean(DocumentsContract.EXTRA_LOADING, true); cursor.setExtras(extras); }
            } else if (ROOT_ID.equals(id)) row(cursor, columns, new Entry(ROOT_ID, "알파벳", Document.MIME_TYPE_DIR, null));
            else for (Entry entry : entries) if (entry.id.equals(id)) row(cursor, columns,
                    hideDocumentNames ? new Entry(entry.id, null, entry.mime, entry.file) : entry);
            return cursor;
        }
        private void row(MatrixCursor cursor, String[] columns, Entry entry) {
            Object[] values = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) values[i] = switch (columns[i]) {
                case Document.COLUMN_DOCUMENT_ID -> entry.id;
                case Document.COLUMN_DISPLAY_NAME -> entry.name;
                case Document.COLUMN_MIME_TYPE -> entry.mime;
                case Document.COLUMN_SIZE -> entry.file == null ? 0 : entry.file.length();
                default -> 0;
            };
            cursor.addRow(values);
        }
        @Override public String getType(Uri uri) {
            String id = DocumentsContract.getDocumentId(uri);
            for (Entry entry : entries) if (entry.id.equals(id)) return entry.mime;
            return Document.MIME_TYPE_DIR;
        }
        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            if (block) {
                entered.countDown();
                try { if (!release.await(10, TimeUnit.SECONDS)) throw new FileNotFoundException("Timed out"); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new FileNotFoundException("Interrupted"); }
            }
            for (Entry entry : entries) if (entry.id.equals(DocumentsContract.getDocumentId(uri)) && entry.file != null)
                return ParcelFileDescriptor.open(entry.file, ParcelFileDescriptor.MODE_READ_ONLY);
            throw new FileNotFoundException(uri.toString());
        }
        @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
        @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
        @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    }
}
