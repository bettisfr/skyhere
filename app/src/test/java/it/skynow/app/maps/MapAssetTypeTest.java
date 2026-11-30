package it.skynow.app.maps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class MapAssetTypeTest {
    @Test public void servesMapPagesScriptsAndStyles() {
        assertEquals("text/html", RadarActivity.mapAssetType("/radar/index.html"));
        assertEquals("application/javascript", RadarActivity.mapAssetType("/radar/eclipse-path-2027.js"));
        assertEquals("text/css", RadarActivity.mapAssetType("/radar/leaflet.css"));
    }

    @Test public void refusesAnythingElse() {
        assertNull(RadarActivity.mapAssetType(null));
        assertNull(RadarActivity.mapAssetType("/radar/LEAFLET-LICENSE"));
        assertNull(RadarActivity.mapAssetType("/astronomical-seasons-utc.txt"));
        assertNull(RadarActivity.mapAssetType("/radar/../eclipses.js"));
        assertNull(RadarActivity.mapAssetType("/radar/sub/page.html"));
        assertNull(RadarActivity.mapAssetType("/radar.html"));
    }
}
