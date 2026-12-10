package app.conpocket;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One immutable name snapshot per search session, without storage reads while typing. */
final class EmoticonSearchIndex {
    final List<StickerPackStore.Pack> packs;
    private final List<StickerStore.Sticker> items;
    private final List<String> packKeys = new ArrayList<>(), itemKeys = new ArrayList<>();

    EmoticonSearchIndex(List<StickerPackStore.Pack> packs, List<StickerStore.Sticker> items) {
        this.packs = new ArrayList<>(packs); this.items = new ArrayList<>(items);
        for (StickerPackStore.Pack pack : packs) packKeys.add(key(pack.title));
        for (StickerStore.Sticker item : items) itemKeys.add(key(item.name));
    }
    static String key(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC).toLowerCase(Locale.ROOT).trim();
    }
    boolean packMatches(int position, String query) { return packKeys.get(position).contains(query); }
    List<StickerStore.Sticker> find(String query) {
        List<StickerStore.Sticker> found = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) if (itemKeys.get(i).contains(query)) found.add(items.get(i));
        return found;
    }
}
