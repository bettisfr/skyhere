package it.skynow.app.maps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OverlayCleanerTest {
    private static final int MAGENTA = 0xffff00ff;
    private static final int CYAN = 0xff00ffff;

    private static int grey(int value) {
        return 0xff000000 | value << 16 | value << 8 | value;
    }

    @Test public void recognisesOnlyTheOverlayColours() {
        assertTrue(OverlayCleaner.isOverlay(MAGENTA));
        assertTrue(OverlayCleaner.isOverlay(CYAN));
        assertFalse(OverlayCleaner.isOverlay(grey(200)));
        assertFalse(OverlayCleaner.isOverlay(grey(30)));
    }

    @Test public void fillsAVerticalLineFromItsSides() {
        // 5 x 3 image: grey 100 on the left, a magenta column in the middle, grey 200 on the right.
        int[] pixels = new int[15];
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 5; x++) pixels[y * 5 + x] = x < 2 ? grey(100) : x == 2 ? MAGENTA : grey(200);
        }
        OverlayCleaner.clean(pixels, 5, 3);
        assertEquals(grey(150), pixels[7]);
    }

    @Test public void fillsAHorizontalLineFromAboveAndBelow() {
        // A cyan parallel across a 4 x 3 image between grey 60 above and grey 120 below.
        int[] pixels = {grey(60), grey(60), grey(60), grey(60), CYAN, CYAN, CYAN, CYAN, grey(120), grey(120), grey(120), grey(120)};
        OverlayCleaner.clean(pixels, 4, 3);
        for (int x = 0; x < 4; x++) assertEquals(grey(90), pixels[4 + x]);
    }
}
