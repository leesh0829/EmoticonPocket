package app.conpocket;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;

/** Pack membership is metadata only: original image files and content URIs never move. */
final class StickerPackStore {
    static final String DEFAULT = "default";
    static final int MAX_COUNT = 400;
    static final String CAPACITY_MESSAGE = "한 묶음에는 최대 400개까지 등록할 수 있어요.";
    private static final Object MUTATIONS = new Object();
    private final SharedPreferences preferences;
    private final Context context;

    static final class Pack {
        final String id, title, coverFile;
        Pack(String id, String title, String coverFile) {
            this.id = id; this.title = title; this.coverFile = coverFile;
        }
    }

    StickerPackStore(Context context) {
        this.context = context.getApplicationContext();
        preferences = this.context.getSharedPreferences("sticker_packs", Context.MODE_PRIVATE);
    }

    List<Pack> listPacks(List<StickerStore.Sticker> all) {
        List<Pack> result = new ArrayList<>();
        for (String id : ids()) {
            List<StickerStore.Sticker> members = members(id, all);
            String cover = preferences.getString("cover:" + id, "");
            boolean exists = false;
            for (StickerStore.Sticker sticker : members) {
                if (sticker.file.getName().equals(cover)) { exists = true; break; }
            }
            if (!exists) cover = members.isEmpty() ? "" : members.get(0).file.getName();
            result.add(new Pack(id, preferences.getString("title:" + id, "내 이모티콘"), cover));
        }
        return result;
    }

    List<StickerStore.Sticker> members(String packId, List<StickerStore.Sticker> all) {
        List<StickerStore.Sticker> result = new ArrayList<>();
        for (StickerStore.Sticker sticker : all) {
            if (packId.equals(packFor(sticker.file.getName()))) result.add(sticker);
        }
        return result;
    }

    String packFor(String fileName) {
        String id = preferences.getString("member:" + fileName, DEFAULT);
        return exists(id) ? id : DEFAULT;
    }

    String create(String title) { return create(title, Collections.emptyList()); }

    String create(String title, List<String> fileNames) {
        synchronized (MUTATIONS) {
            String cleaned = title(title);
            validateFiles(fileNames);
            if (new HashSet<>(fileNames).size() > MAX_COUNT) throw new IllegalArgumentException(CAPACITY_MESSAGE);
            String id = UUID.randomUUID().toString();
            String order = preferences.getString("order", "");
            SharedPreferences.Editor editor = preferences.edit()
                    .putString("order", order.isEmpty() ? id : order + "\n" + id).putString("title:" + id, cleaned);
            for (String fileName : fileNames) editor.putString("member:" + fileName, id);
            if (!fileNames.isEmpty()) editor.putString("cover:" + id, fileNames.get(0));
            save(editor);
            return id;
        }
    }

    void rename(String id, String title) {
        synchronized (MUTATIONS) {
            requirePack(id);
            save(preferences.edit().putString("title:" + id, title(title)));
        }
    }

    private static void validateFiles(List<String> fileNames) {
        if (fileNames == null) throw new IllegalArgumentException("올바른 이미지 파일을 선택해 주세요.");
        for (String fileName : fileNames) {
            if (fileName == null || fileName.isEmpty() || fileName.contains("/") || fileName.contains("\\")) {
                throw new IllegalArgumentException("올바른 이미지 파일을 선택해 주세요.");
            }
        }
    }

    void assign(String packId, List<String> fileNames) {
        synchronized (MUTATIONS) {
            requirePack(packId);
            validateFiles(fileNames);
            checkCapacity(packId, fileNames);
            SharedPreferences.Editor editor = preferences.edit();
            for (String fileName : fileNames) {
                if (DEFAULT.equals(packId)) editor.remove("member:" + fileName);
                else editor.putString("member:" + fileName, packId);
            }
            save(editor);
        }
    }

    void setCover(String packId, String filename) {
        synchronized (MUTATIONS) {
            requirePack(packId);
            if (filename == null || filename.isEmpty() || !packId.equals(packFor(filename))) {
                throw new IllegalArgumentException("묶음 안의 이미지를 선택해 주세요.");
            }
            save(preferences.edit().putString("cover:" + packId, filename));
        }
    }

    void deletePack(String id) {
        synchronized (MUTATIONS) {
            requirePack(id);
            if (DEFAULT.equals(id)) throw new IllegalArgumentException("기본 묶음은 삭제할 수 없어요.");
            List<String> returning = new ArrayList<>();
            for (StickerStore.Sticker sticker : members(id, new StickerStore(context).list())) returning.add(sticker.file.getName());
            checkCapacity(DEFAULT, returning);
            List<String> remaining = ids(); remaining.remove(id); remaining.remove(DEFAULT);
            SharedPreferences.Editor editor = preferences.edit().putString("order", String.join("\n", remaining))
                    .remove("title:" + id).remove("cover:" + id);
            for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
                if (entry.getKey().startsWith("member:") && id.equals(entry.getValue())) editor.remove(entry.getKey());
            }
            save(editor);
        }
    }

    private void checkCapacity(String packId, List<String> additions) {
        Set<String> files = new HashSet<>();
        for (StickerStore.Sticker sticker : members(packId, new StickerStore(context).list())) files.add(sticker.file.getName());
        files.addAll(additions);
        if (files.size() > MAX_COUNT) throw new IllegalArgumentException(CAPACITY_MESSAGE);
    }

    private List<String> ids() {
        List<String> result = new ArrayList<>(); result.add(DEFAULT);
        String order = preferences.getString("order", "");
        for (String id : order.split("\n")) {
            if (!id.isEmpty() && !result.contains(id) && preferences.contains("title:" + id)) result.add(id);
        }
        return result;
    }

    private boolean exists(String id) { return id != null && (DEFAULT.equals(id) || ids().contains(id)); }
    private void requirePack(String id) {
        if (!exists(id)) throw new IllegalArgumentException("묶음을 찾을 수 없어요.");
    }
    private static String title(String value) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException("이름을 입력해 주세요.");
        return value.trim();
    }
    private void save(SharedPreferences.Editor editor) {
        // This private preference file contains string metadata only. A failed disk commit
        // still changes SharedPreferences in memory, so restore the previous snapshot too.
        Map<String, ?> before = preferences.getAll();
        if (!editor.commit()) {
            SharedPreferences.Editor rollback = preferences.edit().clear();
            for (Map.Entry<String, ?> entry : before.entrySet()) rollback.putString(entry.getKey(), (String) entry.getValue());
            rollback.commit();
            throw new IllegalStateException("묶음 정보를 저장하지 못했어요.");
        }
    }
}
