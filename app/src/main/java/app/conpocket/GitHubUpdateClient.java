package app.conpocket;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Reads only the public repository's latest stable release and its update.json asset. */
public final class GitHubUpdateClient {
    public static final String REPOSITORY = "leesh0829/EmoticonPocket";
    public static final String RELEASES_URL = "https://github.com/" + REPOSITORY + "/releases";
    private static final String LATEST_URL = "https://api.github.com/repos/" + REPOSITORY + "/releases/latest";
    private final Fetcher fetcher;

    public GitHubUpdateClient() { this(GitHubUpdateClient::fetchPublicJson); }
    GitHubUpdateClient(Fetcher fetcher) { this.fetcher = fetcher; }

    interface Fetcher { Response fetch(String url) throws IOException; }
    static final class Response {
        final int status;
        final String body;
        Response(int status, String body) { this.status = status; this.body = body; }
    }

    public UpdateManifest latest() throws IOException {
        Response response = fetcher.fetch(LATEST_URL);
        if (response.status == 404) return null;
        requireSuccess(response);
        JSONObject release = UpdateManifest.jsonObject(response.body);
        try {
            if (release.getBoolean("draft") || release.getBoolean("prerelease")
                    || release.isNull("published_at") || release.optString("published_at").trim().isEmpty()) return null;
            JSONArray assets = release.getJSONArray("assets");
            JSONObject metadata = null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                if ("update.json".equals(asset.optString("name")) && uploaded(asset)) {
                    if (metadata != null) throw new IOException("Release has duplicate update.json assets");
                    metadata = asset;
                }
            }
            if (metadata == null) return null;
            String metadataUrl = UpdateManifest.requiredString(metadata, "browser_download_url");
            UpdateManifest.validateReleaseUrl(metadataUrl, true);
            if (!metadataUrl.endsWith("/update.json")) throw new IOException("Invalid update.json asset URL");
            Response manifestResponse = fetcher.fetch(metadataUrl);
            if (manifestResponse.status == 404) return null;
            requireSuccess(manifestResponse);
            UpdateManifest manifest = UpdateManifest.parse(manifestResponse.body);
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                if (!uploaded(asset) || !asset.optString("name").endsWith(".apk")) continue;
                if (manifest.apkUrl.equals(asset.optString("browser_download_url"))) {
                    if (asset.has("size") && UpdateManifest.positiveInteger(asset, "size") != manifest.size) {
                        throw new IOException("Update APK size differs from the published release asset");
                    }
                    return manifest;
                }
            }
            throw new IOException("Update APK is not an uploaded asset of the latest release");
        } catch (JSONException e) {
            throw new IOException("Invalid GitHub release response", e);
        }
    }

    private static boolean uploaded(JSONObject asset) {
        return !asset.has("state") || "uploaded".equals(asset.optString("state"));
    }

    private static void requireSuccess(Response response) throws IOException {
        if (response.status == 200) return;
        if (response.status == 403 || response.status == 429) {
            throw new IOException("GitHub request limited or unavailable (HTTP " + response.status + "). Please try again later.");
        }
        throw new IOException("Could not check GitHub updates (HTTP " + response.status + ")");
    }

    private static Response fetchPublicJson(String address) throws IOException {
        URL url = new URL(address);
        for (int redirect = 0; redirect <= 4; redirect++) {
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            try {
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("User-Agent", "EmoticonPocket-Android-Updater");
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new IOException("GitHub download redirect has no destination");
                    url = new URL(url, location);
                    validateRedirect(url);
                    continue;
                }
                if (status != 200) return new Response(status, "");
                long length = connection.getContentLengthLong();
                if (length > UpdateManifest.MAX_JSON_BYTES) throw new IOException("Update response exceeds the 1 MiB limit");
                try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (output.size() + count > UpdateManifest.MAX_JSON_BYTES) throw new IOException("Update response exceeds the 1 MiB limit");
                        output.write(buffer, 0, count);
                    }
                    return new Response(status, output.toString(StandardCharsets.UTF_8.name()));
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many GitHub download redirects");
    }

    private static void validateRedirect(URL url) throws IOException {
        try {
            URI uri = url.toURI();
            String host = uri.getHost();
            if (!"https".equals(uri.getScheme()) || uri.getRawUserInfo() != null || uri.getRawFragment() != null
                    || uri.getPort() != -1 || !("release-assets.githubusercontent.com".equals(host)
                    || "objects.githubusercontent.com".equals(host) || "github.com".equals(host))) {
                throw new IOException("Untrusted GitHub asset redirect");
            }
            if ("github.com".equals(host)) UpdateManifest.validateReleaseUrl(url.toString(), true);
        } catch (URISyntaxException e) {
            throw new IOException("Invalid GitHub asset redirect", e);
        }
    }
}
