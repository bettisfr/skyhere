package it.skynow.app.notifications;

import android.content.Context;

/**
 * The one switch above every alert. While it is off no alert is enabled, but the choice made for each
 * one is kept, so turning it on again brings them back as they were.
 */
public final class AlertSwitch {
    private static final String KEY = "allAlerts";

    private AlertSwitch() {}

    public static boolean isOn(Context context) {
        return IssAlerts.settings(context).getBoolean(KEY, true);
    }

    public static void set(Context context, boolean on) {
        IssAlerts.settings(context).edit().putBoolean(KEY, on).apply();
        IssAlerts.switched(context);
        WeatherAlerts.switched(context);
        AuroraAlerts.switched(context);
        EarthquakeAlertCheck.updateSchedule(context);
    }
}
