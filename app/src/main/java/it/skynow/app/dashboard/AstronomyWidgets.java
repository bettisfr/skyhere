package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import it.skynow.app.R;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SignalColors;
import it.skynow.app.ui.SkyViews;
import java.util.function.Supplier;
import it.skynow.app.weather.SkyOutlook;
import java.time.Instant;
import org.json.JSONObject;

/** View helpers shared by the sections of the Astronomy tab. */
final class AstronomyWidgets {
    private final Activity activity;
    private final SkyViews views;
    private final Supplier<Formats> formats;

    AstronomyWidgets(Activity activity, SkyViews views, Supplier<Formats> formats) {
        this.activity = activity;
        this.views = views;
        this.formats = formats;
    }

    String compassDirection(double azimuth) {
        String[] directions = formats.get().italian()
                ? new String[]{"N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSO", "SO", "OSO", "O", "ONO", "NO", "NNO"}
                : new String[]{"N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"};
        return directions[(int) Math.round(azimuth / 22.5) % directions.length];
    }

    /** The title of an astronomy card from astronomy_title.xml: {@code icon} and {@code name}. */
    LinearLayout astronomyTitle(int icon, String name) {
        LinearLayout heading = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.astronomy_title, null, false);
        ((android.widget.ImageView) heading.findViewById(R.id.title_icon)).setImageResource(icon);
        ((TextView) heading.findViewById(R.id.title_text)).setText(name);
        return heading;
    }

    TextView nowActionBadge(Runnable open) {
        TextView badge = views.observingBadge(activity.getString(R.string.sky_track_now) + "  ›");
        badge.setContentDescription(activity.getString(R.string.astronomy_open_now_details));
        views.cardAction(badge, open);
        return badge;
    }

    void setMagnitudeBadge(TextView badge, double magnitude, int fill) {
        String value = formats.get().number(magnitude, "%+.1f");
        badge.setText(activity.getString(R.string.astronomy_magnitude, value));
        badge.setContentDescription(activity.getString(R.string.astronomy_magnitude_description, value));
        badge.setBackground(views.background(SignalColors.tint(fill), 8));
    }

    /**
     * Shows on an event or ISS row how well it should be seen with the forecast clouds.
     *
     * @return false when the forecast does not reach {@code when}, and nothing is shown
     */
    boolean showOutlook(View entry, JSONObject forecast, Instant when, SkyOutlook.Level best) {
        SkyOutlook outlook = SkyOutlook.at(forecast, when, best, Instant.now());
        if (outlook == null) return false;
        showOutlook(entry, outlook);
        return true;
    }

    /** Makes a box from astronomy_apsis.xml open a page. */
    void opens(View box, Runnable page) {
        box.findViewById(R.id.apsis_arrow).setVisibility(View.VISIBLE);
        box.setForeground(activity.getDrawable(R.drawable.sky_list_item_ripple));
        box.setOnClickListener(v -> page.run());
    }

    void showOutlook(View entry, SkyOutlook outlook) {
        entry.findViewById(R.id.outlook).setVisibility(View.VISIBLE);
        TextView badge = entry.findViewById(R.id.outlook_level);
        badge.setText(switch (outlook.level()) {
            case GREAT -> R.string.outlook_great;
            case GOOD -> R.string.outlook_good;
            case FAIR -> R.string.outlook_fair;
            case CLOUDY -> R.string.outlook_cloudy;
        });
        badge.setBackground(views.background(SignalColors.tint(activity.getColor(switch (outlook.level()) {
            case GREAT -> R.color.signal_green;
            case GOOD -> R.color.signal_lime;
            case FAIR -> R.color.signal_yellow;
            case CLOUDY -> R.color.signal_gray;
        })), 8));
        ((TextView) entry.findViewById(R.id.outlook_clouds)).setText(activity.getString(
                outlook.uncertain() ? R.string.outlook_clouds_uncertain : R.string.outlook_clouds, outlook.clouds()));
    }

    int magnitudeColor(double magnitude) {
        // Compare the value as it is shown, with one decimal.
        double shown = Math.round(magnitude * 10) / 10.0;
        return activity.getColor(shown <= -2 ? R.color.astro_magnitude_bright
                : shown <= 3 ? R.color.astro_magnitude_visible : R.color.astro_magnitude_faint);
    }

    void openAstronomyPage(String url) {
        try {
            activity.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException error) {
            Toast.makeText(activity, activity.getString(R.string.no_browser), Toast.LENGTH_SHORT).show();
        }
    }

    LinearLayout astronomyAccordion(int title, boolean expanded,
            java.util.function.Consumer<Boolean> saveExpanded, java.util.function.Consumer<LinearLayout> populate) {
        LinearLayout card = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.astronomy_accordion, null, false);
        LinearLayout content = card.findViewById(R.id.accordion_content);
        content.setVisibility(expanded ? View.VISIBLE : View.GONE);
        Button toggle = card.findViewById(R.id.accordion_toggle);
        toggle.setText(title);
        views.updateAccordion(toggle, expanded);
        toggle.setOnClickListener(v -> {
            boolean open = content.getVisibility() != View.VISIBLE;
            saveExpanded.accept(open);
            content.setVisibility(open ? View.VISIBLE : View.GONE);
            views.updateAccordion(toggle, open);
            if (open && content.getChildCount() == 0) populate.accept(content);
        });
        if (expanded) populate.accept(content);
        return card;
    }

    String issBearing(double azimuth) {
        return compassDirection(azimuth) + " " + (Math.round(azimuth) % 360) + "°";
    }

    String skyCoordinatesText(double azimuth, double elevation) {
        return activity.getString(R.string.sky_coordinates, Math.floorMod(Math.round(azimuth), 360),
                compassDirection(azimuth), Math.round(elevation));
    }

    /** Turns a row into a column of full-width children, {@code gap} dp apart, for large text or narrow screens. */
    void stack(LinearLayout row, int gap) {
        row.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < row.getChildCount(); i++) {
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) size.topMargin = views.dp(gap);
            row.getChildAt(i).setLayoutParams(size);
        }
    }
}
