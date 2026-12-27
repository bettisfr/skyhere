package it.skynow.app.notifications;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import it.skynow.app.R;
import it.skynow.app.astronomy.OrbitalApsides;
import it.skynow.app.astronomy.SeasonCalendar;
import it.skynow.app.astronomy.SkyPosition;
import it.skynow.app.astronomy.SolarExtremes;
import it.skynow.app.ui.DisplayPreferences;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Alerts for annual solar extremes and the nearest and farthest points of the Earth and Moon. */
public final class CalendarEventAlerts {
    public static final String OPEN_CALENDAR = "openAstronomyCalendar";
    static final String KIND = "calendarKind";
    private static final String CHANNEL = "astronomy_calendar";
    private static final int[] LEAD_MINUTES = {0, 0, 15, 60, 1440};
    private static final long GRACE_SECONDS = 3600;

    public enum Kind {
        SHORTEST_DAY(1100, R.string.shortest_day),
        LONGEST_DAY(1101, R.string.longest_day),
        MARCH_EQUINOX(1110, R.string.march_equinox),
        SEPTEMBER_EQUINOX(1111, R.string.september_equinox),
        EARLIEST_SUNRISE(1102, R.string.earliest_sunrise),
        LATEST_SUNRISE(1103, R.string.latest_sunrise),
        EARLIEST_SUNSET(1104, R.string.earliest_sunset),
        LATEST_SUNSET(1105, R.string.latest_sunset),
        PERIGEE(1106, R.string.lunar_perigee),
        APOGEE(1107, R.string.lunar_apogee),
        PERIHELION(1108, R.string.earth_perihelion),
        APHELION(1109, R.string.earth_aphelion);

        final int id;
        public final int title;

        Kind(int id, int title) {
            this.id = id;
            this.title = title;
        }

        boolean solstice() { return this == SHORTEST_DAY || this == LONGEST_DAY; }
        boolean orbital() { return id >= PERIGEE.id && id <= APHELION.id; }
        boolean equinox() { return this == MARCH_EQUINOX || this == SEPTEMBER_EQUINOX; }
    }

    private record Event(Instant start, Instant end, long identity, long detail) {}

    private CalendarEventAlerts() {}

    private static String optionKey(Kind kind) { return "calendar_option_" + kind.name(); }
    private static String shownKey(Kind kind) {
        // Keep the solstice instant distinct from a notification about the length of the day.
        return (kind.solstice() ? "calendar_solstice_shown_" : "calendar_shown_") + kind.name();
    }

    /** The choice in use: off while {@link AlertSwitch} is off. */
    static int option(Context context, Kind kind) {
        return AlertSwitch.isOn(context) ? chosen(context, kind) : 0;
    }

    /** The choice made in the settings. */
    public static int chosen(Context context, Kind kind) {
        return IssAlerts.settings(context).getInt(optionKey(kind), 1);
    }

    public static void setOption(Context context, Kind kind, int option) {
        synchronized (IssAlerts.class) {
            IssAlerts.settings(context).edit().putInt(optionKey(kind), option).apply();
            IssAlerts.cancelAlarm(context, kind.id);
            IssAlerts.stopJobIfDisabled(context);
        }
        if (option != 0) IssAlerts.refreshSoon(context);
    }

    static boolean anyEnabled(Context context) {
        for (Kind kind : Kind.values()) if (option(context, kind) != 0) return true;
        return false;
    }

    static void cancelAll(Context context) {
        for (Kind kind : Kind.values()) IssAlerts.cancelAlarm(context, kind.id);
    }

    static void refresh(Context context, double latitude, double longitude, Instant now) {
        SharedPreferences prefs = IssAlerts.settings(context);
        ZoneId zone = ZoneId.of(prefs.getString("zone", "UTC"));
        for (Kind kind : Kind.values()) {
            int selection = option(context, kind);
            if (selection == 0) continue;
            try {
                long shown = prefs.getLong(shownKey(kind), 0);
                Event event = next(context, kind, now, zone, latitude, longitude, shown);
                synchronized (IssAlerts.class) {
                    if (selection != option(context, kind) || !zone.getId().equals(prefs.getString("zone", "UTC"))
                            || latitude != Double.parseDouble(prefs.getString("lat", "NaN"))
                            || longitude != Double.parseDouble(prefs.getString("lon", "NaN"))) continue;
                    if (event == null || event.identity <= prefs.getLong(shownKey(kind), 0)) {
                        IssAlerts.cancelAlarm(context, kind.id);
                        continue;
                    }
                    Intent alarm = new Intent(context, IssAlerts.class).putExtra("id", kind.id)
                            .putExtra(KIND, kind.name()).putExtra("rise", event.start.getEpochSecond())
                            .putExtra("end", event.end.getEpochSecond()).putExtra("identity", event.identity)
                            .putExtra("detail", event.detail).putExtra("calendarOption", selection)
                            .putExtra(IssAlerts.TIME_ZONE, zone.getId())
                            .putExtra(IssAlerts.OBSERVER, new double[]{latitude, longitude})
                            .putExtra(IssAlerts.PLACE, prefs.getString("place", ""));
                    long trigger = AlertTiming.trigger(event.start.getEpochSecond(), event.end.getEpochSecond(),
                            LEAD_MINUTES[selection] * 60L, System.currentTimeMillis(), false);
                    if (trigger != AlertTiming.NONE) {
                        IssAlerts.schedule(context, trigger, IssAlerts.broadcast(context, kind.id, alarm));
                    }
                }
            } catch (Exception error) {
                android.util.Log.w("SkyHere", "Calendar alert could not be refreshed: " + kind, error);
            }
        }
    }

    private static Event next(Context context, Kind kind, Instant now, ZoneId zone, double lat, double lon,
                              long shown) throws IOException {
        if (kind.orbital()) {
            boolean moon = kind == Kind.PERIGEE || kind == Kind.APOGEE;
            int index = kind == Kind.PERIGEE || kind == Kind.PERIHELION ? 0 : 1;
            Instant cutoff = Instant.ofEpochSecond(Math.max(now.getEpochSecond() - GRACE_SECONDS, shown + 1));
            OrbitalApsides.Event apsis = OrbitalApsides.upcoming(context, cutoff, moon)[index];
            return apsis == null ? null : new Event(apsis.time, apsis.time.plusSeconds(GRACE_SECONDS),
                    apsis.time.getEpochSecond(), apsis.distanceKm);
        }
        if (kind.equinox()) {
            Month target = kind == Kind.MARCH_EQUINOX ? Month.MARCH : Month.SEPTEMBER;
            for (Instant equinox : SeasonCalendar.events(context)) {
                var utc = equinox.atOffset(ZoneOffset.UTC);
                if (utc.getMonth() != target || utc.getYear() <= shown) continue;
                Instant end = equinox.plusSeconds(GRACE_SECONDS);
                if (!end.isBefore(now)) return new Event(equinox, end, utc.getYear(), 0);
            }
            return null;
        }
        if (kind.solstice()) {
            for (Instant solstice : SeasonCalendar.events(context)) {
                Month month = solstice.atOffset(ZoneOffset.UTC).getMonth();
                if (month != Month.JUNE && month != Month.DECEMBER) continue;
                boolean longest = (month == Month.JUNE) == (lat >= 0);
                if (longest != (kind == Kind.LONGEST_DAY)) continue;
                LocalDate date = solstice.atZone(zone).toLocalDate();
                Instant end = solstice.plusSeconds(GRACE_SECONDS);
                if (date.getYear() <= shown || end.isBefore(now)) continue;
                return new Event(solstice, end, date.getYear(), SkyPosition.daylightSeconds(date, zone, lat));
            }
            return null;
        }
        LocalDate today = now.atZone(zone).toLocalDate();
        int year = today.getYear();
        int firstYear = today.getDayOfYear() == 1 ? year - 1 : year;
        for (int candidate = firstYear; candidate <= year + 1; candidate++) {
            if (candidate <= shown) continue;
            SolarExtremes.Events extremes = SolarExtremes.annual(candidate, zone, lat, lon);
            Instant start = switch (kind) {
                case EARLIEST_SUNRISE -> extremes.earliestSunrise();
                case LATEST_SUNRISE -> extremes.latestSunrise();
                case EARLIEST_SUNSET -> extremes.earliestSunset();
                case LATEST_SUNSET -> extremes.latestSunset();
                default -> throw new IllegalArgumentException(kind.name());
            };
            if (start != null && !start.plusSeconds(GRACE_SECONDS).isBefore(now)) {
                return new Event(start, start.plusSeconds(GRACE_SECONDS), candidate, 0);
            }
        }
        return null;
    }

    static void show(Context context, Intent alarm, Kind kind) {
        synchronized (IssAlerts.class) {
            SharedPreferences prefs = IssAlerts.settings(context);
            long identity = alarm.getLongExtra("identity", 0);
            int selection = option(context, kind);
            if (selection == 0 || selection != alarm.getIntExtra("calendarOption", -1)
                    || identity <= prefs.getLong(shownKey(kind), 0)) return;
            double[] observer = alarm.getDoubleArrayExtra(IssAlerts.OBSERVER);
            String zoneName = alarm.getStringExtra(IssAlerts.TIME_ZONE);
            if (!IssAlerts.matchesPlace(context, alarm)) return;
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (!manager.areNotificationsEnabled()) return;
            NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
            if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return;
            Locale locale = Locale.forLanguageTag(context.getString(R.string.app_language_tag));
            boolean clock24 = DisplayPreferences.mainPreferences(context).getBoolean(DisplayPreferences.CLOCK_24, true);
            DateTimeFormatter format = DateTimeFormatter.ofPattern("EEE d MMM, " + (clock24 ? "HH:mm" : "h:mm a"), locale)
                    .withZone(ZoneId.of(zoneName));
            Instant start = Instant.ofEpochSecond(alarm.getLongExtra("rise", 0));
            String message = format.format(start.plusSeconds(30));
            String place = alarm.getStringExtra(IssAlerts.PLACE);
            if (place != null && !place.isEmpty()) message = place + " · " + message;
            long detail = alarm.getLongExtra("detail", 0);
            if (kind.solstice()) {
                long minutes = Math.round(detail / 60.0);
                message += " · " + context.getString(R.string.calendar_daylight, minutes / 60, minutes % 60);
            } else if (kind.orbital()) {
                message += " · " + String.format(locale, "%,d km", detail);
            }
            // Commit first so concurrent deliveries and restarts cannot repeat the same event.
            if (!prefs.edit().putLong(shownKey(kind), identity).commit()) return;
            Intent destination = IssAlerts.destination(context, alarm).putExtra(OPEN_CALENDAR, true);
            int notificationTitle = switch (kind) {
                case SHORTEST_DAY -> R.string.shortest_day_solstice;
                case LONGEST_DAY -> R.string.longest_day_solstice;
                default -> kind.title;
            };
            if (kind.solstice() && observer[0] == 0) {
                notificationTitle = kind == Kind.LONGEST_DAY ? R.string.june_solstice : R.string.december_solstice;
            }
            IssAlerts.post(context, CHANNEL, R.string.calendar_event_alerts, kind.id,
                    context.getString(notificationTitle), message, destination, alarm);
        }
        IssAlerts.refreshSoon(context);
    }
}
