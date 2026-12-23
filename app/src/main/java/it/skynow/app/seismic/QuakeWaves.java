package it.skynow.app.seismic;

/** Rough figures for an earthquake: when its waves reach a place, how far it is and the energy it gives off. */
public final class QuakeWaves {
    /** Average speeds in the crust and just below it, in km/s, and the usual thickness of a continent's crust. */
    private static final double P_CRUST = 6, P_MANTLE = 8, S_CRUST = 3.5, S_MANTLE = 4.5, CRUST = 33;

    private QuakeWaves() {}

    /** Seconds for the first waves, which push and pull the ground. */
    public static double first(double distanceKm, double depthKm) {
        return seconds(distanceKm, Math.max(0, depthKm), P_CRUST, P_MANTLE);
    }

    /** Seconds for the second waves, which shake it from side to side. */
    public static double second(double distanceKm, double depthKm) {
        return seconds(distanceKm, Math.max(0, depthKm), S_CRUST, S_MANTLE);
    }

    private static double seconds(double distance, double depth, double crust, double mantle) {
        double path = straight(distance, depth);
        if (depth > CRUST) {
            double inCrust = path * CRUST / depth;
            return inCrust / crust + (path - inCrust) / mantle;
        }
        // Far away, the waves that dive and run below the crust arrive before the direct ones.
        double slant = Math.sqrt(1 / (crust * crust) - 1 / (mantle * mantle));
        double critical = (2 * CRUST - depth) * crust / Math.sqrt(mantle * mantle - crust * crust);
        double direct = path / crust, below = distance / mantle + (2 * CRUST - depth) * slant;
        return distance < critical ? direct : Math.min(direct, below);
    }

    public static double straight(double distanceKm, double depthKm) {
        return Math.hypot(distanceKm, depthKm);
    }

    /** Tonnes of TNT with the energy that leaves as waves, after Gutenberg and Richter. */
    public static double tonnesOfTnt(double magnitude) {
        return Math.pow(10, 1.5 * magnitude + 4.8) / 4.184e9;
    }
}
