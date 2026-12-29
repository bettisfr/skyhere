package it.skynow.app.maps;

import it.skynow.app.net.HttpText;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.json.JSONObject;

/** Finds the latest precipitation image of the Italian Civil Protection. */
final class DpcRadar {
    private static final String METADATA = "https://radar-api.protezionecivile.it/findLastProductByType?type=SRI";
    private static final String IMAGES = "https://s3-prod-dpc-radar-webp-cache.s3.eu-south-1.amazonaws.com/SRI/";
    /** A tile over central Italy, of the most detailed level, which is published last. */
    private static final String SAMPLE = "/7/68/47/sri.webp";
    private static final DateTimeFormatter FOLDER = DateTimeFormatter.ofPattern("yyyy/MM/dd/HHmm", Locale.ROOT).withZone(ZoneOffset.UTC);
    private static final long STEP_MS = Duration.ofMinutes(5).toMillis();
    /** Images come out 5 to 10 minutes late: an older index has stopped. */
    private static final long FRESH_MS = Duration.ofMinutes(15).toMillis();
    private static final long SEARCH_MS = Duration.ofHours(2).toMillis();

    /** Tells whether the image of a time, in epoch milliseconds, has been published. */
    interface Published {
        boolean at(long time) throws IOException;
    }

    final long time;
    final long step;

    private DpcRadar(long time, long step) {
        this.time = time;
        this.step = step;
    }

    static DpcRadar latest(String userAgent) throws Exception {
        long listed = -1, step = STEP_MS;
        Exception failure = null;
        try {
            JSONObject product = new JSONObject(HttpText.read(METADATA, 8000,
                    "Origin", "https://radar.protezionecivile.it", "User-Agent", userAgent))
                    .getJSONArray("lastProducts").getJSONObject(0);
            step = Duration.parse(product.getString("period")).toMillis();
            listed = product.getLong("time");
        } catch (Exception unavailable) {
            failure = unavailable;
        }
        long time = latest(listed, step, System.currentTimeMillis(), candidate ->
                HttpText.bytesIfOk(IMAGES + FOLDER.format(Instant.ofEpochMilli(candidate)) + SAMPLE, 4000, "User-Agent", userAgent) != null);
        if (time < 0) throw failure != null ? failure : new IOException("No recent Radar-DPC image");
        return new DpcRadar(time, step);
    }

    /**
     * The time of the latest image: the {@code listed} one or, since the index at times stops while images keep
     * coming, a later one found by looking for it. {@code listed} and the result are negative when there is none.
     */
    static long latest(long listed, long step, long now, Published published) throws IOException {
        if (listed >= now - FRESH_MS) return listed;
        long oldest = Math.max(listed + 1, now - SEARCH_MS);
        for (long time = Math.floorDiv(now, step) * step; time >= oldest; time -= step) {
            if (published.at(time)) return time;
        }
        return listed;
    }
}
