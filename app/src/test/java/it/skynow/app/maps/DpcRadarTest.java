package it.skynow.app.maps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

public class DpcRadarTest {
    private static final long MINUTE = 60_000, STEP = 5 * MINUTE;
    // 29 December 2026 at 09:24 in Italy.
    private static final long NOW = 1798532640000L;
    private static final long NEWEST = 1798532100000L;

    @Test public void aFreshIndexIsTrusted() throws Exception {
        assertEquals(NEWEST, DpcRadar.latest(NEWEST, STEP, NOW, time -> {
            fail("No need to look for images");
            return false;
        }));
    }

    @Test public void aStoppedIndexIsReplacedByTheLatestImage() throws Exception {
        long dayBefore = 1798449900000L;
        assertEquals(NEWEST, DpcRadar.latest(dayBefore, STEP, NOW, time -> time <= NEWEST));
        assertEquals(NEWEST, DpcRadar.latest(-1, STEP, NOW, time -> time <= NEWEST));
    }

    @Test public void withoutNewerImagesTheIndexStays() throws Exception {
        long earlier = NEWEST - 40 * MINUTE;
        assertEquals(earlier, DpcRadar.latest(earlier, STEP, NOW, time -> time <= earlier));
        assertEquals(-1, DpcRadar.latest(-1, STEP, NOW, time -> false));
    }
}
