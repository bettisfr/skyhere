package it.skynow.app.weather;

/** Estimates about the air from what is measured at a place, using the standard atmosphere for other heights. */
public final class UpperAir {
    /** Degrees lost on average for each metre of height. */
    private static final double LAPSE = .0065;
    /** Under this depth the air between the place and the freezing level says little about the rate of cooling. */
    private static final double SHALLOW = 300;

    private UpperAir() {}

    /** The pressure at sea level, as on weather maps, from the one at {@code elevation} metres. */
    public static double seaLevelPressure(double pressure, double celsius, double elevation) {
        double drop = LAPSE * elevation;
        return pressure * Math.pow(1 - drop / (celsius + drop + 273.15), -5.257);
    }

    /** The temperature at {@code height}: along the line to the freezing level, and cooling at the usual rate above it. */
    public static double temperatureAt(double height, double celsius, double elevation, double freezingLevel) {
        if (!(freezingLevel - elevation > SHALLOW) || celsius <= 0) return celsius - LAPSE * (height - elevation);
        if (height >= freezingLevel) return -LAPSE * (height - freezingLevel);
        return celsius * (freezingLevel - height) / (freezingLevel - elevation);
    }

    /** The most water vapour that air at {@code celsius} can hold, in grams per cubic metre (Magnus formula). */
    public static double vapourLimit(double celsius) {
        return 216.7 * 6.112 * Math.exp(17.62 * celsius / (243.12 + celsius)) / (273.15 + celsius);
    }
}
