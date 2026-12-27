package it.skynow.app.terrain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * The outline of the land around a place, from the heights of the ground, and the mountain tops that rise
 * above whatever is in front of them. Angles are degrees above the horizontal, with the Earth's curvature
 * and the usual bending of light. Trees and buildings are not known.
 */
final class Horizon {
    /** Height of the ground in metres at a place {@code distance} metres from the observer. */
    interface Ground {
        double at(double latitude, double longitude, double distance);
    }

    /** A mountain top in sight; {@code score} orders them by how much they stand out. */
    record Sight(String name, double latitude, double longitude, double height, double distance,
                 double azimuth, double altitude, double score) {}

    static final double RADIUS = 149_000;
    static final int PER_DEGREE = 10;
    static final int RAYS = 360 * PER_DEGREE;
    /** Outer edges, in metres, of the bands of distance drawn in different tints. */
    static final double[] BANDS = {1000, 1600, 2500, 4000, 6000, 8500, 12_000, 16_000, 21_000, 28_000,
            37_000, 50_000, 70_000, 1e9};
    private static final double EARTH = 6_371_000;
    private static final double REFRACTION = .13;
    private static final double EYES = 2;
    private static final double NEAREST_PEAK = 300;
    /** Metres before a top that are still the same mountain: a flat one hides its own top from below, but is there to see. */
    private static final double OWN_SLOPES = 2000;
    /** Crests nearer than this are bumps of the ground around. */
    private static final double NEAREST_RIDGE = 400;
    /** Crests less than this above or below the eyes, in metres, are bumps of a plain. */
    static final double LOWEST_RIDGE = 30;
    /** How far under the outline, in degrees, such a top can be. */
    private static final double UNDER_OUTLINE = .8;

    /** Height of the ground at the place. */
    final double ground;
    /** For each band, the highest angle of the land in it along each ray; very low where there is none. */
    final float[][] bands = new float[BANDS.length][RAYS];
    final float[] outline = new float[RAYS];
    final Relief relief = new Relief();
    /** The farthest first. */
    final List<Ridge> ridges;
    /** The most prominent first. */
    final List<Sight> sights;

    private record Candidate(Peak peak, double distance, double azimuth, float[] front) {}

    Horizon(double latitude, double longitude, Ground land, List<Peak> peaks) {
        ground = land.at(latitude, longitude, 0);
        double eyes = ground + EYES;
        double[] distances = distances();
        int[] bandOf = new int[distances.length];
        double[] sin = new double[distances.length], cos = new double[distances.length];
        for (int i = 0; i < distances.length; i++) {
            while (distances[i] >= BANDS[bandOf[i]]) bandOf[i]++;
            if (i + 1 < distances.length) bandOf[i + 1] = bandOf[i];
            sin[i] = Math.sin(distances[i] / EARTH);
            cos[i] = Math.cos(distances[i] / EARTH);
        }
        List<List<Candidate>> byRay = new ArrayList<>();
        for (int i = 0; i < RAYS; i++) byRay.add(new ArrayList<>());
        List<Candidate> candidates = new ArrayList<>();
        for (Peak peak : peaks) {
            double distance = distance(latitude, longitude, peak.latitude(), peak.longitude());
            if (distance < NEAREST_PEAK || distance > RADIUS) continue;
            double azimuth = azimuth(latitude, longitude, peak.latitude(), peak.longitude());
            Candidate candidate = new Candidate(peak, distance, azimuth, new float[3]);
            candidates.add(candidate);
            // The rays on both sides too: one narrow gap or bump must not decide alone.
            for (int side = -1; side <= 1; side++) byRay.get(ray(azimuth, side)).add(candidate);
        }

        List<List<Ridge.Crest>> crests = new ArrayList<>();
        for (int i = 0; i < RAYS; i++) crests.add(new ArrayList<>());
        double sinLatitude = Math.sin(Math.toRadians(latitude)), cosLatitude = Math.cos(Math.toRadians(latitude));
        IntStream.range(0, RAYS).parallel().forEach(ray -> {
            double azimuth = Math.toRadians((double) ray / PER_DEGREE);
            double north = Math.cos(azimuth), east = Math.sin(azimuth);
            List<Candidate> here = new ArrayList<>(byRay.get(ray));
            here.sort(Comparator.comparingDouble(Candidate::distance));
            int next = 0, crest = 0;
            relief.start(ray);
            float before = -90;
            float highest = -90;
            for (float[] band : bands) band[ray] = -90;
            for (int i = 0; i < distances.length; i++) {
                // What stands in front of a peak ends before its own slopes: see OWN_SLOPES.
                while (next < here.size() && front(here.get(next).distance) <= distances[i]) record(here.get(next++), ray, highest);
                double sinPlace = sinLatitude * cos[i] + cosLatitude * sin[i] * north;
                double placeLongitude = longitude + Math.toDegrees(Math.atan2(east * sin[i] * cosLatitude, cos[i] - sinLatitude * sinPlace));
                double height = land.at(Math.toDegrees(Math.asin(sinPlace)), placeLongitude, distances[i]);
                float angle = (float) angle(height - eyes, distances[i]);
                if (angle > bands[bandOf[i]][ray]) bands[bandOf[i]][ray] = angle;
                if (angle > highest) {
                    // Land seen again well behind the last that was seen: that was a crest.
                    double gap = distances[i] - distances[crest];
                    if (distances[crest] > NEAREST_RIDGE && gap > Math.max(120, distances[crest] * .02)
                            && Math.abs(Math.toRadians(highest)) * distances[crest] > LOWEST_RIDGE) {
                        crests.get(ray).add(new Ridge.Crest(highest, (float) distances[crest], (float) gap));
                    }
                    if (i > 0) {
                        // Only the part above what was seen; it begins where the ground comes out from behind it.
                        double start = before < highest ? distances[i - 1] + (distances[i] - distances[i - 1]) * (highest - before) / (angle - before)
                                : distances[i - 1];
                        relief.add(ray, highest, start, angle, distances[i]);
                    }
                    highest = angle;
                    crest = i;
                }
                before = angle;
            }
            while (next < here.size()) record(here.get(next++), ray, highest);
            outline[ray] = highest;
            // Behind the last one there is the sky.
            if (distances[crest] > NEAREST_RIDGE) crests.get(ray).add(new Ridge.Crest(highest, (float) distances[crest], (float) RADIUS));
        });
        ridges = Ridge.join(crests);
        relief.finish(outline);

        List<Sight> visible = new ArrayList<>();
        for (Candidate candidate : candidates) {
            Sight sight = sight(candidate, land, eyes);
            if (sight != null) visible.add(sight);
        }
        sights = withoutNeighbours(visible);
    }

    private static double front(double distance) {
        return distance - Math.max(OWN_SLOPES, distance * .015);
    }

    private static void record(Candidate candidate, int ray, float highest) {
        for (int side = -1; side <= 1; side++) if (ray(candidate.azimuth, side) == ray) candidate.front[side + 1] = highest;
    }

    private Sight sight(Candidate candidate, Ground land, double eyes) {
        Peak peak = candidate.peak;
        double top = Double.NEGATIVE_INFINITY;
        double perMetre = 1 / 111_200.0, wider = Math.max(.05, Math.cos(Math.toRadians(peak.latitude())));
        for (int y = -3; y <= 3; y++) {
            for (int x = -3; x <= 3; x++) {
                top = Math.max(top, land.at(peak.latitude() + y * 50 * perMetre, peak.longitude() + x * 50 * perMetre / wider, candidate.distance));
            }
        }
        // A height far from the ground's is a mistake or in feet.
        double height = Math.abs(peak.height() - top) < 150 ? peak.height() : top;
        double altitude = angle(Math.max(height, top) - eyes, candidate.distance);
        float[] front = candidate.front.clone();
        Arrays.sort(front);
        float edge = outline[ray(candidate.azimuth, 0)];
        if (altitude < front[1] + .03 || altitude < edge - UNDER_OUTLINE) return null;
        // Hidden only by itself: it is shown on the edge that is seen.
        altitude = Math.max(altitude, edge);
        // How far it rises above the outline around it, within three degrees.
        float[] around = new float[6 * PER_DEGREE + 1];
        for (int i = 0; i < around.length; i++) around[i] = outline[ray(candidate.azimuth, i - around.length / 2)];
        Arrays.sort(around);
        double score = height / 1000 * 1.8 + Math.max(0, altitude - around[around.length / 5]) * 1.5;
        return new Sight(peak.name(), peak.latitude(), peak.longitude(), height, candidate.distance, candidate.azimuth, altitude, score);
    }

    /** Keeps the highest of the tops that are close together in the land and in the view. */
    private static List<Sight> withoutNeighbours(List<Sight> visible) {
        visible.sort(Comparator.comparingDouble(Sight::height).reversed());
        List<Sight> kept = new ArrayList<>();
        for (Sight sight : visible) {
            boolean alone = true;
            for (Sight other : kept) {
                if (Math.abs(turn(sight.azimuth - other.azimuth)) < 2
                        && distance(sight.latitude, sight.longitude, other.latitude, other.longitude) < 1600) {
                    alone = false;
                    break;
                }
            }
            if (alone) kept.add(sight);
        }
        kept.sort(Comparator.comparingDouble(Sight::score).reversed());
        return List.copyOf(kept);
    }

    private static double[] distances() {
        double[] values = new double[4000];
        int count = 0;
        for (double distance = 60; distance < RADIUS; distance += Math.max(25, distance * .0035)) values[count++] = distance;
        return Arrays.copyOf(values, count);
    }

    private static double angle(double rise, double distance) {
        return Math.toDegrees(Math.atan2(rise - distance * distance * (1 - REFRACTION) / (2 * EARTH), distance));
    }

    static int ray(double azimuth, int side) {
        return Math.floorMod((int) Math.round(azimuth * PER_DEGREE) + side, RAYS);
    }

    /** An angle brought between -180 and 180 degrees. */
    static double turn(double degrees) {
        return degrees - 360 * Math.floor((degrees + 180) / 360);
    }

    static double distance(double latitude, double longitude, double latitude2, double longitude2) {
        double a = Math.toRadians(latitude), b = Math.toRadians(latitude2);
        double north = Math.sin((b - a) / 2), east = Math.sin(Math.toRadians(longitude2 - longitude) / 2);
        return 2 * EARTH * Math.asin(Math.min(1, Math.sqrt(north * north + Math.cos(a) * Math.cos(b) * east * east)));
    }

    /** How many degrees of longitude a circle of {@code radius} degrees around a place reaches; at most 80, near the poles. */
    static double degreesEast(double latitude, double radius) {
        double sine = Math.sin(Math.toRadians(radius)) / Math.cos(Math.toRadians(latitude));
        return sine < .98 ? Math.toDegrees(Math.asin(sine)) : 80;
    }

    static double azimuth(double latitude, double longitude, double latitude2, double longitude2) {
        double a = Math.toRadians(latitude), b = Math.toRadians(latitude2), east = Math.toRadians(longitude2 - longitude);
        double degrees = Math.toDegrees(Math.atan2(Math.sin(east) * Math.cos(b),
                Math.cos(a) * Math.sin(b) - Math.sin(a) * Math.cos(b) * Math.cos(east)));
        return (degrees + 360) % 360;
    }
}
