package it.skynow.app.notifications;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import it.skynow.app.MainActivity;
import it.skynow.app.R;
import it.skynow.app.SkyLanguage;
import it.skynow.app.astronomy.IssPasses;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Alerts before visible ISS passes over the forecast place.
 *
 * <p>This receiver also gets the alarms of {@link AstronomyEventAlerts} and the boot broadcast, and its
 * refresh job reschedules both kinds of alert: they share the place, the preferences and the alarm setup.
 */
public final class IssAlerts extends BroadcastReceiver {
    static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final int JOB = 173;
    public static final String OPEN_ISS = "openIssAlerts";
    public static final String TRACK = "issNotificationTrack";
    public static final String TIME_ZONE = "issNotificationZone";
    public static final String OBSERVER = "issNotificationObserver";
    public static final String PLACE = "issNotificationPlace";
    private static final String CHANNEL = "iss_passes";
    /** Lead times of the settings choices: off, at the start, 5, 10 and 15 minutes before. */
    private static final int[] LEAD_MINUTES = {0, 0, 5, 10, 15};

    /** The place and the choices of both the ISS and the eclipse and transit alerts. */
    static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("iss_alerts", Context.MODE_PRIVATE);
    }

    /** The choice in use: off while {@link AlertSwitch} is off. */
    static int option(Context context) {
        return AlertSwitch.isOn(context) ? chosen(context) : 0;
    }

    /** The choice made in the settings. */
    public static int chosen(Context context) {
        return settings(context).getInt("option", 1);
    }

    /** Drops or rebuilds the alarms of the ISS, the events and the calendar after {@link AlertSwitch} changed. */
    static void switched(Context context) {
        synchronized (IssAlerts.class) {
            if (!AlertSwitch.isOn(context)) {
                cancelPasses(context);
                AstronomyEventAlerts.cancelAll(context);
                CalendarEventAlerts.cancelAll(context);
            }
            stopJobIfDisabled(context);
        }
        refreshSoon(context);
    }

    public static void setOption(Context context, int option) {
        settings(context).edit().putInt("option", option).apply();
        cancelPasses(context);
        stopJobIfDisabled(context);
    }

    /** Whether any of the astronomical alerts is enabled. */
    public static boolean anyEnabled(Context context) {
        return option(context) != 0 || AstronomyEventAlerts.anyEnabled(context) || CalendarEventAlerts.anyEnabled(context);
    }

    static void stopJobIfDisabled(Context context) {
        if (anyEnabled(context)) return;
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        scheduler.cancel(JOB);
        scheduler.cancel(JOB + 1);
    }

    private static void ensurePeriodicSchedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(JOB) == null) {
            scheduler.schedule(new JobInfo.Builder(JOB, new ComponentName(context, IssAlertRefresh.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(12 * 60 * 60 * 1000L).setPersisted(true).build());
        }
    }

    /** Local calendar alarms can be rebuilt even when the device has no network connection. */
    static void refreshSoon(Context context) {
        if (!anyEnabled(context) || settings(context).getString("lat", "").isEmpty()) return;
        ensurePeriodicSchedule(context);
        context.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(JOB + 1,
                new ComponentName(context, IssAlertRefresh.class)).build());
    }

    /** Remembers the forecast place and reschedules the ISS, eclipse and transit alerts for it. */
    public static void update(Context context, double lat, double lon, double elevation, String zone, String place) {
        if (!Double.isFinite(lat) || !Double.isFinite(lon)) return;
        Context app = context.getApplicationContext();
        SharedPreferences prefs = settings(app);
        if (!Double.toString(lat).equals(prefs.getString("lat", ""))
                || !Double.toString(lon).equals(prefs.getString("lon", ""))
                || !zone.equals(prefs.getString("zone", ""))) {
            cancelPasses(app);
            AstronomyEventAlerts.cancelAll(app);
            CalendarEventAlerts.cancelAll(app);
        }
        prefs.edit().putString("lat", Double.toString(lat)).putString("lon", Double.toString(lon))
                .putString("elevation", Double.toString(Double.isFinite(elevation) ? elevation : 0))
                .putString("zone", zone).putString("place", place).apply();
        // The place is kept even with every alert off, so that turning them on does not use an old one.
        if (!anyEnabled(app)) return;
        ensurePeriodicSchedule(app);
        WORKER.execute(() -> {
            try {
                refresh(app);
            } catch (Exception error) {
                android.util.Log.w("SkyHere", "Astronomy alerts could not be refreshed", error);
            }
        });
    }

    /** Reschedules every enabled alert. Blocking; run it off the main thread. */
    static void refresh(Context context) throws IOException {
        SharedPreferences prefs = settings(context);
        int option = option(context);
        String lat = prefs.getString("lat", "");
        String lon = prefs.getString("lon", "");
        String zone = prefs.getString("zone", "UTC");
        if (!anyEnabled(context) || lat.isEmpty() || lon.isEmpty()) return;
        double latitude = Double.parseDouble(lat);
        double longitude = Double.parseDouble(lon);
        Instant now = Instant.now();
        CalendarEventAlerts.refresh(context, latitude, longitude, now);
        AstronomyEventAlerts.refresh(context, latitude, longitude, now);
        if (option == 0) return;
        double elevation = Double.parseDouble(prefs.getString("elevation", "0"));
        List<IssPasses.Pass> passes = IssPasses.upcoming(context, latitude, longitude, elevation, now);
        synchronized (IssAlerts.class) {
            if (option != option(context) || !lat.equals(prefs.getString("lat", ""))
                    || !lon.equals(prefs.getString("lon", ""))
                    || !zone.equals(prefs.getString("zone", "UTC"))) return;
            cancelPasses(context);
            long nowMillis = System.currentTimeMillis();
            long shownRise = prefs.getLong("shownRise", 0);
            int count = 0;
            for (IssPasses.Pass pass : passes) {
                // A pass whose alert is overdue but not shown yet is alerted at once, not dropped.
                long trigger = AlertTiming.trigger(pass.rise.time, pass.set.time, LEAD_MINUTES[option] * 60L,
                        nowMillis, pass.rise.time <= shownRise);
                if (trigger == AlertTiming.NONE) continue;
                schedule(context, trigger, passAlarm(context, count++, pass));
            }
            prefs.edit().putInt("count", count).apply();
        }
    }

    static void cancelAlarm(Context context, int id) {
        PendingIntent existing = PendingIntent.getBroadcast(context, id, new Intent(context, IssAlerts.class),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (existing != null) {
            context.getSystemService(AlarmManager.class).cancel(existing);
            existing.cancel();
        }
    }

    private static synchronized void cancelPasses(Context context) {
        SharedPreferences prefs = settings(context);
        for (int i = 0; i < prefs.getInt("count", 0); i++) {
            cancelAlarm(context, i);
        }
        prefs.edit().remove("count").apply();
    }

    public static boolean canScheduleExactly(Context context) {
        return Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    static void schedule(Context context, long trigger, PendingIntent intent) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        if (canScheduleExactly(context)) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, intent);
                return;
            } catch (SecurityException ignored) {
                // The exact alarm permission can change between checking and scheduling.
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, intent);
    }

    private static PendingIntent passAlarm(Context context, int id, IssPasses.Pass pass) {
        SharedPreferences prefs = settings(context);
        Intent alarm = new Intent(context, IssAlerts.class).putExtra("id", id)
                .putExtra(TRACK, pass.notificationTrack()).putExtra("rise", pass.rise.time)
                .putExtra("end", pass.set.time)
                .putExtra(TIME_ZONE, prefs.getString("zone", java.time.ZoneId.systemDefault().getId()))
                .putExtra(OBSERVER, new double[]{Double.parseDouble(prefs.getString("lat", "0")),
                        Double.parseDouble(prefs.getString("lon", "0")),
                        Double.parseDouble(prefs.getString("elevation", "0"))})
                .putExtra(PLACE, prefs.getString("place", ""));
        return broadcast(context, id, alarm);
    }

    static PendingIntent broadcast(Context context, int id, Intent alarm) {
        return PendingIntent.getBroadcast(context, id, alarm, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public void onReceive(Context context, Intent intent) {
        context = SkyLanguage.withPreference(context);
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            WeatherAlerts.updateSchedule(context);
            EarthquakeAlertCheck.updateSchedule(context);
            AuroraAlerts.updateSchedule(context);
            refreshSoon(context);
            return;
        }
        if (AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(intent.getAction())) {
            refreshSoon(context);
            return;
        }
        int id = intent.getIntExtra("id", -1);
        long now = Instant.now().getEpochSecond();
        // An alarm held back until after the event is dropped: the alert would come too late.
        if (id < 0 || now > intent.getLongExtra("end", 0)) return;
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        long minutes = (intent.getLongExtra("rise", 0) - now + 59) / 60;
        String calendarKind = intent.getStringExtra(CalendarEventAlerts.KIND);
        if (calendarKind != null) {
            CalendarEventAlerts.show(context, intent, CalendarEventAlerts.Kind.valueOf(calendarKind));
            return;
        }
        String kind = intent.getStringExtra(AstronomyEventAlerts.KIND);
        if (kind != null) {
            AstronomyEventAlerts.show(context, intent, AstronomyEventAlerts.Kind.valueOf(kind), minutes);
            return;
        }
        synchronized (IssAlerts.class) {
            long start = intent.getLongExtra("rise", 0);
            if (option(context) == 0 || !matchesPlace(context, intent)
                    || start <= settings(context).getLong("shownRise", 0)) return;
            String message = minutes > 0 ? context.getResources().getQuantityString(R.plurals.iss_alert_soon, (int) minutes, minutes)
                    : context.getString(R.string.iss_alert_now);
            Intent destination = destination(context, intent).putExtra(OPEN_ISS, true)
                    .putExtra(TRACK, intent.getDoubleArrayExtra(TRACK));
            post(context, CHANNEL, R.string.iss_alerts, id, context.getString(R.string.iss_alerts), message,
                    destination, intent);
            remember(context, "shownRise", start);
        }
    }

    static boolean matchesPlace(Context context, Intent alarm) {
        double[] observer = alarm.getDoubleArrayExtra(OBSERVER);
        SharedPreferences prefs = settings(context);
        return observer != null && observer.length >= 2 && prefs.getString("zone", "UTC").equals(alarm.getStringExtra(TIME_ZONE))
                && observer[0] == Double.parseDouble(prefs.getString("lat", "NaN"))
                && observer[1] == Double.parseDouble(prefs.getString("lon", "NaN"));
    }

    /** Records the start of the latest event alerted under {@code key}, so rescheduling does not alert it again. */
    static synchronized void remember(Context context, String key, long start) {
        SharedPreferences prefs = settings(context);
        if (start > prefs.getLong(key, 0)) prefs.edit().putLong(key, start).apply();
    }

    /** Opens the app on the alerted place's astronomy, with the place and zone of {@code alarm}. */
    static Intent destination(Context context, Intent alarm) {
        return new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(TIME_ZONE, alarm.getStringExtra(TIME_ZONE))
                .putExtra(OBSERVER, alarm.getDoubleArrayExtra(OBSERVER))
                .putExtra(PLACE, alarm.getStringExtra(PLACE));
    }

    static void post(Context context, String channel, int channelName, int id, String title, String message,
                     Intent destination, Intent alarm) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(channel, context.getString(channelName),
                NotificationManager.IMPORTANCE_HIGH));
        long start = alarm.getLongExtra("rise", 0);
        // A distinct data URI keeps the pending intents of different alerts apart.
        if (start != 0) destination.setData(android.net.Uri.parse("skyhere:iss/" + id + "/" + start));
        PendingIntent open = PendingIntent.getActivity(context, id, destination,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder notification = new Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_weather_notification).setContentTitle(title)
                .setContentText(message).setContentIntent(open).setAutoCancel(true);
        if (alarm.hasExtra(CalendarEventAlerts.KIND) || alarm.hasExtra(AstronomyEventAlerts.KIND)) {
            notification.setStyle(new Notification.BigTextStyle().bigText(message).setBigContentTitle(title));
        }
        manager.notify(id, notification.build());
    }
}
