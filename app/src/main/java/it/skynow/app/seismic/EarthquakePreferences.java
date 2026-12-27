package it.skynow.app.seismic;

import android.content.Context;
import android.content.SharedPreferences;
import it.skynow.app.R;

public final class EarthquakePreferences {
    public static final String RADIUS_KEY = "earthquakeRadius";
    private static final String MINIMUM_MAGNITUDE_KEY = "earthquakeMinimumMagnitude";
    public static final int DEFAULT_RADIUS = 50;
    public static final int MAX_RADIUS = 500;
    public static final int RADIUS_STEP_KM = 10;

    /** The highest minimum magnitude, and the step from 0, which stands for all magnitudes. */
    public static final double MAX_MAGNITUDE = 6, MAGNITUDE_STEP = .5;

    private EarthquakePreferences() {}

    public static int radius(SharedPreferences preferences) {
        int saved = preferences.getInt(RADIUS_KEY, DEFAULT_RADIUS);
        int rounded = Math.round((float) saved / RADIUS_STEP_KM) * RADIUS_STEP_KM;
        return Math.max(RADIUS_STEP_KM, Math.min(rounded, MAX_RADIUS));
    }

    public static double minimumMagnitude(SharedPreferences preferences) {
        // Versions up to 0.8.2 saved a whole number.
        return preferences.getAll().get(MINIMUM_MAGNITUDE_KEY) instanceof Number saved
                ? Math.max(0, Math.min(saved.doubleValue(), MAX_MAGNITUDE)) : 0;
    }

    public static void saveMinimumMagnitude(SharedPreferences preferences, double minimum) {
        preferences.edit().putFloat(MINIMUM_MAGNITUDE_KEY, (float) minimum).apply();
    }

    public static String magnitudeText(Context context, double minimum) {
        return minimum == 0 ? context.getString(R.string.earthquake_all_magnitudes)
                : context.getString(R.string.earthquake_magnitude_threshold, minimum);
    }
}
