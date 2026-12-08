package app.conpocket;

import java.io.IOException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class UpdateManifestTest {
    static final String APK = "https://github.com/leesh0829/EmoticonPocket/releases/download/v0.14/EmoticonPocket-0.14.apk";
    static final String RELEASE = "https://github.com/leesh0829/EmoticonPocket/releases/tag/v0.14";
    static final String HASH = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    static JSONObject valid() throws Exception {
        return new JSONObject().put("versionCode", 14).put("versionName", "0.14")
                .put("packageName", "app.conpocket").put("apkUrl", APK)
                .put("sha256", HASH).put("size", 1024).put("releaseUrl", RELEASE);
    }

    @Test public void roundTripPreservesReleaseAndComparesNumericVersionCodes() throws Exception {
        UpdateManifest manifest = UpdateManifest.parse(valid().toString());
        assertTrue(manifest.isNewerThan(13));
        assertFalse(manifest.isNewerThan(14));
        assertFalse(manifest.isNewerThan(15));
        UpdateManifest restored = UpdateManifest.parse(manifest.toJson());
        assertEquals(14, restored.versionCode);
        assertEquals("0.14", restored.versionName);
        assertEquals("app.conpocket", restored.packageName);
        assertEquals(APK, restored.apkUrl);
        assertEquals(HASH, restored.sha256);
        assertEquals(1024, restored.size);
        assertEquals(RELEASE, restored.releaseUrl);
    }

    @Test public void rejectsInvalidPackageHashesVersionsAndSizes() throws Exception {
        rejects("packageName", "other.app");
        rejects("sha256", "missing-hash");
        rejects("versionCode", 0);
        rejects("versionCode", 14.5);
        rejects("versionCode", "14");
        rejects("size", -1);
        rejects("size", "1024");
        rejects("versionName", " ");
        for (String field : new String[]{"versionCode", "versionName", "packageName", "apkUrl", "sha256", "size", "releaseUrl"}) {
            JSONObject object = valid(); object.remove(field);
            expectInvalid(object.toString());
        }
        expectInvalid("not json");
        expectInvalid(null);
    }

    @Test public void rejectsUntrustedOrAmbiguousReleaseDownloadUrls() throws Exception {
        for (String url : new String[]{
                APK.replace("https:", "http:"), APK.replace("github.com", "github.com.evil.test"),
                APK.replace("leesh0829", "someone"), APK.replace("EmoticonPocket", "OtherRepo"),
                APK.replace("github.com", "user@github.com"), APK + "?token=secret", APK + "#fragment",
                APK.replace("/v0.14/", "/../"), APK.replace("/v0.14/", "/%2e%2e/"),
                APK.replace("/v0.14/", "/v0.14%2fextra/"), APK.replace(".apk", ".txt"),
                APK.replace("github.com", "github.com:444")}) rejects("apkUrl", url);
        rejects("releaseUrl", RELEASE.replace("leesh0829", "someone"));
        rejects("releaseUrl", RELEASE + "?tracking=1");
        rejects("releaseUrl", RELEASE.replace("/tag/", "/download/"));
    }

    private void rejects(String field, Object value) throws Exception {
        expectInvalid(valid().put(field, value).toString());
    }
    private void expectInvalid(String json) throws Exception {
        try { UpdateManifest.parse(json); fail("Accepted invalid manifest: " + json); }
        catch (IOException expected) { assertNotNull(expected.getMessage()); }
    }
}
