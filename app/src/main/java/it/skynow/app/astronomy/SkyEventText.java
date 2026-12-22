package it.skynow.app.astronomy;

import android.content.Context;
import it.skynow.app.R;

/** Names of the {@link SkyEvents} in the app's language, for the Astronomy tab and the alerts. */
public final class SkyEventText {
    private SkyEventText() {}

    public static String title(Context context, SkyEvents.Kind kind, String subject) {
        String[] bodies = subject.split(",");
        return switch (kind) {
            case CONJUNCTION -> context.getString(R.string.event_conjunction, body(context, bodies[0]), body(context, bodies[1]));
            case OCCULTATION -> context.getString(R.string.event_occultation, body(context, bodies[1]));
            case OPPOSITION -> context.getString(R.string.event_opposition, body(context, subject));
            case ELONGATION -> context.getString(R.string.event_elongation, body(context, subject));
            case BRIGHTNESS -> context.getString(R.string.event_brightness, body(context, subject));
            case QUADRATURE_EAST -> context.getString(R.string.event_quadrature_east, body(context, subject));
            case QUADRATURE_WEST -> context.getString(R.string.event_quadrature_west, body(context, subject));
            case SHOWER -> context.getString(shower(SkyEvents.Shower.valueOf(subject)));
        };
    }

    public static String body(Context context, String name) {
        return context.getString(switch (name) {
            case "Moon" -> R.string.moon;
            case "Mercury" -> R.string.mercury;
            case "Venus" -> R.string.venus;
            case "Mars" -> R.string.mars;
            case "Jupiter" -> R.string.jupiter;
            case "Saturn" -> R.string.saturn;
            case "Uranus" -> R.string.uranus;
            case "Neptune" -> R.string.neptune;
            case "Aldebaran" -> R.string.star_aldebaran;
            case "Regulus" -> R.string.star_regulus;
            case "Spica" -> R.string.star_spica;
            case "Antares" -> R.string.star_antares;
            default -> throw new IllegalArgumentException(name);
        });
    }

    private static int shower(SkyEvents.Shower shower) {
        return switch (shower) {
            case QUADRANTIDS -> R.string.shower_quadrantids;
            case LYRIDS -> R.string.shower_lyrids;
            case ETA_AQUARIIDS -> R.string.shower_eta_aquariids;
            case DELTA_AQUARIIDS -> R.string.shower_delta_aquariids;
            case PERSEIDS -> R.string.shower_perseids;
            case DRACONIDS -> R.string.shower_draconids;
            case ORIONIDS -> R.string.shower_orionids;
            case SOUTHERN_TAURIDS -> R.string.shower_southern_taurids;
            case NORTHERN_TAURIDS -> R.string.shower_northern_taurids;
            case LEONIDS -> R.string.shower_leonids;
            case GEMINIDS -> R.string.shower_geminids;
            case URSIDS -> R.string.shower_ursids;
        };
    }
}
