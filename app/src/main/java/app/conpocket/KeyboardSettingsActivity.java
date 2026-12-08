package app.conpocket;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.view.View;
import java.time.ZonedDateTime;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

public final class KeyboardSettingsActivity extends Activity {
    private MacroStore store;
    private KeyboardPreferences preferences;
    private GridLayout slots;
    private LinearLayout preview;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        store = new MacroStore(this);
        preferences = new KeyboardPreferences(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = Ui.column(this, 20);
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom()); return insets;
        });
        root.addView(Ui.text(this, "키보드 설정", 27, true));
        root.addView(Ui.button(this, "테마 꾸미기 · 색상 / 키캡 / 배경 이미지", true,
                view -> startActivity(new android.content.Intent(this, ThemeGalleryActivity.class))));
        addKeyboardOptions(root);
        root.addView(Ui.text(this, "엔터 길게 누르기 · 매크로 12칸", 19, true));
        root.addView(Ui.text(this, "칸을 눌러 문구 또는 등록한 이미지·이모티콘을 지정하세요.\n엔터를 누른 채 원하는 칸으로 움직이고 손을 떼면 입력돼요.\n입력만 하며 메시지를 자동 전송하지 않아요.", 13, false));
        slots = new GridLayout(this); slots.setColumnCount(3);
        root.addView(slots, new LinearLayout.LayoutParams(-1, -2));
        refreshSlots();
        root.addView(Ui.text(this, "숫자 길게 누르기 · 추가 문구", 19, true));
        root.addView(Ui.text(this, "기존 분수·기호는 유지하고 숫자마다 텍스트 문구를 3개씩 추가해요.", 13, false));
        GridLayout numbers = new GridLayout(this); numbers.setColumnCount(5);
        char[] digits = "1234567890".toCharArray();
        for (int i = 0; i < digits.length; i++) {
            char digit = digits[i];
            android.widget.Button button = Ui.button(this, String.valueOf(digit), false, view -> numberSlots(digit));
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = 0; params.height = Ui.dp(this, 50);
            params.columnSpec = GridLayout.spec(i % 5, 1f); params.rowSpec = GridLayout.spec(i / 5);
            params.setMargins(3, 4, 3, 4); numbers.addView(button, params);
        }
        root.addView(numbers, new LinearLayout.LayoutParams(-1, -2));
        root.addView(Ui.button(this, "저장됨 · 보관함으로 돌아가기", true, view -> finish()));
        setContentView(scroll);
    }
    private void addKeyboardOptions(LinearLayout root) {
        section(root, "한글 자판 · 화면 방향별 설정");
        root.addView(Ui.text(this, "세로와 가로 화면에서 사용할 자판을 각각 선택하세요.", 13, false));
        layoutChoice(root, false);
        layoutChoice(root, true);

        section(root, "키와 도구 모음");
        toggle(root, "숫자 행 표시", KeyboardPreferences.Toggle.NUMBER_ROW);
        toggle(root, "커서 이동 키 표시", KeyboardPreferences.Toggle.CURSOR_KEYS);
        toggle(root, "클립보드 버튼 표시", KeyboardPreferences.Toggle.CLIPBOARD_TAB);
        toggle(root, "스티커 버튼 표시", KeyboardPreferences.Toggle.STICKER_TAB);

        section(root, "키보드 높이");
        root.addView(Ui.text(this, "기본 높이는 100%예요. 70%부터 130%까지 조절할 수 있어요.", 13, false));
        heightControl(root, false);
        heightControl(root, true);
        toggle(root, "가로 화면 분할 키보드", KeyboardPreferences.Toggle.LANDSCAPE_SPLIT);
        root.addView(Ui.text(this, "분할은 가로 화면의 두벌식·단모음 자판에 적용돼요. 중앙에서 커서 이동과 선택·복사·붙여넣기를 사용할 수 있어요.", 13, false));

        section(root, "키 누르기 반응");
        toggle(root, "키 누를 때 진동", KeyboardPreferences.Toggle.VIBRATION);
        toggle(root, "키 누를 때 소리", KeyboardPreferences.Toggle.SOUND);
        toggle(root, "누른 키 확대 팝업", KeyboardPreferences.Toggle.KEY_POPUP);
        root.addView(Ui.text(this, "진동과 소리는 기본으로 꺼져 있어요. 길게 누르는 기호·매크로 메뉴는 확대 팝업 설정과 관계없이 사용할 수 있어요.", 13, false));

        section(root, "현재 시간·날짜 입력 형식");
        root.addView(Ui.text(this, "쉼표나 마침표를 길게 눌러 현재 시간·날짜를 입력하세요. 실제 손을 뗀 순간의 기기 시간대가 적용돼요. 올바른 형식은 바로 저장돼요.", 13, false));
        patternControl(root, true);
        patternControl(root, false);
        root.addView(Ui.text(this, "형식 도움말\na: 오전/오후 · hh: 12시간 · HH: 24시간 · mm: 분 · ss: 초\nyyyy: 연도 · MM: 월 · dd: 일 · E: 요일\n예: a hh:mm / yyyy-MM-dd E요일\n고정 영문은 작은따옴표로 감싸세요. 예: HH:mm 'KST'", 13, false));
    }

    private void section(LinearLayout root, String label) {
        TextView heading = Ui.text(this, label, 19, true);
        heading.setPadding(0, Ui.dp(this, 22), 0, Ui.dp(this, 8));
        root.addView(heading);
    }

    private void layoutChoice(LinearLayout root, boolean landscape) {
        String orientation = landscape ? "landscape" : "portrait";
        String label = landscape ? "가로 화면 자판" : "세로 화면 자판";
        root.addView(Ui.text(this, label, 15, true));
        KoreanLayout.Type[] types = KoreanLayout.Type.values();
        String[] titles = new String[types.length];
        for (int i = 0; i < types.length; i++) titles[i] = types[i].title;
        Spinner choices = new Spinner(this);
        choices.setTag("keyboard.layout." + orientation);
        choices.setContentDescription(label);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, titles);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        choices.setAdapter(adapter);
        choices.setSelection(preferences.layout(landscape).ordinal());
        choices.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                preferences.setLayout(landscape, types[position]);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        root.addView(choices, new LinearLayout.LayoutParams(-1, Ui.dp(this, 52)));
    }

    private void toggle(LinearLayout root, String label, KeyboardPreferences.Toggle setting) {
        Switch control = new Switch(this);
        control.setText(label); control.setTextSize(15); control.setTextColor(Ui.INK);
        control.setTag("keyboard.toggle." + setting.name());
        control.setContentDescription(label);
        control.setMinHeight(Ui.dp(this, 48));
        control.setChecked(preferences.enabled(setting));
        control.setOnCheckedChangeListener((button, checked) -> preferences.setEnabled(setting, checked));
        root.addView(control, new LinearLayout.LayoutParams(-1, -2));
    }

    private void heightControl(LinearLayout root, boolean landscape) {
        String title = landscape ? "가로 화면 높이" : "세로 화면 높이";
        TextView value = Ui.text(this, title + " · " + preferences.heightPercent(landscape) + "%", 15, false);
        root.addView(value);
        SeekBar slider = new SeekBar(this);
        slider.setTag("keyboard.height." + (landscape ? "landscape" : "portrait"));
        slider.setContentDescription(title);
        slider.setMax(60); slider.setProgress(preferences.heightPercent(landscape) - 70);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int percent = progress + 70;
                preferences.setHeightPercent(landscape, percent);
                value.setText(title + " · " + percent + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        root.addView(slider, new LinearLayout.LayoutParams(-1, Ui.dp(this, 48)));
    }

    private void patternControl(LinearLayout root, boolean time) {
        String title = time ? "시간 형식" : "날짜 형식";
        root.addView(Ui.text(this, title, 15, true));
        EditText field = new EditText(this);
        field.setSingleLine(true); field.setTextSize(15); field.setTextColor(Ui.INK);
        field.setTag("keyboard.pattern." + (time ? "time" : "date"));
        field.setContentDescription(title);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setText(time ? preferences.timePattern() : preferences.datePattern());
        root.addView(field, new LinearLayout.LayoutParams(-1, -2));
        TextView preview = Ui.text(this, "", 14, false);
        preview.setTag("keyboard.preview." + (time ? "time" : "date"));
        preview.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(preview);
        Runnable refresh = () -> {
            String pattern = field.getText().toString();
            if (!DateTimeShortcuts.valid(pattern)) {
                field.setError("형식을 확인해 주세요. 예: HH:mm 또는 yyyy-MM-dd");
                preview.setText("형식이 올바르지 않아 저장하지 않았어요. 아래 형식 도움말을 확인해 주세요.");
                return;
            }
            field.setError(null);
            if (time) preferences.setTimePattern(pattern); else preferences.setDatePattern(pattern);
            ZonedDateTime now = ZonedDateTime.now();
            preview.setText("미리보기 · " + (time ? DateTimeShortcuts.time(pattern, now) : DateTimeShortcuts.date(pattern, now)));
        };
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { refresh.run(); }
            @Override public void afterTextChanged(Editable text) { }
        });
        refresh.run();
    }

    private void numberSlots(char digit) {
        String[] labels = new String[MacroStore.PER_NUMBER];
        for (int i = 0; i < labels.length; i++) {
            MacroStore.Slot slot = store.getNumber(digit, i);
            labels[i] = (i + 1) + " · " + (slot.isEmpty() ? "미설정" : slot.title());
        }
        new AlertDialog.Builder(this).setTitle("숫자 " + digit + " · 문구 3개")
                .setItems(labels, (dialog, which) -> editNumber(digit, which)).setNegativeButton("닫기", null).show();
    }
    private void editNumber(char digit, int index) {
        MacroStore.Slot slot = store.getNumber(digit, index);
        LinearLayout form = Ui.column(this, 16);
        EditText label = new EditText(this); label.setHint("팝업에 보일 짧은 이름"); label.setSingleLine(true);
        label.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)}); label.setText(slot.label); form.addView(label);
        EditText text = new EditText(this); text.setHint("저장할 텍스트 문구"); text.setMinLines(3);
        text.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10000)}); text.setText(slot.text); form.addView(text);
        ScrollView wrapper = new ScrollView(this); wrapper.addView(form);
        new AlertDialog.Builder(this).setTitle("숫자 " + digit + " · 문구 " + (index + 1)).setView(wrapper)
                .setNegativeButton("취소", null).setNeutralButton("비우기", (dialog, which) -> store.saveNumber(digit, index, "", ""))
                .setPositiveButton("저장", (dialog, which) -> store.saveNumber(digit, index, label.getText().toString(), text.getText().toString()))
                .show();
    }

    private void showPreview() {
        KeyboardTheme theme = store.theme();
        preview.removeAllViews(); preview.setBackgroundColor(theme.surface);
        for (String value : new String[]{"가", "A", "1", "↵"}) {
            TextView key = Ui.text(this, value, 23, false);
            key.setTextColor(theme.ink); key.setGravity(android.view.Gravity.CENTER);
            android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
            background.setColor(theme.key); background.setCornerRadius(Ui.dp(this, 6)); key.setBackground(background);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1f);
            params.setMargins(4, 0, 4, 0); preview.addView(key, params);
        }
    }

    private void refreshSlots() {
        slots.removeAllViews();
        for (int i = 0; i < MacroStore.COUNT; i++) {
            MacroStore.Slot slot = store.get(i);
            android.widget.Button button = Ui.button(this,
                    (i + 1) + " · " + (slot.isEmpty() ? "미설정" : slot.title()) + (slot.isImage() ? " ▧" : ""),
                    false, view -> edit(slot.index));
            button.setMaxLines(2); button.setTextSize(12);
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = 0; params.height = Ui.dp(this, 64);
            params.columnSpec = GridLayout.spec(i % 3, 1f); params.rowSpec = GridLayout.spec(i / 3);
            params.setMargins(3, 4, 3, 4); slots.addView(button, params);
        }
    }

    private void edit(int index) {
        MacroStore.Slot slot = store.get(index);
        LinearLayout form = Ui.column(this, 16);
        EditText title = new EditText(this); title.setSingleLine(true); title.setHint("짧은 이름"); title.setText(slot.label);
        title.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)}); form.addView(title);
        RadioGroup kind = new RadioGroup(this); kind.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton textType = new RadioButton(this); textType.setId(1); textType.setText("텍스트"); kind.addView(textType);
        RadioButton imageType = new RadioButton(this); imageType.setId(2); imageType.setText("이미지 · 이모티콘"); kind.addView(imageType);
        form.addView(kind);
        EditText text = new EditText(this); text.setHint("입력할 문구 · 줄바꿈도 저장돼요"); text.setMinLines(3);
        text.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10000)}); text.setText(slot.text); form.addView(text);
        String[] file = {slot.file};
        TextView selected = Ui.text(this, slot.isImage() ? "등록된 이미지가 선택되어 있어요." : "선택한 이미지 없음", 13, false);
        form.addView(selected);
        android.widget.Button choose = Ui.button(this, "보관함에서 이미지 선택", false, view -> {
            List<StickerStore.Sticker> images = new StickerStore(this).list();
            if (images.isEmpty()) { toast("보관함에 이미지·GIF를 먼저 등록해 주세요."); return; }
            String[] names = images.stream().map(image -> image.name).toArray(String[]::new);
            new AlertDialog.Builder(this).setTitle("매크로 이미지 선택").setItems(names, (dialog, which) -> {
                file[0] = images.get(which).file.getName(); selected.setText(images.get(which).name); kind.check(2);
            }).setNegativeButton("취소", null).show();
        });
        form.addView(choose);
        kind.setOnCheckedChangeListener((group, checked) -> {
            boolean image = checked == 2;
            text.setVisibility(image ? android.view.View.GONE : android.view.View.VISIBLE);
            selected.setVisibility(image ? android.view.View.VISIBLE : android.view.View.GONE);
            choose.setVisibility(image ? android.view.View.VISIBLE : android.view.View.GONE);
        });
        kind.check(slot.isImage() ? 2 : 1);
        ScrollView wrapper = new ScrollView(this); wrapper.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("매크로 " + (index + 1))
                .setView(wrapper).setNegativeButton("취소", null).setNeutralButton("비우기", (d, which) -> {
                    store.save(index, "", "", ""); refreshSlots();
                }).setPositiveButton("저장", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            boolean image = kind.getCheckedRadioButtonId() == 2;
            if (image && file[0].isEmpty()) { toast("이미지를 먼저 선택해 주세요."); return; }
            store.save(index, title.getText().toString(), text.getText().toString(), image ? file[0] : "");
            refreshSlots(); dialog.dismiss();
        }));
        dialog.show();
    }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
}
