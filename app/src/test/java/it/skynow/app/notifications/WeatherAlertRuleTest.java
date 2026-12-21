package it.skynow.app.notifications;

import it.skynow.app.weather.WeatherWarning;
import java.time.Instant;
import org.junit.Test;
import static org.junit.Assert.*;

public class WeatherAlertRuleTest {
    private final Instant now = Instant.parse("2026-12-21T12:00:00Z");

    private WeatherWarning warning(String level, Instant start, Instant end) {
        return new WeatherWarning("Umbria", level + " Wind Warning", "MeteoAlarm", "", start, end);
    }

    @Test public void onlyNewOrEscalatedWarningsAboveThresholdNotify() {
        WeatherWarning yellow = warning("Yellow", now.plusSeconds(3600), now.plusSeconds(7200));
        WeatherWarning orange = warning("Orange", yellow.start, yellow.expires);
        assertFalse(WeatherAlertRule.shouldNotify(yellow, now, 1, 0, false));
        assertTrue(WeatherAlertRule.shouldNotify(yellow, now, 1, 0, true));
        assertFalse(WeatherAlertRule.shouldNotify(yellow, now, 1, 1, true));
        assertFalse(WeatherAlertRule.shouldNotify(yellow, now, 2, 0, true));
        assertFalse(WeatherAlertRule.shouldNotify(yellow, now, 0, 0, true));
        assertTrue(WeatherAlertRule.shouldNotify(orange, now, 2, 1, true));
        assertFalse(WeatherAlertRule.shouldNotify(orange, now, 2, 3, true));
        assertFalse(WeatherAlertRule.shouldNotify(orange, orange.expires, 1, 0, true));
    }

    @Test public void oneSnapshotKeepsOnlyTheStrongestVersionOfTheWarning() {
        WeatherWarning yellow = warning("Yellow", now, now.plusSeconds(3600));
        WeatherWarning orange = warning("Orange", now, now.plusSeconds(7200));
        WeatherWarning redExpired = warning("Red", now, now);
        var active = WeatherAlertRule.activeWarnings(java.util.List.of(yellow, orange, redExpired), now);
        assertEquals(1, active.size());
        assertSame(orange, active.get(WeatherAlertRule.key(yellow)));
    }

    @Test public void differentAreaOrderAndStoredHistoryKeepTheSameWarningIdentity() {
        WeatherWarning first = new WeatherWarning("Alto Tevere, Trasimeno-Nestore", "Yellow Wind Warning",
                "Protezione Civile Umbria", "", now, now.plusSeconds(3600));
        WeatherWarning reordered = new WeatherWarning("Trasimeno-Nestore, Alto Tevere", "Orange Wind Warning",
                "Protezione Civile Umbria", "", now, now.plusSeconds(7200));
        assertEquals(WeatherAlertRule.key(first), WeatherAlertRule.key(reordered));
        long oldRed = now.plusSeconds(3600).getEpochSecond() * 10 + 3;
        long newerYellow = now.plusSeconds(7200).getEpochSecond() * 10 + 1;
        assertEquals(now.plusSeconds(7200).getEpochSecond() * 10 + 3,
                WeatherAlertRule.mergeHistory(oldRed, newerYellow));
    }

    @Test public void tomorrowBecomingTodayAndExpiryUpdatesKeepSameIdentity() {
        WeatherWarning yellow = warning("Yellow", now.plusSeconds(3600), now.plusSeconds(7200));
        WeatherWarning extended = warning("Orange", yellow.start, yellow.expires.plusSeconds(3600));
        WeatherWarning nextDay = warning("Yellow", yellow.start.plusSeconds(86400), yellow.expires.plusSeconds(86400));
        assertEquals(WeatherAlertRule.key(yellow), WeatherAlertRule.key(extended));
        assertNotEquals(WeatherAlertRule.key(yellow), WeatherAlertRule.key(nextDay));
    }
}
