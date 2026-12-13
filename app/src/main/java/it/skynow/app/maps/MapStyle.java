package it.skynow.app.maps;

import android.content.Context;

/** The base map style of the web maps, chosen in the settings: OpenStreetMap's colors, softened or gray. */
public final class MapStyle {
    /** As the map pages name them, in the order of the settings. */
    public static final String[] NAMES = {"standard", "soft", "gray"};

    private MapStyle() {}

    public static int preference(Context context) {
        int saved = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).getInt("mapStyle", 0);
        return saved >= 0 && saved < NAMES.length ? saved : 0;
    }

    public static void savePreference(Context context, int style) {
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putInt("mapStyle", style).apply();
    }

    public static String name(Context context) {
        return NAMES[preference(context)];
    }
}
