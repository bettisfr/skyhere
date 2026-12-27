package it.skynow.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class AppCacheTest {
    @Rule public final TemporaryFolder cache = new TemporaryFolder();

    private void file(String path, int bytes) throws Exception {
        File file = new File(cache.getRoot(), path);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), new byte[bytes]);
    }

    @Test public void countsDownloadsButNotTheEnginesOwnFiles() throws Exception {
        String http = "WebView/Default/HTTP Cache/";
        file("WebView/font_unique_name_table.pb", 23024);
        file("Crash Reports/ANR Variations/a", 800);
        file(http + "No_Vary_Search/snapshot.baf", 20);
        file(http + "Cache_Data/index", 24);
        file(http + "Cache_Data/index-dir/the-real-index", 240);
        assertEquals(0L, AppCache.size(cache.getRoot()));
        file(http + "Cache_Data/0123456789abcdef_0", 5000);
        file(http + "Code Cache/js/0123456789abcdef_0", 70);
        assertEquals(5070L, AppCache.size(cache.getRoot()));
    }

    @Test public void sweepsOldDownloadsOnly() throws Exception {
        String data = "WebView/Default/HTTP Cache/Cache_Data/";
        for (String name : new String[]{"index", "old_0", "new_0"}) file(data + name, 100);
        long time = 1_800_000_000_000L;
        File folder = new File(cache.getRoot(), data);
        for (String name : new String[]{"index", "old_0"}) assertTrue(new File(folder, name).setLastModified(time - 5000));
        assertTrue(new File(folder, "new_0").setLastModified(time + 5000));
        AppCache.sweep(cache.getRoot(), 0);
        assertEquals(200L, AppCache.size(cache.getRoot()));
        AppCache.sweep(cache.getRoot(), time);
        assertTrue(new File(folder, "index").exists());
        assertFalse(new File(folder, "old_0").exists());
        assertTrue(new File(folder, "new_0").exists());
    }
}
