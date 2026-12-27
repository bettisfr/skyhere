package it.skynow.app.terrain;

import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * Shadows on the land in sight, as if lit from the left: they show the valleys and shoulders of a mountain. One
 * column for each ray and {@link #PER_DEGREE} rows for each degree of height, the highest row first.
 */
final class Relief {
    static final int PER_DEGREE = 30;
    private static final double LOWEST = -6, HIGHEST = 40;
    private static final int ALL_ROWS = (int) ((HIGHEST - LOWEST) * PER_DEGREE);
    /** A jump in distance, as a logarithm, from one mountain to another behind it. */
    private static final double JUMP = .12;

    /** Height in degrees of the upper edge. */
    double top;
    int rows;
    /** Darkness from 0 to 255, row after row. */
    byte[] shadow;
    /** Logarithm of the distance of what is seen, from the lowest row up; NaN is sky. */
    private float[][] depth = new float[Horizon.RAYS][];

    /** Starts a ray; different rays may be filled on different threads. */
    void start(int ray) {
        depth[ray] = new float[ALL_ROWS];
        Arrays.fill(depth[ray], Float.NaN);
    }

    /** Land seen between two heights in degrees, whose distances in metres are given. */
    void add(int ray, double low, double lowDistance, double high, double highDistance) {
        double from = (low - LOWEST) * PER_DEGREE, to = (high - LOWEST) * PER_DEGREE;
        for (int row = Math.max(0, (int) Math.ceil(from)); row < Math.min(ALL_ROWS, to); row++) {
            double part = (row - from) / (to - from);
            depth[ray][row] = (float) Math.log(lowDistance + (highDistance - lowDistance) * part);
        }
    }

    void finish(float[] outline) {
        double highest = LOWEST + 1;
        for (float angle : outline) highest = Math.max(highest, Math.min(HIGHEST, angle));
        rows = (int) Math.ceil((highest - LOWEST) * PER_DEGREE);
        top = LOWEST + (double) rows / PER_DEGREE;
        shadow = new byte[rows * Horizon.RAYS];
        IntStream.range(0, rows).parallel().forEach(row -> {
            for (int ray = 0; ray < Horizon.RAYS; ray++) {
                shadow[(rows - 1 - row) * Horizon.RAYS + ray] = (byte) Math.round(255 * darkness(ray, row));
            }
        });
        depth = null;
    }

    private double darkness(int ray, int row) {
        float here = depth[ray][row];
        if (Float.isNaN(here)) return 0;
        double rise = Math.toRadians(LOWEST + (double) row / PER_DEGREE) * Math.exp(here);
        if (Math.abs(rise) < Horizon.LOWEST_RIDGE) return 0;
        double side = slope(here, ray, row, 1, 0, Math.toRadians(1.0 / Horizon.PER_DEGREE));
        double up = slope(here, ray, row, 0, 1, Math.toRadians(1.0 / PER_DEGREE));
        // The surface looks towards (side, up, viewer 1); the light comes from the left, above and behind the viewer.
        double lit = (-.7 * side + .5 * up + .5) / Math.sqrt(side * side + up * up + 1);
        double haze = Math.max(.35, Math.min(1, 1.35 - .3 * (here - Math.log(1000)) / Math.log(10)));
        return Math.max(0, Math.min(1, (.5 - lit) * .9)) * haze;
    }

    /** Change of depth for each radian, over a few cells on both sides of one, without crossing to another mountain. */
    private double slope(float here, int ray, int row, int right, int up, double step) {
        double change = 0;
        int cells = 0;
        for (int side = -1; side <= 1; side += 2) {
            float last = here;
            for (int i = 1; i <= 2; i++) {
                int otherRow = row + side * i * up;
                if (otherRow < 0 || otherRow >= ALL_ROWS) break;
                float other = depth[Math.floorMod(ray + side * i * right, Horizon.RAYS)][otherRow];
                if (Float.isNaN(other) || Math.abs(other - last) > JUMP) break;
                change += side * (other - last);
                last = other;
                cells++;
            }
        }
        return cells == 0 ? 0 : change / (cells * step);
    }
}
