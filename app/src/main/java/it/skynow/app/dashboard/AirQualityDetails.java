package it.skynow.app.dashboard;

import android.app.Activity;
import it.skynow.app.R;
import it.skynow.app.weather.AirQualityBand;
import it.skynow.app.weather.views.AirQualityDiagram;
import org.json.JSONObject;

/** The page that explains the air quality index, opened from its card. */
final class AirQualityDetails {
    private static final String[] FIELDS = {"pm2_5", "pm10", "ozone", "nitrogen_dioxide", "sulphur_dioxide"};

    private final Activity activity;
    private final SkyTrackDialog pages;
    private final FactBoxes boxes;

    AirQualityDetails(Activity activity, SkyTrackDialog pages, FactBoxes boxes) {
        this.activity = activity;
        this.pages = pages;
        this.boxes = boxes;
    }

    /** {@code air} holds the present index and concentrations. */
    void open(JSONObject air) {
        long index = Math.round(air.optDouble("european_aqi"));
        AirQualityBand band = AirQualityBand.forIndex(index);
        String[] names = {activity.getString(R.string.air_quality_pm25), "PM10", "O₃", "NO₂", "SO₂"};
        double[] indexes = new double[FIELDS.length];
        for (int i = 0; i < FIELDS.length; i++) indexes[i] = AirQualityBand.indexOf(FIELDS[i], air.optDouble(FIELDS[i]));
        int worst = AirQualityDiagram.worst(indexes);
        String period = activity.getString(R.string.now) + " · " + activity.getString(R.string.air_quality_index, index, activity.getString(band.label));
        pages.showPage(activity.getString(R.string.air_quality), period, panel -> {
            if (worst >= 0) {
                AirQualityDiagram scale = AirQualityDiagram.pollutants(activity, names, indexes);
                pages.addDrawing(panel, activity.getString(R.string.air_worst_title),
                        activity.getString(R.string.air_worst, names[worst]), scale, scale.height());
                boxes.closeUp(scale);
            }
            boxes.addPair(panel, boxes.fact(R.string.air_everyone, activity.getString(everyone(band)), activity.getString(R.string.air_outdoors)),
                    boxes.fact(R.string.air_sensitive, activity.getString(sensitive(band)), activity.getString(R.string.air_sensitive_who)));
            boxes.addGap(panel);
            AirQualityDiagram particles = AirQualityDiagram.particles(activity);
            pages.addDrawing(panel, activity.getString(R.string.air_particles_title), activity.getString(R.string.air_particles),
                    particles, particles.height());
            boxes.closeUp(particles);
            boxes.addPair(panel, boxes.fact(R.string.air_particles_name, activity.getString(R.string.air_particles_source), activity.getString(R.string.air_particles_when)),
                    boxes.fact(R.string.air_quality_ozone, activity.getString(R.string.air_ozone_source), activity.getString(R.string.air_ozone_when)));
            boxes.addPair(panel, boxes.fact(R.string.air_quality_nitrogen_dioxide, activity.getString(R.string.air_nitrogen_source), activity.getString(R.string.air_nitrogen_when)),
                    boxes.fact(R.string.air_quality_sulphur_dioxide, activity.getString(R.string.air_sulphur_source), activity.getString(R.string.air_sulphur_when)));
            boxes.addWide(panel, boxes.fact(R.string.air_dust_name, activity.getString(R.string.air_dust_source), activity.getString(R.string.air_dust_when)));
        });
    }

    // The advice of the European Environment Agency for each level of its index.

    private static int everyone(AirQualityBand band) {
        return switch (band) {
            case GOOD, FAIR, MODERATE -> R.string.air_as_usual;
            case POOR -> R.string.air_less_if_symptoms;
            case VERY_POOR -> R.string.air_less_effort;
            case EXTREME -> R.string.air_less_activity;
        };
    }

    private static int sensitive(AirQualityBand band) {
        return switch (band) {
            case GOOD, FAIR -> R.string.air_as_usual;
            case MODERATE -> R.string.air_less_effort;
            case POOR, VERY_POOR -> R.string.air_less_activity;
            case EXTREME -> R.string.air_no_activity;
        };
    }
}
