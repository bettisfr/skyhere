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

    int magnitudeColor(double magnitude) {
        if (magnitude < -5) return activity.getColor(R.color.astro_magnitude_exceptional);
        if (magnitude < -4) return activity.getColor(R.color.astro_magnitude_brilliant);
        if (magnitude < -3) return activity.getColor(R.color.astro_magnitude_very_bright);
        if (magnitude < -2) return activity.getColor(R.color.astro_magnitude_bright);
        if (magnitude < -1) return activity.getColor(R.color.astro_magnitude_distinct);
        if (magnitude < 0) return activity.getColor(R.color.astro_magnitude_visible);
        if (magnitude < 2) return activity.getColor(R.color.astro_magnitude_dim);
        return activity.getColor(R.color.astro_magnitude_faint);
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
}
