package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.Time;
import it.skynow.app.R;
import it.skynow.app.astronomy.SeasonDiagram;
import it.skynow.app.astronomy.SkyPosition;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.time.Instant;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;

/** The page of an equinox or solstice: how Earth's axis stands to the Sun and how high the Sun gets at the place. */
final class SeasonDetails {
    private static final double AU_MILLION_KM = 149.5978707;

    private final Activity activity;
    private final SkyViews views;
    private final SkyTrackDialog pages;

    SeasonDetails(Activity activity, SkyViews views, SkyTrackDialog pages) {
        this.activity = activity;
        this.views = views;
        this.pages = pages;
    }

    void open(String title, Instant event, ZoneId zone, double latitude, double longitude, String place,
              long daylight, Formats formats) {
        ZonedDateTime local = event.atZone(zone);
        // 0 at the March equinox, 90 at the June solstice and so on.
        int season = (event.atZone(java.time.ZoneOffset.UTC).getMonthValue() / 3 - 1) * 90;
        double tilt = SkyPosition.obliquityDegrees(event);
        String tiltText = formats.number(tilt, "%.1f") + "°";
        double height = SkyPosition.maximumSolarElevation(local.toLocalDate(), zone, latitude, longitude);
        String heightText = formats.number(height, "%.1f") + "°";
        String day = activity.getString(R.string.season_day, formats.durationClock(daylight));
        String night = activity.getString(R.string.season_night, formats.durationClock(86_400 - daylight));
        String[] months = new String[4];
        for (int i = 0; i < 4; i++) {
            months[i] = Month.of(3 * (i + 1)).getDisplayName(TextStyle.SHORT_STANDALONE, formats.appLocale());
        }
        String period = local.format(formats.shortDate(true)) + " · " + local.format(formats.clockFormat());
        pages.showPage(title, period, panel -> {
            panel.addView(new View(activity), new LinearLayout.LayoutParams(-1, views.dp(10)));
            String axis = season % 180 == 0 ? activity.getString(R.string.season_axis_equinox)
                    : activity.getString(season == 90 ? R.string.season_axis_june : R.string.season_axis_december, tiltText);
            add(panel, R.string.season_axis_title, axis + " " + activity.getString(R.string.season_axis_place, place),
                    new SeasonDiagram(activity, false, season, latitude, tilt, tiltText, day, night, months));
            String sun = daylight == 0 ? activity.getString(R.string.season_noon_dark, place)
                    : activity.getString(R.string.season_noon, place, heightText);
            add(panel, R.string.season_noon_title, sun + " " + activity.getString(R.string.season_noon_others),
                    new SeasonDiagram(activity, true, season, latitude, tilt, heightText, day, night, months));
            double distance = Astronomy.helioVector(Body.Earth, Time.fromMillisecondsSince1970(event.toEpochMilli()))
                    .length() * AU_MILLION_KM;
            views.addSpaced(panel, views.styled(R.style.SkyText_Heading, activity.getString(R.string.season_distance_title)), 6);
            views.addSpaced(panel, views.styled(R.style.SkyText_Caption,
                    activity.getString(R.string.season_distance, formats.number(distance, "%.1f"))), 8);
        });
    }

    private void add(LinearLayout panel, int title, String text, SeasonDiagram diagram) {
        views.addSpaced(panel, views.styled(R.style.SkyText_Heading, activity.getString(title)), 6);
        views.addSpaced(panel, views.styled(R.style.SkyText_Caption, text), 10);
        // The text above says what the drawing shows.
        diagram.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        diagram.setBackground(views.background(activity.getColor(R.color.sky_subtle), 12));
        diagram.setClipToOutline(true);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, views.dp(diagram.height()));
        size.bottomMargin = views.dp(20);
        panel.addView(diagram, size);
    }
}
