package it.skynow.app.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TimeOffsetsTest {
    @Test public void writesOffsetsFromUtc() {
        assertEquals("UTC", TimeOffsets.utc(0));
        assertEquals("UTC+3", TimeOffsets.utc(3 * 3600));
        assertEquals("UTC−5", TimeOffsets.utc(-5 * 3600));
        assertEquals("UTC+5:30", TimeOffsets.utc(5 * 3600 + 1800));
        assertEquals("UTC−9:30", TimeOffsets.utc(-(9 * 3600 + 1800)));
    }

    @Test public void writesSignedDifferences() {
        assertEquals("+6 h", TimeOffsets.difference(6 * 3600));
        assertEquals("−5 h 30 min", TimeOffsets.difference(-(5 * 3600 + 1800)));
    }
}
