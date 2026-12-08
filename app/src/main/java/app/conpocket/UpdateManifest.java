package app.conpocket;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Public release metadata; never contains a GitHub token or user data. */
public final class UpdateManifest {
    static final int MAX_JSON_BYTES = 1024 * 1024;
    public final long versionCode;
    public final String versionName;
    public final String packageName;
    public final String apkUrl;
    public final String sha256;
    public final long size;
    public final String releaseUrl;

    UpdateManifest(long versionCode, String versionName, String packageName, String apkUrl,
                   String sha256, long size, String releaseUrl) {
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.packageName = packageName;
        this.apkUrl = apkUrl;
        this.sha256 = sha256;
        this.size = size;
        this.releaseUrl = releaseUrl;
    }

    public static UpdateManifest parse(String json) throws IOException {
        JSONObject object = jsonObject(json);
        try {
            long version = positiveInteger(object, "versionCode");
            long size = positiveInteger(object, "size");
            String name = requiredString(object, "versionName");
            String packageName = requiredString(object, "packageName");
            if (!"app.conpocket".equals(packageName)) throw new IOException("Update is for a different application");
            String apk = requiredString(object, "apkUrl");
            validateReleaseUrl(apk, true);
            if (!apk.endsWith(".apk")) throw new IOException("Update download must be an APK");
            String hash = requiredString(object, "sha256");
            if (!hash.matches("[0-9a-fA-F]{64}")) throw new IOException("Update SHA-256 must contain 64 hexadecimal characters");
            String release = requiredString(object, "releaseUrl");
            validateReleaseUrl(release, false);
            return new UpdateManifest(version, name, packageName, apk, hash, size, release);
        } catch (JSONException e) {
            throw new IOException("Update metadata is missing a required field", e);
        }
    }

    public String toJson() {
        try {
            return new JSONObject().put("versionCode", versionCode).put("versionName", versionName)
                    .put("packageName", packageName).put("apkUrl", apkUrl).put("sha256", sha256)
                    .put("size", size).put("releaseUrl", releaseUrl).toString();
        } catch (JSONException e) {
            throw new IllegalStateException("Cannot encode update metadata", e);
        }
    }

    public boolean isNewerThan(long installedVersionCode) { return versionCode > installedVersionCode; }

    static JSONObject jsonObject(String json) throws IOException {
        if (json == null || json.length() > MAX_JSON_BYTES
                || json.getBytes(StandardCharsets.UTF_8).length > MAX_JSON_BYTES) {
            throw new IOException("Update response exceeds the 1 MiB limit or is empty");
        }
        try {
            JSONTokener tokener = new JSONTokener(json);
            Object value = tokener.nextValue();
            if (!(value instanceof JSONObject) || tokener.nextClean() != 0) {
                throw new IOException("Update response must be a JSON object");
            }
            return (JSONObject) value;
        } catch (JSONException e) {
            throw new IOException("Invalid update JSON", e);
        }
    }

    static long positiveInteger(JSONObject object, String field) throws JSONException, IOException {
        Object value = object.get(field);
        if (!(value instanceof Integer || value instanceof Long) || ((Number) value).longValue() <= 0) {
            throw new IOException("Update " + field + " must be a positive integer");
        }
        return ((Number) value).longValue();
    }

    static String requiredString(JSONObject object, String field) throws JSONException, IOException {
        Object value = object.get(field);
        if (!(value instanceof String) || ((String) value).trim().isEmpty()) {
            throw new IOException("Update " + field + " must be a nonempty string");
        }
        return (String) value;
    }

    static void validateReleaseUrl(String value, boolean download) throws IOException {
        try {
            URI uri = new URI(value);
            if (!"https".equals(uri.getScheme()) || !"github.com".equals(uri.getHost())
                    || uri.getPort() != -1 || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                throw new IOException("Update URL must use the public EmoticonPocket GitHub release");
            }
            String path = uri.getRawPath();
            String prefix = "/" + GitHubUpdateClient.REPOSITORY + "/releases/" + (download ? "download/" : "tag/");
            if (path == null || !path.startsWith(prefix)) throw new IOException("Update URL belongs to another release repository");
            String[] parts = path.substring(prefix.length()).split("/", -1);
            if (parts.length != (download ? 2 : 1)) throw new IOException("Invalid update release path");
            for (String part : parts) {
                if (!part.matches("[A-Za-z0-9._~+-]+") || ".".equals(part) || "..".equals(part)) {
                    throw new IOException("Invalid update release path segment");
                }
            }
        } catch (URISyntaxException | NullPointerException e) {
            throw new IOException("Invalid update URL", e);
        }
    }
}
