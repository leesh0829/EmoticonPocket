package app.conpocket;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

final class LibraryTestSupport {
    static ListView list(Activity activity) { return activity.findViewById(android.R.id.list); }
    static List<StickerStore.Sticker> items(Activity activity) {
        ListView list = list(activity); assertNotNull(list);
        List<StickerStore.Sticker> result = new ArrayList<>();
        for (int i = 0; i < list.getCount(); i++) {
            if (list.getItemAtPosition(i) instanceof List<?> row)
                for (Object item : row) result.add((StickerStore.Sticker) item);
        }
        return result;
    }
    static View cell(Activity activity, StickerStore.Sticker sticker) {
        ListView list = list(activity); assertNotNull(list);
        for (int i = 0; i < list.getCount(); i++) {
            if (list.getItemAtPosition(i) instanceof List<?> row
                    && row.stream().anyMatch(item -> ((StickerStore.Sticker) item).file.equals(sticker.file))) {
                View cell = tagged(list.getAdapter().getView(i, null, list), sticker);
                assertNotNull(cell); return cell;
            }
        }
        throw new AssertionError("Image not in displayed pack: " + sticker.file);
    }
    private static View tagged(View view, StickerStore.Sticker sticker) {
        if (view.getTag() instanceof StickerStore.Sticker item && item.file.equals(sticker.file)) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = tagged(group.getChildAt(i), sticker); if (found != null) return found;
        }
        return null;
    }
}
