package it.skynow.app.astronomy;

import io.github.cosinekitty.astronomy.Observer;
import io.github.cosinekitty.astronomy.Time;
import io.github.cosinekitty.astronomy.Topocentric;
import java.time.Instant;

/**
 * How the bodies of a conjunction or occultation are placed in the sky of an observer looking at them, with the zenith up.
 * The directions are clockwise angles from the right, in degrees, like those of a canvas.
 *
 * @param phase   the Moon's phase, 0 to 1 from one new moon to the next
 * @param sun     direction from the Moon to the Sun, the side of the Moon that is lit
 * @param pole    direction from the Moon to the celestial north pole
 * @param other   direction from the first body to the other at the best moment
 * @param enters  the same when the other body disappears behind the Moon
 * @param leaves  the same when it reappears
 * @param leaving whether the best moment is the reappearance
 */
record EventAppearance(double phase, double sun, double pole, double other, double enters, double leaves, boolean leaving) {
    static EventAppearance of(SkyEvents.Event event, String first, String second, double latitude, double longitude) {
        Observer observer = new Observer(latitude, longitude, 0);
        Topocentric moon = position("Moon", event.best(), observer);
        return new EventAppearance(event.moonPhase(), direction(moon, position("Sun", event.best(), observer)),
                direction(moon.getAzimuth(), moon.getAltitude(), 0, latitude),
                between(first, second, event.best(), observer), between(first, second, event.start(), observer),
                between(first, second, event.end(), observer), event.best().equals(event.end()));
    }

    private static double between(String first, String second, Instant when, Observer observer) {
        return direction(position(first, when, observer), position(second, when, observer));
    }

    private static Topocentric position(String body, Instant when, Observer observer) {
        return SkyTarget.of(body).horizon(Time.fromMillisecondsSince1970(when.toEpochMilli()), observer);
    }

    private static double direction(Topocentric from, Topocentric to) {
        return direction(from.getAzimuth(), from.getAltitude(), to.getAzimuth(), to.getAltitude());
    }

    /** Direction in which the great circle from one point of the sky to another leaves the first. */
    static double direction(double azimuth, double altitude, double toAzimuth, double toAltitude) {
        double from = Math.toRadians(altitude);
        double to = Math.toRadians(toAltitude);
        double turn = Math.toRadians(toAzimuth - azimuth);
        double right = Math.cos(to) * Math.sin(turn);
        double up = Math.sin(to) * Math.cos(from) - Math.cos(to) * Math.sin(from) * Math.cos(turn);
        return Math.toDegrees(Math.atan2(-up, right));
    }
}
