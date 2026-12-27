package it.skynow.app.notifications;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import it.skynow.app.MainActivity;
import it.skynow.app.R;
import it.skynow.app.SkyLanguage;
import it.skynow.app.ui.DisplayPreferences;
import it.skynow.app.weather.MeteoAlarm;
import it.skynow.app.weather.RegionalWarnings;
import it.skynow.app.weather.WeatherWarning;
import it.skynow.app.weather.WarningTitles;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Alerts for newly published weather warnings in the selected forecast area. */
public final class WeatherAlerts {
    public static final String OPEN_WEATHER = "openWeatherWarning";
    private static final String CHANNEL = "weather_alerts";
    private static final int JOB_ID = 178;
    private static final int CHECK_NOW_JOB_ID = 179;
    private static final ZoneId ITALY = ZoneId.of("Europe/Rome");
    private static final long RETENTION_SECONDS = 7 * 86400L;
    private static long revision;

    private WeatherAlerts() {}

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences(CHANNEL, Context.MODE_PRIVATE);
    }

    /** The choice in use: off while {@link AlertSwitch} is off. */
    public static int option(Context context) {
        return AlertSwitch.isOn(context) ? chosen(context) : 0;
    }

    /** The choice made in the settings. */
    public static int chosen(Context context) {
        return settings(context).getInt("threshold", 1);
    }

    public static synchronized void setOption(Context context, int threshold) {
        settings(context).edit().putInt("threshold", threshold).apply();
        switched(context);
    }

    static synchronized void switched(Context context) {
        boolean off = option(context) == 0;
        if (off) settings(context).edit().remove("scope").apply();
        revision++;
        updateSchedule(context);
        if (!off) checkSoon(context);
    }

    private record Place(String region, double latitude, double longitude) {}

    private static Place place(Context context) {
        SharedPreferences prefs = settings(context);
        return new Place(prefs.getString("region", ""),
                Double.parseDouble(prefs.getString("latitude", "0")),
                Double.parseDouble(prefs.getString("longitude", "0")));
    }

    public static synchronized void setLocation(Context context, String country, String region, double lat, double lon) {
        String key = "IT".equalsIgnoreCase(country) ? MeteoAlarm.regionKey(region) : "";
        Place selected = new Place(key, key.equals("umbria") ? lat : 0, key.equals("umbria") ? lon : 0);
        if (selected.equals(place(context))) return;
        settings(context).edit().putString("region", key)
                .putString("latitude", Double.toString(selected.latitude))
                .putString("longitude", Double.toString(selected.longitude)).apply();
        revision++;
        updateSchedule(context);
        if (option(context) > 0 && !key.isEmpty()) checkSoon(context);
    }

    public static void updateSchedule(Context context) {
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (option(context) == 0 || place(context).region.isEmpty()) {
            jobs.cancel(JOB_ID);
            jobs.cancel(CHECK_NOW_JOB_ID);
        } else if (jobs.getPendingJob(JOB_ID) == null) {
            jobs.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(context, WeatherAlertCheck.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15 * 60_000L)
                    .setPersisted(true).build());
            checkSoon(context);
        }
    }

    private static void checkSoon(Context context) {
        if (place(context).region.isEmpty()) return;
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        jobs.schedule(new JobInfo.Builder(CHECK_NOW_JOB_ID, new ComponentName(context, WeatherAlertCheck.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
    }

    static void check(Context context) throws Exception {
        Place selected;
        long requestRevision;
        synchronized (WeatherAlerts.class) {
            selected = place(context);
            requestRevision = revision;
            if (option(context) == 0 || selected.region.isEmpty()) return;
        }
        LocalDate date = LocalDate.now(ITALY);
        RegionalWarnings.Snapshot snapshot = RegionalWarnings.fetch(selected.region, selected.latitude,
                selected.longitude, date);
        if (!date.equals(LocalDate.now(ITALY))) throw new IOException("Date changed during weather warning check");
        synchronized (WeatherAlerts.class) {
            if (Thread.currentThread().isInterrupted() || revision != requestRevision) return;
            process(context, snapshot);
        }
    }

    private static void process(Context context, RegionalWarnings.Snapshot snapshot) {
        SharedPreferences prefs = settings(context);
        SharedPreferences seen = context.getSharedPreferences("weather_alert_seen", Context.MODE_PRIVATE);
        boolean established = snapshot.scope().equals(prefs.getString("scope", ""));
        Instant now = Instant.now();
        int threshold = option(context);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        Context localized = SkyLanguage.withPreference(context);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, localized.getString(R.string.weather_alerts),
                NotificationManager.IMPORTANCE_HIGH));
        boolean allowed = (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) && manager.areNotificationsEnabled()
                && manager.getNotificationChannel(CHANNEL).getImportance() != NotificationManager.IMPORTANCE_NONE;
        SharedPreferences.Editor cleanup = seen.edit();
        Map<String, Long> history = new HashMap<>();
        for (Map.Entry<String, ?> entry : seen.getAll().entrySet()) {
            if (!(entry.getValue() instanceof Long value)) continue;
            if (value / 10 < now.getEpochSecond() - RETENTION_SECONDS) cleanup.remove(entry.getKey());
            else history.merge(WeatherAlertRule.canonicalKey(entry.getKey()), value, WeatherAlertRule::mergeHistory);
        }
        cleanup.apply();
        for (Map.Entry<String, WeatherWarning> entry : WeatherAlertRule.activeWarnings(snapshot.warnings(), now).entrySet()) {
            String key = entry.getKey();
            WeatherWarning warning = entry.getValue();
            int severity = WeatherAlertRule.severity(warning);
            long previous = history.getOrDefault(key, 0L);
            int previousSeverity = (int) (previous % 10);
            boolean notify = allowed && WeatherAlertRule.shouldNotify(warning, now, threshold, previousSeverity, established);
            // Commit before posting so polling, process restarts and job retries cannot repeat an alert.
            if (!seen.edit().putLong(key, Math.max(warning.expires.getEpochSecond(), previous / 10) * 10
                    + Math.max(severity, previousSeverity)).commit()) continue;
            if (notify) show(localized, manager, key, warning, severity);
        }
        prefs.edit().putString("scope", snapshot.scope()).apply();
    }

    private static void show(Context context, NotificationManager manager, String key, WeatherWarning warning, int severity) {
        Locale locale = Locale.forLanguageTag(context.getString(R.string.app_language_tag));
        boolean clock24 = DisplayPreferences.mainPreferences(context).getBoolean(DisplayPreferences.CLOCK_24, true);
        DateTimeFormatter validity = DateTimeFormatter.ofPattern("EEE d MMM, " + (clock24 ? "HH:mm" : "h:mm a"), locale)
                .withZone(ITALY);
        String detail = context.getString(R.string.regional_warning_validity, warning.area,
                validity.format(warning.start), validity.format(warning.expires), warning.source);
        Intent open = new Intent(context, MainActivity.class).putExtra(OPEN_WEATHER, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap = PendingIntent.getActivity(context, JOB_ID, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        int color = severity == 3 ? R.color.signal_red : severity == 2 ? R.color.signal_orange : R.color.signal_yellow;
        manager.notify(key, 0, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_weather_notification).setColor(context.getColor(color))
                .setContentTitle(WarningTitles.title(context, warning.event))
                .setContentText(detail).setStyle(new Notification.BigTextStyle().bigText(detail))
                .setContentIntent(tap).setAutoCancel(true).build());
    }
}
