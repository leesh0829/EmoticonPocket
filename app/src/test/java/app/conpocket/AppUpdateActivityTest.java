package app.conpocket;

import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDownloadManager;
import java.time.Duration;
import java.io.File;
import java.nio.file.Files;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Environment;
import android.provider.Settings;
import org.robolectric.shadows.ShadowPackageManager;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 34})
public class AppUpdateActivityTest {
    @Before public void clearPendingUpdate() {
        RuntimeEnvironment.getApplication().getSharedPreferences("app_update", Context.MODE_PRIVATE).edit().clear().commit();
    }
    private UpdateManifest manifest(long code) {
        return new UpdateManifest(code, "0.14", "app.conpocket", "https://github.com/leesh0829/EmoticonPocket/releases/download/v0.14/EmoticonPocket-0.14.apk",
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", 3,
                "https://github.com/leesh0829/EmoticonPocket/releases/tag/v0.14");
    }
    private ActivityController<AppUpdateActivity> open(long version) {
        Intent intent = new Intent(RuntimeEnvironment.getApplication(), AppUpdateActivity.class)
                .putExtra(AppUpdateActivity.EXTRA_MANIFEST, manifest(version).toJson());
        return Robolectric.buildActivity(AppUpdateActivity.class, intent).setup();
    }
    private View find(View view, String label) {
        if (view instanceof TextView text && label.contentEquals(text.getText())) return view;
        if (view instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = find(group.getChildAt(i), label); if (found != null) return found;
        }
        return null;
    }
    @Test public void openingAvailableReleaseNeverDownloadsBeforeUserClick() {
        AppUpdateActivity activity = open(999).get();
        ShadowDownloadManager downloads = Shadows.shadowOf((DownloadManager)activity.getSystemService(Context.DOWNLOAD_SERVICE));
        assertNotNull(find(activity.getWindow().getDecorView(), "업데이트"));
        assertEquals(0, downloads.getRequestCount());
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }
    @Test public void rejectsAlreadyInstalledRelease() {
        AppUpdateActivity activity = open(1).get();
        assertNotNull(find(activity.getWindow().getDecorView(), "최신 버전을 사용하고 있어요."));
        assertNull(find(activity.getWindow().getDecorView(), "업데이트"));
    }
    @Test public void updateClickEnqueuesOneDownloadAndRecreationResumesWithoutDuplicating() {
        ActivityController<AppUpdateActivity> first = open(999);
        AppUpdateActivity activity = first.get();
        find(activity.getWindow().getDecorView(), "업데이트").performClick();
        ShadowDownloadManager downloads = Shadows.shadowOf((DownloadManager)activity.getSystemService(Context.DOWNLOAD_SERVICE));
        assertEquals(1, downloads.getRequestCount());
        long id = activity.getSharedPreferences("app_update", Context.MODE_PRIVATE).getLong("download_id", -1);
        assertTrue(id >= 0);
        ShadowDownloadManager.ShadowRequest request = Shadows.shadowOf(downloads.getRequest(id));
        assertEquals(manifest(999).apkUrl, request.getUri().toString());
        assertTrue(request.getDestination().getPath().endsWith("conpocket-update-999.apk"));
        first.pause().stop().destroy();
        ActivityController<AppUpdateActivity> second = open(999);
        assertEquals(1, downloads.getRequestCount());
        assertNull(Shadows.shadowOf(second.get()).getNextStartedActivity());
        second.pause().stop().destroy();
    }
    @Test public void failedDownloadOffersRetryWithoutLaunchingInstallerOrSettings() {
        AppUpdateActivity activity = open(999).get();
        find(activity.getWindow().getDecorView(), "업데이트").performClick();
        ShadowDownloadManager downloads = Shadows.shadowOf((DownloadManager)activity.getSystemService(Context.DOWNLOAD_SERVICE));
        long id = activity.getSharedPreferences("app_update", Context.MODE_PRIVATE).getLong("download_id", -1);
        Shadows.shadowOf(downloads.getRequest(id)).setStatus(DownloadManager.STATUS_FAILED);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertNotNull(find(activity.getWindow().getDecorView(), "다시 다운로드"));
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        find(activity.getWindow().getDecorView(), "다시 다운로드").performClick();
        assertEquals(1, downloads.getRequestCount());
    }
    private void completeDownload(AppUpdateActivity activity, boolean matchingSigner) throws Exception {
        DownloadManager manager = (DownloadManager)activity.getSystemService(Context.DOWNLOAD_SERVICE);
        long id = activity.getSharedPreferences("app_update", Context.MODE_PRIVATE).getLong("download_id", -1);
        File apk = new File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "conpocket-update-999.apk");
        Files.write(apk.toPath(), new byte[]{'a', 'b', 'c'});
        ShadowPackageManager packages = Shadows.shadowOf(activity.getPackageManager());
        PackageInfo installed = packages.getInternalMutablePackageInfo(activity.getPackageName());
        installed.signingInfo = new SigningInfo();
        Shadows.shadowOf(installed.signingInfo).setSignatures(new Signature[]{new Signature(new byte[]{1, 2, 3})});
        PackageInfo archive = new PackageInfo();
        archive.packageName = activity.getPackageName();
        archive.setLongVersionCode(999);
        archive.signingInfo = new SigningInfo();
        Shadows.shadowOf(archive.signingInfo).setSignatures(new Signature[]{new Signature(matchingSigner ? new byte[]{1, 2, 3} : new byte[]{4, 5, 6})});
        packages.setPackageArchiveInfo(apk.getAbsolutePath(), archive);
        Shadows.shadowOf(Shadows.shadowOf(manager).getRequest(id)).setStatus(DownloadManager.STATUS_SUCCESSFUL);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }
    private void awaitButton(AppUpdateActivity activity, String label) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (find(activity.getWindow().getDecorView(), label) != null) return;
            Thread.sleep(10);
        }
        fail("Timed out waiting for " + label);
    }
    @Test public void verifiedDownloadAutomaticallyOpensInstallerOnceAndCancelDoesNotReopenIt() throws Exception {
        ActivityController<AppUpdateActivity> controller = open(999);
        AppUpdateActivity activity = controller.get();
        Shadows.shadowOf(activity.getPackageManager()).setCanRequestPackageInstalls(true);
        find(activity.getWindow().getDecorView(), "업데이트").performClick();
        completeDownload(activity, true);
        awaitButton(activity, "설치하기");
        Intent installer = Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(installer);
        assertEquals(Intent.ACTION_VIEW, installer.getAction());
        assertEquals("application/vnd.android.package-archive", installer.getType());
        assertEquals("content", installer.getData().getScheme());
        assertNotEquals(0, installer.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
        controller.pause().resume();
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        controller.pause().stop().destroy();
    }
    @Test public void mismatchedApkSignatureNeverLaunchesInstaller() throws Exception {
        AppUpdateActivity activity = open(999).get();
        Shadows.shadowOf(activity.getPackageManager()).setCanRequestPackageInstalls(true);
        find(activity.getWindow().getDecorView(), "업데이트").performClick();
        completeDownload(activity, false);
        awaitButton(activity, "다시 다운로드");
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }
    @Test public void deniedUnknownSourcesPermissionDoesNotReopenSettingsAndCanRetry() throws Exception {
        ActivityController<AppUpdateActivity> controller = open(999);
        AppUpdateActivity activity = controller.get();
        Shadows.shadowOf(activity.getPackageManager()).setCanRequestPackageInstalls(false);
        find(activity.getWindow().getDecorView(), "업데이트").performClick();
        completeDownload(activity, true);
        awaitButton(activity, "설치 허용");
        Intent permission = Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull(permission);
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, permission.getAction());
        controller.pause().resume();
        awaitButton(activity, "설치 허용");
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        controller.pause().resume();
        awaitButton(activity, "설치 허용");
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        find(activity.getWindow().getDecorView(), "설치 허용").performClick();
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Shadows.shadowOf(activity).getNextStartedActivity().getAction());
        controller.pause().stop().destroy();
    }
    @Test public void grantingUnknownSourcesPermissionContinuesToInstallerAfterReturn() throws Exception {
        ActivityController<AppUpdateActivity> controller = open(999);
        AppUpdateActivity activity = controller.get();
        Shadows.shadowOf(activity.getPackageManager()).setCanRequestPackageInstalls(false);
        find(activity.getWindow().getDecorView(), "업데이트").performClick();
        completeDownload(activity, true);
        awaitButton(activity, "설치 허용");
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Shadows.shadowOf(activity).getNextStartedActivity().getAction());
        controller.pause();
        Shadows.shadowOf(activity.getPackageManager()).setCanRequestPackageInstalls(true);
        controller.resume();
        awaitButton(activity, "설치하기");
        assertEquals(Intent.ACTION_VIEW, Shadows.shadowOf(activity).getNextStartedActivity().getAction());
        controller.pause().stop().destroy();
    }

    @Test public void fileChangedWhilePermissionSettingsOpenIsReverifiedAndRejected() throws Exception {
        ActivityController<AppUpdateActivity> controller = open(999);
        AppUpdateActivity activity = controller.get();
        Shadows.shadowOf(activity.getPackageManager()).setCanRequestPackageInstalls(false);
        find(activity.getWindow().getDecorView(), "업데이트").performClick();
        completeDownload(activity, true);
        awaitButton(activity, "설치 허용");
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Shadows.shadowOf(activity).getNextStartedActivity().getAction());
        controller.pause();
        File apk = new File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "conpocket-update-999.apk");
        Files.write(apk.toPath(), new byte[]{'a', 'b', 'd'});
        Shadows.shadowOf(activity.getPackageManager()).setCanRequestPackageInstalls(true);
        controller.resume();
        awaitButton(activity, "다시 다운로드");
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
        controller.pause().stop().destroy();
    }

}
