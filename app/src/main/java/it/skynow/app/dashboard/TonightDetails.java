package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.astronomy.BrightStar;
import it.skynow.app.astronomy.IssPasses;
import it.skynow.app.astronomy.NightObject;
import it.skynow.app.astronomy.NightSky;
import it.skynow.app.astronomy.Planets;
import it.skynow.app.astronomy.SkyObjectIcon;
import it.skynow.app.astronomy.SkyTrajectory;
import it.skynow.app.astronomy.Tonight;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

/**
 * The page of the night: everything in sight on one chart of the sky, then what it is and what comes later.
 * By day that is the Sun, with the Moon when it is up.
 */
final class TonightDetails {
    /** The pages of the single objects. */
    interface Open {
        void sun();
        void moon();
        void planet(String name, Planets.Body body);
        void pass(IssPasses.Pass pass);
    }

    private static final int MOST_STARS = 7;
    /** Lower stars are lost in the haze and behind houses. */
    private static final double LOWEST_STAR = 10;
    private static final int PASS_SOON = 3600;

    private final Activity activity;
    private final SkyViews views;
    private final AstronomyWidgets widgets;
    private final SkyTrackDialog pages;
    private final Supplier<Formats> format;
    private final Open open;

    private Tonight tonight;
    private List<NightObject> objects;
    private List<IssPasses.Pass> passes = List.of();
    private double latitude, longitude;
    private ZoneId zone;
    private NightSky sky;
    private TextView moment;
    private LinearLayout list;

    TonightDetails(Activity activity, SkyViews views, AstronomyWidgets widgets, SkyTrackDialog pages,
                   Supplier<Formats> format, Open open) {
        this.activity = activity;
        this.views = views;
        this.widgets = widgets;
        this.pages = pages;
        this.format = format;
        this.open = open;
    }

    /** @param sun, moon when they are up, with the times of their own cards; no Sun in the polar night */
    void open(Tonight tonight, Tonight.Span sun, List<Tonight.Span> moon, List<IssPasses.Pass> passes, double latitude,
              double longitude, ZoneId zone, String place) {
        this.tonight = tonight;
        this.passes = passes;
        this.latitude = latitude;
        this.longitude = longitude;
        this.zone = zone;
        objects = NightObject.of(tonight, sun, moon);
        String dark = tonight.dark == null ? activity.getString(R.string.tonight_never_dark)
                : activity.getString(R.string.tonight_dark, clock(tonight.dark.start()), clock(tonight.dark.end()));
        pages.showSkyTrack(activity.getString(R.string.tonight_page_title), place + " · " + dark, Double.NaN, 0, panel -> {
            moment = views.styled(R.style.SkyText_Caption_Accent, "");
            panel.addView(moment);
            String[] compass = {widgets.compassDirection(0), widgets.compassDirection(90), widgets.compassDirection(180),
                    widgets.compassDirection(270)};
            sky = new NightSky(activity, compass, latitude, longitude, this::clock);
            pages.addNightSky(panel, sky);
            list = views.column();
            panel.addView(list, new LinearLayout.LayoutParams(-1, -2));
            fill(Instant.now());
        });
    }

    /** Follows the time while the page is open. */
    void tick(Instant now) {
        if (list != null && list.isAttachedToWindow()) fill(now);
    }

    void setPasses(Tonight night, List<IssPasses.Pass> passes) {
        if (night != tonight) return;
        this.passes = passes;
        tick(Instant.now());
    }

    private void fill(Instant now) {
        long second = now.getEpochSecond();
        boolean night = tonight.starsOut(second);
        moment.setText(activity.getString(R.string.tonight_page_now,
                now.atZone(zone).format(format.get().clockFormat())));

        List<NightObject> visible = new ArrayList<>(), next = new ArrayList<>(), charted = new ArrayList<>();
        boolean moonlight = false;
        for (NightObject object : objects) {
            object.moveTo(second);
            if (object.current() != null) {
                visible.add(object);
                // The two faint planets would only crowd the chart.
                if (object.nakedEye()) charted.add(object);
                moonlight |= object.isMoon() && tonight.brightMoon();
            } else if (object.next() != null) next.add(object);
        }
        visible.sort(Comparator.comparingDouble(object -> brightness(object, second)));
        next.sort(Comparator.comparingLong(object -> object.next().start()));
        IssPasses.Pass pass = null;
        for (IssPasses.Pass candidate : passes) {
            if (candidate.set.time <= second) continue;
            pass = candidate;
            break;
        }
        sky.show(second, charted, pass != null && pass.rise.time - second < PASS_SOON ? pass : null,
                moonlight || tonight.bright(second), night);

        list.removeAllViews();
        views.addSpaced(list, views.styled(R.style.SkyText_Caption_Muted, activity.getString(R.string.tonight_page_lines)), 14);
        heading(activity.getString(R.string.tonight_page_visible_now));
        for (NightObject object : visible) addVisible(object);
        if (visible.isEmpty()) {
            list.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(R.string.tonight_page_nothing)));
        }
        if (pass != null || !next.isEmpty()) {
            gap();
            heading(activity.getString(R.string.tonight_page_later));
        }
        for (NightObject object : next) {
            if (pass != null && pass.rise.time < object.next().start()) {
                addPass(pass);
                pass = null;
            }
            SkyTrajectory.Point rising = object.position(object.next().start());
            addObject(object, activity.getString(R.string.tonight_page_from, clock(rising.time),
                    widgets.compassDirection(rising.azimuth)), true);
        }
        if (pass != null) addPass(pass);
        if (!night) return;
        addStars(second);
        addDeepSky(second, moonlight);
    }

    private double brightness(NightObject object, long second) {
        return object.isSun() ? -27 : object.isMoon() ? -10
                : Planets.at(object.planet, Instant.ofEpochSecond(second), latitude, longitude).magnitude;
    }

    private void addVisible(NightObject object) {
        String until = object.current().end() >= tonight.night.end() - 60 ? activity.getString(R.string.tonight_page_until_dawn)
                : activity.getString(R.string.tonight_page_until, clock(object.current().end()));
        SkyTrajectory.Point highest = object.climbsTo();
        addObject(object, position(object.now()) + " · " + until + "\n" + (highest == null
                ? activity.getString(R.string.tonight_page_sinking)
                : activity.getString(R.string.tonight_page_highest, clock(highest.time), Math.round(highest.elevation))), false);
    }

    private void addObject(NightObject object, String detail, boolean later) {
        boolean moon = object.isMoon();
        String name = activity.getString(object.isSun() ? R.string.sun : moon ? R.string.moon : PlanetsSection.NAMES[object.planet.ordinal()]);
        View row = row(object.body, moon ? name + " · " + Math.round(100 * tonight.moonLit) + "%" : name, detail,
                object.isSun() ? "" : activity.getString(object.nakedEye() ? R.string.tonight_page_naked_eye : R.string.tonight_page_binoculars));
        // The Moon's own chart exists only while it is up.
        if (object.isSun()) opens(row, open::sun);
        else if (!moon) opens(row, () -> open.planet(name, object.planet));
        else if (!later) opens(row, open::moon);
    }

    private void addPass(IssPasses.Pass pass) {
        View row = row(SkyObjectIcon.ISS, activity.getString(R.string.iss_name), activity.getString(R.string.tonight_page_pass,
                clock(pass.rise.time), widgets.compassDirection(pass.rise.azimuth), widgets.compassDirection(pass.set.azimuth),
                Math.round(pass.peak.elevation)), activity.getString(R.string.tonight_page_naked_eye));
        opens(row, () -> open.pass(pass));
    }

    private void addStars(long second) {
        int shown = 0;
        gap();
        heading(activity.getString(R.string.tonight_page_stars));
        for (BrightStar star : BrightStar.values()) {
            SkyTrajectory.Point at = star.at(second, latitude, longitude);
            if (star == BrightStar.ANDROMEDA || at.elevation < LOWEST_STAR) continue;
            if (++shown > MOST_STARS) return;
            String distance = format.get().number(star.lightYears, star.lightYears < 20 ? "%.1f" : "%,.0f");
            row(SkyObjectIcon.STAR, activity.getString(star.name) + " · " + activity.getString(star.constellation),
                    position(at) + " · " + activity.getString(star.roughDistance() ? R.string.tonight_page_light_years_about
                            : R.string.tonight_page_light_years, distance), magnitude(star));
        }
    }

    private void addDeepSky(long second, boolean moonlight) {
        gap();
        heading(activity.getString(R.string.tonight_page_deep_sky));
        boolean bright = tonight.bright(second);
        SkyTrajectory.Point galaxy = BrightStar.ANDROMEDA.at(second, latitude, longitude);
        if (galaxy.elevation >= LOWEST_STAR) {
            row(SkyObjectIcon.GALAXY, activity.getString(R.string.andromeda_galaxy), position(galaxy) + " · "
                    + activity.getString(R.string.andromeda_distance,
                            format.get().number(BrightStar.ANDROMEDA.lightYears / 1e6, "%.1f")) + "\n"
                    + activity.getString(moonlight || bright ? R.string.andromeda_binoculars : R.string.andromeda_dark_sky),
                    magnitude(BrightStar.ANDROMEDA));
        }
        row(SkyObjectIcon.MILKY_WAY, activity.getString(R.string.milky_way), activity.getString(moonlight ? R.string.milky_way_moon
                : bright ? R.string.milky_way_twilight : R.string.milky_way_visible), "");
    }

    private String position(SkyTrajectory.Point point) {
        return activity.getString(R.string.tonight_page_position, widgets.compassDirection(point.azimuth),
                Math.round(point.elevation));
    }

    private String magnitude(BrightStar star) {
        return activity.getString(R.string.astronomy_magnitude, format.get().number(star.magnitude, "%+.1f"));
    }

    private View row(String icon, String title, String detail, String value) {
        View row = activity.getLayoutInflater().inflate(R.layout.tonight_row, list, false);
        ((FrameLayout) row.findViewById(R.id.row_icon)).addView(new SkyObjectIcon(activity, icon));
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        // With large text the value has no room beside the details.
        boolean narrow = views.stackedCards() && !value.isEmpty();
        ((TextView) row.findViewById(R.id.row_detail)).setText(narrow ? detail + "\n" + value : detail);
        TextView side = row.findViewById(R.id.row_value);
        side.setText(value);
        side.setVisibility(narrow || value.isEmpty() ? View.GONE : View.VISIBLE);
        list.addView(row);
        return row;
    }

    private void opens(View row, Runnable page) {
        row.findViewById(R.id.row_arrow).setVisibility(View.VISIBLE);
        row.setForeground(activity.getDrawable(R.drawable.sky_list_item_ripple));
        row.setOnClickListener(v -> page.run());
    }

    private void heading(String text) {
        views.addSpaced(list, views.styled(R.style.SkyText_Heading, text), 8);
    }

    private void gap() {
        list.addView(new View(activity), new LinearLayout.LayoutParams(-1, views.dp(12)));
    }

    private String clock(long second) {
        return Instant.ofEpochSecond(second + 30).atZone(zone).format(format.get().clockFormat());
    }
}
