package it.skynow.app.astronomy;

import android.content.Context;
import android.util.Log;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class SeasonCalendar {
    private static List<Instant> events;

    private SeasonCalendar() {}

    /** UTC timestamps from the US Naval Observatory Earth Seasons API. */
    public static synchronized List<Instant> events(Context context) {
        if (events != null) return events;
        List<Instant> dates = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open("astronomical-seasons-utc.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) dates.add(Instant.parse(line));
        } catch (IOException | DateTimeParseException error) {
            Log.w("SkyHere", "Season calendar unavailable", error);
            return Collections.emptyList();
        }
        events = Collections.unmodifiableList(dates);
        return events;
    }
}
