package it.skynow.app.astronomy;

import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.Equatorial;
import io.github.cosinekitty.astronomy.EquatorEpoch;
import io.github.cosinekitty.astronomy.Observer;
import io.github.cosinekitty.astronomy.Refraction;
import io.github.cosinekitty.astronomy.Time;
import io.github.cosinekitty.astronomy.Topocentric;
import io.github.cosinekitty.astronomy.Vector;

/** Something an event is about: a body of the Solar System, or a fixed point of the sky. */
final class SkyTarget {
    private final Body body;
    /** Direction in J2000 coordinates of a star or radiant, in hours and degrees. */
    private final double rightAscension, declination;

    private SkyTarget(Body body, double rightAscension, double declination) {
        this.body = body;
        this.rightAscension = rightAscension;
        this.declination = declination;
    }

    /** The target named in {@link SkyEvents.Event#subject}: a body, a star or a shower. */
    static SkyTarget of(String name) {
        for (SkyEvents.Star star : SkyEvents.Star.values()) {
            if (star.name().equals(name)) return new SkyTarget(null, star.rightAscension / 15, star.declination);
        }
        for (SkyEvents.Shower shower : SkyEvents.Shower.values()) {
            if (shower.name().equals(name)) return new SkyTarget(null, shower.rightAscension / 15, shower.declination);
        }
        return new SkyTarget(Body.valueOf(name), 0, 0);
    }

    /** Direction from the Earth's centre, in J2000 coordinates. */
    Vector geocentric(Time time) {
        if (body != null) return Astronomy.geoVector(body, time, Aberration.Corrected);
        double ra = Math.toRadians(rightAscension * 15);
        double dec = Math.toRadians(declination);
        return new Vector(Math.cos(dec) * Math.cos(ra), Math.cos(dec) * Math.sin(ra), Math.sin(dec), time);
    }

    /** Position seen from a place, for the equator of the date. */
    Equatorial position(Time time, Observer observer) {
        if (body != null) return Astronomy.equator(body, time, observer, EquatorEpoch.OfDate, Aberration.Corrected);
        return Astronomy.rotationEqjEqd(time).rotate(geocentric(time)).toEquatorial();
    }

    Topocentric horizon(Time time, Observer observer) {
        Equatorial position = position(time, observer);
        return Astronomy.horizon(time, observer, position.getRa(), position.getDec(), Refraction.Normal);
    }
}
