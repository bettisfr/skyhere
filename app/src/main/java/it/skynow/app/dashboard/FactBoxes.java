package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.astronomy.PlanetFacts;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;

/** The boxes with a title, a reading and a remark on the pages of the sky and of the weather conditions. */
final class FactBoxes {
    static final int PERSON_KG = 70;

    private final Activity activity;
    private final SkyViews views;
    private final AstronomyWidgets widgets;

    FactBoxes(Activity activity, SkyViews views, AstronomyWidgets widgets) {
        this.activity = activity;
        this.views = views;
        this.widgets = widgets;
    }

    /** Brings the boxes that belong to a drawing next to it. */
    void closeUp(View drawing) {
        ((LinearLayout.LayoutParams) drawing.getLayoutParams()).bottomMargin = views.dp(8);
    }

    void addGap(LinearLayout panel) {
        panel.addView(new View(activity), new LinearLayout.LayoutParams(-1, views.dp(14)));
    }

    void addPair(LinearLayout panel, View first, View second) {
        LinearLayout row = views.row();
        // Boxes side by side are as tall as the taller one.
        row.addView(first, new LinearLayout.LayoutParams(0, views.stackedCards() ? -2 : -1, 1));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, views.stackedCards() ? -2 : -1, 1);
        size.setMarginStart(views.dp(8));
        row.addView(second, size);
        if (views.stackedCards()) widgets.stack(row, 8);
        views.addSpaced(panel, row, 8);
    }

    void addWide(LinearLayout panel, View box) {
        views.addSpaced(panel, box, 8);
    }

    View fact(int title, String reading, String detail) {
        return fact(activity.getString(title), reading, detail);
    }

    View fact(String title, String reading, String detail) {
        View box = activity.getLayoutInflater().inflate(R.layout.astronomy_apsis, null);
        ((TextView) box.findViewById(R.id.apsis_title)).setText(title);
        ((TextView) box.findViewById(R.id.apsis_date)).setText(reading);
        TextView small = box.findViewById(R.id.apsis_detail);
        small.setText(detail);
        small.setVisibility(detail == null ? View.GONE : View.VISIBLE);
        return box;
    }

    View diameter(double km, Formats formats) {
        return fact(R.string.planet_diameter, formats.number(km, "%,.0f") + " km",
                times(km / PlanetFacts.EARTH_DIAMETER_KM, formats));
    }

    /** {@code value} in 10²⁴ kg. */
    View mass(double value, Formats formats) {
        int power = (int) Math.floor(Math.log10(value));
        StringBuilder raised = new StringBuilder();
        for (char digit : String.valueOf(24 + power).toCharArray()) raised.append("⁰¹²³⁴⁵⁶⁷⁸⁹".charAt(digit - '0'));
        return fact(R.string.planet_mass, formats.number(value / Math.pow(10, power), "%.2f") + " × 10" + raised + " kg",
                times(value / PlanetFacts.EARTH_MASS, formats));
    }

    View gravity(double value, Formats formats) {
        String weight = formats.number(PERSON_KG * value / PlanetFacts.EARTH_GRAVITY, "%,.0f");
        return fact(R.string.planet_gravity, formats.number(value, "%.1f") + " m/s²",
                activity.getString(R.string.planet_weight, PERSON_KG, weight));
    }

    View constellation(String[] stars) {
        int name = switch (stars[0]) {
            case "Ari" -> R.string.constellation_aries;
            case "Tau" -> R.string.constellation_taurus;
            case "Gem" -> R.string.constellation_gemini;
            case "Cnc" -> R.string.constellation_cancer;
            case "Leo" -> R.string.constellation_leo;
            case "Vir" -> R.string.constellation_virgo;
            case "Lib" -> R.string.constellation_libra;
            case "Sco" -> R.string.constellation_scorpius;
            case "Oph" -> R.string.constellation_ophiuchus;
            case "Sgr" -> R.string.constellation_sagittarius;
            case "Cap" -> R.string.constellation_capricornus;
            case "Aqr" -> R.string.constellation_aquarius;
            case "Psc" -> R.string.constellation_pisces;
            case "Cet" -> R.string.constellation_cetus;
            case "Ori" -> R.string.constellation_orion;
            default -> 0;
        };
        return fact(R.string.planet_constellation, name == 0 ? stars[1] : activity.getString(name), null);
    }

    View magnitude(double value, Formats formats) {
        return fact(R.string.planet_magnitude, formats.number(value, "%.1f"),
                activity.getString(R.string.planet_magnitude_hint));
    }

    String millions(double value, Formats formats) {
        return activity.getString(R.string.apsis_million_km, formats.number(value, "%,.1f"));
    }

    String days(double value, String format, Formats formats) {
        return activity.getString(R.string.planet_days, formats.number(value, format));
    }

    String times(double ratio, Formats formats) {
        // The masses are known to three digits.
        if (ratio > 1000) ratio = Math.round(ratio / 1000) * 1000;
        return activity.getString(R.string.planet_times_earth, formats.number(ratio, ratio < .1 ? "%.3f" : ratio < 1 ? "%.2f"
                : ratio < 100 ? "%.1f" : "%,.0f"));
    }
}
