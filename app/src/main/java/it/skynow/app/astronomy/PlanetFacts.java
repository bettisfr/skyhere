package it.skynow.app.astronomy;

import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.ConstellationInfo;
import io.github.cosinekitty.astronomy.Direction;
import io.github.cosinekitty.astronomy.EquatorEpoch;
import io.github.cosinekitty.astronomy.Equatorial;
import io.github.cosinekitty.astronomy.IlluminationInfo;
import io.github.cosinekitty.astronomy.Observer;
import io.github.cosinekitty.astronomy.Time;
import java.time.Instant;

/** What a planet is like, from NASA's Planetary Fact Sheet, and where it is at a given moment. */
public enum PlanetFacts {
    MERCURY(4_879, .330, 3.7, 1407.6, 4222.6, 57.9, 88.0, 47.4, 167, 5e-15, 0,
            .034, 7.0, .206, 46.0, 69.8),
    VENUS(12_104, 4.87, 8.9, -5832.5, 2802.0, 108.2, 224.7, 35.0, 464, 92, 0,
            177.4, 3.4, .007, 107.5, 108.9),
    MARS(6_792, .642, 3.7, 24.6, 24.7, 228.0, 687.0, 24.1, -65, .00636, 2,
            25.2, 1.8, .094, 206.7, 249.3),
    JUPITER(142_984, 1898, 23.1, 9.9, 9.9, 778.5, 4_331, 13.1, -110, Double.NaN, 115,
            3.1, 1.3, .049, 740.6, 816.4),
    SATURN(120_536, 568, 9.0, 10.7, 10.7, 1432.0, 10_747, 9.7, -140, Double.NaN, 293,
            26.7, 2.5, .052, 1357.6, 1506.5),
    URANUS(51_118, 86.8, 8.7, -17.2, 17.2, 2867.0, 30_589, 6.8, -195, Double.NaN, 29,
            97.8, .8, .047, 2732.7, 3001.4),
    NEPTUNE(49_528, 102, 11.0, 16.1, 16.1, 4515.0, 59_800, 5.4, -200, Double.NaN, 16,
            28.3, 1.8, .010, 4471.1, 4558.9);

    public static final String SOURCE = "https://nssdc.gsfc.nasa.gov/planetary/factsheet/";
    /** The moons recognized by the International Astronomical Union, listed by JPL; read in December 2026. */
    public static final String MOONS_SOURCE = "https://ssd.jpl.nasa.gov/sats/discovery.html";
    public static final double EARTH_DIAMETER_KM = 12_756, EARTH_MASS = 5.97, EARTH_GRAVITY = 9.8, EARTH_SUN_DISTANCE = 149.6,
            EARTH_TILT = 23.4, EARTH_ECCENTRICITY = .017;
    private static final double AU_KM = 149_597_870.7, LIGHT_KM_PER_MINUTE = 299_792.458 * 60;

    /** At the equator. */
    public final double diameterKm;
    /** In 10²⁴ kg. */
    public final double mass;
    /** In m/s², at the surface or where the pressure is 1 bar. */
    public final double gravity;
    /** Hours to turn once against the stars, negative when turning backwards, and from noon to noon. */
    public final double rotationHours, dayHours;
    /** Mean distance from the Sun, in millions of km. */
    public final double sunDistance;
    public final double yearDays, speedKmPerSecond, temperatureCelsius;
    /** At the surface, in bar; NaN for the giants, which have none. */
    public final double pressureBar;
    public final int moons;
    /** Degrees between the axis and the perpendicular to the planet's own orbit, over 90 when turning backwards. */
    public final double axisTilt;
    /** Degrees between the planet's orbit and the Earth's. */
    public final double orbitTilt;
    public final double eccentricity;
    /** The least and greatest distance from the Sun, in millions of km. */
    public final double perihelion, aphelion;

    PlanetFacts(double diameterKm, double mass, double gravity, double rotationHours, double dayHours, double sunDistance,
                double yearDays, double speedKmPerSecond, double temperatureCelsius, double pressureBar,
                int moons, double axisTilt, double orbitTilt, double eccentricity, double perihelion, double aphelion) {
        this.diameterKm = diameterKm;
        this.mass = mass;
        this.gravity = gravity;
        this.rotationHours = rotationHours;
        this.dayHours = dayHours;
        this.sunDistance = sunDistance;
        this.yearDays = yearDays;
        this.speedKmPerSecond = speedKmPerSecond;
        this.temperatureCelsius = temperatureCelsius;
        this.pressureBar = pressureBar;
        this.moons = moons;
        this.axisTilt = axisTilt;
        this.orbitTilt = orbitTilt;
        this.eccentricity = eccentricity;
        this.perihelion = perihelion;
        this.aphelion = aphelion;
    }

    public static PlanetFacts of(Planets.Body body) {
        return valueOf(body.name());
    }

    /** A planet at a moment, seen from a place. */
    public static final class Now {
        /** Three-letter symbol and Latin name. */
        public final String[] constellation;
        public final double earthKm, sunKm, sunAu, lightMinutes;
        /** The lit part of the disc, from 0 to 1. */
        public final double lit;
        public final double arcSeconds;
        /** The next ones; null when there is none within two days. */
        public final Instant rise, set;

        private Now(PlanetFacts facts, Planets.Body planet, Instant now, double latitude, double longitude) {
            Body body = body(planet.name());
            Time time = Time.fromMillisecondsSince1970(now.toEpochMilli());
            Observer observer = new Observer(latitude, longitude, 0);
            Equatorial sky = Astronomy.equator(body, time, observer, EquatorEpoch.J2000, Aberration.Corrected);
            constellation = constellation(sky);
            IlluminationInfo light = Astronomy.illumination(body, time);
            earthKm = sky.getDist() * AU_KM;
            sunAu = light.getHelioDist();
            sunKm = sunAu * AU_KM;
            lightMinutes = earthKm / LIGHT_KM_PER_MINUTE;
            lit = light.getPhaseFraction();
            arcSeconds = Math.toDegrees(2 * Math.asin(facts.diameterKm / 2 / earthKm)) * 3600;
            rise = instant(Astronomy.searchRiseSet(body, observer, Direction.Rise, time, 2));
            set = instant(Astronomy.searchRiseSet(body, observer, Direction.Set, time, 2));
        }

        private static Instant instant(Time time) {
            return time == null ? null : Instant.ofEpochMilli(time.toMillisecondsSince1970());
        }
    }

    public static Now at(Planets.Body planet, Instant now, double latitude, double longitude) {
        return new Now(of(planet), planet, now, latitude, longitude);
    }

    /** Three-letter symbol and Latin name of the constellation behind a body, the Sun and Moon included. */
    public static String[] constellation(String name, Instant now, double latitude, double longitude) {
        return constellation(Astronomy.equator(body(name), Time.fromMillisecondsSince1970(now.toEpochMilli()),
                new Observer(latitude, longitude, 0), EquatorEpoch.J2000, Aberration.Corrected));
    }

    private static String[] constellation(Equatorial sky) {
        ConstellationInfo stars = Astronomy.constellation(sky.getRa(), sky.getDec());
        return new String[]{stars.getSymbol(), stars.getName()};
    }

    /** Degrees around the Sun, counterclockwise seen from the north; {@code name} in any case, Earth included. */
    static double longitude(String name, Instant now) {
        return Astronomy.eclipticLongitude(body(name), Time.fromMillisecondsSince1970(now.toEpochMilli()));
    }

    private static Body body(String name) {
        return Body.valueOf(name.charAt(0) + name.substring(1).toLowerCase(java.util.Locale.ROOT));
    }
}
