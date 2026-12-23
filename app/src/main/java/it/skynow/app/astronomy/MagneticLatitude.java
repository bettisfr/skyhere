package it.skynow.app.astronomy;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Latitude along Earth's magnetic field, which auroras follow, from a table traced through the IGRF-14 model. */
public final class MagneticLatitude {
    /** NOAA: the edge of the auroral oval at Kp 0, how far it moves for each level, and how far away it can be seen. */
    private static final double EDGE = 66, EDGE_PER_KP = 2, SEEN_FROM = 9;
    /** In storms the red light reaches 400 km up: from this far away it is still 5 degrees above the horizon. */
    private static final double RED_SEEN_FROM = 15;
    private static final int STORM = 5;
    private static final int ROWS = 33, COLUMNS = 36;

    private final double[][] degrees;

    MagneticLatitude(double[][] degrees) {
        this.degrees = degrees;
    }

    public static MagneticLatitude load(Context context) throws IOException {
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(
                context.getAssets().open("magnetic-latitude.txt"), StandardCharsets.UTF_8))) {
            return read(lines);
        }
    }

    static MagneticLatitude read(BufferedReader lines) throws IOException {
        double[][] degrees = new double[ROWS][COLUMNS];
        int row = 0;
        for (String line; (line = lines.readLine()) != null; ) {
            if (line.startsWith("#")) continue;
            String[] values = line.split(" ");
            for (int i = 0; i < COLUMNS; i++) degrees[row][i] = Integer.parseInt(values[i]) / 10.0;
            row++;
        }
        if (row != ROWS) throw new IOException("Magnetic latitudes incomplete");
        return new MagneticLatitude(degrees);
    }

    public double at(double latitude, double longitude) {
        double y = Math.max(0, Math.min(ROWS - 1.001, (latitude + 80) / 5));
        double x = ((longitude + 180) % 360 + 360) % 360 / 10;
        int row = (int) y, column = (int) x % COLUMNS, next = (column + 1) % COLUMNS;
        double across = x - (int) x, up = y - row;
        return (degrees[row][column] * (1 - across) + degrees[row][next] * across) * (1 - up)
                + (degrees[row + 1][column] * (1 - across) + degrees[row + 1][next] * across) * up;
    }

    /** The lowest Kp, a whole number, for an aurora overhead or low on the horizon; more than 9 when none is enough. */
    public static int kpNeeded(double magneticLatitude, boolean overhead) {
        int needed = kpReaching(Math.abs(magneticLatitude) + (overhead ? 0 : SEEN_FROM));
        return overhead || needed <= STORM ? needed
                : Math.max(STORM, kpReaching(Math.abs(magneticLatitude) + RED_SEEN_FROM));
    }

    private static int kpReaching(double magneticLatitude) {
        return Math.max(0, (int) Math.ceil((EDGE - magneticLatitude) / EDGE_PER_KP - 1e-9));
    }

    /** Magnetic latitude of the edge of the aurora. */
    static double edge(int kp) {
        return EDGE - EDGE_PER_KP * kp;
    }
}
