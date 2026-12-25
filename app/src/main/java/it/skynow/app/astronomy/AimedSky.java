package it.skynow.app.astronomy;

/** A chart of the sky that shows where the phone points. */
public interface AimedSky {
    /** Degrees from true north and above the horizon; NaN when unknown. */
    void setAim(double azimuth, double elevation);
}
