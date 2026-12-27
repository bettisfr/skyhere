package it.skynow.app.terrain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class HorizonTest {
    private static final double LATITUDE = 43, LONGITUDE = 12.5;

    /** A plain at 200 m with cones: {latitude, longitude, height, radius in metres}. */
    private static Horizon.Ground cones(double[]... cones) {
        return (latitude, longitude, distance) -> {
            double height = 200;
            for (double[] cone : cones) {
                double away = Horizon.distance(latitude, longitude, cone[0], cone[1]);
                height = Math.max(height, cone[2] - (cone[2] - 200) * away / cone[3]);
            }
            return height;
        };
    }

    private static List<String> names(Horizon horizon) {
        return horizon.sights.stream().map(Horizon.Sight::name).sorted().toList();
    }

    @Test public void aMountainIsWhereItShouldBe() {
        double east = LONGITUDE + .2;
        Horizon horizon = new Horizon(LATITUDE, LONGITUDE, cones(new double[]{LATITUDE, east, 1200, 4000}),
                List.of(new Peak("Est", LATITUDE, east, 1200)));
        assertEquals(200, horizon.ground, 1e-6);
        Horizon.Sight sight = horizon.sights.get(0);
        assertEquals(90, sight.azimuth(), .1);
        assertEquals(16_265, sight.distance(), 50);
        // atan(998 / 16265) less the curvature: 18 m.
        assertEquals(3.45, sight.altitude(), .03);
        assertEquals(sight.altitude(), horizon.outline[900], .1);
        assertEquals(0, horizon.outline[2700], .1);
    }

    @Test public void whatIsBehindSomethingHigherIsHidden() {
        double[] near = {LATITUDE + .1, LONGITUDE, 1200, 4000};
        double[] low = {LATITUDE + .4, LONGITUDE, 1500, 5000}, high = {LATITUDE + .4, LONGITUDE, 6000, 9000};
        Peak front = new Peak("Vicino", near[0], near[1], 1200), back = new Peak("Lontano", low[0], low[1], Double.NaN);
        assertEquals(List.of("Vicino"), names(new Horizon(LATITUDE, LONGITUDE, cones(near, low), List.of(front, back))));
        Horizon both = new Horizon(LATITUDE, LONGITUDE, cones(near, high), List.of(front, back));
        assertTrue(names(both).contains("Lontano"));
        // Without a height on the map, the ground's is used.
        assertEquals(6000, both.sights.stream().filter(s -> s.name().equals("Lontano")).findFirst().get().height(), 30);
    }

    @Test public void aFlatMountainThatHidesItsOwnTopIsNamed() {
        double[] top = {LATITUDE, LONGITUDE + .1};
        Horizon.Ground table = (latitude, longitude, distance) -> {
            double away = Horizon.distance(latitude, longitude, top[0], top[1]);
            return away < 700 ? 1290 - away / 700 * 40 : Math.max(200, 1250 - (away - 700) * .7);
        };
        Horizon horizon = new Horizon(LATITUDE, LONGITUDE, table, List.of(new Peak("Subasio", top[0], top[1], 1290)));
        assertEquals(List.of("Subasio"), names(horizon));
        assertEquals(horizon.outline[900], horizon.sights.get(0).altitude(), 1e-6);
    }

    @Test public void aCrestInFrontOfAHigherMountainIsARidge() {
        // Both to the north, where the rays begin again.
        Horizon horizon = new Horizon(LATITUDE, LONGITUDE, cones(new double[]{LATITUDE + .1, LONGITUDE, 1200, 4000},
                new double[]{LATITUDE + .3, LONGITUDE, 5000, 9000}), List.of());
        List<Ridge> north = horizon.ridges.stream().filter(ridge -> Math.floorMod(-ridge.first(), Horizon.RAYS) < ridge.angles().length
                && ridge.distance() < 40_000).toList();
        assertEquals(2, north.size());
        assertEquals(33_000, north.get(0).distance(), 1500);
        assertEquals(11_000, north.get(1).distance(), 700);
        assertEquals(horizon.outline[0], north.get(0).angles()[Math.floorMod(-north.get(0).first(), Horizon.RAYS)], 1e-6);
    }

    @Test public void theSideAwayFromTheLightIsDarker() {
        Relief relief = new Horizon(LATITUDE, LONGITUDE, cones(new double[]{LATITUDE, LONGITUDE + .1, 1200, 1500}), List.of()).relief;
        int row = (int) ((relief.top - 2) * Relief.PER_DEGREE) * Horizon.RAYS;
        assertTrue((relief.shadow[row + 950] & 255) > (relief.shadow[row + 850] & 255) + 20);
        assertEquals(0, relief.shadow[row + 2700]);
    }

    @Test public void theEarthHidesALowHillFarAway() {
        double[] far = {LATITUDE - 1.2, LONGITUDE, 1000, 5000};
        Peak peak = new Peak("Oltre", far[0], far[1], 1000);
        assertEquals(List.of(), names(new Horizon(LATITUDE, LONGITUDE, cones(far), List.of(peak))));
    }

    @Test public void onlyTheHighestOfTopsCloseTogetherStays() {
        double[] cone = {LATITUDE, LONGITUDE - .2, 1500, 5000};
        assertEquals(List.of("Cima"), names(new Horizon(LATITUDE, LONGITUDE, cones(cone), List.of(
                new Peak("Anticima", LATITUDE + .004, LONGITUDE - .2, 1400), new Peak("Cima", LATITUDE, LONGITUDE - .2, 1500)))));
    }

    @Test public void theCircleReachesItsEasternmostPoint() {
        double east = Horizon.degreesEast(43, 1.34), farthest = 0;
        for (double latitude = 41.7; latitude < 44.3; latitude += .001) {
            for (double x = east - .02; x < east + .02; x += .001) {
                if (Horizon.distance(43, 12, latitude, 12 + x) <= Math.toRadians(1.34) * 6_371_000) farthest = Math.max(farthest, x);
            }
        }
        assertEquals(farthest, east, .002);
    }

    @Test public void turnsAreShort() {
        assertEquals(-20, Horizon.turn(340), 1e-9);
        assertEquals(20, Horizon.turn(-340), 1e-9);
        assertEquals(3599, Horizon.ray(0, -1), .1);
    }

    @Test public void readsTheTableOfPeaks() throws Exception {
        List<Peak> peaks = Peak.parse("43.05\t12.67\t1290\tMonte Subasio\n42.8\t13.2\t\tSenza quota\n1\t2\t3\t\nx\ty\t3\tRotto\n42.4\t13.5\t2912,5 m\tCorno Grande\n", true);
        assertEquals(List.of("Monte Subasio", "Senza quota", "Corno Grande"), peaks.stream().map(Peak::name).toList());
        assertTrue(Double.isNaN(peaks.get(1).height()));
        assertEquals(2912.5, peaks.get(2).height(), 1e-9);
    }

    @Test public void theBuiltInPeaksServeOnlyTheirArea() {
        assertTrue(Peak.covers("41\t10\t45\t15", 41.5, 10.5, 44.5, 14.5));
        assertFalse(Peak.covers("41\t10\t45\t15", 40.5, 10.5, 43.5, 14.5));
        assertFalse(Peak.covers("41\t10\t45\t15", 41.5, 11.5, 44.5, 15.5));
    }

    @Test public void peaksHaveANameThatCanBeRead() throws Exception {
        String table = "46\t7.7\t4478\tMatterhorn\tCervino\t\n46.4\t11.9\t3343\tPunta Penia\t\tMarmolada\n"
                + "28\t86.9\t8849\t珠穆朗玛峰\t\tMount Everest\n28\t86\t6000\t普尔\n";
        assertEquals(List.of("Cervino", "Punta Penia", "Mount Everest", "普尔"), Peak.parse(table, true).stream().map(Peak::name).toList());
        assertEquals("Matterhorn", Peak.parse(table, false).get(0).name());
    }

    @Test public void townsAroundThePlaceComeWithTheUsefulOnesFirst() {
        List<String> table = List.of("43.0\t12.5\t4\tHere", "43.0\t12.6\t4\tNear", "43.1\t12.5\t3\tSmall", "43.5\t12.5\t6\tCity\tCittà", "44.5\t12.5\t9\tFar");
        List<Town> towns = Town.around(43, 12.5, table, true);
        assertEquals(List.of("Città", "Near", "Small"), towns.stream().map(Town::name).toList());
        assertEquals(0, towns.get(0).azimuth(), .01);
        assertEquals("City", Town.around(43, 12.5, table, false).get(0).name());
    }

    @Test public void tilesJoinWithoutSteps() {
        for (double longitude : new double[]{LONGITUDE, 179.95}) {
            GroundTiles ground = new GroundTiles(LATITUDE, longitude);
            List<GroundTiles.Tile> tiles = ground.needed();
            for (int i = 0; i < tiles.size(); i++) {
                GroundTiles.Tile tile = tiles.get(i);
                assertTrue(tile.x() >= 0 && tile.x() < 1 << tile.zoom());
                float[] heights = new float[256 * 256];
                // Heights that grow evenly to the south, in the same units at every zoom.
                for (int p = 0; p < heights.length; p++) heights[p] = (float) ((tile.y() * 256 + p / 256 + .5) / (1 << tile.zoom()) * 1000);
                ground.set(i, heights);
            }
            for (double distance : new double[]{0, 9499, 9501, 40_999, 41_001, 148_000}) {
                double latitude = LATITUDE - distance / 111_200, sin = Math.sin(Math.toRadians(latitude));
                double expected = (.5 - Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI)) * 256_000;
                assertEquals(expected, ground.at(latitude, longitude, distance), .05);
            }
        }
    }
}
