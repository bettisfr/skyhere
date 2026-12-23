package it.skynow.app.astronomy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.Direction;
import io.github.cosinekitty.astronomy.Observer;
import io.github.cosinekitty.astronomy.Time;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.Test;

public class TwilightsTest {
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Test public void agreesWithAstronomyEngineAllYear() {
        for (int day = 1; day <= 365; day += 13) {
            LocalDate date = LocalDate.ofYearDay(2027, day);
            Twilights times = new Twilights(date, ROME, 43.07, 12.55);
            Time noon = Time.fromMillisecondsSince1970(date.atTime(12, 0).atZone(ROME).toInstant().toEpochMilli());
            for (int i = 1; i < 4; i++) {
                Time expected = Astronomy.searchAltitude(Body.Sun, new Observer(43.07, 12.55, 0), Direction.Set, noon, 1,
                        Twilights.LIMITS[i]);
                assertEquals(date + " " + i, expected.toMillisecondsSince1970() / 1000.0, times.evening[i].getEpochSecond(), 30);
                assertTrue(times.morning[i].isBefore(times.morning[i - 1]) && times.evening[i].isAfter(times.evening[i - 1]));
            }
        }
    }

    @Test public void leavesOutWhatDoesNotHappen() {
        // Edinburgh in June has no full darkness; Tromsø has the midnight sun, and only twilight in December.
        Twilights june = new Twilights(LocalDate.of(2027, 6, 21), ZoneId.of("Europe/London"), 55.95, -3.19);
        assertNotNull(june.evening[1]);
        assertNull(june.evening[3]);
        Twilights midnightSun = new Twilights(LocalDate.of(2027, 6, 21), ZoneId.of("Europe/Oslo"), 69.65, 18.96);
        assertNull(midnightSun.evening[0]);
        Twilights polarNight = new Twilights(LocalDate.of(2027, 12, 21), ZoneId.of("Europe/Oslo"), 69.65, 18.96);
        assertNull(polarNight.morning[0]);
        assertNotNull(polarNight.morning[1]);
    }
}
