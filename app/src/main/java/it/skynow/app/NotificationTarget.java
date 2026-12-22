package it.skynow.app;

import android.content.Intent;
import it.skynow.app.astronomy.IssPasses;
import it.skynow.app.notifications.AstronomyEventAlerts;
import it.skynow.app.notifications.AuroraAlerts;
import it.skynow.app.notifications.CalendarEventAlerts;
import it.skynow.app.notifications.IssAlerts;
import it.skynow.app.notifications.WeatherAlerts;
import it.skynow.app.ui.Formats;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Where a tapped notification leads.
 *
 * @param section  the part of the Events tab to scroll to, or null
 * @param fromTop  whether the tab opens at its top instead of where it was left
 * @param pass     the ISS pass to show, or null
 * @param observer latitude, longitude and for the ISS altitude the alert was computed for, or null
 * @param zone     the time zone of the observer
 * @param place    the name of the observer's place, or null
 */
record NotificationTarget(DashboardTab tab, String section, boolean fromTop, IssPasses.Pass pass, double[] observer,
                          ZoneId zone, String place) {
    /** Reads the intent that opened the app; null when it is not from a notification. */
    static NotificationTarget from(Intent intent) {
        if (intent.getBooleanExtra(CalendarEventAlerts.OPEN_CALENDAR, false)) return tab(DashboardTab.SKY, true);
        if (intent.getBooleanExtra(WeatherAlerts.OPEN_WEATHER, false)) return tab(DashboardTab.WEATHER, true);
        String section = intent.getStringExtra(AstronomyEventAlerts.OPEN_EVENT_SECTION);
        boolean iss = intent.getBooleanExtra(IssAlerts.OPEN_ISS, false);
        if (section == null && intent.getBooleanExtra(AuroraAlerts.OPEN_ASTRONOMY, false)) {
            return tab(DashboardTab.SKY, false);
        }
        if (section == null && !iss) return null;
        String zone = intent.getStringExtra(IssAlerts.TIME_ZONE);
        return new NotificationTarget(DashboardTab.EVENTS, section, section == null,
                section == null ? IssPasses.Pass.fromNotificationTrack(intent.getDoubleArrayExtra(IssAlerts.TRACK)) : null,
                intent.getDoubleArrayExtra(IssAlerts.OBSERVER),
                zone == null ? ZoneId.systemDefault() : ZoneId.of(zone), intent.getStringExtra(IssAlerts.PLACE));
    }

    private static NotificationTarget tab(DashboardTab tab, boolean fromTop) {
        return new NotificationTarget(tab, null, fromTop, null, null, null, null);
    }

    /** When the ISS pass happens: its date, start and end; {@code nextDay} is added when it ends the day after. */
    String passPeriod(Formats formats, String nextDay) {
        ZonedDateTime rise = Instant.ofEpochSecond(pass.rise.time).atZone(zone);
        ZonedDateTime set = Instant.ofEpochSecond(pass.set.time).atZone(zone);
        String period = formats.shortDate(true).format(rise) + " · " + formats.clockFormat().format(rise)
                + " – " + formats.clockFormat().format(set);
        return rise.toLocalDate().equals(set.toLocalDate()) ? period : period + nextDay;
    }
}
