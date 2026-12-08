package app.conpocket;

import android.content.Context;
import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/** Reclaim only files created by this editor, protecting every saved or active reference. */
final class WallpaperDrafts {
    static void discardUnused(Context context,Collection<String> candidates){
        ThemeStore themes=new ThemeStore(context);Set<String> retained=new HashSet<>();retained.add(themes.current().wallpaper);
        for(ThemeStore.SavedTheme saved:themes.listSaved()){retained.add(saved.theme.wallpaper);retained.add(saved.baseline.wallpaper);}
        WallpaperStore images=new WallpaperStore(context);
        for(String candidate:candidates)if(!retained.contains(candidate))try{images.resolve(candidate).delete();}catch(IOException ignored){}
    }
}
