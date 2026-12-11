package app.conpocket;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Spinner;
import android.widget.ListView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

public final class MainActivity extends Activity {
    private static final int PICK_IMAGES = 10;
    private static final int PICK_FOLDER = 11;
    private ImportSession imports;
    private int shownImportGeneration;
    private final ExecutorService detailDecodes = Executors.newSingleThreadExecutor();
    private final Handler detailMain = new Handler(Looper.getMainLooper());
    private Dialog detailDialog;
    private StickerStore store;
    private StickerPackStore packs;
    private Spinner packPicker;
    private List<StickerPackStore.Pack> visiblePacks = new ArrayList<>();
    private String selectedPack = StickerPackStore.DEFAULT;
    private boolean refreshing;
    private ListView library;
    private StickerRowsAdapter libraryAdapter;
    private TextView count;
    private TextView status;
    private Button importButton;
    private Button folderImportButton;
    private UpdateBanner updateBanner;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new StickerStore(this);
        packs = new StickerPackStore(this);
        Object retained = getLastNonConfigurationInstance();
        imports = retained instanceof ImportSession session ? session : new ImportSession();
        if (retained != null && savedInstanceState != null) shownImportGeneration = savedInstanceState.getInt("shown_import", 0);
        if (savedInstanceState != null) selectedPack = savedInstanceState.getString("selected_pack", StickerPackStore.DEFAULT);
        library = new ListView(this);
        library.setId(android.R.id.list);
        library.setContentDescription("이모티콘 보관함 전체 스크롤");
        library.setBackgroundColor(Ui.BACKGROUND);
        library.setDivider(null); library.setDividerHeight(0); library.setItemsCanFocus(true);
        library.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        library.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (libraryAdapter != null) libraryAdapter.resize(right - left - library.getPaddingLeft() - library.getPaddingRight());
        });
        LinearLayout root = Ui.column(this, 20);
        root.addView(Ui.text(this, "이모티콘포켓", 30, true));
        TextView subtitle = Ui.text(this, "내 이모티콘을 채팅 가까이에.", 15, false);
        subtitle.setTextColor(Ui.MUTED);
        root.addView(subtitle);
        updateBanner = new UpdateBanner(this, root);

        LinearLayout setup = new LinearLayout(this);
        Button enable = Ui.button(this, "① 키보드 사용 설정", false,
                view -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        Button select = Ui.button(this, "② 키보드 선택", false,
                view -> getSystemService(InputMethodManager.class).showInputMethodPicker());
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f);
        half.setMargins(0, Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 8));
        setup.addView(enable, half);
        LinearLayout.LayoutParams other = new LinearLayout.LayoutParams(half);
        other.setMargins(Ui.dp(this, 4), Ui.dp(this, 16), 0, Ui.dp(this, 8));
        setup.addView(select, other);
        root.addView(setup);

        folderImportButton = Ui.button(this, "폴더로 묶음 등록", true, view -> pickFolder());
        root.addView(folderImportButton);
        root.addView(Ui.text(this, "폴더 이름으로 묶음을 만들고 안의 이미지·GIF를 가져와요.", 12, false));
        importButton = Ui.button(this, "+ 이미지 · GIF 한꺼번에 등록", false, view -> pickImages());
        root.addView(importButton);
        root.addView(Ui.button(this, "키보드 첨부 연습", false,
                view -> startActivity(new Intent(this, PracticeActivity.class))));
        root.addView(Ui.button(this, "키보드 설정 · 테마 / 매크로", false,
                view -> startActivity(new Intent(this, KeyboardSettingsActivity.class))));
        packPicker = new Spinner(this);
        packPicker.setContentDescription("이모티콘 묶음 선택");
        packPicker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, android.view.View view, int position, long id) {
                if (refreshing || position >= visiblePacks.size()) return;
                String next = visiblePacks.get(position).id;
                if (!next.equals(selectedPack)) { selectedPack = next; refresh(); }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        root.addView(packPicker, new LinearLayout.LayoutParams(-1, Ui.dp(this, 44)));
        LinearLayout packActions = new LinearLayout(this);
        addPackButton(packActions, "+ 묶음", () -> editName("묶음 만들기", "", title -> {
            selectedPack = packs.create(title); refresh();
        }));
        addPackButton(packActions, "묶음 관리", this::managePack);
        addPackButton(packActions, "여러 이모티콘 이동", this::selectMultiple);
        root.addView(packActions);
        count = Ui.text(this, "내 이모티콘", 18, true);
        count.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        root.addView(count);
        status = Ui.text(this, "PNG · GIF · WebP · JPG / 파일당 12MB / 묶음당 최대 400개", 12, false);
        status.setTextColor(Ui.MUTED);
        root.addView(status);

        library.addHeaderView(root, null, false);
        TextView footer = Ui.text(this, "탭해서 미리보기 · 길게 눌러 이름·묶음 관리\n키보드 상단 이모티콘 아이콘에서 첨부할 수 있어요. · v0.10 · 업데이트 확인", 11, false);
        footer.setTextColor(Ui.MUTED);
        footer.setContentDescription("앱 버전 및 업데이트 확인");
        footer.setOnClickListener(view -> startActivity(new Intent(this, AppUpdateActivity.class)));
        LinearLayout bottom = Ui.column(this, 20);
        bottom.addView(footer);
        library.addFooterView(bottom, null, false);
        setContentView(library);
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
        imports.attach(this::renderImport);
        if (updateBanner != null) updateBanner.check();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("selected_pack", selectedPack);
        state.putInt("shown_import", shownImportGeneration);
        super.onSaveInstanceState(state);
    }

    @Override protected void onPause() {
        imports.detach();
        super.onPause();
    }

    @Override public Object onRetainNonConfigurationInstance() { return imports; }

    private void renderImport() {
        importButton.setEnabled(!imports.running);
        folderImportButton.setEnabled(!imports.running);
        if (imports.running) status.setText(imports.progress);
        else if (imports.result != null) {
            status.setText(imports.result.message);
            if (shownImportGeneration != imports.generation) {
                shownImportGeneration = imports.generation;
                if (imports.result.packId != null) selectedPack = imports.result.packId;
                refresh();
            }
        }
    }

    private void addPackButton(LinearLayout row, String label, Runnable action) {
        Button button = Ui.button(this, label, false, view -> action.run());
        button.setTextSize(12);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f);
        params.setMargins(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
        row.addView(button, params);
    }

    private void refresh() {
        List<StickerStore.Sticker> all = store.list();
        refreshing = true;
        visiblePacks = packs.listPacks(all);
        int selected = 0;
        List<String> titles = new ArrayList<>();
        for (int i = 0; i < visiblePacks.size(); i++) {
            StickerPackStore.Pack pack = visiblePacks.get(i);
            titles.add(pack.title + " · " + packs.members(pack.id, all).size());
            if (pack.id.equals(selectedPack)) selected = i;
        }
        selectedPack = visiblePacks.get(selected).id;
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, titles);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        packPicker.setAdapter(adapter);
        packPicker.setSelection(selected);
        List<StickerStore.Sticker> stickers = packs.members(selectedPack, all);
        count.setText(visiblePacks.get(selected).title + "  " + stickers.size() + " / 전체 " + all.size());
        libraryAdapter = new StickerRowsAdapter(this, stickers, this::preview, this::stickerActions);
        libraryAdapter.resize(library.getWidth() - library.getPaddingLeft() - library.getPaddingRight());
        library.setAdapter(libraryAdapter);
        refreshing = false;
    }

    private interface NameAction { void save(String value) throws IOException; }

    private void editName(String title, String initial, NameAction action) {
        EditText input = new EditText(this);
        input.setSingleLine(true); input.setText(initial); input.setSelectAllOnFocus(true);
        input.setContentDescription(title);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(input)
                .setNegativeButton("취소", null).setPositiveButton("저장", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                action.save(input.getText().toString()); dialog.dismiss();
            } catch (IllegalArgumentException exception) { input.setError(exception.getMessage()); }
            catch (IOException | IllegalStateException exception) { toast(exception.getMessage()); }
        }));
        dialog.show();
    }

    private void managePack() {
        StickerPackStore.Pack current = null;
        for (StickerPackStore.Pack pack : visiblePacks) if (pack.id.equals(selectedPack)) current = pack;
        if (current == null) return;
        StickerPackStore.Pack pack = current;
        String[] actions = StickerPackStore.DEFAULT.equals(pack.id)
                ? new String[]{"묶음 이름 바꾸기", "대표 이미지 선택"}
                : new String[]{"묶음 이름 바꾸기", "대표 이미지 선택", "묶음 삭제"};
        new AlertDialog.Builder(this).setTitle(pack.title).setItems(actions, (dialog, which) -> {
            if (which == 0) editName("묶음 이름 바꾸기", pack.title, title -> { packs.rename(pack.id, title); refresh(); });
            else if (which == 1) chooseCover(pack.id);
            else new AlertDialog.Builder(this).setTitle("묶음 삭제")
                    .setMessage("묶음만 삭제해요. 이미지는 ‘내 이모티콘’으로 이동해요.")
                    .setNegativeButton("취소", null).setPositiveButton("삭제", (confirm, ignored) -> {
                        try { packs.deletePack(pack.id); selectedPack = StickerPackStore.DEFAULT; refresh(); }
                        catch (IllegalArgumentException | IllegalStateException exception) { toast(exception.getMessage()); }
                    }).show();
        }).show();
    }

    private void chooseCover(String packId) {
        List<StickerStore.Sticker> members = packs.members(packId, store.list());
        if (members.isEmpty()) { toast("묶음에 이미지를 먼저 넣어 주세요."); return; }
        String[] names = new String[members.size()];
        for (int i = 0; i < names.length; i++) names[i] = members.get(i).name;
        new AlertDialog.Builder(this).setTitle("대표 이미지 선택").setItems(names, (dialog, which) -> {
            try { packs.setCover(packId, members.get(which).file.getName()); refresh(); }
            catch (IllegalArgumentException | IllegalStateException exception) { toast(exception.getMessage()); }
        }).setNegativeButton("취소", null).show();
    }

    private void selectMultiple() {
        List<StickerStore.Sticker> all = store.list();
        if (all.isEmpty()) { toast("이미지를 먼저 등록해 주세요."); return; }
        String[] names = new String[all.size()];
        boolean[] selected = new boolean[all.size()];
        for (int i = 0; i < all.size(); i++) {
            String packTitle = "";
            for (StickerPackStore.Pack pack : visiblePacks) {
                if (pack.id.equals(packs.packFor(all.get(i).file.getName()))) { packTitle = pack.title; break; }
            }
            names[i] = all.get(i).name + " · " + packTitle;
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("이동할 이모티콘 선택")
                .setMultiChoiceItems(names, selected, (choice, which, checked) -> selected[which] = checked)
                .setNegativeButton("취소", null).setPositiveButton("묶음 선택", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            List<String> fileNames = new ArrayList<>();
            for (int i = 0; i < selected.length; i++) if (selected[i]) fileNames.add(all.get(i).file.getName());
            if (fileNames.isEmpty()) { toast("이동할 이모티콘을 선택해 주세요."); return; }
            dialog.dismiss(); chooseDestination(fileNames);
        }));
        dialog.show();
    }

    private void chooseDestination(List<String> fileNames) {
        List<StickerPackStore.Pack> choices = packs.listPacks(store.list());
        String[] names = new String[choices.size()];
        for (int i = 0; i < names.length; i++) names[i] = choices.get(i).title;
        new AlertDialog.Builder(this).setTitle("이동할 묶음").setItems(names, (dialog, which) -> {
            try { String destination = choices.get(which).id; packs.assign(destination, fileNames); selectedPack = destination; refresh(); }
            catch (IllegalArgumentException | IllegalStateException exception) { toast(exception.getMessage()); }
        }).setNegativeButton("취소", null).show();
    }

    private void stickerActions(StickerStore.Sticker sticker) {
        new AlertDialog.Builder(this).setTitle(sticker.name)
                .setItems(new String[]{"이름 바꾸기", "묶음 이동", "대표 이미지로 지정", "삭제"}, (dialog, which) -> {
                    if (which == 0) {
                        String initial = sticker.name.replaceFirst("(?i)\\.(png|gif|webp|jpe?g)$", "");
                        if (initial.trim().isEmpty()) initial = "이모티콘";
                        editName("이모티콘 이름 바꾸기", initial, title -> { store.rename(sticker, title); refresh(); });
                    }
                    else if (which == 1) chooseDestination(Collections.singletonList(sticker.file.getName()));
                    else if (which == 2) {
                        try { packs.setCover(packs.packFor(sticker.file.getName()), sticker.file.getName()); refresh(); }
                        catch (IllegalArgumentException | IllegalStateException exception) { toast(exception.getMessage()); }
                    } else new AlertDialog.Builder(this).setTitle("이모티콘 삭제")
                            .setMessage(sticker.name + "을(를) 보관함에서 삭제할까요?")
                            .setNegativeButton("취소", null).setPositiveButton("삭제", (confirm, ignored) -> {
                                try { store.delete(sticker); refresh(); }
                                catch (IOException exception) { toast(exception.getMessage()); }
                            }).show();
                }).show();
    }

    private void pickImages() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .putExtra(Intent.EXTRA_MIME_TYPES,
                        new String[]{"image/png", "image/gif", "image/webp", "image/jpeg"});
        startActivityForResult(intent, PICK_IMAGES);
    }

    private void pickFolder() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), PICK_FOLDER);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || imports.running) return;
        FolderImporter importer = new FolderImporter(getApplicationContext());
        if (requestCode == PICK_FOLDER) {
            Uri tree = data.getData();
            if (tree != null) imports.start("폴더의 이모티콘을 가져오고 있어요…", () -> importer.importFolder(tree));
            return;
        }
        if (requestCode != PICK_IMAGES) return;
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;
        imports.start("이모티콘을 가져오고 있어요…", () -> importer.importImages(uris));
    }

    private void preview(StickerStore.Sticker sticker) {
        if (detailDialog != null) detailDialog.dismiss();
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setOwnerActivity(this);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);

        FrameLayout overlay = new FrameLayout(this);
        overlay.setContentDescription("미리보기 배경");
        overlay.setOnClickListener(view -> dialog.dismiss());
        ImageView image = new ImageView(this);
        image.setContentDescription("이모티콘 미리보기: " + sticker.name);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setClickable(true);
        int maxWidth = Math.max(1, getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 48));
        int maxHeight = Math.max(1, getResources().getDisplayMetrics().heightPixels - Ui.dp(this, 144));
        overlay.addView(image, new FrameLayout.LayoutParams(maxWidth, maxHeight, Gravity.CENTER));
        TextView close = Ui.text(this, "×", 32, true);
        close.setTextColor(Color.WHITE);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("미리보기 닫기");
        close.setOnClickListener(view -> dialog.dismiss());
        FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48), Gravity.TOP | Gravity.RIGHT);
        closeParams.setMargins(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        overlay.addView(close, closeParams);
        dialog.setContentView(overlay);
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        dialog.getWindow().setDimAmount(0.8f);
        AtomicReference<Future<?>> request = new AtomicReference<>();
        dialog.setOnDismissListener(ignored -> {
            if (detailDialog == dialog) detailDialog = null;
            Future<?> pending = request.getAndSet(null);
            if (pending != null) pending.cancel(true);
            detailMain.removeCallbacksAndMessages(dialog);
            Ui.stop(image);
            image.setImageDrawable(null);
        });
        detailDialog = dialog;
        dialog.show();
        dialog.getWindow().setLayout(-1, -1);
        request.set(detailDecodes.submit(() -> {
            try {
                Drawable drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(sticker.file), (decoder, info, source) -> {
                    int width = info.getSize().getWidth(), height = info.getSize().getHeight();
                    float scale = Math.min(1f, 1024f / Math.max(width, height));
                    decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
                });
                if (Thread.currentThread().isInterrupted()) return;
                detailMain.postAtTime(() -> {
                    if (!ownsPreview(dialog)) return;
                    int width = Math.max(1, drawable.getIntrinsicWidth()), height = Math.max(1, drawable.getIntrinsicHeight());
                    float scale = Math.min((float) maxWidth / width, (float) maxHeight / height);
                    image.setLayoutParams(new FrameLayout.LayoutParams(Math.max(1, Math.round(width * scale)),
                            Math.max(1, Math.round(height * scale)), Gravity.CENTER));
                    Ui.animate(image, drawable);
                }, dialog, SystemClock.uptimeMillis());
            } catch (IOException | RuntimeException exception) {
                detailMain.postAtTime(() -> {
                    if (!ownsPreview(dialog)) return;
                    dialog.dismiss();
                    toast("이미지를 열 수 없어요.");
                }, dialog, SystemClock.uptimeMillis());
            }
        }));
    }

    private boolean ownsPreview(Dialog dialog) {
        return detailDialog == dialog && dialog.isShowing() && !isDestroyed();
    }

    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }

    @Override protected void onDestroy() {
        if (updateBanner != null) updateBanner.close();
        if (detailDialog != null) detailDialog.dismiss();
        detailDecodes.shutdownNow();
        detailMain.removeCallbacksAndMessages(null);
        if (!isChangingConfigurations()) imports.close();
        super.onDestroy();
    }
}
