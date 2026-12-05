package it.skynow.app.seismic;

import android.content.Context;
import android.content.SharedPreferences;
import it.skynow.app.R;

public final class EarthquakePreferences {
    public static final String RADIUS_KEY = "earthquakeRadius";
    public static final String MINIMUM_MAGNITUDE_KEY = "earthquakeMinimumMagnitude";
    public static final int DEFAULT_RADIUS = 50;
    public static final int MAX_RADIUS = 500;
    public static final int RADIUS_STEP_KM = 10;

    private static final int[] MAGNITUDE_THRESHOLDS = {0, 2, 3, 4};

    private EarthquakePreferences() {}

    public static int radius(SharedPreferences preferences) {
        int saved = preferences.getInt(RADIUS_KEY, DEFAULT_RADIUS);
        int rounded = Math.round((float) saved / RADIUS_STEP_KM) * RADIUS_STEP_KM;
        return Math.max(RADIUS_STEP_KM, Math.min(rounded, MAX_RADIUS));
    }

    public static int minimumMagnitude(SharedPreferences preferences) {
        return preferences.getInt(MINIMUM_MAGNITUDE_KEY, 0);
    }

    public static String[] magnitudeOptions(Context context) {
        String[] options = new String[MAGNITUDE_THRESHOLDS.length];
        options[0] = context.getString(R.string.earthquake_all_magnitudes);
        for (int i = 1; i < options.length; i++) options[i] = context.getString(R.string.earthquake_magnitude_threshold, MAGNITUDE_THRESHOLDS[i]);
        return options;
    }

    public static int magnitudeIndex(int threshold) {
        for (int i = 0; i < MAGNITUDE_THRESHOLDS.length; i++) {
            if (MAGNITUDE_THRESHOLDS[i] == threshold) return i;
        }
        return 0;
    }

    public static int magnitudeThreshold(int index) {
        return MAGNITUDE_THRESHOLDS[index];
    }
}
