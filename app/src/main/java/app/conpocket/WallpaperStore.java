package app.conpocket;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.UUID;

/** Private, immutable image files. Theme selection belongs to the theme editor. */
public final class WallpaperStore {
    private final File directory;
    public WallpaperStore(Context context) { directory = new File(context.getFilesDir(), "wallpapers"); }

    public File resolve(String filename) throws IOException {
        if (filename == null || !filename.matches("[a-zA-Z0-9_-]{1,100}\\.png")) {
            throw new IOException("Invalid wallpaper filename");
        }
        File file = new File(directory, filename);
        if (!file.getCanonicalFile().getParentFile().equals(directory.getCanonicalFile())) {
            throw new IOException("Invalid wallpaper path");
        }
        return file;
    }

    public Bitmap read(String filename) {
        try {
            File file = resolve(filename);
            if (!file.isFile() || file.length() > 32L * 1024 * 1024) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options(); bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth > 2048 || bounds.outHeight > 2048) return null;
            return BitmapFactory.decodeFile(file.getPath());
        } catch (IOException | RuntimeException exception) { return null; }
    }

    public String save(Bitmap bitmap) throws IOException {
        if (bitmap == null || bitmap.isRecycled() || bitmap.getWidth() > 2048 || bitmap.getHeight() > 2048) {
            throw new IOException("Invalid wallpaper bitmap");
        }
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create wallpaper directory");
        String filename = UUID.randomUUID() + ".png";
        File destination = resolve(filename);
        File temporary = File.createTempFile("crop-", ".tmp", directory);
        boolean saved = false;
        try {
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new IOException("Cannot encode wallpaper");
                output.getFD().sync();
            }
            if (!temporary.renameTo(destination)) throw new IOException("Cannot save wallpaper");
            saved = true;
            return filename;
        } finally {
            if (!saved) temporary.delete();
        }
    }
}
