package it.skynow.app;

import static org.junit.Assert.*;

import android.content.Intent;
import it.skynow.app.notifications.AstronomyEventAlerts;
import it.skynow.app.notifications.AuroraAlerts;
import it.skynow.app.notifications.CalendarEventAlerts;
import it.skynow.app.notifications.IssAlerts;
import it.skynow.app.notifications.WeatherAlerts;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class NotificationTargetTest {
    /** The android.jar stub keeps no extras. */
    private static final class Extras extends Intent {
        private final Map<String, Object> values = new HashMap<>();

        Extras with(String key, Object value) {
            values.put(key, value);
            return this;
        }

        @Override public boolean getBooleanExtra(String key, boolean missing) {
            return (boolean) values.getOrDefault(key, missing);
        }
        @Override public String getStringExtra(String key) { return (String) values.get(key); }
        @Override public double[] getDoubleArrayExtra(String key) { return (double[]) values.get(key); }
    }

    private static void assertOpens(DashboardTab tab, boolean fromTop, Intent intent) {
        NotificationTarget target = NotificationTarget.from(intent);
        assertEquals(tab, target.tab());
        assertEquals(fromTop, target.fromTop());
        assertNull(target.section());
        assertNull(target.pass());
    }

    @Test public void theLauncherIsNotANotification() {
        assertNull(NotificationTarget.from(new Extras()));
    }

    @Test public void simpleAlertsOpenTheirTab() {
        assertOpens(DashboardTab.SKY, true, new Extras().with(CalendarEventAlerts.OPEN_CALENDAR, true));
        assertOpens(DashboardTab.WEATHER, true, new Extras().with(WeatherAlerts.OPEN_WEATHER, true));
        assertOpens(DashboardTab.SKY, false, new Extras().with(AuroraAlerts.OPEN_ASTRONOMY, true));
    }

    @Test public void eventsOpenTheirSectionForTheObserver() {
        NotificationTarget target = NotificationTarget.from(new Extras()
                .with(AstronomyEventAlerts.OPEN_EVENT_SECTION, "SHOWER")
                .with(IssAlerts.OBSERVER, new double[]{43, 12}).with(IssAlerts.TIME_ZONE, "Europe/Rome"));
        assertEquals(DashboardTab.EVENTS, target.tab());
        assertEquals("SHOWER", target.section());
        assertFalse(target.fromTop());
        assertArrayEquals(new double[]{43, 12}, target.observer(), 0);
        assertEquals(ZoneId.of("Europe/Rome"), target.zone());
    }

    @Test public void issAlertsCarryTheirPass() {
        double[] track = new double[24];
        for (int i = 0; i < track.length; i += 4) track[i] = 1_800_000_000 + i;
        NotificationTarget target = NotificationTarget.from(new Extras().with(IssAlerts.OPEN_ISS, true)
                .with(IssAlerts.TRACK, track).with(IssAlerts.OBSERVER, new double[]{43, 12, 200})
                .with(IssAlerts.PLACE, "Bastia Umbra"));
        assertEquals(DashboardTab.EVENTS, target.tab());
        assertTrue(target.fromTop());
        assertEquals(1_800_000_000, target.pass().rise.time);
        assertEquals("Bastia Umbra", target.place());
        assertEquals(ZoneId.systemDefault(), target.zone());
    }

    @Test public void anIssAlertWithoutATrackStillOpensEvents() {
        assertOpens(DashboardTab.EVENTS, true, new Extras().with(IssAlerts.OPEN_ISS, true));
    }
}
