package app.conpocket;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Optional app-home recommendation. Offline checks never interrupt typing or navigation. */
final class UpdateBanner implements AutoCloseable {
    interface Checker { UpdateManifest latest() throws IOException; }
    private static final long CHECK_INTERVAL_MS=15*60*1000;
    private final Activity activity;
    private final Checker checker;
    private final LinearLayout banner;
    private final TextView message;
    private final SharedPreferences preferences;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor(runnable -> {
        Thread thread=new Thread(runnable,"emoticon-update-check");thread.setDaemon(true);return thread;
    });
    private UpdateManifest available;
    private boolean closed;

    UpdateBanner(Activity activity,LinearLayout parent){this(activity,parent,new GitHubUpdateClient()::latest);}
    UpdateBanner(Activity activity,LinearLayout parent,Checker checker){
        this.activity=activity;this.checker=checker;
        preferences=activity.getSharedPreferences("update_checks",Context.MODE_PRIVATE);
        banner=Ui.column(activity,8);banner.setContentDescription("업데이트 권장");banner.setVisibility(View.GONE);
        message=Ui.text(activity,"",14,true);banner.addView(message);
        android.widget.Button update=Ui.button(activity,"업데이트",true,view -> {
            if(available!=null)activity.startActivity(new Intent(activity,AppUpdateActivity.class)
                    .putExtra(AppUpdateActivity.EXTRA_MANIFEST,available.toJson()));
        });
        update.setContentDescription("최신 버전 업데이트");banner.addView(update);
        parent.addView(banner);
    }
    void check(){
        if(closed)return;
        String cached=preferences.getString("manifest",null);
        if(cached!=null)try{show(UpdateManifest.parse(cached));}catch(IOException invalid){preferences.edit().remove("manifest").apply();}
        long now=System.currentTimeMillis(),last=preferences.getLong("last_attempt",0);
        if(now>=last && now-last<CHECK_INTERVAL_MS)return;
        preferences.edit().putLong("last_attempt",now).apply();
        worker.execute(() -> {
            try{
                UpdateManifest release=checker.latest();
                main.post(() -> {
                    if(closed || activity.isDestroyed() || activity.isFinishing())return;
                    if(release==null)preferences.edit().remove("manifest").apply();
                    else preferences.edit().putString("manifest",release.toJson()).apply();
                    show(release);
                });
            }catch(IOException | RuntimeException unavailable){/* Retain a validated cached recommendation while offline. */}
        });
    }
    private void show(UpdateManifest release){
        try{
            long installed=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).getLongVersionCode();
            available=release!=null && release.isNewerThan(installed)?release:null;
            banner.setVisibility(available==null?View.GONE:View.VISIBLE);
            if(available!=null)message.setText("새 버전 "+available.versionName+"이 있어요. 업데이트를 권장합니다.");
        }catch(android.content.pm.PackageManager.NameNotFoundException unavailable){banner.setVisibility(View.GONE);}
    }
    @Override public void close(){closed=true;worker.shutdownNow();main.removeCallbacksAndMessages(null);}
}
