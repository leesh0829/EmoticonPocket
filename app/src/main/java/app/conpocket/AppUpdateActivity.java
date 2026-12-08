package app.conpocket;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A foreground, user-initiated download and Android package-installer handoff. */
public class AppUpdateActivity extends Activity {
    public static final String EXTRA_MANIFEST = "update_manifest";
    private static final String PREFERENCES = "app_update";
    private static final String MANIFEST = "manifest";
    private static final String DOWNLOAD_ID = "download_id";
    private static final String AUTO_INSTALL = "auto_install";
    private static final String WAITING_PERMISSION = "waiting_permission";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private SharedPreferences preferences;
    private DownloadManager downloads;
    private UpdateManifest manifest;
    private TextView status;
    private Button action;
    private ProgressBar progress;
    private long downloadId = -1;
    private boolean foreground;
    private boolean working;
    private boolean verified;
    private int verificationGeneration;
    private final Runnable poll = this::pollDownload;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE);
        downloads = (DownloadManager)getSystemService(Context.DOWNLOAD_SERVICE);
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = Ui.column(this, 24);
        scroll.addView(content);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        content.addView(Ui.text(this, "이모티콘포켓 업데이트", 26, true));
        content.addView(Ui.text(this, "새 버전을 다운로드한 뒤 Android 설치 화면에서 업데이트를 확인해 주세요.", 14, false));
        status = Ui.text(this, "업데이트를 확인하고 있어요…", 16, false);
        content.addView(status);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setVisibility(android.view.View.GONE);
        content.addView(progress, new LinearLayout.LayoutParams(-1, Ui.dp(this, 12)));
        action = Ui.button(this, "확인 중…", true, view -> {});
        action.setEnabled(false);
        content.addView(action);
        content.addView(Ui.button(this, "돌아가기", false, view -> finish()));
        setContentView(scroll);

        String saved = preferences.getString(MANIFEST, null);
        downloadId = preferences.getLong(DOWNLOAD_ID, -1);
        try {
            if (saved != null && downloadId >= 0) {
                manifest = UpdateManifest.parse(saved);
                showDownloading("다운로드 상태를 확인하고 있어요…");
            } else if (getIntent().hasExtra(EXTRA_MANIFEST)) {
                manifest = UpdateManifest.parse(getIntent().getStringExtra(EXTRA_MANIFEST));
                showRelease();
            } else checkRelease();
        } catch (IOException | RuntimeException error) {
            clearPending();
            showCheckFailure();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (preferences.getBoolean(WAITING_PERMISSION, false)) {
            preferences.edit().putBoolean(WAITING_PERMISSION, false).apply();
            if (!getPackageManager().canRequestPackageInstalls()) {
                preferences.edit().putBoolean(AUTO_INSTALL, false).apply();
                if (verified) showReady();
            } else {
                preferences.edit().putBoolean(AUTO_INSTALL, true).apply();
            }
        }
        if (manifest != null && downloadId >= 0) {
            try {
                if (!manifest.isNewerThan(installedVersion())) {
                    clearPending();
                    showCurrent();
                    return;
                }
            } catch (IOException error) {
                showError("현재 앱 버전을 확인하지 못했어요.", "다시 확인", this::checkRelease);
                return;
            }
            if (verified) {
                showReady();
                continueInstall();
            } else if (!working) pollDownload();
        }
    }

    @Override protected void onPause() {
        foreground = false;
        verified = false;
        verificationGeneration++;
        main.removeCallbacks(poll);
        super.onPause();
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        super.onDestroy();
    }

    private long installedVersion() throws IOException {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode(); }
        catch (android.content.pm.PackageManager.NameNotFoundException error) { throw new IOException(error); }
    }

    private void checkRelease() {
        working = true;
        status.setText("업데이트를 확인하고 있어요…");
        setAction("확인 중…", null);
        worker.execute(() -> {
            try {
                UpdateManifest latest = new GitHubUpdateClient().latest();
                main.post(() -> {
                    if (isDestroyed()) return;
                    working = false;
                    manifest = latest;
                    showRelease();
                });
            } catch (IOException | RuntimeException error) {
                main.post(() -> { if (!isDestroyed()) { working = false; showCheckFailure(); } });
            }
        });
    }

    private void showCheckFailure() {
        showError("업데이트를 확인하지 못했어요. 인터넷 연결을 확인한 뒤 다시 시도해 주세요.", "다시 확인", this::checkRelease);
    }

    private void showRelease() {
        try {
            if (manifest == null || !manifest.isNewerThan(installedVersion())) { showCurrent(); return; }
            status.setText("새 버전 " + manifest.versionName + "을 사용할 수 있어요.\n다운로드 크기: "
                    + android.text.format.Formatter.formatFileSize(this, manifest.size));
            progress.setVisibility(android.view.View.GONE);
            setAction("업데이트", this::startDownload);
        } catch (IOException error) { showCheckFailure(); }
    }

    private void showCurrent() {
        status.setText("최신 버전을 사용하고 있어요.");
        progress.setVisibility(android.view.View.GONE);
        setAction("다시 확인", this::checkRelease);
    }

    private File downloadFile() throws IOException {
        File directory = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (directory == null) throw new IOException("다운로드 저장 공간을 사용할 수 없어요.");
        return new File(directory, "conpocket-update-" + manifest.versionCode + ".apk");
    }

    private void startDownload() {
        if (working || manifest == null) return;
        try {
            if (!manifest.isNewerThan(installedVersion())) { showCurrent(); return; }
            if (downloadId >= 0) downloads.remove(downloadId);
            downloadId = -1;
            verified = false;
            File file = downloadFile();
            if (file.exists() && !file.delete()) throw new IOException("이전 다운로드 파일을 정리하지 못했어요.");
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(manifest.apkUrl))
                    .setTitle("이모티콘포켓 " + manifest.versionName)
                    .setDescription("업데이트 설치 파일 다운로드")
                    .setMimeType("application/vnd.android.package-archive")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, file.getName());
            downloadId = downloads.enqueue(request);
            // Commit these small values so a killed process can resume the same system download.
            preferences.edit().putString(MANIFEST, manifest.toJson()).putLong(DOWNLOAD_ID, downloadId)
                    .putBoolean(AUTO_INSTALL, true).putBoolean(WAITING_PERMISSION, false).commit();
            showDownloading("다운로드를 시작하고 있어요…");
            if (foreground) pollDownload();
        } catch (IOException | RuntimeException error) {
            downloadFailure("다운로드를 시작하지 못했어요. 저장 공간과 인터넷 연결을 확인해 주세요.");
        }
    }

    private void showDownloading(String message) {
        status.setText(message);
        progress.setVisibility(android.view.View.VISIBLE);
        progress.setIndeterminate(true);
        setAction("다운로드 중…", null);
    }

    private void pollDownload() {
        main.removeCallbacks(poll);
        if (!foreground || working || downloadId < 0 || manifest == null) return;
        try (Cursor cursor = downloads.query(new DownloadManager.Query().setFilterById(downloadId))) {
            if (cursor == null || !cursor.moveToFirst()) {
                downloadFailure("다운로드 기록이 없어요. 다시 다운로드해 주세요.");
                return;
            }
            int downloadStatus = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if (downloadStatus == DownloadManager.STATUS_FAILED) {
                downloadFailure("다운로드하지 못했어요. 인터넷 연결과 저장 공간을 확인해 주세요.");
                return;
            }
            if (downloadStatus == DownloadManager.STATUS_SUCCESSFUL) { verifyDownload(); return; }
            long done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            long total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            showDownloading(downloadStatus == DownloadManager.STATUS_PAUSED ? "다운로드가 잠시 멈췄어요. 연결되면 계속해요." : "업데이트를 다운로드하고 있어요…");
            if (total > 0) {
                progress.setIndeterminate(false);
                progress.setMax(100);
                progress.setProgress((int)Math.min(100, done * 100 / total));
                status.append(" " + Math.min(100, done * 100 / total) + "%");
            }
            main.postDelayed(poll, 750);
        } catch (RuntimeException error) {
            downloadFailure("다운로드 상태를 확인하지 못했어요. 다시 시도해 주세요.");
        }
    }

    private void verifyDownload() {
        working = true;
        int generation = verificationGeneration;
        status.setText("설치 파일의 버전과 서명을 확인하고 있어요…");
        setAction("검증 중…", null);
        worker.execute(() -> {
            try {
                UpdatePackageVerifier.verify(downloadFile(), manifest, getPackageManager(), getPackageName());
                main.post(() -> {
                    if (isDestroyed()) return;
                    working = false;
                    if (generation != verificationGeneration) {
                        if (foreground) pollDownload();
                        return;
                    }
                    verified = true;
                    showReady();
                    continueInstall();
                });
            } catch (IOException | RuntimeException error) {
                main.post(() -> {
                    if (isDestroyed()) return;
                    working = false;
                    if (generation != verificationGeneration) {
                        if (foreground) pollDownload();
                        return;
                    }
                    downloadFailure("설치 파일 검증에 실패했어요. " + (error.getMessage() == null ? "다시 다운로드해 주세요." : error.getMessage()));
                });
            }
        });
    }

    private void showReady() {
        progress.setVisibility(android.view.View.GONE);
        if (getPackageManager().canRequestPackageInstalls()) {
            status.setText("검증을 마쳤어요. Android 설치 화면에서 업데이트를 확인해 주세요.");
            setAction("설치하기", this::requestInstall);
        } else {
            status.setText("검증을 마쳤어요. 이 앱의 ‘알 수 없는 앱 설치’를 허용하면 업데이트를 설치할 수 있어요.");
            setAction("설치 허용", this::requestInstall);
        }
    }

    private void requestInstall() {
        preferences.edit().putBoolean(AUTO_INSTALL, true).apply();
        continueInstall();
    }

    private void continueInstall() {
        if (!foreground || isFinishing() || isDestroyed() || !verified || !preferences.getBoolean(AUTO_INSTALL, false)) return;
        if (!getPackageManager().canRequestPackageInstalls()) {
            // Returning from settings never opens it again unless the user explicitly retries.
            preferences.edit().putBoolean(AUTO_INSTALL, false).putBoolean(WAITING_PERMISSION, true).commit();
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException | SecurityException error) {
                preferences.edit().putBoolean(WAITING_PERMISSION, false).apply();
                showError("설치 허용 설정을 열 수 없어요. Android 설정에서 이모티콘포켓의 앱 설치를 허용해 주세요.", "설치 허용", this::requestInstall);
            }
            return;
        }
        try {
            Uri uri = downloads.getUriForDownloadedFile(downloadId);
            if (uri == null || !"content".equals(uri.getScheme())) throw new IOException("다운로드한 파일을 열 수 없어요.");
            Intent install = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            install.setClipData(android.content.ClipData.newRawUri("이모티콘포켓 업데이트", uri));
            // Clear before launching: cancelling Android's dialog must not trigger another launch.
            preferences.edit().putBoolean(AUTO_INSTALL, false).putBoolean(WAITING_PERMISSION, false).commit();
            startActivity(install);
        } catch (IOException | ActivityNotFoundException | SecurityException error) {
            preferences.edit().putBoolean(AUTO_INSTALL, false).apply();
            showError("Android 설치 화면을 열지 못했어요. 다시 시도해 주세요.", "설치하기", this::requestInstall);
        }
    }

    private void downloadFailure(String message) {
        if (downloadId >= 0) {
            try { downloads.remove(downloadId); } catch (RuntimeException ignored) { /* Retry can still create a fresh download. */ }
        }
        clearPending();
        verified = false;
        showError(message, "다시 다운로드", this::startDownload);
    }

    private void clearPending() {
        preferences.edit().clear().commit();
        downloadId = -1;
    }

    private void showError(String message, String label, Runnable retry) {
        progress.setVisibility(android.view.View.GONE);
        status.setText(message);
        setAction(label, retry);
    }

    private void setAction(String label, Runnable task) {
        action.setText(label);
        action.setEnabled(task != null);
        action.setOnClickListener(task == null ? null : view -> task.run());
    }
}
