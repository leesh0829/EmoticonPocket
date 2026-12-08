package app.conpocket;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=28)
public class UpdateBannerTest {
    private Activity activity;
    private LinearLayout root;
    private UpdateBanner banner(UpdateBanner.Checker checker){
        activity=Robolectric.buildActivity(Activity.class).setup().visible().get();
        activity.getSharedPreferences("update_checks",Context.MODE_PRIVATE).edit().clear().commit();
        root=new LinearLayout(activity);root.setOrientation(LinearLayout.VERTICAL);activity.setContentView(root);
        return new UpdateBanner(activity,root,checker);
    }
    private UpdateManifest release(long code){return new UpdateManifest(code,"0.99","app.conpocket",
            "https://github.com/leesh0829/EmoticonPocket/releases/download/v0.99/EmoticonPocket-0.99.apk",
            "ab".repeat(32),1024,"https://github.com/leesh0829/EmoticonPocket/releases/tag/v0.99");}
    private View find(View view,String description){
        if(description.equals(view.getContentDescription()))return view;
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){View found=find(group.getChildAt(i),description);if(found!=null)return found;}
        return null;
    }
    private void await(java.util.function.BooleanSupplier condition)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
        while(!condition.getAsBoolean()&&System.nanoTime()<end){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(2);}
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertTrue(condition.getAsBoolean());
    }
    private void drain(UpdateBanner banner)throws Exception{
        java.util.concurrent.ExecutorService worker=org.robolectric.util.ReflectionHelpers.getField(banner,"worker");
        worker.submit(()->{}).get(4,TimeUnit.SECONDS);
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    @Test public void newerReleaseShowsRecommendationAndUpdateDestinationWithoutRepeatedNetwork()throws Exception{
        AtomicInteger calls=new AtomicInteger();UpdateBanner banner=banner(()->{calls.incrementAndGet();return release(999);});
        try{
            banner.check();await(()->find(root,"업데이트 권장").getVisibility()==View.VISIBLE);
            find(root,"최신 버전 업데이트").performClick();
            android.content.Intent intent=Shadows.shadowOf(activity).getNextStartedActivity();
            assertEquals(AppUpdateActivity.class.getName(),intent.getComponent().getClassName());
            assertEquals(999,UpdateManifest.parse(intent.getStringExtra(AppUpdateActivity.EXTRA_MANIFEST)).versionCode);
            banner.check();assertEquals(1,calls.get());
        }finally{banner.close();}
    }
    @Test public void currentReleaseDoesNotRecommendDowngrade()throws Exception{
        CountDownLatch fetched=new CountDownLatch(1);UpdateBanner banner=banner(()->{fetched.countDown();return release(1);});
        try{banner.check();assertTrue(fetched.await(4,TimeUnit.SECONDS));drain(banner);
            assertEquals(View.GONE,find(root,"업데이트 권장").getVisibility());
        }finally{banner.close();}
    }
    @Test public void failurePreservesCachedNewerReleaseAndClosedBannerIgnoresLateResult()throws Exception{
        UpdateBanner banner=banner(()->{throw new IOException("offline");});
        try{
            activity.getSharedPreferences("update_checks",Context.MODE_PRIVATE).edit().putString("manifest",release(999).toJson()).commit();
            banner.check();assertEquals(View.VISIBLE,find(root,"업데이트 권장").getVisibility());
        }finally{banner.close();}
        CountDownLatch entered=new CountDownLatch(1),finish=new CountDownLatch(1);
        UpdateBanner late=banner(()->{entered.countDown();try{finish.await();}catch(InterruptedException ignored){}return release(999);});
        late.check();assertTrue(entered.await(4,TimeUnit.SECONDS));late.close();finish.countDown();
        java.util.concurrent.ExecutorService stopped=org.robolectric.util.ReflectionHelpers.getField(late,"worker");
        assertTrue(stopped.awaitTermination(4,TimeUnit.SECONDS));
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(View.GONE,find(root,"업데이트 권장").getVisibility());
    }
}
