package it.skynow.app.ui;

import android.content.SharedPreferences;
import android.content.ComponentName;
import android.content.Context;
import it.skynow.app.MainActivity;

public final class DisplayPreferences {
    public static final String TEMPERATURE_UNIT = "temperatureUnit";
    public static final String CLOCK_24 = "clock24";
    public static final String WIND_UNIT = "windUnit";
    public static final String PRESSURE_UNIT = "pressureUnit";
    /** Whether the current temperature shows its tenths: 9,3° rather than 9°. */
    public static final String DECIMAL_NOW = "decimalNow";

    private DisplayPreferences() {}

    public static SharedPreferences mainPreferences(Context context) {
        String name = new ComponentName(context, MainActivity.class).getShortClassName();
        return context.getSharedPreferences(name.startsWith(".") ? name.substring(1) : name, Context.MODE_PRIVATE);
    }

    public static int temperatureUnit(SharedPreferences preferences) {
        int unit = preferences.getInt(TEMPERATURE_UNIT, preferences.getBoolean("fahrenheit", false) ? 1 : 0);
        return Math.max(0, Math.min(unit, Formats.TEMPERATURE_UNITS.length - 1));
    }

}
