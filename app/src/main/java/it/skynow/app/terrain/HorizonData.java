package it.skynow.app.terrain;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import it.skynow.app.R;
import it.skynow.app.net.Background;
import it.skynow.app.net.HttpText;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;

/** Downloads the heights of the ground and the named peaks around a place, keeps them in the cache, and works out the horizon. */
final class HorizonData {
    private static final String GROUND = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/";
    private static final String[] PEAKS = {"https://overpass-api.de/api/interpreter?data=",
            "https://overpass.private.coffee/api/interpreter?data="};
    private static final String CATALOGS = "https://raw.githubusercontent.com/bettisfr/skyhere/main/data/mountains/";

    private final File folder;
    private final String userAgent;
    private final boolean italian;
    private volatile boolean cancelled;

    HorizonData(Context context) {
        // Overpass refuses programs that give only a name.
        userAgent = "SkyHere/" + context.getString(R.string.sky_version_name);
        italian = context.getString(R.string.app_language_tag).startsWith("it");
        folder = new File(context.getCacheDir(), "terrain");
    }

    void cancel() {
        cancelled = true;
    }

    /** The outline with its peaks, and the towns around; {@code unnamed} when some names could not be had. */
    record Scene(Horizon horizon, List<Town> towns, boolean unnamed) {}

    /** {@code progress} gets the percentage downloaded, on a background thread. */
    CompletableFuture<Scene> load(double latitude, double longitude, IntConsumer progress) {
        GroundTiles ground = new GroundTiles(latitude, longitude);
        List<GroundTiles.Tile> tiles = ground.needed();
        AtomicInteger done = new AtomicInteger();
        List<CompletableFuture<?>> work = new ArrayList<>();
        AtomicBoolean unnamed = new AtomicBoolean();
        CompletableFuture<List<Peak>> peaks = names(() -> peaks(latitude, longitude), unnamed);
        work.add(peaks);
        CompletableFuture<List<Town>> towns = names(() -> towns(latitude, longitude), unnamed);
        work.add(towns);
        for (int i = 0; i < tiles.size(); i++) {
            int index = i;
            work.add(run(() -> {
                ground.set(index, heights(tiles.get(index)));
                progress.accept(100 * done.incrementAndGet() / tiles.size());
                return null;
            }));
        }
        return CompletableFuture.allOf(work.toArray(new CompletableFuture<?>[0]))
                .thenApplyAsync(all -> new Scene(new Horizon(latitude, longitude, ground, peaks.join()), towns.join(), unnamed.get()), Background.IO);
    }

    private interface Work<T> {
        T run() throws IOException;
    }

    /** The outline is worth showing even without names. */
    private <T> CompletableFuture<List<T>> names(Work<List<T>> work, AtomicBoolean unnamed) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return work.run();
            } catch (IOException error) {
                android.util.Log.w("SkyHere", "Names unavailable", error);
                unnamed.set(true);
                return List.of();
            }
        }, Background.IO);
    }

    private <T> CompletableFuture<T> run(Work<T> work) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                if (cancelled) throw new IOException("Cancelled");
                return work.run();
            } catch (IOException error) {
                // The rest would only be wasted; what is already saved serves the next try.
                cancelled = true;
                throw new CompletionException(error);
            }
        }, Background.IO);
    }

    private float[] heights(GroundTiles.Tile tile) throws IOException {
        String name = tile.zoom() + "_" + tile.x() + "_" + tile.y() + ".png";
        File file = new File(folder, name);
        byte[] image = file.exists() ? Files.readAllBytes(file.toPath()) : null;
        if (image == null) {
            image = HttpText.bytes(GROUND + tile.zoom() + "/" + tile.x() + "/" + tile.y() + ".png", 15_000);
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPremultiplied = false;
        options.inScaled = false;
        // The colours are numbers: they must not be adapted to a screen.
        options.inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB);
        Bitmap bitmap = BitmapFactory.decodeByteArray(image, 0, image.length, options);
        if (bitmap == null || bitmap.getWidth() != 256 || bitmap.getHeight() != 256) {
            file.delete();
            throw new IOException("Invalid ground tile " + name);
        }
        if (!file.exists()) save(file, image);
        int[] pixels = new int[256 * 256];
        bitmap.getPixels(pixels, 0, 256, 0, 0, 256, 256);
        bitmap.recycle();
        float[] heights = new float[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            // The sea floor is under water.
            heights[i] = Math.max(-430, (color >> 16 & 255) * 256 + (color >> 8 & 255) + (color & 255) / 256f - 32768);
        }
        return heights;
    }

    private List<Town> towns(double latitude, double longitude) throws IOException {
        try (BufferedReader table = Files.newBufferedReader(catalog("towns.tsv").toPath())) {
            return Town.around(latitude, longitude, table.lines()::iterator, italian);
        }
    }

    private List<Peak> peaks(double latitude, double longitude) throws IOException {
        double north = Horizon.RADIUS / 111_200, east = Horizon.degreesEast(latitude, north);
        try (BufferedReader table = Files.newBufferedReader(catalog("peaks.tsv").toPath())) {
            // Near the edge of the area only a few of the farthest peaks are missing: better than asking for all.
            double most = .85;
            if (Peak.covers(table.readLine(), latitude - north * most, longitude - east * most,
                    latitude + north * most, longitude + east * most)) {
                // The table is long: only the part around the place is read as peaks.
                return Peak.parse(table.lines().filter(line -> {
                    double at = Double.parseDouble(line.substring(0, line.indexOf('\t')));
                    return Math.abs(at - latitude) <= north;
                }).collect(Collectors.joining("\n")), italian);
            }
        } catch (IOException error) {
            android.util.Log.w("SkyHere", "Peak catalog unavailable", error);
        }
        return askedPeaks(latitude, longitude);
    }

    /**
     * A table of names. They live in the repository (data/mountains), not in the app, like the webcams. Mountains and
     * towns stay where they are, so each table is downloaded only once.
     */
    private File catalog(String name) throws IOException {
        File file = new File(folder, name);
        if (!file.exists()) save(file, HttpText.bytes(CATALOGS + name, 20_000));
        return file;
    }

    /** Outside the area of the catalog the peaks are asked to OpenStreetMap. */
    private List<Peak> askedPeaks(double latitude, double longitude) throws IOException {
        double north = Horizon.RADIUS / 111_200;
        double east = Horizon.degreesEast(latitude, north);
        // Whole degrees, so that moving a little does not ask for them again.
        int south = (int) Math.max(-90, Math.floor(latitude - north)), top = (int) Math.min(90, Math.ceil(latitude + north));
        int west = wrap((int) Math.floor(longitude - east)), right = wrap((int) Math.ceil(longitude + east));
        String box = String.format(Locale.US, "%d,%d,%d,%d", south, west, top, right);
        File file = new File(folder, "names_" + box.replace(',', '_') + ".tsv");
        if (file.exists()) return Peak.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8), italian);
        String query = "[out:csv(::lat,::lon,ele,name,\"name:it\",\"name:en\";false;\"\t\")][timeout:20];node[natural~\"^(peak|volcano)$\"][name](" + box + ");out;";
        IOException failure = null;
        for (String server : PEAKS) {
            try {
                String table = HttpText.read(server + URLEncoder.encode(query, "UTF-8"), 25_000, "User-Agent", userAgent);
                List<Peak> peaks = Peak.parse(table, italian);
                save(file, table.getBytes(StandardCharsets.UTF_8));
                return peaks;
            } catch (IOException error) {
                android.util.Log.w("SkyHere", "Peaks unavailable", error);
                failure = error;
            }
        }
        throw failure;
    }

    private static int wrap(int longitude) {
        return Math.floorMod(longitude + 180, 360) - 180;
    }

    /** Written aside and then renamed, so that a half-written file is never read. */
    private void save(File file, byte[] content) throws IOException {
        Files.createDirectories(folder.toPath());
        File part = File.createTempFile("part", null, folder);
        Files.write(part.toPath(), content);
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
}
