package it.skynow.app.weather;

import android.content.Context;

/** How the weather icons are drawn, chosen in the settings: filled shapes or outlines. */
public final class WeatherIconStyle {
    private WeatherIconStyle() {}

    public static boolean outline(Context context) {
        return context.getSharedPreferences("appearance", Context.MODE_PRIVATE).getBoolean("outlineWeatherIcons", false);
    }

    public static void saveOutline(Context context, boolean outline) {
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit()
                .putBoolean("outlineWeatherIcons", outline).apply();
    }
}
