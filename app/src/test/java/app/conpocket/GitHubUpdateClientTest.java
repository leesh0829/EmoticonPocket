package app.conpocket;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class GitHubUpdateClientTest {
    private static final String API = "https://api.github.com/repos/leesh0829/EmoticonPocket/releases/latest";
    private static final String MANIFEST = "https://github.com/leesh0829/EmoticonPocket/releases/download/v0.14/update.json";

    @Test public void resolvesManifestAssetAndIgnoresVersionNameAndReleaseTagOrdering() throws Exception {
        JSONObject manifest = UpdateManifestTest.valid().put("versionName", "0.1");
        FakeFetcher fetcher = new FakeFetcher(release().put("tag_name", "v1").toString(), manifest.toString());
        UpdateManifest update = new GitHubUpdateClient(fetcher).latest();
        assertTrue(update.isNewerThan(13));
        assertEquals(UpdateManifestTest.APK, update.apkUrl);
        assertEquals(List.of(API, MANIFEST), fetcher.urls);
    }

    @Test public void missingUnpublishedAndPrereleaseReleasesHaveNoUpdate() throws Exception {
        assertNull(new GitHubUpdateClient(url -> new GitHubUpdateClient.Response(404, "")).latest());
        for (JSONObject release : new JSONObject[]{release().put("draft", true), release().put("prerelease", true),
                release().put("published_at", JSONObject.NULL), release().put("assets", new JSONArray())}) {
            FakeFetcher fetcher = new FakeFetcher(release.toString(), UpdateManifestTest.valid().toString());
            assertNull(new GitHubUpdateClient(fetcher).latest());
            assertEquals(1, fetcher.urls.size());
        }
    }

    @Test public void requiresManifestApkToBeAnActualMatchingReleaseAsset() throws Exception {
        expectFailure(release(), UpdateManifestTest.valid().put("apkUrl", UpdateManifestTest.APK.replace("EmoticonPocket-0.14.apk", "other.apk")));
        expectFailure(release(), UpdateManifestTest.valid().put("size", 2048));
        JSONObject missing = release(); missing.getJSONArray("assets").remove(1);
        expectFailure(missing, UpdateManifestTest.valid());
        JSONObject badManifest = release(); badManifest.getJSONArray("assets").getJSONObject(0)
                .put("browser_download_url", "https://evil.test/update.json");
        expectFailure(badManifest, UpdateManifestTest.valid());
    }

    @Test public void releaseAssetWithoutSizeStillUsesManifestSize() throws Exception {
        JSONObject release = release(); release.getJSONArray("assets").getJSONObject(1).remove("size");
        assertEquals(1024, new GitHubUpdateClient(new FakeFetcher(release.toString(), UpdateManifestTest.valid().toString())).latest().size);
    }

    @Test public void reportsRateLimitAndMalformedOrOversizeResponses() throws Exception {
        for (int status : new int[]{403, 429, 500}) {
            try { new GitHubUpdateClient(url -> new GitHubUpdateClient.Response(status, "")).latest(); fail(); }
            catch (IOException expected) { assertTrue(expected.getMessage().contains(Integer.toString(status))); }
        }
        for (String body : new String[]{"broken json", " ".repeat(1024 * 1024 + 1)}) {
            try { new GitHubUpdateClient(new FakeFetcher(body, "")).latest(); fail(); }
            catch (IOException expected) { }
        }
    }

    private static JSONObject release() throws Exception {
        return new JSONObject().put("draft", false).put("prerelease", false).put("tag_name", "v0.14")
                .put("published_at", "2026-12-08T00:00:00Z").put("html_url", UpdateManifestTest.RELEASE)
                .put("assets", new JSONArray()
                        .put(new JSONObject().put("name", "update.json").put("browser_download_url", MANIFEST).put("size", 400))
                        .put(new JSONObject().put("name", "EmoticonPocket-0.14.apk").put("browser_download_url", UpdateManifestTest.APK).put("size", 1024)));
    }

    private void expectFailure(JSONObject release, JSONObject manifest) throws Exception {
        try { new GitHubUpdateClient(new FakeFetcher(release.toString(), manifest.toString())).latest(); fail("Accepted inconsistent release"); }
        catch (IOException expected) { assertNotNull(expected.getMessage()); }
    }

    private static final class FakeFetcher implements GitHubUpdateClient.Fetcher {
        final List<String> urls = new ArrayList<>();
        final String release, manifest;
        FakeFetcher(String release, String manifest) { this.release = release; this.manifest = manifest; }
        @Override public GitHubUpdateClient.Response fetch(String url) throws IOException {
            urls.add(url);
            if (API.equals(url)) return new GitHubUpdateClient.Response(200, release);
            if (MANIFEST.equals(url)) return new GitHubUpdateClient.Response(200, manifest);
            throw new IOException("Unexpected URL " + url);
        }
    }
}
