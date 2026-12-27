package it.skynow.app;

import android.content.Context;
import android.webkit.WebView;

import java.io.File;
import java.util.Set;

/**
 * What the app downloaded and can download again: maps and images, the terrain, the tables of the repository, the webcam list and the ISS orbit.
 * The last forecast stays, so there is something to show without a connection, and so do the settings
 * and the memory of the alerts already given.
 */
final class AppCache {
    private static final String[] DOWNLOADS = {"webcam_catalog", "iss_orbital_elements"};

    /** Files the web engine keeps for itself, still there after its cache is emptied. */
    private static final Set<String> ENGINE_FILES = Set.of("Crash Reports", "Crashpad", "font_unique_name_table.pb",
            "No_Vary_Search", "index", "index-dir");

    private AppCache() {}

    /** Bytes of the downloaded files, nearly all of them map tiles. Reads the disk: run it off the main thread. */
    static long size(Context context) {
        return size(context.getCacheDir());
    }

    static long size(File file) {
        if (ENGINE_FILES.contains(file.getName())) return 0;
        File[] children = file.listFiles();
        if (children == null) return file.length();
        long total = 0;
        for (File child : children) total += size(child);
        return total;
    }

    /**
     * Deletes the downloads last written before {@code time}. The engine does not know about the files it was
     * writing when the app was killed, so {@link #clear} leaves them behind. Run it off the main thread.
     */
    static void sweep(File file, long time) {
        if (ENGINE_FILES.contains(file.getName())) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) sweep(child, time);
        else if (file.lastModified() < time) file.delete();
    }

    /** The web engine empties its own files, shortly after this returns. Main thread only. */
    static void clear(Context context) {
        for (String name : DOWNLOADS) context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().apply();
        WebView web = new WebView(context);
        web.clearCache(true);
        web.destroy();
    }
}
