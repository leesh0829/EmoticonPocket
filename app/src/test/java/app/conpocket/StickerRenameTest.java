package app.conpocket;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StickerRenameTest {
    @org.junit.Before public void keepUpdateCacheFreshForUnrelatedUiTests(){
        RuntimeEnvironment.getApplication().getSharedPreferences("update_checks",Context.MODE_PRIVATE)
                .edit().putLong("last_attempt",System.currentTimeMillis()).commit();
    }

    @Test public void selectAllAndSaveUseOnlyNameWhileImageAndUriStayUnchanged() throws Exception {
        StickerStore.Sticker original = image("고양이.png");
        Uri originalUri = original.uri();
        byte[] originalBytes = Files.readAllBytes(original.file.toPath());
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().visible().get();

        EditText input = openStickerRename(activity);
        assertEquals("고양이", input.getText().toString());
        input.requestFocus();
        assertTrue(input.onTextContextMenuItem(android.R.id.selectAll));
        assertEquals(0, input.getSelectionStart());
        assertEquals(3, input.getSelectionEnd());
        assertEquals("고양이", input.getText().subSequence(input.getSelectionStart(), input.getSelectionEnd()).toString());
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();

        StickerStore.Sticker renamed = new StickerStore(activity).resolve(originalUri);
        assertEquals("고양이", renamed.name);
        assertEquals(original.file, renamed.file);
        assertEquals(originalUri, renamed.uri());
        assertEquals("image/png", renamed.mime);
        assertArrayEquals(originalBytes, Files.readAllBytes(renamed.file.toPath()));
    }

    @Test public void renamePrefillRemovesOnlyOneKnownTrailingImageSuffix() throws Exception {
        String[][] names = {
                {"a.v2.PNG", "a.v2"},
                {"움직임.GiF", "움직임"},
                {"고양이.webp", "고양이"},
                {"사진.JPG", "사진"},
                {"사진.JPEG", "사진"},
                {"기존.png.gif", "기존.png"},
                {"사용자 지정 이름", "사용자 지정 이름"},
                {"a.v2", "a.v2"},
                {"보관.zip", "보관.zip"}
        };
        for (String[] name : names) {
            StickerStore.Sticker original = image(name[0]);
            MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
            EditText input = openStickerRename(activity);
            assertEquals(name[0], name[1], input.getText().toString());
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            assertEquals(name[0], new StickerStore(activity).resolve(original.uri()).name);
            activity.finish();
        }
    }

    @Test public void suffixWithoutANameOffersAnEditableNonemptyFallback() throws Exception {
        image(".PNG");
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        EditText input = openStickerRename(activity);
        assertEquals("이모티콘", input.getText().toString());
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals("이모티콘", new StickerStore(activity).list().get(0).name);
    }

    @Test public void packRenameKeepsImageLikeSuffixAsLiteralText() {
        Context context = RuntimeEnvironment.getApplication();
        StickerPackStore packs = new StickerPackStore(context);
        packs.rename(StickerPackStore.DEFAULT, "pack.png");
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        View manage = findText(activity.getWindow().getDecorView(), "묶음 관리");
        assertNotNull(manage);
        manage.performClick();
        ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null, 0, 0);
        EditText input = findType(ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView(), EditText.class);
        assertNotNull(input);
        assertEquals("pack.png", input.getText().toString());
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals("pack.png", packs.listPacks(new StickerStore(activity).list()).get(0).title);
    }

    private StickerStore.Sticker image(String name) throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        File directory = new File(context.getFilesDir(), "stickers");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        File file = new File(directory, "33333333-3333-3333-3333-333333333333.png");
        try (FileOutputStream stream = new FileOutputStream(file)) {
            Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
        StickerStore.Sticker sticker = new StickerStore.Sticker(file, name, "image/png");
        new StickerStore(context).rename(sticker, name);
        return sticker;
    }

    private EditText openStickerRename(MainActivity activity) {
        GridView grid = findType(activity.getWindow().getDecorView(), GridView.class);
        assertNotNull(grid);
        assertTrue(grid.getOnItemLongClickListener().onItemLongClick(grid, null, 0, 0));
        ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null, 0, 0);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        EditText input = findType(ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView(), EditText.class);
        assertNotNull(input);
        return input;
    }

    private View findText(View view, String text) {
        if (view instanceof TextView label && text.contentEquals(label.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = findText(group.getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }

    private <T extends View> T findType(View view, Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            T found = findType(group.getChildAt(i), type);
            if (found != null) return found;
        }
        return null;
    }
}
