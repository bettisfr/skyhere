package it.skynow.app.dashboard;

import static org.junit.Assert.assertEquals;

import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Time;
import it.skynow.app.R;
import java.time.Instant;
import org.junit.Test;

public class MoonPhaseDetailsTest {
    private static int eclipse(String from, boolean full) {
        Time start = Time.fromMillisecondsSince1970(Instant.parse(from + "T00:00:00Z").toEpochMilli());
        return MoonPhaseDetails.eclipse(Astronomy.searchMoonPhase(full ? 180 : 0, start, 4), full);
    }

    @Test public void namesTheEclipseOfAPhase() {
        assertEquals(R.string.eclipse_annular_solar, eclipse("2027-02-05", false));
        assertEquals(R.string.eclipse_penumbral_lunar, eclipse("2027-02-19", true));
        assertEquals(R.string.eclipse_total_solar, eclipse("2027-08-01", false));
        assertEquals(R.string.eclipse_partial_lunar, eclipse("2028-01-11", true));
        assertEquals(R.string.eclipse_total_lunar, eclipse("2028-12-30", true));
    }

    @Test public void mostPhasesHaveNone() {
        assertEquals(0, eclipse("2026-12-22", true));
        assertEquals(0, eclipse("2027-01-06", false));
    }
}
