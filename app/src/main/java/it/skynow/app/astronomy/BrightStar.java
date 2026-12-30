package it.skynow.app.astronomy;

import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Observer;
import io.github.cosinekitty.astronomy.RotationMatrix;
import io.github.cosinekitty.astronomy.Time;
import it.skynow.app.R;

/** The brightest stars of the whole sky and the Pole Star, brightest first, with the Andromeda galaxy. */
public enum BrightStar {
    SIRIUS(R.string.star_sirius, R.string.constellation_canis_major, 6.7525, -16.716, -1.46, 8.6),
    CANOPUS(R.string.star_canopus, R.string.constellation_carina, 6.3992, -52.696, -.74, 310),
    ALPHA_CENTAURI(R.string.star_alpha_centauri, R.string.constellation_centaurus, 14.6600, -60.834, -.27, 4.3),
    ARCTURUS(R.string.star_arcturus, R.string.constellation_bootes, 14.2610, 19.182, -.05, 37),
    VEGA(R.string.star_vega, R.string.constellation_lyra, 18.6156, 38.784, .03, 25),
    CAPELLA(R.string.star_capella, R.string.constellation_auriga, 5.2782, 45.998, .08, 43),
    RIGEL(R.string.star_rigel, R.string.constellation_orion, 5.2423, -8.202, .13, 860),
    PROCYON(R.string.star_procyon, R.string.constellation_canis_minor, 7.6550, 5.225, .34, 11.5),
    ACHERNAR(R.string.star_achernar, R.string.constellation_eridanus, 1.6286, -57.237, .46, 140),
    BETELGEUSE(R.string.star_betelgeuse, R.string.constellation_orion, 5.9195, 7.407, .50, 500),
    HADAR(R.string.star_hadar, R.string.constellation_centaurus, 14.0637, -60.373, .61, 390),
    ALTAIR(R.string.star_altair, R.string.constellation_aquila, 19.8464, 8.868, .76, 16.7),
    ACRUX(R.string.star_acrux, R.string.constellation_crux, 12.4433, -63.099, .76, 320),
    ALDEBARAN(R.string.star_aldebaran, R.string.constellation_taurus, 4.5987, 16.509, .86, 67),
    ANTARES(R.string.star_antares, R.string.constellation_scorpius, 16.4901, -26.432, .96, 550),
    SPICA(R.string.star_spica, R.string.constellation_virgo, 13.4199, -11.161, .97, 250),
    POLLUX(R.string.star_pollux, R.string.constellation_gemini, 7.7553, 28.026, 1.14, 34),
    FOMALHAUT(R.string.star_fomalhaut, R.string.constellation_piscis_austrinus, 22.9608, -29.622, 1.16, 25),
    DENEB(R.string.star_deneb, R.string.constellation_cygnus, 20.6905, 45.280, 1.25, 1400),
    REGULUS(R.string.star_regulus, R.string.constellation_leo, 10.1395, 11.967, 1.39, 79),
    POLARIS(R.string.star_polaris, R.string.constellation_ursa_minor, 2.5303, 89.264, 1.98, 430),
    ANDROMEDA(R.string.andromeda, 0, .7123, 41.269, 3.44, 2.5e6);

    /** Distances from the parallaxes of the 2007 reduction of Hipparcos. */
    public static final String DISTANCES = "https://www.cosmos.esa.int/web/hipparcos";
    public static final String MAGNITUDES = "https://en.wikipedia.org/wiki/List_of_brightest_stars";

    public final int name, constellation;
    public final double magnitude, lightYears;
    /** Hours and degrees, for the year 2000. */
    private final double rightAscension, declination;

    BrightStar(int name, int constellation, double rightAscension, double declination, double magnitude, double lightYears) {
        this.name = name;
        this.constellation = constellation;
        this.rightAscension = rightAscension;
        this.declination = declination;
        this.magnitude = magnitude;
        this.lightYears = lightYears;
    }

    /** The parallax leaves an uncertainty of about a tenth or more. */
    public boolean roughDistance() {
        return this == RIGEL || this == BETELGEUSE || this == ANTARES || this == DENEB;
    }

    /** Turns directions among the stars of the year 2000 into directions seen from a place. */
    static RotationMatrix sky(long second, double latitude, double longitude) {
        return Astronomy.rotationEqjHor(Time.fromMillisecondsSince1970(second * 1000), new Observer(latitude, longitude, 0));
    }

    public SkyTrajectory.Point at(long second, double latitude, double longitude) {
        double ra = Math.toRadians(rightAscension * 15), dec = Math.toRadians(declination);
        double[] seen = rotate(sky(second, latitude, longitude), Math.cos(dec) * Math.cos(ra), Math.cos(dec) * Math.sin(ra), Math.sin(dec));
        // The horizontal axes point north, west and up.
        double azimuth = Math.toDegrees(Math.atan2(-seen[1], seen[0]));
        return new SkyTrajectory.Point(second, (azimuth + 360) % 360,
                SkyPosition.apparentElevation(Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, seen[2]))))));
    }

    static double[] rotate(RotationMatrix matrix, double x, double y, double z) {
        double[][] rot = matrix.getRot();
        double[] turned = new double[3];
        for (int i = 0; i < 3; i++) turned[i] = rot[0][i] * x + rot[1][i] * y + rot[2][i] * z;
        return turned;
    }
}
