package app.conpocket;

import android.content.Context;
import android.net.Uri;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StickerPackStoreTest {
    private Context context;
    private StickerPackStore packs;
    private StickerStore.Sticker first, second;
    private List<StickerStore.Sticker> all;

    @Before public void setup() throws Exception {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("sticker_packs", Context.MODE_PRIVATE).edit().clear().commit();
        File directory = new File(context.getFilesDir(), "stickers");
        directory.mkdirs();
        first = sticker(directory, "11111111-1111-1111-1111-111111111111.png", "첫 이모티콘");
        second = sticker(directory, "22222222-2222-2222-2222-222222222222.gif", "둘째 이모티콘");
        all = Arrays.asList(first, second);
        packs = new StickerPackStore(context);
    }
    private StickerStore.Sticker sticker(File directory, String fileName, String title) throws Exception {
        File file = new File(directory, fileName);
        java.nio.file.Files.write(file.toPath(), new byte[]{1, 2, 3});
        return new StickerStore.Sticker(file, title, fileName.endsWith("gif") ? "image/gif" : "image/png");
    }
    @Test public void legacyImagesBelongToDefaultWithoutChangingTheirUris() {
        Uri before = first.uri();
        assertEquals(StickerPackStore.DEFAULT, packs.packFor(first.file.getName()));
        assertEquals(all, packs.members(StickerPackStore.DEFAULT, all));
        assertEquals(1, packs.listPacks(all).size());
        assertEquals("내 이모티콘", packs.listPacks(all).get(0).title);
        assertEquals(first.file.getName(), packs.listPacks(all).get(0).coverFile);
        assertEquals(before, first.uri());
    }
    @Test public void packNamesMembershipAndCoverSurviveRestartAndRenameKeepsId() {
        String id = packs.create("  웃긴 이모티콘  ");
        packs.assign(id, Arrays.asList(first.file.getName(), second.file.getName()));
        packs.setCover(id, second.file.getName());
        packs.rename(id, "고양이");
        StickerPackStore restored = new StickerPackStore(context);
        assertEquals(id, restored.packFor(first.file.getName()));
        assertEquals(all, restored.members(id, all));
        assertTrue(restored.members(StickerPackStore.DEFAULT, all).isEmpty());
        StickerPackStore.Pack pack = restored.listPacks(all).get(1);
        assertEquals(id, pack.id); assertEquals("고양이", pack.title);
        assertEquals(second.file.getName(), pack.coverFile);
    }
    @Test public void movingOrDeletingCoverFallsBackAndDeletingPackPreservesFiles() {
        String id = packs.create("움짤");
        packs.assign(id, Arrays.asList(first.file.getName(), second.file.getName()));
        packs.setCover(id, second.file.getName());
        packs.assign(StickerPackStore.DEFAULT, Collections.singletonList(second.file.getName()));
        assertEquals(first.file.getName(), packs.listPacks(all).get(1).coverFile);
        assertEquals("", packs.listPacks(Collections.singletonList(second)).get(1).coverFile);
        packs.deletePack(id);
        assertEquals(1, new StickerPackStore(context).listPacks(all).size());
        assertEquals(all, packs.members(StickerPackStore.DEFAULT, all));
        assertTrue(first.file.exists()); assertTrue(second.file.exists());
    }
    @Test public void duplicateTitlesStillHaveIndependentStableIds() {
        String a = packs.create("고양이"), b = packs.create("고양이");
        assertNotEquals(a, b);
        packs.assign(a, Collections.singletonList(first.file.getName()));
        packs.assign(b, Collections.singletonList(second.file.getName()));
        assertEquals(Collections.singletonList(first), packs.members(a, all));
        assertEquals(Collections.singletonList(second), packs.members(b, all));
    }
    @Test public void invalidPackChangesCannotLoseDefaultOrSelectForeignCover() {
        assertThrows(IllegalArgumentException.class, () -> packs.create("  "));
        assertThrows(IllegalArgumentException.class, () -> packs.deletePack(StickerPackStore.DEFAULT));
        String id = packs.create("새 묶음");
        assertThrows(IllegalArgumentException.class, () -> packs.setCover(id, first.file.getName()));
        assertThrows(IllegalArgumentException.class, () -> packs.assign("missing", Collections.singletonList(first.file.getName())));
        assertEquals(all, packs.members(StickerPackStore.DEFAULT, all));
    }
    @Test public void renamingStickerPreservesFileBytesAndContentUri() throws Exception {
        StickerStore store = new StickerStore(context);
        Uri original = first.uri();
        store.rename(first, "  검색할 새 이름  ");
        StickerStore.Sticker restored = new StickerStore(context).resolve(original);
        assertEquals("검색할 새 이름", restored.name);
        assertEquals(original, restored.uri()); assertEquals(first.file, restored.file);
        assertArrayEquals(new byte[]{1, 2, 3}, java.nio.file.Files.readAllBytes(restored.file.toPath()));
        assertThrows(IllegalArgumentException.class, () -> store.rename(restored, " "));
    }
    @Test public void creationAndMoveEnforce400UniqueMembersWithoutPartialChanges() throws Exception {
        List<String> files = new java.util.ArrayList<>();
        File directory = first.file.getParentFile();
        for (int i = 0; i < 400; i++) {
            String name = java.util.UUID.randomUUID() + ".png";
            new File(directory, name).createNewFile(); files.add(name);
        }
        String id = packs.create("가득 찬 묶음", files);
        assertThrows(IllegalArgumentException.class, () -> packs.assign(id, List.of(first.file.getName())));
        assertEquals(StickerPackStore.DEFAULT, packs.packFor(first.file.getName()));
        packs.assign(id, List.of(files.get(0), files.get(0)));
        List<String> tooMany = new java.util.ArrayList<>(files); tooMany.add(first.file.getName());
        assertThrows(IllegalArgumentException.class, () -> packs.create("초과", tooMany));
        assertEquals(2, packs.listPacks(new StickerStore(context).list()).size());
    }

    @Test public void deletingPackCannotOverflowDefaultPackOrLoseItsMembers() throws Exception {
        String id = packs.create("유지할 묶음", List.of(first.file.getName()));
        for (int i = 0; i < 399; i++) new File(first.file.getParentFile(), java.util.UUID.randomUUID() + ".png").createNewFile();
        assertThrows(IllegalArgumentException.class, () -> packs.deletePack(id));
        assertEquals(id, packs.packFor(first.file.getName())); assertTrue(first.file.exists());
    }

}
