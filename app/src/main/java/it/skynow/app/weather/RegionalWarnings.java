package it.skynow.app.weather;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Shared regional alert lookup for the forecast and background notifications. */
public final class RegionalWarnings {
    private RegionalWarnings() {}

    public record Snapshot(String scope, List<WeatherWarning> warnings) {}

    public static Snapshot fetch(String region, double latitude, double longitude, LocalDate date) throws Exception {
        if (region.equals("umbria")) {
            try {
                UmbriaWarnings.Snapshot local = UmbriaWarnings.snapshot(latitude, longitude, date);
                return new Snapshot("umbria:" + local.scope(), local.warnings());
            } catch (Exception error) {
                android.util.Log.w("UmbriaWarnings", "Regional warning feed unavailable", error);
            }
        }
        List<WeatherWarning> result = new ArrayList<>();
        for (MeteoAlarm.Warning warning : MeteoAlarm.warnings()) {
            if (MeteoAlarm.regionKey(warning.area).equals(region)) result.add(warning);
        }
        return new Snapshot("meteoalarm:" + region, result);
    }
}
