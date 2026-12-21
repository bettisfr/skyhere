package it.skynow.app.notifications;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import it.skynow.app.R;
import it.skynow.app.astronomy.EclipseCatalog;
import it.skynow.app.astronomy.TransitCatalog;
import java.time.Instant;
import java.time.ZoneId;

/**
 * Alerts before the next solar eclipse, lunar eclipse or planetary transit visible from the forecast place.
 * Alarms go to {@link IssAlerts}, which receives every astronomy alarm and boot, and shares the place and
 * the refresh job with these alerts.
 */
public final class AstronomyEventAlerts {
    public enum Kind {
        SOLAR(1000, R.string.solar_eclipse_alerts),
        LUNAR(1001, R.string.lunar_eclipse_alerts),
        TRANSIT(1002, R.string.transit_alerts);

        /** Alarm and notification id; ISS passes use 0 upwards. */
        final int id;
        public final int title;

        Kind(int id, int title) {
            this.id = id;
            this.title = title;
        }
    }

    /** Intent extra asking MainActivity to open the eclipse or transit section of the Astronomy tab. */
    public static final String OPEN_EVENT_SECTION = "openAstronomyEventSection";
    /** Alarm extra naming the {@link Kind} of an event alarm. */
    static final String KIND = "kind";
    /** Lead times of the settings choices: off, at the start, 15 minutes, 1 hour and 1 day before. */
    private static final int[] LEAD_MINUTES = {0, 0, 15, 60, 1440};

    private AstronomyEventAlerts() {}

    public static int option(Context context, Kind kind) {
        return IssAlerts.settings(context).getInt("option_" + kind.name(), 1);
    }

    public static void setOption(Context context, Kind kind, int option) {
        synchronized (IssAlerts.class) {
            IssAlerts.settings(context).edit().putInt("option_" + kind.name(), option).apply();
            IssAlerts.cancelAlarm(context, kind.id);
            IssAlerts.stopJobIfDisabled(context);
        }
    }

    static boolean anyEnabled(Context context) {
        for (Kind kind : Kind.values()) if (option(context, kind) != 0) return true;
        return false;
    }

    static void cancelAll(Context context) {
        for (Kind kind : Kind.values()) IssAlerts.cancelAlarm(context, kind.id);
    }

    /** Schedules the next alert of every enabled kind. Blocking; run it off the main thread. */
    static void refresh(Context context, double latitude, double longitude, Instant now) {
        for (Kind kind : Kind.values()) {
            int selection = option(context, kind);
            if (selection == 0) continue;
            try {
                refresh(context, kind, selection, latitude, longitude, now);
            } catch (Exception error) {
                android.util.Log.w("SkyHere", "Astronomy event alerts could not be refreshed", error);
            }
        }
    }

    private static void refresh(Context context, Kind kind, int selection, double latitude,
                                double longitude, Instant now) throws Exception {
        SharedPreferences prefs = IssAlerts.settings(context);
        ZoneId zone = ZoneId.of(prefs.getString("zone", "UTC"));
        long lead = LEAD_MINUTES[selection] * 60L;
        long shown = prefs.getLong(shownKey(kind), 0);
        // The first event not over and not alerted yet; an overdue alert is then given at once.
        Instant start = null;
        Instant end = null;
        String title = null;
        if (kind == Kind.TRANSIT) {
            for (TransitCatalog.Event event : TransitCatalog.upcoming(latitude, longitude, now)) {
                if (!pending(event.visibleStart, event.visibleEnd, now, shown)) continue;
                if (start != null && !event.visibleStart.isBefore(start)) continue;
                start = event.visibleStart;
                end = event.visibleEnd;
                title = event.transit.planet;
            }
        } else {
            boolean lunar = kind == Kind.LUNAR;
            int limit = lunar ? EclipseCatalog.LAST_OFFLINE_LUNAR_YEAR : EclipseCatalog.LAST_OFFLINE_SOLAR_YEAR;
            int firstYear = now.atZone(zone).getYear();
            for (int year = firstYear; year <= limit && start == null; year += EclipseCatalog.yearsPerRequest(lunar)) {
                for (EclipseCatalog.Event event : EclipseCatalog.upcoming(context, lunar, year, latitude, longitude, now)) {
                    if (!pending(event.start, event.end, now, shown)) continue;
                    if (start != null && !event.start.isBefore(start)) continue;
                    start = event.start;
                    end = event.end;
                    title = event.type;
                }
            }
        }
        synchronized (IssAlerts.class) {
            if (selection != option(context, kind) || !zone.getId().equals(prefs.getString("zone", "UTC"))
                    || latitude != Double.parseDouble(prefs.getString("lat", "NaN"))
                    || longitude != Double.parseDouble(prefs.getString("lon", "NaN"))) return;
            if (start == null) {
                IssAlerts.cancelAlarm(context, kind.id);
                return;
            }
            Intent alarm = new Intent(context, IssAlerts.class).putExtra("id", kind.id)
                    .putExtra(KIND, kind.name()).putExtra("title", title)
                    .putExtra("rise", start.getEpochSecond()).putExtra("end", end.getEpochSecond())
                    .putExtra(IssAlerts.TIME_ZONE, zone.getId())
                    .putExtra(IssAlerts.OBSERVER, new double[]{latitude, longitude})
                    .putExtra(IssAlerts.PLACE, prefs.getString("place", ""));
            long trigger = AlertTiming.trigger(start.getEpochSecond(), end.getEpochSecond(), lead,
                    System.currentTimeMillis(), false);
            IssAlerts.schedule(context, trigger, IssAlerts.broadcast(context, kind.id, alarm));
        }
    }

    private static boolean pending(Instant start, Instant end, Instant now, long shownStart) {
        return end.isAfter(now) && start.getEpochSecond() > shownStart;
    }

    private static String shownKey(Kind kind) {
        return "shown_" + kind.name();
    }

    /** Shows the alert for an event alarm received by {@link IssAlerts}, unless it was turned off since. */
    static void show(Context context, Intent alarm, Kind kind, long minutes) {
        synchronized (IssAlerts.class) {
            long start = alarm.getLongExtra("rise", 0);
            if (option(context, kind) == 0 || !IssAlerts.matchesPlace(context, alarm)
                    || start <= IssAlerts.settings(context).getLong(shownKey(kind), 0)) return;
            String eventType = alarm.getStringExtra("title");
            String title = kind == Kind.TRANSIT ? context.getString(R.string.transit_of,
                    context.getString("Mercury".equals(eventType) ? R.string.mercury : R.string.venus))
                    : EclipseCatalog.typeLabel(context, eventType);
            String message = minutes > 0 ? context.getResources().getQuantityString(
                    R.plurals.astronomy_event_soon, (int) minutes, minutes)
                    : context.getString(R.string.astronomy_event_now);
            String place = alarm.getStringExtra(IssAlerts.PLACE);
            if (place != null && !place.isEmpty()) message = place + " · " + message;
            Intent destination = IssAlerts.destination(context, alarm).putExtra(OPEN_EVENT_SECTION, kind.name());
            IssAlerts.post(context, "astronomy_" + kind.name().toLowerCase(java.util.Locale.ROOT), kind.title,
                    kind.id, title, message, destination, alarm);
            IssAlerts.remember(context, shownKey(kind), start);
        }
    }
}
