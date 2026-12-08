package app.conpocket;

import android.app.Activity;
import android.graphics.Insets;
import android.graphics.ImageDecoder;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Build;
import android.text.InputType;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputContentInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;

/** Local receiving editor for separating keyboard issues from third-party app support. */
public final class PracticeActivity extends Activity {
    private InputContentInfo received;
    private ImageView preview;
    private TextView status;
    private EditText editor;
    private boolean keyboardRequested;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = Ui.column(this, 20);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.BACKGROUND);
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        root.addView(Ui.text(this, "키보드 · 첨부 연습", 24, true));
        root.addView(Ui.text(this, "아래 입력란에서 글자를 써 보세요.\n키보드의 ‘이모티콘’은 이모티콘, ‘클립’은 클립보드예요.\n숫자·문자·엔터를 길게 눌러 팝업을 시험해 보세요.", 13, false));
        root.addView(Ui.button(this, "키보드 선택", true,
                view -> {
                    keyboardRequested = true;
                    editor.requestFocus();
                    getSystemService(InputMethodManager.class).showInputMethodPicker();
                }));
        editor = new EditText(this) {
            @Override public InputConnection onCreateInputConnection(EditorInfo attributes) {
                InputConnection connection = super.onCreateInputConnection(attributes);
                if (connection == null) return null;
                attributes.contentMimeTypes = new String[]{"image/png", "image/gif", "image/webp", "image/jpeg"};
                return new InputConnectionWrapper(connection, false) {
                    @Override public boolean commitContent(InputContentInfo content, int flags, Bundle opts) {
                        return receive(content, flags);
                    }
                };
            }
        };
        editor.setHint("여기에 한글·영문을 입력해 보세요");
        editor.setTextSize(17);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editor.setImeOptions(EditorInfo.IME_ACTION_NONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        editor.setMinLines(2);
        editor.setMaxLines(3);
        editor.setShowSoftInputOnFocus(true);
        editor.setOnClickListener(view -> showKeyboard());
        root.addView(editor, new LinearLayout.LayoutParams(-1, Ui.dp(this, 76)));
        status = Ui.text(this, "아직 첨부된 이모티콘이 없어요.", 13, false);
        root.addView(status);
        preview = new ImageView(this);
        preview.setContentDescription("첨부된 이모티콘 미리보기");
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(preview, new LinearLayout.LayoutParams(-1, Ui.dp(this, 104)));
        root.addView(Ui.button(this, "보관함으로 돌아가기", false, view -> finish()));
        setContentView(scroll);
    }

    private void showKeyboard() {
        keyboardRequested = true;
        editor.requestFocus();
        editor.post(() -> {
            if (!editor.hasWindowFocus()) return;
            if (Build.VERSION.SDK_INT >= 30 && editor.getWindowInsetsController() != null) {
                editor.getWindowInsetsController().show(WindowInsets.Type.ime());
            } else {
                getSystemService(InputMethodManager.class).showSoftInput(editor, 0);
            }
        });
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && keyboardRequested && editor != null) showKeyboard();
    }

    private boolean receive(InputContentInfo content, int flags) {
        if (content == null || !content.getDescription().hasMimeType("image/*")) return false;
        boolean permission = (flags & InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION) != 0;
        try {
            if (permission) content.requestPermission();
            Drawable image = ImageDecoder.decodeDrawable(
                    ImageDecoder.createSource(getContentResolver(), content.getContentUri()), Ui::previewSize);
            Ui.stop(preview);
            releaseReceived();
            Ui.animate(preview, image);
            received = permission ? content : null;
            status.setText("첨부됐어요! 이제 메신저 채팅창에서도 시험해 보세요.");
            return true;
        } catch (IOException | RuntimeException exception) {
            if (permission) content.releasePermission();
            status.setText("이미지를 열지 못했어요. 다른 이미지로 다시 시도해 주세요.");
            return false;
        }
    }

    private void releaseReceived() {
        if (received != null) {
            received.releasePermission();
            received = null;
        }
    }

    @Override protected void onDestroy() {
        Ui.stop(preview);
        releaseReceived();
        super.onDestroy();
    }
}
