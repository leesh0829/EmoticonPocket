package app.conpocket;

import android.graphics.ImageDecoder;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Main-thread bindings with off-thread decoding; measured GridView scraps may be detached. */
final class StickerPreviewLoader {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService workers=Executors.newFixedThreadPool(2);
    private final Map<Key,List<Pending>> pending=new HashMap<>();
    private final LruCache<Key,Cached> cache=new LruCache<>(8*1024*1024) {
        @Override protected int sizeOf(Key key,Cached value) { return value.bytes; }
    };

    private record Key(String path,long modified,long length) {
        Key(File file) { this(file.getAbsolutePath(),file.lastModified(),file.length()); }
    }
    private record Cached(Drawable.ConstantState state,int bytes) {}
    private static final class Request {
        final Key key;
        boolean loading=true;
        Request(Key key) { this.key=key; }
    }
    private record Pending(WeakReference<ImageView> target,Request request) {
        Pending(ImageView target,Request request) { this(new WeakReference<>(target),request); }
        ImageView current() {
            ImageView image=target.get();
            return image!=null&&image.getTag()==request?image:null;
        }
    }

    void load(ImageView target,StickerStore.Sticker sticker) {
        Key key=new Key(sticker.file);
        // GridView binds measurement scraps repeatedly. Clearing a completed image
        // changes ImageView's intrinsic size and requests another layout and bind.
        if(target.getTag() instanceof Request old&&old.key.equals(key)
                &&(old.loading||target.getDrawable()!=null))return;

        Request request=new Request(key);
        target.setTag(request);
        Ui.stop(target);
        Cached cached=cache.get(key);
        if(cached!=null) {
            request.loading=false;
            Ui.animate(target,cached.state.newDrawable().mutate());
            return;
        }
        target.setImageDrawable(null);
        Pending binding=new Pending(target,request);
        List<Pending> waiting=pending.get(key);
        if(waiting!=null) {
            waiting.add(binding);
            return;
        }
        waiting=new ArrayList<>();waiting.add(binding);pending.put(key,waiting);
        workers.execute(()-> {
            Drawable decoded=decode(sticker.file);
            // View.post queues callbacks until attachment. A measurement scrap can remain
            // detached through several rebindings, so deliver through the main looper.
            main.post(()->complete(key,sticker.file,decoded));
        });
    }

    private Drawable decode(File file) {
        try {
            return ImageDecoder.decodeDrawable(ImageDecoder.createSource(file),Ui::previewSize);
        } catch(IOException|RuntimeException exception) {
            return null;
        }
    }

    private void complete(Key key,File file,Drawable decoded) {
        List<Pending> waiting=pending.remove(key);
        Drawable.ConstantState state=decoded instanceof BitmapDrawable?decoded.getConstantState():null;
        if(state!=null) {
            int bytes=((BitmapDrawable)decoded).getBitmap().getAllocationByteCount();
            cache.put(key,new Cached(state,Math.max(1,bytes)));
        }
        boolean assigned=false;
        for(Pending binding:waiting) {
            if(binding.current()==null)continue;
            if(state!=null)apply(binding,state.newDrawable().mutate());
            else if(!assigned||decoded==null) {
                apply(binding,decoded);
                assigned=true;
            } else {
                // AnimatedImageDrawable has no cloneable ConstantState on API 28.
                // Each tile needs its own animation callback, playback and visibility.
                workers.execute(()-> {
                    if(binding.target.get()==null)return;
                    Drawable own=decode(file);
                    main.post(()->apply(binding,own));
                });
            }
        }
    }

    private void apply(Pending binding,Drawable decoded) {
        ImageView target=binding.current();
        if(target==null)return;
        binding.request.loading=false;
        if(decoded==null)target.setImageResource(android.R.drawable.ic_menu_report_image);
        else Ui.animate(target,decoded);
    }
}
