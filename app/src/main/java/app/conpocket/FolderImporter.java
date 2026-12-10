package app.conpocket;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.Set;

/** Copies selected documents into app storage before publishing their pack metadata. */
final class FolderImporter {
    static final class Result {
        final String packId, message;
        Result(String packId, String message) { this.packId = packId; this.message = message; }
    }
    private static final class Entry {
        final String id, name;
        Entry(String id, String name) { this.id = id; this.name = name; }
    }
    private static final Object IMPORTS = new Object();
    private final ContentResolver resolver;
    private final StickerStore store;
    private final StickerPackStore packs;

    FolderImporter(Context context) {
        Context app = context.getApplicationContext();
        resolver = app.getContentResolver(); store = new StickerStore(app); packs = new StickerPackStore(app);
    }

    Result importFolder(Uri tree) throws IOException {
        try {
            if (tree == null || !"content".equals(tree.getScheme()) || !DocumentsContract.isTreeUri(tree))
                throw new IOException("폴더를 다시 선택해 주세요.");
            String rootId = DocumentsContract.getTreeDocumentId(tree);
            Uri root = DocumentsContract.buildDocumentUriUsingTree(tree, rootId);
            String title;
            try (Cursor cursor = resolver.query(root, new String[]{Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE}, null, null, null)) {
                if (cursor == null || !cursor.moveToFirst() || !Document.MIME_TYPE_DIR.equals(cursor.getString(1)))
                    throw new IOException("선택한 폴더를 읽을 수 없어요. 폴더를 다시 선택해 주세요.");
                title = cursor.getString(0);
            }
            if (title == null || title.trim().isEmpty()) title = "가져온 이모티콘";
            List<Entry> entries = new ArrayList<>();
            int skipped = 0;
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId);
            try (Cursor cursor = resolver.query(children,
                    new String[]{Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE}, null, null, null)) {
                if (cursor == null) throw new IOException("폴더 안의 파일을 읽을 수 없어요. 폴더를 다시 선택해 주세요.");
                Bundle extras = cursor.getExtras();
                if (extras != null && extras.getBoolean(DocumentsContract.EXTRA_LOADING))
                    throw new IOException("폴더의 파일 목록을 불러오는 중이에요. 잠시 후 다시 선택해 주세요.");
                while (cursor.moveToNext()) {
                    String id = cursor.getString(0), name = cursor.getString(1), mime = cursor.getString(2);
                    if (id == null || id.isEmpty() || Document.MIME_TYPE_DIR.equals(mime) || !image(name, mime)) { skipped++; continue; }
                    entries.add(new Entry(id, name == null ? "" : name));
                }
            }
            entries.sort(Comparator.comparing((Entry entry) -> entry.name, String.CASE_INSENSITIVE_ORDER).thenComparing(entry -> entry.id));
            List<Uri> uris = new ArrayList<>();
            List<String> originalNames = new ArrayList<>();
            for (Entry entry : entries) {
                uris.add(DocumentsContract.buildDocumentUriUsingTree(tree, entry.id)); originalNames.add(entry.name);
            }
            if (uris.isEmpty()) return new Result(null, "폴더 안에 등록할 이미지가 없어요." + (skipped > 0 ? " · " + skipped + "개 제외" : ""));
            return copy(uris, title.trim(), skipped, originalNames);
        } catch (SecurityException exception) {
            throw new IOException("폴더 접근 권한이 없어요. 폴더를 다시 선택해 주세요.", exception);
        } catch (IllegalArgumentException exception) {
            throw new IOException("폴더를 읽을 수 없어요. 폴더를 다시 선택해 주세요.", exception);
        }
    }

    Result importImages(List<Uri> uris) throws IOException { return copy(uris, null, 0, null); }

    private Result copy(List<Uri> uris, String title, int skipped, List<String> originalNames) throws IOException {
        synchronized (IMPORTS) { return copyIntoPack(uris, title, skipped, originalNames); }
    }

    private Result copyIntoPack(List<Uri> uris, String title, int skipped, List<String> originalNames) throws IOException {
        List<StickerStore.Sticker> all = store.list();
        String destination = title == null ? StickerPackStore.DEFAULT : null;
        if (title != null) {
            for (StickerPackStore.Pack pack : packs.listPacks(all)) {
                if (title.equals(pack.title)) { destination = pack.id; break; }
            }
        }
        List<StickerStore.Sticker> members = destination == null ? new ArrayList<>() : packs.members(destination, all);
        int available = Math.max(0, StickerPackStore.MAX_COUNT - members.size());
        Set<String> registeredNames = new HashSet<>();
        if (title != null) for (StickerStore.Sticker sticker : members) {
            String name = store.sourceName(sticker);
            if (!name.isEmpty()) registeredNames.add(name);
        }
        List<StickerStore.Sticker> copied = new ArrayList<>();
        int duplicates = 0, failed = 0;
        String reason = "";
        for (int index = 0; index < uris.size(); index++) {
            Uri uri = uris.get(index);
            String name = title == null ? "" : originalNames.get(index);
            if (!name.isEmpty() && registeredNames.contains(name)) { duplicates++; continue; }
            if (copied.size() >= available) {
                failed++; if (reason.isEmpty()) reason = StickerPackStore.CAPACITY_MESSAGE;
                continue;
            }
            try {
                StickerStore.Sticker sticker = title == null ? store.importUri(uri) : store.importUri(uri, name);
                copied.add(sticker);
                if (!name.isEmpty()) registeredNames.add(name);
            } catch (IOException | RuntimeException exception) {
                failed++;
                if (reason.isEmpty()) reason = exception.getMessage() == null ? "읽을 수 없는 이미지가 있어요." : exception.getMessage();
            }
        }
        String packId = copied.isEmpty() && duplicates == 0 ? null : destination;
        if (!copied.isEmpty()) {
            try {
                List<String> files = new ArrayList<>();
                for (StickerStore.Sticker sticker : copied) files.add(sticker.file.getName());
                if (destination == null) packId = packs.create(title, files);
                else { packs.assign(destination, files); packId = destination; }
            } catch (RuntimeException exception) {
                IOException failure = new IOException("이모티콘 묶음을 저장하지 못했어요. 다시 시도해 주세요.", exception);
                for (StickerStore.Sticker sticker : copied) {
                    try { store.delete(sticker); } catch (IOException | RuntimeException cleanup) { failure.addSuppressed(cleanup); }
                }
                throw failure;
            }
        }
        String message = (title == null ? "" : title + " · ") + copied.size() + "개 등록";
        if (duplicates > 0) message += " · " + duplicates + "개 중복 건너뜀";
        if (failed > 0) message += " · " + failed + "개 실패";
        if (skipped > 0) message += " · " + skipped + "개 제외";
        if (!reason.isEmpty()) message += "\n" + reason;
        return new Result(packId, message);
    }

    private static boolean image(String name, String mime) {
        if ("image/png".equals(mime) || "image/gif".equals(mime) || "image/webp".equals(mime) || "image/jpeg".equals(mime)) return true;
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".png") || lower.endsWith(".gif") || lower.endsWith(".webp") || lower.endsWith(".jpg") || lower.endsWith(".jpeg");
    }
}
