package it.skynow.app.astronomy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Time;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class SupermoonTest {
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Test public void findsTheSupermoonsOfRecentYears() {
        List<String> found = new ArrayList<>();
        Time time = Time.fromMillisecondsSince1970(Instant.parse("2023-01-01T00:00:00Z").toEpochMilli());
        while (true) {
            time = Astronomy.searchMoonPhase(180, time, 40);
            Instant full = Instant.ofEpochMilli(time.toMillisecondsSince1970());
            if (!full.isBefore(Instant.parse("2027-01-01T00:00:00Z"))) break;
            if (Supermoon.isSupermoon(time)) found.add(full.atZone(ZoneOffset.UTC).toLocalDate().toString());
            time = time.addDays(20);
        }
        assertEquals(List.of("2023-07-03", "2023-08-01", "2023-08-31", "2023-09-29",
                "2024-08-19", "2024-09-18", "2024-10-17", "2024-11-15",
                "2025-10-07", "2025-11-05", "2025-12-04",
                "2026-01-03", "2026-11-24", "2026-12-24"), found);
    }

    @Test public void isShownOnTheDayOfTheFullMoonAndTheNext() {
        // Full at 01:28 UTC on 24 December 2026: 02:28 in Rome, still the 23rd in New York.
        assertFalse(Supermoon.isShownOn(LocalDate.of(2026, 12, 23), ROME));
        assertTrue(Supermoon.isShownOn(LocalDate.of(2026, 12, 24), ROME));
        assertTrue(Supermoon.isShownOn(LocalDate.of(2026, 12, 25), ROME));
        assertFalse(Supermoon.isShownOn(LocalDate.of(2026, 12, 26), ROME));
        assertTrue(Supermoon.isShownOn(LocalDate.of(2026, 12, 23), ZoneId.of("America/New_York")));
    }

    @Test public void ordinaryFullMoonsAreNotShown() {
        assertFalse(Supermoon.isShownOn(LocalDate.of(2026, 6, 30), ROME));
    }

    @Test public void findsTheFullMoonOfAPerigee() {
        assertNotNull(Supermoon.near(Instant.parse("2026-12-24T08:31:24Z")));
        assertNull(Supermoon.near(Instant.parse("2026-06-14T23:19:40Z")));
    }
}
