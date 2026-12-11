package app.conpocket;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.FileNotFoundException;
import java.io.IOException;

/** Read-only access to a single selected sticker, protected by temporary URI grants. */
public final class StickerProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    private StickerStore.Sticker find(Uri uri) throws FileNotFoundException {
        try {
            String collection = uri.getPathSegments().isEmpty() ? "" : uri.getPathSegments().get(0);
            return new StickerStore(getContext(), collection).resolve(uri);
        } catch (IOException | IllegalArgumentException exception) {
            throw new FileNotFoundException(exception.getMessage());
        }
    }

    @Override public String getType(Uri uri) {
        try { return find(uri).mime; }
        catch (FileNotFoundException exception) { return null; }
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read-only provider");
        return ParcelFileDescriptor.open(find(uri).file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        try {
            StickerStore.Sticker sticker = find(uri);
            String[] columns = projection == null
                    ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
            MatrixCursor cursor = new MatrixCursor(columns);
            Object[] row = new Object[columns.length];
            for (int index = 0; index < columns.length; index++) {
                // A display title can omit the suffix or contain characters that receivers
                // cannot parse as a file URL. Keep transport names unique, ASCII and typed.
                if (OpenableColumns.DISPLAY_NAME.equals(columns[index])) row[index] = sticker.file.getName();
                if (OpenableColumns.SIZE.equals(columns[index])) row[index] = sticker.file.length();
            }
            cursor.addRow(row);
            return cursor;
        } catch (FileNotFoundException exception) {
            return null;
        }
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw readOnly(); }
    @Override public int update(Uri uri, ContentValues values, String s, String[] args) { throw readOnly(); }
    @Override public int delete(Uri uri, String s, String[] args) { throw readOnly(); }
    private UnsupportedOperationException readOnly() {
        return new UnsupportedOperationException("Read-only provider");
    }
}
