package app.conpocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.database.Cursor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

final class StickerStore {
    static final String AUTHORITY = "app.conpocket.stickers";
    private static final int MAX_CLIPBOARD_COUNT = 100;
    static final long MAX_BYTES = 12L * 1024 * 1024;
    private final Context context;
    private final File directory;
    private final SharedPreferences names;
    private final String collection;

    static final class Sticker {
        final File file;
        final String name;
        final String mime;
        final String collection;

        Sticker(File file, String name, String mime) {
            this(file, name, mime, "stickers");
        }
        Sticker(File file, String name, String mime, String collection) {
            this.file = file;
            this.name = name;
            this.mime = mime;
            this.collection = collection;
        }

        Uri uri() {
            return new Uri.Builder().scheme("content").authority(AUTHORITY)
                    .appendPath(collection).appendPath(file.getName()).build();
        }
    }

    StickerStore(Context context) {
        this(context, "stickers");
    }
    StickerStore(Context context, String collection) {
        if (!collection.equals("stickers") && !collection.equals("clipboard-images")) {
            throw new IllegalArgumentException("Unknown collection");
        }
        this.context = context.getApplicationContext();
        this.collection = collection;
        directory = new File(this.context.getFilesDir(), collection);
        names = this.context.getSharedPreferences(collection.equals("stickers") ? "sticker_names" : "clipboard_image_names", Context.MODE_PRIVATE);
    }

    List<Sticker> list() {
        File[] files = directory.listFiles(file -> file.isFile() && mimeFor(file.getName()) != null);
        List<Sticker> result = new ArrayList<>();
        if (files == null) return result;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed()
                .thenComparing(File::getName));
        for (File file : files) {
            result.add(new Sticker(file, names.getString(file.getName(), "이모티콘"),
                    mimeFor(file.getName()), collection));
        }
        return result;
    }

    // Copy the original bytes, including GIF/WebP animation, into app-private storage.
    synchronized Sticker importUri(Uri uri) throws IOException {
        return importUri(uri, displayName(uri));
    }

    synchronized Sticker importUri(Uri uri, String originalName) throws IOException {
        // Sticker capacity belongs to each pack, including the default pack. Folder
        // imports stage files here before publishing their destination membership.
        if (collection.equals("clipboard-images") && list().size() >= MAX_CLIPBOARD_COUNT)
            throw new IOException("클립보드 이미지 저장 한도에 도달했어요.");
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("저장 공간을 만들 수 없어요.");
        }
        File temporary = File.createTempFile("import-", ".tmp", context.getCacheDir());
        try {
            try (InputStream input = context.getContentResolver().openInputStream(uri);
                 FileOutputStream output = new FileOutputStream(temporary)) {
                if (input == null) throw new IOException("파일을 열 수 없어요.");
                byte[] buffer = new byte[16384];
                long count = 0;
                int length;
                while ((length = input.read(buffer)) != -1) {
                    count += length;
                    if (count > MAX_BYTES) throw new IOException("파일당 12MB까지 등록할 수 있어요.");
                    output.write(buffer, 0, length);
                }
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(temporary.getAbsolutePath(), bounds);
            String extension = extensionFor(bounds.outMimeType);
            if (extension == null || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw new IOException("PNG, GIF, WebP, JPG 이미지만 등록할 수 있어요.");
            }
            if (bounds.outWidth > 4096 || bounds.outHeight > 4096) {
                throw new IOException("가로·세로 4096px 이하의 이미지를 사용해 주세요.");
            }
            Bitmap check = ImageDecoder.decodeBitmap(ImageDecoder.createSource(temporary),
                    (decoder, info, source) -> decoder.setTargetSize(32, 32));
            check.recycle();
            File destination = new File(directory, UUID.randomUUID() + extension);
            if (originalName == null) originalName = "";
            String displayName = originalName.isEmpty() ? "이모티콘" : originalName;
            if (!temporary.renameTo(destination)) throw new IOException("파일을 저장하지 못했어요.");
            names.edit().putString(destination.getName(), displayName)
                    .putString("source:" + destination.getName(), originalName).apply();
            return new Sticker(destination, displayName, bounds.outMimeType, collection);
        } finally {
            if (temporary.exists()) temporary.delete();
        }
    }

    void rename(Sticker sticker, String title) throws IOException {
        if (title == null || title.trim().isEmpty()) throw new IllegalArgumentException("이름을 입력해 주세요.");
        Sticker stored = resolve(sticker.uri());
        if (!stored.file.getCanonicalFile().equals(sticker.file.getCanonicalFile())) {
            throw new IOException("이미지를 찾을 수 없어요.");
        }
        SharedPreferences.Editor editor = names.edit().putString(stored.file.getName(), title.trim());
        String sourceKey = "source:" + stored.file.getName();
        if (!names.contains(sourceKey)) editor.putString(sourceKey, sourceName(stored));
        if (!editor.commit()) {
            throw new IOException("이름을 저장하지 못했어요.");
        }
    }

    void delete(Sticker sticker) throws IOException {
        if (!sticker.file.delete()) throw new IOException("파일을 삭제하지 못했어요.");
        context.revokeUriPermission(sticker.uri(), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        names.edit().remove(sticker.file.getName()).remove("source:" + sticker.file.getName()).apply();
    }

    Sticker resolve(Uri uri) throws IOException {
        List<String> segments = uri.getPathSegments();
        if (!"content".equals(uri.getScheme()) || !AUTHORITY.equals(uri.getAuthority())
                || segments.size() != 2 || !collection.equals(segments.get(0))) {
            throw new IOException("Invalid sticker URI");
        }
        String name = segments.get(1);
        if (!name.matches("[0-9a-f-]{36}\\.(png|gif|webp|jpg)")) {
            throw new IOException("Invalid sticker name");
        }
        File file = new File(directory, name);
        if (!file.getCanonicalFile().getParentFile().equals(directory.getCanonicalFile())
                || !file.isFile()) throw new IOException("Sticker not found");
        return new Sticker(file, names.getString(name, "이모티콘"), mimeFor(name), collection);
    }

    String sourceName(Sticker sticker) {
        String name = names.getString("source:" + sticker.file.getName(), null);
        if (name != null) return name;
        // Before original names were recorded, the display name was the filename.
        name = names.getString(sticker.file.getName(), "");
        return "이모티콘".equals(name) ? "" : name;
    }

    String displayName(Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && !name.trim().isEmpty()) return name;
            }
        } catch (RuntimeException ignored) {
            // Display names are optional; importing does not depend on provider metadata.
        }
        return "";
    }

    private static String extensionFor(String mime) {
        if (mime == null) return null;
        return switch (mime) {
            case "image/png" -> ".png";
            case "image/gif" -> ".gif";
            case "image/webp" -> ".webp";
            case "image/jpeg" -> ".jpg";
            default -> null;
        };
    }

    private static String mimeFor(String name) {
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".gif")) return "image/gif";
        if (name.endsWith(".webp")) return "image/webp";
        if (name.endsWith(".jpg")) return "image/jpeg";
        return null;
    }
}
