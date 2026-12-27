package it.skynow.app.net;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Large tables that live in the repository (its data folder), not in the app, to keep it small. They hardly ever
 * change, so each is downloaded once and then stays in the cache.
 */
public final class RepositoryData {
    private static final String ROOT = "https://raw.githubusercontent.com/bettisfr/skyhere/main/data/";
    private static final int TIMEOUT_MS = 20_000;

    private RepositoryData() {}

    /** The file at {@code path} in the data folder. Run it off the main thread. */
    public static File file(Context context, String path) throws IOException {
        File file = new File(new File(context.getCacheDir(), "repository"), path.replace('/', '_'));
        if (!file.exists()) save(file, HttpText.bytes(ROOT + path, TIMEOUT_MS));
        return file;
    }

    /** Written aside and then renamed, so that a half-written file is never read. */
    public static void save(File file, byte[] content) throws IOException {
        File folder = file.getParentFile();
        Files.createDirectories(folder.toPath());
        File part = File.createTempFile("part", null, folder);
        Files.write(part.toPath(), content);
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
}
