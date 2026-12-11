package app.conpocket;

import android.content.Context;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.UUID;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AttachmentFilenameTest {
    private Context context;
    private StickerProvider provider;
    private StickerKeyboard service;
    private static final byte[] BYTES = {71, 73, 70, 56, 57, 97, 1, 0, 1, 0, 0, 0, 0, 59};

    @Before public void setup() {
        context = RuntimeEnvironment.getApplication(); provider = new StickerProvider();
        ProviderInfo info = new ProviderInfo(); info.authority = StickerStore.AUTHORITY;
        info.grantUriPermissions = true; provider.attachInfo(context, info);
        ShadowContentResolver.registerProviderInternal(StickerStore.AUTHORITY, provider);
        // Robolectric's small API28 table omits WebP; actual Android supports this mapping.
        org.robolectric.Shadows.shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("webp", "image/webp");
    }
    @After public void close() { if (service != null) service.onDestroy(); }

    private StickerStore.Sticker image(String collection, String extension, String mime, String title) throws Exception {
        File directory = new File(context.getFilesDir(), collection); directory.mkdirs();
        File file = new File(directory, UUID.randomUUID() + "." + extension); Files.write(file.toPath(), BYTES);
        StickerStore store = new StickerStore(context, collection);
        StickerStore.Sticker item = new StickerStore.Sticker(file, title, mime, collection);
        store.rename(item, title); return store.resolve(item.uri());
    }
    private String sharedName(Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
            assertNotNull(cursor); assertTrue(cursor.moveToFirst());
            return cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME));
        }
    }
    // Mirrors the receiving library: copy using DISPLAY_NAME, then infer MIME from the copied path.
    private String copyAndDetect(Uri uri) throws Exception {
        File cache = new File(context.getCacheDir(), "incoming-images"); cache.mkdirs();
        File copied = new File(cache, new File(sharedName(uri)).getName());
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            assertNotNull(stream); Files.copy(stream, copied.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        assertArrayEquals(BYTES, Files.readAllBytes(copied.toPath()));
        String extension = MimeTypeMap.getFileExtensionFromUrl(copied.getAbsolutePath());
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
    }

    @Test public void renamedTitlesStayLocalWhileSharedNamesKeepTheActualExtension() throws Exception {
        for (String title : new String[]{"웃음", "hello world", "smile", "🙂", "고양이.GIF", "a.v2", "../제목 ?#%"}) {
            StickerStore.Sticker item = image("stickers", "png", "image/png", title);
            assertEquals(title, new StickerStore(context).resolve(item.uri()).name);
            assertEquals(item.file.getName(), sharedName(item.uri()));
            assertEquals("image/png", copyAndDetect(item.uri()));
        }
    }

    @Test public void filenameBasedReceiversRecognizeEverySupportedFormat() throws Exception {
        String[][] formats = {{"png", "image/png"}, {"gif", "image/gif"}, {"webp", "image/webp"}, {"jpg", "image/jpeg"}};
        for (String[] format : formats) {
            StickerStore.Sticker item = image("stickers", format[0], format[1], "이모티콘 제목 (수정)");
            assertEquals(format[1], context.getContentResolver().getType(item.uri()));
            assertEquals(format[1], copyAndDetect(item.uri()));
        }
    }

    @Test public void duplicateTitlesDoNotOverwriteEachOtherInTheReceiverCache() throws Exception {
        StickerStore.Sticker first = image("stickers", "gif", "image/gif", "same.gif");
        StickerStore.Sticker second = image("stickers", "gif", "image/gif", "same.gif");
        assertNotEquals(sharedName(first.uri()), sharedName(second.uri()));
        assertEquals("image/gif", copyAndDetect(first.uri())); assertEquals("image/gif", copyAndDetect(second.uri()));
    }

    @Test public void clipboardImagesUseTheSameTransportMetadata() throws Exception {
        StickerStore.Sticker item = image("clipboard-images", "gif", "image/gif", "복사한 이미지");
        assertEquals(item.file.getName(), sharedName(item.uri())); assertEquals("image/gif", copyAndDetect(item.uri()));
        assertEquals("복사한 이미지", new StickerStore(context, "clipboard-images").resolve(item.uri()).name);
    }

    @Test public void customProjectionKeepsSizeColumnOrderAndUnknownColumns() throws Exception {
        StickerStore.Sticker item = image("stickers", "gif", "image/gif", "이미지");
        String[] columns = {OpenableColumns.SIZE, "unknown", OpenableColumns.DISPLAY_NAME};
        try (Cursor cursor = context.getContentResolver().query(item.uri(), columns, null, null, null)) {
            assertNotNull(cursor); assertTrue(cursor.moveToFirst()); assertArrayEquals(columns, cursor.getColumnNames());
            assertEquals(BYTES.length, cursor.getLong(0)); assertTrue(cursor.isNull(1));
            assertEquals(item.file.getName(), cursor.getString(2));
        }
    }

    @Test public void acceptedKeyboardRequestActuallyReachesTheFilenameBasedReceiver() throws Exception {
        StickerStore.Sticker item = image("stickers", "gif", "image/gif", "보내기");
        String[] receivedMime = {null}; int[] receivedFlags = {0};
        InputConnection connection = new BaseInputConnection(new View(context), false) {
            @Override public boolean commitContent(InputContentInfo content, int flags, android.os.Bundle options) {
                receivedFlags[0] = flags;
                try { receivedMime[0] = copyAndDetect(content.getContentUri()); }
                catch (Exception exception) { throw new AssertionError(exception); }
                return true; // The receiving library acknowledges even when MIME detection returns early.
            }
        };
        service = Robolectric.buildService(StickerKeyboard.class).create().get();
        EditorInfo info = new EditorInfo(); info.inputType = android.text.InputType.TYPE_CLASS_TEXT;
        info.contentMimeTypes = new String[]{"*/*"}; info.packageName = "example.messenger";
        ReflectionHelpers.setField(service, "mStartedInputConnection", connection);
        ReflectionHelpers.setField(service, "mInputEditorInfo", info);
        service.onCreateInputView(); KeyboardPanel panel = ReflectionHelpers.getField(service, "panel");
        KeyboardPanel.Listener listener = ReflectionHelpers.getField(panel, "listener"); listener.attach(item);
        assertEquals("image/gif", receivedMime[0]);
        assertEquals(InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, receivedFlags[0]);
    }

    @Test public void sharingRemainsReadOnlyAndRejectsTraversal() throws Exception {
        StickerStore.Sticker item = image("stickers", "gif", "image/gif", "title");
        assertThrows(FileNotFoundException.class, () -> provider.openFile(item.uri(), "rw"));
        Uri traversal = new Uri.Builder().scheme("content").authority(StickerStore.AUTHORITY)
                .appendPath("stickers").appendPath("../private.gif").build();
        assertNull(provider.query(traversal, null, null, null, null));
        assertThrows(FileNotFoundException.class, () -> provider.openFile(traversal, "r"));
        assertThrows(UnsupportedOperationException.class, () -> provider.delete(item.uri(), null, null));
    }
}
