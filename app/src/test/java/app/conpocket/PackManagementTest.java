package app.conpocket;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.annotation.Config;
import java.io.File;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PackManagementTest {
    @org.junit.Before public void keepUpdateCacheFreshForUnrelatedUiTests(){
        RuntimeEnvironment.getApplication().getSharedPreferences("update_checks",Context.MODE_PRIVATE)
                .edit().putLong("last_attempt",System.currentTimeMillis()).commit();
    }

    private View find(View view, String text) {
        if (view instanceof TextView label && text.contentEquals(label.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View result = find(group.getChildAt(i), text); if (result != null) return result;
        }
        return null;
    }
    private <T extends View> T findType(View view, Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            T result = findType(group.getChildAt(i), type); if (result != null) return result;
        }
        return null;
    }
    @Test public void mainAppCanCreatePackAndMoveMultipleExistingStickers() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        File directory = new File(context.getFilesDir(), "stickers"); directory.mkdirs();
        File first = new File(directory, "11111111-1111-1111-1111-111111111111.png"); first.createNewFile();
        File second = new File(directory, "22222222-2222-2222-2222-222222222222.gif"); second.createNewFile();
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        View root = activity.getWindow().getDecorView();
        View create = find(root, "+ 묶음"); assertNotNull(create); create.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        EditText title = findType(dialog.getWindow().getDecorView(), EditText.class);
        assertNotNull(title); title.setText("고양이");
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        StickerPackStore store = new StickerPackStore(activity);
        assertEquals("고양이", store.listPacks(new StickerStore(activity).list()).get(1).title);
        View assign = find(root, "여러 이모티콘 이동"); assertNotNull(assign); assign.performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(2, dialog.getListView().getCount());
        dialog.getListView().performItemClick(null, 0, 0);
        dialog.getListView().performItemClick(null, 1, 1);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        AlertDialog destination = ShadowAlertDialog.getLatestAlertDialog();
        destination.getListView().performItemClick(null, 1, 1);
        String id = store.listPacks(new StickerStore(activity).list()).get(1).id;
        assertEquals(id, store.packFor(first.getName()));
        assertEquals(id, store.packFor(second.getName()));
        assertEquals(2, findType(root, GridView.class).getAdapter().getCount());
    }
    @Test public void longPressOpensManagementActionsWithoutDeletingImage() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        File directory = new File(context.getFilesDir(), "stickers"); directory.mkdirs();
        File image = new File(directory, "33333333-3333-3333-3333-333333333333.png"); image.createNewFile();
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        GridView grid = findType(activity.getWindow().getDecorView(), GridView.class); assertNotNull(grid);
        grid.getOnItemLongClickListener().onItemLongClick(grid, null, 0, 0);
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(4, dialog.getListView().getAdapter().getCount());
        assertEquals("이름 바꾸기", dialog.getListView().getAdapter().getItem(0));
        assertEquals("묶음 이동", dialog.getListView().getAdapter().getItem(1));
        assertEquals("대표 이미지로 지정", dialog.getListView().getAdapter().getItem(2));
        assertEquals("삭제", dialog.getListView().getAdapter().getItem(3));
        assertTrue(image.exists());
    }
}
