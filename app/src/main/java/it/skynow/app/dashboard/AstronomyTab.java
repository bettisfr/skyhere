package it.skynow.app.dashboard;

import it.skynow.app.net.Background;
import android.app.Activity;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.widget.ScrollView;
import it.skynow.app.R;
import it.skynow.app.astronomy.IssPasses;
import it.skynow.app.astronomy.LunarPhases;
import it.skynow.app.astronomy.HorizonsDistance;
import it.skynow.app.astronomy.MoonPhaseView;
import it.skynow.app.astronomy.OrbitalApsides;
import it.skynow.app.astronomy.PlanetIcon;
import it.skynow.app.astronomy.Planets;
import it.skynow.app.astronomy.SkyPath;
import it.skynow.app.astronomy.SkyPosition;
import it.skynow.app.astronomy.SkyTrack;
import it.skynow.app.astronomy.SkyTrajectory;
import it.skynow.app.maps.RadarActivity;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SignalColors;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.ForecastSeries;
import it.skynow.app.weather.OpenMeteo;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import org.json.JSONObject;

/** The Astronomy dashboard tab: Sun, Moon, seasons, planets, ISS passes, aurora, eclipses and transits. */
public final class AstronomyTab {
    /** State the tab reads from the activity. */
    public interface Host {
        Formats formats();
        void openMap(RadarActivity.Layer layer);
    }

    private final Activity activity;
    private final SkyViews views;
    private final Host host;
    private final AstronomyWidgets widgets;
    private final AuroraSection auroraSection;
    private final EventsSection events;
    private final SkyTrackDialog skyTrack;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean resumed;

    // The forecast the tab was last attached with; data is null when only events are shown.
    private LinearLayout page;
    private ScrollView scroll;
    private JSONObject data;
    private double latitude;
    private double longitude;
    private String place;

    private TextView sunCoordinates;
    private TextView moonCoordinates;
    private final LiveDistance sunDistance = new LiveDistance(HorizonsDistance.Body.SUN);
    private final LiveDistance moonDistance = new LiveDistance(HorizonsDistance.Body.MOON);
    private LinearLayout sunTrackHeading, moonTrackHeading;
    private SkyPath sunPath, moonPath;
    private String astronomyTailKey;
    private CompletableFuture<JSONObject> astronomyTail;
    private final List<PlanetRow> planetRows = new ArrayList<>();
    private boolean observablePlanetsOnly;
    private TextView noObservablePlanets;
    private LocalDate planetWindowDate;
    private final List<VisibilityBadge> visibilityBadges = new ArrayList<>();
    private final Runnable updateAstronomyVisibility = this::refreshAstronomyVisibility;
    private static final int[] MOON_PHASE_NAMES = {R.string.moon_new, R.string.moon_waxing_crescent, R.string.moon_first_quarter,
            R.string.moon_waxing_gibbous, R.string.moon_full, R.string.moon_waning_gibbous,
            R.string.moon_last_quarter, R.string.moon_waning_crescent};
    static final int ASTRONOMY_PAGE_SIZE = 4;
    private static final int SKY_PATH_HEIGHT_DP = 108;


    public AstronomyTab(Activity activity, SkyViews views, Host host) {
        this.activity = activity;
        this.views = views;
        this.host = host;
        widgets = new AstronomyWidgets(activity, views, this::formats);
        auroraSection = new AuroraSection(activity, views, host, widgets);
        skyTrack = new SkyTrackDialog(activity, views, host, widgets, this::refreshAstronomyVisibility);
        events = new EventsSection(activity, views, host, widgets, visibilityBadges, this::refreshAstronomyVisibility);
    }

    private Formats formats() {
        return host.formats();
    }

    private static int length(JSONObject series) { return ForecastSeries.length(series); }
    private static String at(JSONObject series, String key, int index) { return ForecastSeries.text(series, key, index); }
    private static double value(JSONObject series, String key, int index) { return ForecastSeries.value(series, key, index); }

    /** Builds the whole tab at the end of {@code page} for the given forecast. */
    public void attach(LinearLayout page, ScrollView scroll, JSONObject data, double latitude, double longitude,
                       String place) {
        show(page, scroll, data, latitude, longitude, place);
        JSONObject daily = data.optJSONObject("daily");
        sun(daily, 0);
        moon(daily, 0);
        astronomicalSeasons();
        planets();
        issPasses();
        auroraSection.attach(page, data, latitude, longitude);
        events.attach(page, scroll, data, latitude, longitude, place);
    }

    /** Shows only eclipses and transits, for a notification opened before the forecast has loaded. */
    public void attachEvents(LinearLayout page, ScrollView scroll, double latitude, double longitude, String place) {
        show(page, scroll, null, latitude, longitude, place);
        events.attach(page, scroll, data, latitude, longitude, place);
    }

    private void show(LinearLayout page, ScrollView scroll, JSONObject data, double latitude, double longitude,
                      String place) {
        this.page = page;
        this.scroll = scroll;
        this.data = data;
        this.latitude = latitude;
        this.longitude = longitude;
        this.place = place;
    }

    /** Forgets the views of a page that is being replaced. */
    public void detach() {
        visibilityBadges.clear();
        refreshAstronomyVisibility();
        auroraSection.detach();
        sunCoordinates = null;
        moonCoordinates = null;
        sunDistance.detach();
        moonDistance.detach();
        sunTrackHeading = null;
        moonTrackHeading = null;
        sunPath = null;
        moonPath = null;
        planetRows.clear();
        noObservablePlanets = null;
        planetWindowDate = null;
    }

    public void onResume() {
        resumed = true;
        refreshAstronomyVisibility();
        skyTrack.onResume();
    }

    public void onPause() {
        resumed = false;
        main.removeCallbacks(updateAstronomyVisibility);
        skyTrack.onPause();
    }

    /** Minute update of live positions and the aurora outlook. */
    public void tick(Instant now) {
        if (sunCoordinates != null) setSkyCoordinates(sunCoordinates, now, false);
        if (moonCoordinates != null) setSkyCoordinates(moonCoordinates, now, true);
        sunDistance.refresh();
        moonDistance.refresh();
        if (!planetRows.isEmpty()) updatePlanets(now);
        auroraSection.tick(now);
    }

    /** Lets a manual refresh reload the aurora and Kp forecasts immediately. */
    public void resetRefreshThrottles() {
        auroraSection.resetRefreshThrottles();
    }

    /** The eclipse or transit section to scroll to, from a notification; null once the user touches the screen. */
    public void setPendingEventSection(String section) {
        events.setPendingEventSection(section);
    }

    public boolean hasPendingEventSection() {
        return events.hasPendingEventSection();
    }

    /** Degrees between magnetic and true north at the phone, for the sky track compass. */
    public void setMagneticDeclination(double degrees) {
        skyTrack.setMagneticDeclination(degrees);
    }

    /** Time zone for event times while no forecast is loaded. */
    public void setNotificationZone(ZoneId zone) {
        events.setNotificationZone(zone);
    }

    public ZoneId notificationZone() {
        return events.notificationZone();
    }

    /** Local solar noon for day {@code index} of an Open-Meteo daily series, formatted for display. */
    public static String solarNoon(JSONObject daily, int index, double longitude, ZoneId zone, Formats formats) {
        LocalDate date = LocalDate.parse(ForecastSeries.text(daily, "time", index));
        return Formats.formatTime(SkyPath.solarNoon(date, longitude, zone), formats.clockFormat());
    }

    private String solarNoon(JSONObject daily, int index) {
        return solarNoon(daily, index, longitude, ZoneId.of(data.optString("timezone", "UTC")), formats());
    }

    /** Fills a rise or set cell from astronomy_rise_set.xml; set times are aligned to the end. */
    private void bindRiseSet(View cell, String name, String time, boolean setting) {
        int alignment = setting ? Gravity.END : Gravity.START;
        ((LinearLayout) cell).setGravity(alignment);
        TextView title = cell.findViewById(R.id.time_title);
        title.setText(name);
        title.setGravity(alignment);
        TextView reading = cell.findViewById(R.id.time_value);
        reading.setText(time);
        reading.setGravity(alignment);
        ((TextView) cell.findViewById(R.id.time_day)).setGravity(alignment);
    }

    private void setSkyCoordinates(TextView reading, Instant now, boolean moon) {
        SkyPosition position = SkyPosition.at(now, latitude, longitude, moon);
        boolean above = moon ? moonVisible(now, position) : sunVisible(now, position);
        reading.setVisibility(above ? View.VISIBLE : View.GONE);
        if (above) {
            reading.setText(widgets.skyCoordinatesText(position.azimuth, 90 - position.zenith));
        }
        LinearLayout heading = moon ? moonTrackHeading : sunTrackHeading;
        heading.getChildAt(heading.getChildCount() - 1).setVisibility(above ? View.VISIBLE : View.GONE);
        SkyPath path = moon ? moonPath : sunPath;
        path.updateNow(now, 90 - position.zenith);
    }

    private boolean sunVisible(Instant now, SkyPosition position) {
        if (data != null) {
            JSONObject daily = data.optJSONObject("daily");
            ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
            String date = now.atZone(zone).toLocalDate().toString();
            for (int i = 0; i < length(daily); i++) {
                if (!date.equals(at(daily, "time", i))) continue;
                String rise = at(daily, "sunrise", i);
                String set = at(daily, "sunset", i);
                if (rise.length() >= 16 && set.length() >= 16) {
                    Instant start = LocalDateTime.parse(rise).atZone(zone).toInstant();
                    Instant end = LocalDateTime.parse(set).atZone(zone).toInstant();
                    long duration = Duration.between(start, end).getSeconds();
                    if (duration == 0) return false;
                    if (duration >= 86400) return true;
                    if (duration > 0) return !now.isBefore(start) && now.isBefore(end);
                }
                break;
            }
        }
        return position.zenith <= 90.833;
    }

    private boolean moonVisible(Instant now, SkyPosition position) {
        if (data == null) return position.zenith < 90;
        JSONObject daily = data.optJSONObject("daily");
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        String today = now.atZone(zone).toLocalDate().toString();
        int days = length(daily);
        if (days == 0 || today.compareTo(at(daily, "time", 0)) < 0
                || today.compareTo(at(daily, "time", days - 1)) > 0) return position.zenith < 90;
        Instant previous = null;
        Instant next = null;
        boolean previousWasRise = false;
        boolean nextIsRise = false;
        for (int i = 0; i < days; i++) {
            for (String field : new String[]{"moonrise", "moonset"}) {
                String timestamp = at(daily, field, i);
                if (timestamp.length() < 16) continue;
                Instant event = LocalDateTime.parse(timestamp).atZone(zone).toInstant();
                boolean rise = field.equals("moonrise");
                if (event.isAfter(now)) {
                    if (next == null || event.isBefore(next)) {
                        next = event;
                        nextIsRise = rise;
                    }
                } else if (previous == null || event.isAfter(previous)) {
                    previous = event;
                    previousWasRise = rise;
                }
            }
        }
        if (previous != null) return previousWasRise;
        if (next != null) return !nextIsRise;
        return position.zenith < 90;
    }

    private void sun(JSONObject daily, int index) {
        LinearLayout tile = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.astronomy_sun, page, false);
        sunTrackHeading = addSkyTrackHeading(tile, R.drawable.ic_sun_astronomy, activity.getString(R.string.sun),
                () -> showDailySkyTrack(activity.getString(R.string.sun), false, null, null));
        long seconds = daylightSeconds(daily, index);
        LocalTime sunrise = Formats.localTime(at(daily, "sunrise", index));
        LocalTime sunset = Formats.localTime(at(daily, "sunset", index));
        boolean polar = isPolarDaylight(seconds);
        LocalDate date = LocalDate.parse(at(daily, "time", index));
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        int twilight = SkyPath.civilTwilightMinutes(date, latitude);
        if (polar) {
            TextView status = tile.findViewById(R.id.sun_polar);
            status.setText(polarDaylightLabel(seconds));
            status.setVisibility(View.VISIBLE);
            tile.findViewById(R.id.sun_times).setVisibility(View.GONE);
        } else {
            bindRiseSet(tile.findViewById(R.id.sun_rise), activity.getString(R.string.sunrise),
                    Formats.formatTime(sunrise, formats().clockFormat()), false);
            bindRiseSet(tile.findViewById(R.id.sun_set), activity.getString(R.string.sunset),
                    Formats.formatTime(sunset, formats().clockFormat()), true);
        }
        sunPath = new SkyPath(activity, date, zone, Instant.now(), latitude, longitude, false, formats().clock24);
        ((FrameLayout) tile.findViewById(R.id.sun_chart)).addView(sunPath, 0, new FrameLayout.LayoutParams(-1, -1));
        ((TextView) tile.findViewById(R.id.sun_maximum)).setText(
                activity.getString(R.string.sun_max_today, solarMaximumElevation(date, zone, seconds)));
        ((TextView) tile.findViewById(R.id.sun_daylight)).setText(daylightSummary(seconds));
        String dawn = twilight > 0 && sunrise != null ? Formats.formatTime(sunrise.minusMinutes(twilight), formats().clockFormat()) : "—";
        String dusk = twilight > 0 && sunset != null ? Formats.formatTime(sunset.plusMinutes(twilight), formats().clockFormat()) : "—";
        ((TextView) tile.findViewById(R.id.sun_dawn)).setText(activity.getString(R.string.dawn) + "\n" + dawn);
        ((TextView) tile.findViewById(R.id.sun_noon)).setText(activity.getString(R.string.solar_noon) + "\n" + solarNoon(daily, index));
        ((TextView) tile.findViewById(R.id.sun_dusk)).setText(activity.getString(R.string.dusk) + "\n" + dusk);
        if (polar) {
            tile.findViewById(R.id.sun_dawn).setVisibility(View.GONE);
            tile.findViewById(R.id.sun_dusk).setVisibility(View.GONE);
        }
        sunCoordinates = tile.findViewById(R.id.sun_coordinates);
        setSkyCoordinates(sunCoordinates, Instant.now(), false);
        sunDistance.bind(tile.findViewById(R.id.sun_distance));
        addOrbitalApsides(tile, zone, false);
        addUpcomingTimes(tile, daily, index, false, Double.NaN);
        page.addView(tile);
    }

    private String solarMaximumElevation(LocalDate date, ZoneId zone, long seconds) {
        double maximum = SkyPosition.maximumSolarElevation(date, zone, latitude, longitude);
        if (seconds > 0) maximum = Math.max(0, maximum);
        return maximum < 0 && Math.round(maximum) == 0 ? "<0°" : formats().number(maximum, "%.0f") + "°";
    }

    private void moon(JSONObject daily, int index) {
        LocalDate date = LocalDate.parse(at(daily, "time", index));
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        double phase = moonPhaseForToday(daily, index, date, zone);
        LinearLayout tile = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.astronomy_moon, page, false);
        moonTrackHeading = addSkyTrackHeading(tile, R.drawable.ic_moon_astronomy, activity.getString(R.string.moon),
                () -> showDailySkyTrack(activity.getString(R.string.moon), true, null, null));
        LocalDateTime moonrise = nextLunarEvent(daily, "moonrise", index, null);
        for (String field : new String[]{"moonrise", "moonset"}) {
            boolean rise = field.equals("moonrise");
            LocalDateTime eventTime = rise ? moonrise : nextLunarEvent(daily, field, index, moonrise);
            View cell = tile.findViewById(rise ? R.id.moon_rise : R.id.moon_set);
            bindRiseSet(cell, activity.getString(rise ? R.string.moonrise : R.string.moonset),
                    eventTime == null ? activity.getString(R.string.unavailable) : eventTime.format(formats().clockFormat()), !rise);
            if (eventTime != null) {
                LocalDate eventDate = eventTime.toLocalDate();
                TextView when = cell.findViewById(R.id.time_day);
                when.setText(eventDate.equals(date) ? activity.getString(R.string.today)
                        : eventDate.equals(date.plusDays(1)) ? activity.getString(R.string.tomorrow)
                        : eventDate.format(formats().shortDate(false)));
                when.setVisibility(View.VISIBLE);
            }
        }
        moonPath = new SkyPath(activity, date, zone, Instant.now(), latitude, longitude, true, formats().clock24);
        ((FrameLayout) tile.findViewById(R.id.moon_chart)).addView(moonPath, new FrameLayout.LayoutParams(-1, -1));
        TextView illuminated = tile.findViewById(R.id.moon_illuminated);
        TextView phaseName = tile.findViewById(R.id.moon_phase_name);
        if (Double.isFinite(phase)) {
            MoonPhaseView icon = new MoonPhaseView(activity, phase, latitude < 0);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            ((LinearLayout) tile.findViewById(R.id.moon_phase)).addView(icon, 0,
                    new LinearLayout.LayoutParams(views.dp(30), views.dp(30)));
            tile.findViewById(R.id.moon_phase_labels).setPaddingRelative(views.dp(8), 0, 0, 0);
            illuminated.setText(formats().percent(100 * MoonPhaseView.illumination(phase)));
            illuminated.setContentDescription(activity.getString(R.string.moon_illuminated, illuminated.getText()));
            phaseName.setText(MOON_PHASE_NAMES[moonPhaseIndex(phase, date, zone)]);
        } else {
            illuminated.setVisibility(View.GONE);
            phaseName.setPadding(0, 0, 0, 0);
            phaseName.setText(R.string.phase_unavailable);
        }
        moonCoordinates = tile.findViewById(R.id.moon_coordinates);
        setSkyCoordinates(moonCoordinates, Instant.now(), true);
        moonDistance.bind(tile.findViewById(R.id.moon_distance));
        DateTimeFormatter format = formats().shortDate(false);
        ((TextView) tile.findViewById(R.id.moon_full_date)).setText(LunarPhases.nextDate(date, zone, true).format(format));
        ((TextView) tile.findViewById(R.id.moon_new_date)).setText(LunarPhases.nextDate(date, zone, false).format(format));
        if (views.stackedCards()) {
            ((TextView) tile.findViewById(R.id.moon_full_title)).setMinLines(2);
            ((TextView) tile.findViewById(R.id.moon_new_title)).setMinLines(2);
        }
        addOrbitalApsides(tile, zone, true);
        addUpcomingTimes(tile, daily, index, true, phase);
        page.addView(tile);
    }

    /** A "distance from Earth" reading for the Sun or Moon card, kept current from NASA/JPL Horizons. */
    private final class LiveDistance {
        private final HorizonsDistance.Body body;
        private TextView value;
        private View column;
        private long attempt;
        private boolean loading;

        LiveDistance(HorizonsDistance.Body body) {
            this.body = body;
        }

        /** Uses the views of astronomy_distance.xml, hidden until a distance is known, and shows the distance. */
        void bind(View reading) {
            column = reading;
            value = reading.findViewById(R.id.distance_value);
            refresh();
        }

        void detach() {
            value = null;
            column = null;
        }

        /** Shows the distance from the cached table, downloading a new one when it no longer covers now. */
        void refresh() {
            if (value == null) return;
            Instant now = Instant.now();
            HorizonsDistance table = HorizonsDistance.cached(body);
            if (table != null && table.covers(now)) {
                show(now);
                return;
            }
            long elapsed = SystemClock.elapsedRealtime();
            if (loading || (attempt != 0 && elapsed - attempt < 15 * 60 * 1000L)) return;
            attempt = elapsed;
            loading = true;
            CompletableFuture.supplyAsync(() -> {
                try {
                    return HorizonsDistance.load(body, now);
                } catch (Exception error) {
                    android.util.Log.w("SkyHere", "JPL Horizons distance unavailable: " + body, error);
                    return null;
                }
            }, Background.IO).thenAccept(result -> main.post(() -> {
                loading = false;
                if (!activity.isDestroyed()) show(Instant.now());
            }));
        }

        private void show(Instant now) {
            if (value == null) return;
            HorizonsDistance table = HorizonsDistance.cached(body);
            double km = table == null ? Double.NaN : table.kmAt(now);
            column.setVisibility(Double.isFinite(km) ? View.VISIBLE : View.GONE);
            if (Double.isFinite(km)) value.setText(String.format(formats().appLocale(), "%,d km", Math.round(km)));
        }
    }

    private LocalDateTime nextLunarEvent(JSONObject daily, String field, int index, LocalDateTime after) {
        for (int day = index; day < length(daily); day++) {
            String timestamp = at(daily, field, day);
            if (timestamp.length() < 16) continue;
            LocalDateTime event = LocalDateTime.parse(timestamp);
            if (after == null || event.isAfter(after)) return event;
        }
        return null;
    }

    private void addOrbitalApsides(LinearLayout tile, ZoneId zone, boolean moon) {
        OrbitalApsides.Event[] events;
        try {
            events = OrbitalApsides.upcoming(activity, Instant.now(), moon);
        } catch (java.io.IOException error) {
            android.util.Log.w("SkyHere", "Orbital apsides unavailable", error);
            return;
        }
        if (events[0] == null && events[1] == null) return;
        int[] titles = moon ? new int[]{R.string.next_perigee, R.string.next_apogee}
                : new int[]{R.string.next_perihelion, R.string.next_aphelion};
        LinearLayout upcoming = views.row();
        upcoming.setPadding(0, views.dp(12), 0, 0);
        DateTimeFormatter date = formats().shortDate(true);
        for (int i = 0; i < titles.length; i++) {
            View column = activity.getLayoutInflater().inflate(R.layout.astronomy_apsis, upcoming, false);
            TextView title = column.findViewById(R.id.apsis_title);
            title.setText(titles[i]);
            if (views.stackedCards()) title.setMinLines(2);
            TextView day = column.findViewById(R.id.apsis_date);
            TextView detail = column.findViewById(R.id.apsis_detail);
            OrbitalApsides.Event event = events[i];
            if (event != null) {
                ZonedDateTime local = event.time.plusSeconds(30).atZone(zone);
                day.setText(date.format(local));
                detail.setText(local.format(formats().clockFormat()) + " · "
                        + String.format(formats().appLocale(), "%,d km", event.distanceKm));
            } else {
                day.setVisibility(View.GONE);
                detail.setTextAppearance(R.style.SkyText_Caption_Muted);
                detail.setText(R.string.unavailable);
            }
            upcoming.addView(column);
        }
        tile.addView(upcoming);
    }

    private static final class PlanetRow {
        final Planets.Body body;
        final View entry;
        final TextView now, magnitude, position, windows;
        List<Planets.Window> observingWindows = List.of();

        PlanetRow(Planets.Body body, View entry, TextView now, TextView magnitude,
                  TextView position, TextView windows) {
            this.body = body;
            this.entry = entry;
            this.now = now;
            this.magnitude = magnitude;
            this.position = position;
            this.windows = windows;
        }

        boolean observesAt(Instant now) {
            return observingWindows.stream().anyMatch(window -> !now.isBefore(window.start) && now.isBefore(window.end));
        }
    }

    private void planets() {
        LinearLayout tile = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.astronomy_planets, page, false);
        CheckBox visibleOnly = tile.findViewById(R.id.planets_visible_only);
        visibleOnly.setChecked(observablePlanetsOnly);
        visibleOnly.setOnCheckedChangeListener((button, checked) -> {
            observablePlanetsOnly = checked;
            updatePlanets(Instant.now());
        });
        LinearLayout list = tile.findViewById(R.id.planets_list);
        int[] names = {R.string.mercury, R.string.venus, R.string.mars, R.string.jupiter, R.string.saturn, R.string.uranus};
        for (Planets.Body body : Planets.Body.values()) {
            View entry = activity.getLayoutInflater().inflate(R.layout.astronomy_planet, list, false);
            LinearLayout planetTitle = entry.findViewById(R.id.planet_title);
            LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(views.dp(23), views.dp(23));
            iconSize.setMarginEnd(views.dp(7));
            PlanetIcon icon = new PlanetIcon(activity, body);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            planetTitle.addView(icon, 0, iconSize);
            TextView name = entry.findViewById(R.id.planet_name);
            name.setText(names[body.ordinal()]);
            TextView now = widgets.nowActionBadge(entry::performClick);
            LinearLayout.LayoutParams nowSize = new LinearLayout.LayoutParams(-2, -2);
            nowSize.setMarginStart(views.dp(6));
            planetTitle.addView(now, nowSize);
            if (body == Planets.Body.URANUS) entry.findViewById(R.id.planet_optics).setVisibility(View.VISIBLE);
            PlanetRow planet = new PlanetRow(body, entry, now, entry.findViewById(R.id.planet_magnitude),
                    entry.findViewById(R.id.planet_position), entry.findViewById(R.id.planet_windows));
            planetRows.add(planet);
            entry.setOnClickListener(v -> {
                if (planet.observesAt(Instant.now())) {
                    showDailySkyTrack(name.getText().toString(), false, body, planet.windows.getText());
                }
            });
            list.addView(entry);
        }
        noObservablePlanets = tile.findViewById(R.id.planets_none);
        updatePlanets(Instant.now());
        page.addView(tile);
    }

    private void updatePlanets(Instant now) {
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        LocalDate today = now.atZone(zone).toLocalDate();
        Instant tomorrow = today.plusDays(1).atStartOfDay(zone).toInstant();
        boolean sunBelowHorizon = SkyPosition.at(now, latitude, longitude, false).zenith > 90;
        boolean anyObservable = false;
        for (PlanetRow row : planetRows) {
            Planets.Reading reading = Planets.at(row.body, now, latitude, longitude);
            boolean showMagnitude = reading.elevation > 0 && sunBelowHorizon;
            row.magnitude.setVisibility(showMagnitude ? View.VISIBLE : View.GONE);
            if (showMagnitude) {
                widgets.setMagnitudeBadge(row.magnitude, reading.magnitude, widgets.magnitudeColor(reading.magnitude));
            }
            if (!today.equals(planetWindowDate)) {
                List<String> hours = new ArrayList<>();
                row.observingWindows = Planets.windows(row.body, today, zone, latitude, longitude);
                for (Planets.Window window : row.observingWindows) {
                    String start = window.start.atZone(zone).format(formats().clockFormat());
                    String end = window.end.equals(tomorrow) && formats().clock24 ? "24:00" : window.end.atZone(zone).format(formats().clockFormat());
                    hours.add(start + "–" + end);
                }
                row.windows.setText(hours.isEmpty() ? activity.getString(R.string.planet_no_window)
                        : activity.getString(R.string.planet_today_windows, android.text.TextUtils.join(" · ", hours)));
            }
            boolean observingNow = row.observesAt(now);
            anyObservable |= observingNow;
            row.entry.setVisibility(!observablePlanetsOnly || observingNow ? View.VISIBLE : View.GONE);
            setSkyTrackAvailable(row.entry, row.now, observingNow);
            row.position.setVisibility(observingNow ? View.VISIBLE : View.GONE);
            if (observingNow) {
                row.position.setText(activity.getString(R.string.planet_position, Math.round(reading.azimuth) % 360,
                        widgets.compassDirection(reading.azimuth), Math.round(reading.elevation)));
            }
        }
        noObservablePlanets.setVisibility(observablePlanetsOnly && !anyObservable ? View.VISIBLE : View.GONE);
        planetWindowDate = today;
    }

    private void issPasses() {
        LinearLayout tile = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.astronomy_iss, page, false);
        tile.addView(widgets.astronomyTitle(R.drawable.ic_iss_astronomy, activity.getString(R.string.iss_passes)), 0);
        TextView status = tile.findViewById(R.id.iss_status);
        page.addView(tile);
        double lat = latitude;
        double lon = longitude;
        double height = data.optDouble("elevation");
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        CompletableFuture.supplyAsync(() -> {
            try {
                return IssPasses.upcoming(activity.getApplicationContext(), lat, lon, height, Instant.now());
            } catch (Exception error) {
                android.util.Log.w("SkyHere", "ISS predictions unavailable", error);
                return null;
            }
        }, Background.IO).thenAccept(passes -> main.post(() -> {
            if (activity.isDestroyed() || !tile.isAttachedToWindow()) return;
            if (passes == null || passes.isEmpty()) {
                status.setText(passes == null ? R.string.iss_unavailable : R.string.iss_empty);
                return;
            }
            status.setVisibility(View.GONE);
            LinearLayout rows = tile.findViewById(R.id.iss_rows);
            Button more = tile.findViewById(R.id.iss_more);
            more.setOnClickListener(v -> appendIssPasses(rows, more, passes, zone));
            appendIssPasses(rows, more, passes, zone);
        }));
    }

    private void appendIssPasses(LinearLayout rows, Button more, List<IssPasses.Pass> passes, ZoneId zone) {
        int start = rows.getChildCount();
        int end = Math.min(start + ASTRONOMY_PAGE_SIZE, passes.size());
        DateTimeFormatter dayFormat = formats().shortDate(true);
        DateTimeFormatter timeFormat = formats().clockFormat();
        for (int i = start; i < end; i++) {
            IssPasses.Pass pass = passes.get(i);
            ZonedDateTime rise = Instant.ofEpochSecond(pass.rise.time).atZone(zone);
            ZonedDateTime set = Instant.ofEpochSecond(pass.set.time).atZone(zone);
            String range = timeFormat.format(rise) + " – " + timeFormat.format(set);
            if (!rise.toLocalDate().equals(set.toLocalDate())) range += activity.getString(R.string.next_day_suffix);
            long duration = pass.set.time - pass.rise.time;
            View entry = activity.getLayoutInflater().inflate(R.layout.astronomy_iss_pass, rows, false);
            String headingText = dayFormat.format(rise) + " · " + range;
            ((TextView) entry.findViewById(R.id.pass_period)).setText(headingText.replace(" – ", "\u00a0–\u00a0"));
            widgets.setMagnitudeBadge(entry.findViewById(R.id.pass_magnitude), pass.magnitude, widgets.magnitudeColor(pass.magnitude));
            LinearLayout heading = entry.findViewById(R.id.pass_heading);
            View arrow = entry.findViewById(R.id.pass_arrow);
            TextView live = widgets.nowActionBadge(entry::performClick);
            live.setVisibility(View.GONE);
            LinearLayout.LayoutParams liveSize = new LinearLayout.LayoutParams(-2, -2);
            liveSize.setMarginStart(views.dp(6));
            heading.addView(live, heading.indexOfChild(arrow), liveSize);
            visibilityBadges.add(new VisibilityBadge(pass.rise.time, pass.set.time, live, arrow));
            ((TextView) entry.findViewById(R.id.pass_details)).setText(activity.getString(R.string.iss_details,
                    duration / 60, duration % 60, Math.round(pass.peak.elevation)));
            String appears = widgets.issBearing(pass.rise.azimuth);
            String culminates = widgets.issBearing(pass.peak.azimuth);
            String disappears = widgets.issBearing(pass.set.azimuth);
            TextView directions = entry.findViewById(R.id.pass_directions);
            directions.setText(activity.getString(R.string.iss_directions_short, appears, culminates, disappears));
            directions.setContentDescription(activity.getString(R.string.iss_directions, appears, culminates, disappears));
            String url = issPassUrl(pass, zone, latitude, longitude, data.optDouble("elevation", 0), place);
            entry.setOnClickListener(v -> showIssPass(pass, zone, headingText, url));
            rows.addView(entry);
        }
        more.setVisibility(end < passes.size() ? View.VISIBLE : View.GONE);
        refreshAstronomyVisibility();
    }

    static class VisibilityBadge {
        final long start;
        final long end;
        final TextView badge;
        final View inactiveArrow;

        VisibilityBadge(long start, long end, TextView badge, View inactiveArrow) {
            this.start = start;
            this.end = end;
            this.badge = badge;
            this.inactiveArrow = inactiveArrow;
        }

        long update(long nowMillis, long second) {
            boolean visible = second >= start && second <= end;
            badge.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (inactiveArrow != null) inactiveArrow.setVisibility(visible ? View.GONE : View.VISIBLE);
            if (second < start) return start * 1000L - nowMillis;
            if (second <= end) return (end + 1) * 1000L - nowMillis;
            return Long.MAX_VALUE;
        }
    }

    private void refreshAstronomyVisibility() {
        main.removeCallbacks(updateAstronomyVisibility);
        if (!resumed) return;
        long millis = System.currentTimeMillis();
        long second = Math.floorDiv(millis, 1000L);
        long delay = Long.MAX_VALUE;
        for (VisibilityBadge live : visibilityBadges) delay = Math.min(delay, live.update(millis, second));
        delay = Math.min(delay, skyTrack.updateLive(millis, second));
        if (delay != Long.MAX_VALUE) main.postDelayed(updateAstronomyVisibility, delay);
    }

    private LinearLayout addSkyTrackHeading(LinearLayout panel, int icon, String name, Runnable open) {
        LinearLayout heading = widgets.astronomyTitle(icon, name);
        heading.setMinimumHeight(views.dp(32));
        TextView now = widgets.nowActionBadge(open);
        LinearLayout.LayoutParams badgeSize = new LinearLayout.LayoutParams(-2, -2);
        badgeSize.setMarginStart(views.dp(6));
        heading.addView(now, badgeSize);
        panel.addView(heading, 0);
        return heading;
    }

    private void setSkyTrackAvailable(View target, View indicator, boolean available) {
        target.setClickable(available);
        target.setFocusable(available);
        indicator.setVisibility(available ? View.VISIBLE : View.GONE);
    }

    public void showIssPass(IssPasses.Pass pass, ZoneId zone, String period, String url) {
        LocalDate date = Instant.ofEpochSecond(pass.rise.time).atZone(zone).toLocalDate();
        skyTrack.showSkyTrack(activity.getString(R.string.iss_track), period, pass.magnitude, widgets.magnitudeColor(pass.magnitude), panel -> {
            TextView live = skyTrack.issVisibilityBadge();
            LinearLayout.LayoutParams liveSize = new LinearLayout.LayoutParams(-2, -2);
            liveSize.topMargin = views.dp(6);
            panel.addView(live, liveSize);
            skyTrack.trackIss(pass, live);
            skyTrack.addSkyTrack(panel, pass.track, pass.rise, pass.peak, pass.set, null, pass.brightest);
            skyTrack.addSkyTrackPoint(panel, R.string.iss_track_start, pass.rise, SkyTrack.START_COLOR, zone, date);
            skyTrack.addSkyTrackPoint(panel, R.string.iss_track_peak, pass.peak, SkyTrack.MAX_COLOR, zone, date);
            skyTrack.addSkyTrackPoint(panel, R.string.iss_track_brightest, pass.brightest, SkyTrack.BRIGHTEST_COLOR, zone, date);
            skyTrack.addSkyTrackPoint(panel, R.string.iss_track_end, pass.set, SkyTrack.END_COLOR, zone, date);

            if (url != null) {
                Button link = views.iconActionButton(R.string.iss_open_heavens_above, R.drawable.ic_open_external,
                        () -> widgets.openAstronomyPage(url));
                LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, -2);
                size.topMargin = views.dp(13);
                size.gravity = Gravity.CENTER_HORIZONTAL;
                panel.addView(link, size);
            }
        });
        refreshAstronomyVisibility();
    }

    private void showDailySkyTrack(String name, boolean moon, Planets.Body planet, CharSequence observingWindows) {
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        Instant now = Instant.now();
        SkyPosition sun = SkyPosition.at(now, latitude, longitude, false);
        SkyPosition body = moon ? SkyPosition.at(now, latitude, longitude, true) : sun;
        if (planet == null && !(moon ? moonVisible(now, body) : sunVisible(now, sun))) {
            setSkyCoordinates(moon ? moonCoordinates : sunCoordinates, now, moon);
            return;
        }
        double magnitude;
        if (planet != null) {
            Planets.Reading reading = Planets.at(planet, now, latitude, longitude);
            magnitude = reading.elevation > 0 && sun.zenith > 90 ? reading.magnitude : Double.NaN;
        } else {
            magnitude = moon ? LunarPhases.apparentMagnitude(sun, body) : -26.74 + 5 * Math.log10(sun.distanceAu);
        }
        SkyTrajectory track;
        if (moon) {
            JSONObject daily = data.optJSONObject("daily");
            LocalDateTime local = now.atZone(zone).toLocalDateTime();
            Instant rise = null;
            for (int i = 0; i < length(daily); i++) {
                String timestamp = at(daily, "moonrise", i);
                if (timestamp.length() < 16) continue;
                Instant event = LocalDateTime.parse(timestamp).atZone(zone).toInstant();
                if (!event.isAfter(now) && (rise == null || event.isAfter(rise))) rise = event;
            }
            LocalDateTime set = nextLunarEvent(daily, "moonset", 0, local);
            track = SkyTrajectory.lunarPass(now, zone, latitude, longitude, rise,
                    set == null ? null : set.atZone(zone).toInstant());
        } else {
            track = SkyTrajectory.today(now, zone, latitude, longitude, planet);
        }
        boolean nightOnly = planet != null;
        ZonedDateTime localNow = now.atZone(zone);
        LocalDate date = moon && track.rise != null ? Instant.ofEpochSecond(track.rise.time).atZone(zone).toLocalDate()
                : localNow.toLocalDate();
        long trackEnd = moon ? track.points.get(track.points.size() - 1).time
                : localNow.toLocalDate().plusDays(1).atStartOfDay(zone).toEpochSecond() - 1;
        double lat = latitude;
        double lon = longitude;
        String period = date.format(formats().shortDate(true));
        // A Moon that stays up for days is drawn over one lunar day; show where that window starts and ends.
        SkyTrajectory.Point first = moon && track.rise == null ? track.points.get(0) : track.rise;
        SkyTrajectory.Point last = moon && track.set == null ? track.points.get(track.points.size() - 1) : track.set;
        if (track.continuous && first != null && last != null && first.time <= last.time) {
            period += " · " + skyTrack.skyTrackTime(first, zone, date) + " – " + skyTrack.skyTrackTime(last, zone, date);
        }
        int fill = planet == null ? SignalColors.PURPLE : widgets.magnitudeColor(magnitude);
        skyTrack.showSkyTrack(activity.getString(R.string.daily_sky_track, name), period, magnitude, fill, panel -> {
            skyTrack.trackCelestial(second -> {
                if (second > trackEnd) return null;
                if (planet != null) return SkyTrajectory.positionAt(second, lat, lon, false, planet);
                Instant instant = Instant.ofEpochSecond(second);
                SkyPosition position = SkyPosition.at(instant, lat, lon, moon);
                return (moon ? moonVisible(instant, position) : sunVisible(instant, position))
                        ? new SkyTrajectory.Point(second, position.azimuth, Math.max(0, 90 - position.zenith))
                        : null;
            });
            if (observingWindows != null) {
                views.addSpaced(panel, views.styled(R.style.SkyText_Caption_Accent, observingWindows.toString()), 6);
            }
            skyTrack.addSkyTrack(panel, track.points, track.rise, track.peak, track.set, track.now, null);
            if (track.peak == null) {
                int message = nightOnly ? R.string.sky_track_no_night_path : R.string.sky_track_no_path;
                panel.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(message)));
            }
            skyTrack.addSkyTrackPoint(panel, nightOnly ? R.string.iss_track_start : R.string.sky_track_rise,
                    track.rise, SkyTrack.START_COLOR, zone, date);
            skyTrack.addSkyTrackPoint(panel, R.string.iss_track_peak, track.peak, SkyTrack.MAX_COLOR, zone, date);
            skyTrack.addSkyTrackPoint(panel, nightOnly ? R.string.iss_track_end : R.string.sky_track_set,
                    track.set, SkyTrack.END_COLOR, zone, date);
        });
        refreshAstronomyVisibility();
    }

    public String issPassUrl(IssPasses.Pass pass, ZoneId zone, double latitude, double longitude,
                              double altitude, String place) {
        double modifiedJulianDate = 40587 + pass.peak.time / 86400.0;
        return android.net.Uri.parse("https://heavens-above.com/passdetails.aspx").buildUpon()
                .appendQueryParameter("satid", "25544")
                .appendQueryParameter("mjd", String.format(Locale.ROOT, "%.8f", modifiedJulianDate))
                .appendQueryParameter("type", "V")
                .appendQueryParameter("lat", Double.toString(latitude))
                .appendQueryParameter("lng", Double.toString(longitude))
                .appendQueryParameter("alt", Long.toString(Math.round(altitude)))
                .appendQueryParameter("loc", place)
                .appendQueryParameter("tz", "Europe/Rome".equals(zone.getId()) ? "CET" : "UCT")
                .appendQueryParameter("cul", formats().italian() ? "it" : "en").build().toString();
    }

    private void astronomicalSeasons() {
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        LinearLayout seasons = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.astronomy_seasons, page, false);
        seasons.addView(widgets.astronomyTitle(R.drawable.ic_seasons_astronomy,
                activity.getString(R.string.astronomical_seasons)), 0);
        LinearLayout content = seasons.findViewById(R.id.seasons_list);
        LocalDate today = LocalDate.now(zone);
        DateTimeFormatter date = DateTimeFormatter.ofPattern("EEE d MMM uuuu", formats().appLocale());
        DateTimeFormatter time = formats().clockFormat();
        // UTC timestamps from the US Naval Observatory Earth Seasons API.
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(
                activity.getAssets().open("astronomical-seasons-utc.txt"), java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while (content.getChildCount() < 4 && (line = reader.readLine()) != null) {
                Instant event = Instant.parse(line);
                ZonedDateTime local = event.atZone(zone);
                LocalDate eventDate = local.toLocalDate();
                if (eventDate.isBefore(today)) continue;
                int title;
                switch (event.atZone(java.time.ZoneOffset.UTC).getMonth()) {
                    case MARCH: title = R.string.march_equinox; break;
                    case JUNE: title = R.string.june_solstice; break;
                    case SEPTEMBER: title = R.string.september_equinox; break;
                    case DECEMBER: title = R.string.december_solstice; break;
                    default: continue;
                }
                View item = activity.getLayoutInflater().inflate(R.layout.astronomy_season, content, false);
                ((TextView) item.findViewById(R.id.season_name)).setText(title);
                TextView badge = views.nowBadge();
                badge.setVisibility(eventDate.equals(today) ? View.VISIBLE : View.GONE);
                ((LinearLayout) item.findViewById(R.id.season_heading)).addView(badge);
                visibilityBadges.add(new VisibilityBadge(eventDate.atStartOfDay(zone).toEpochSecond(),
                        eventDate.plusDays(1).atStartOfDay(zone).toEpochSecond() - 1, badge, null));
                ((TextView) item.findViewById(R.id.season_time)).setText(date.format(local) + " · " + time.format(local));
                long daylight = SkyPosition.daylightMinutes(eventDate, zone, latitude);
                ((TextView) item.findViewById(R.id.season_day_night)).setText(activity.getString(R.string.season_day_night,
                        formats().durationText(daylight), formats().durationText(1440 - daylight)));
                content.addView(item);
            }
        } catch (java.io.IOException error) {
            android.util.Log.w("SkyHere", "Season calendar unavailable", error);
        }
        if (content.getChildCount() == 0) content.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(R.string.unavailable)));
        ((TextView) seasons.findViewById(R.id.seasons_place)).setText(place);
        ((TextView) seasons.findViewById(R.id.seasons_coordinates)).setText(activity.getString(R.string.season_coordinates,
                formats().number(latitude, "%.4f"), formats().number(longitude, "%.4f")));
        ((TextView) seasons.findViewById(R.id.seasons_rotation)).setText(activity.getString(R.string.earth_rotation_speed,
                formats().number(SkyPosition.rotationSpeedKmh(latitude), "%,.0f")));
        ((TextView) seasons.findViewById(R.id.seasons_declination)).setText(activity.getString(R.string.solar_declination,
                formats().number(SkyPosition.solarDeclinationDegrees(Instant.now()), "%.2f")));
        page.addView(seasons);
        refreshAstronomyVisibility();
    }

    private static double moonPhaseForToday(JSONObject daily, int index, LocalDate date, ZoneId zone) {
        double phase = value(daily, "moon_phase", index);
        double following = value(daily, "moon_phase", index + 1);
        ZonedDateTime now = ZonedDateTime.now(zone);
        if (!now.toLocalDate().equals(date) || !Double.isFinite(phase) || !Double.isFinite(following)) return phase;
        // Open-Meteo samples each daily phase at local noon.
        double timeFromNoon = now.toLocalTime().toSecondOfDay() / 86400.0 - .5;
        double interpolated = phase + timeFromNoon * Math.IEEEremainder(following - phase, 1);
        return interpolated - Math.floor(interpolated);
    }

    private static int moonPhaseIndex(double phase, LocalDate date, ZoneId zone) {
        for (int quarter = 0; quarter < 4; quarter++) {
            if (LunarPhases.nextDate(date, zone, quarter).equals(date)) return quarter * 2;
        }
        return 1 + 2 * Math.min(3, (int) (phase * 4));
    }

    public static long daylightSeconds(JSONObject daily, int index) {
        String rise = at(daily, "sunrise", index);
        String set = at(daily, "sunset", index);
        if (rise.length() < 16 || set.length() < 16) return -1;
        return Duration.between(LocalDateTime.parse(rise), LocalDateTime.parse(set)).getSeconds();
    }

    public static boolean isPolarDaylight(long seconds) {
        return seconds == 0 || seconds == 86400;
    }

    public static int polarDaylightLabel(long seconds) {
        return seconds == 0 ? R.string.polar_night : R.string.midnight_sun;
    }

    private String daylightSummary(long seconds) {
        if (seconds < 0) return activity.getString(R.string.daylight_unavailable);
        long minutes = seconds / 60;
        String duration = minutes >= 60 ? activity.getString(R.string.daylight_hours_minutes, minutes / 60, minutes % 60)
                : formats().durationText(minutes);
        return activity.getString(R.string.daylight_duration, duration);
    }

    private void addUpcomingTimes(LinearLayout tile, JSONObject daily, int index, boolean moon, double currentMoonPhase) {
        int count = OpenMeteo.UPCOMING_ASTRONOMY_DAYS;
        int end = Math.min(length(daily), index + count);
        LocalDate date = LocalDate.parse(at(daily, "time", index));
        int upcomingDays = count - 1;
        LocalDate last = date.plusDays(upcomingDays);
        LocalDate firstMissing = date.plusDays(end - index);
        LocalDate tailEnd = last;
        if (moon) {
            for (int i = end - 1; i >= index; i--) {
                String rise = at(daily, "moonrise", i);
                if (rise.length() < 16) continue;
                if (nextLunarEvent(daily, "moonset", i, LocalDateTime.parse(rise)) == null) {
                    tailEnd = last.plusDays(1);
                }
                break;
            }
            if (!firstMissing.isAfter(last)) tailEnd = last.plusDays(1);
        }
        LocalDate fetchThrough = tailEnd;
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        String title = activity.getString(R.string.next_days, upcomingDays);
        LinearLayout collapsible = views.column();
        LinearLayout table = views.column();
        collapsible.addView(table);
        TextView status = views.styled(R.style.SkyText_Footnote_Muted, "");
        views.addSpaced(collapsible, status, 6);
        status.setVisibility(View.GONE);
        boolean[] loading = {false};
        boolean[] complete = {firstMissing.isAfter(fetchThrough)};
        collapsible.setVisibility(View.GONE);
        Button toggle = views.accordionButton(title);
        toggle.setOnClickListener(v -> {
            boolean open = collapsible.getVisibility() != View.VISIBLE;
            collapsible.setVisibility(open ? View.VISIBLE : View.GONE);
            views.updateAccordion(toggle, open);
            if (!open || complete[0] || loading[0]) return;
            loading[0] = true;
            status.setText(R.string.upcoming_astronomy_loading);
            status.setVisibility(View.VISIBLE);
            loadAstronomyTail(firstMissing, fetchThrough).thenAccept(extra -> main.post(() -> {
                if (activity.isDestroyed() || !table.isAttachedToWindow()) return;
                loading[0] = false;
                int remaining = index + count - end;
                if (extra == null || length(extra) < remaining) {
                    if (remaining > 0) status.setText(R.string.upcoming_astronomy_unavailable);
                    else status.setVisibility(View.GONE);
                    return;
                }
                if (moon) {
                    table.removeViews(1, table.getChildCount() - 1);
                    appendUpcomingTimeRows(table, daily, index, end, true, zone, extra, currentMoonPhase);
                }
                appendUpcomingTimeRows(table, extra, 0, remaining, moon, zone, moon ? daily : null, Double.NaN);
                if (!moon) sizeSolarColumns(table, tile);
                complete[0] = true;
                status.setVisibility(View.GONE);
            }));
        });
        LinearLayout.LayoutParams toggleSize = new LinearLayout.LayoutParams(-1, -2);
        toggleSize.topMargin = views.dp(8);
        tile.addView(toggle, toggleSize);
        tile.addView(collapsible);
        if (moon) {
            addEventTableRow(table, activity.getString(R.string.date), views.styled(R.style.SkyText_Footnote_Muted, activity.getString(R.string.phase)), views.muted,
                    activity.getString(R.string.moonrise_column), activity.getString(R.string.moonset_column));
        } else {
            addEventTableRow(table, activity.getString(R.string.date), null, views.muted, activity.getString(R.string.sunrise),
                    activity.getString(R.string.sunset), activity.getString(R.string.daylight_column), activity.getString(R.string.max_elevation));
        }
        appendUpcomingTimeRows(table, daily, index, end, moon, zone, null, currentMoonPhase);
        if (!moon) sizeSolarColumns(table, tile);
    }

    private CompletableFuture<JSONObject> loadAstronomyTail(LocalDate start, LocalDate end) {
        double lat = latitude;
        double lon = longitude;
        String key = lat + "," + lon + ":" + start + ":" + end;
        if (!key.equals(astronomyTailKey) || astronomyTail == null
                || (astronomyTail.isDone() && astronomyTail.getNow(null) == null)) {
            astronomyTailKey = key;
            astronomyTail = CompletableFuture.supplyAsync(() -> {
                try {
                    return OpenMeteo.astronomyDays(lat, lon, start, end);
                } catch (Exception error) {
                    android.util.Log.w("SkyHere", "Additional Sun and Moon dates unavailable", error);
                    return null;
                }
            }, Background.IO);
        }
        return astronomyTail;
    }

    private void appendUpcomingTimeRows(LinearLayout table, JSONObject daily, int from, int end, boolean moon,
                                        ZoneId zone, JSONObject lunarNeighbor, double currentMoonPhase) {
        String rise = moon ? "moonrise" : "sunrise";
        String set = moon ? "moonset" : "sunset";
        DateTimeFormatter dateFormat = formats().shortDate(false);
        for (int i = from; i < end; i++) {
            LocalDate day = LocalDate.parse(at(daily, "time", i));
            String date = day.format(dateFormat);
            if (!moon) {
                long seconds = daylightSeconds(daily, i);
                String duration = seconds <= 0 ? "-" : String.format(formats().appLocale(), "%d:%02d:%02d",
                        seconds / 3600, seconds / 60 % 60, seconds % 60);
                boolean polar = isPolarDaylight(seconds);
                LinearLayout line = addEventTableRow(table, date, null, views.ink, polar ? "—" : formats().eventClock(at(daily, rise, i)),
                        polar ? "—" : formats().eventClock(at(daily, set, i)),
                        duration, solarMaximumElevation(day, zone, seconds));
                if (!polar) {
                    highlightSolarExtremum((TextView) line.getChildAt(1), position -> solarTableTime(daily, rise, position), i, end);
                    highlightSolarExtremum((TextView) line.getChildAt(2), position -> solarTableTime(daily, set, position), i, end);
                }
                if (seconds > 0) {
                    highlightSolarExtremum((TextView) line.getChildAt(3), position -> daylightSeconds(daily, position), i, end);
                }
                continue;
            }
            View phaseIcon;
            double phase = i == from && Double.isFinite(currentMoonPhase) ? currentMoonPhase : value(daily, "moon_phase", i);
            if (Double.isFinite(phase)) {
                LinearLayout phaseCell = views.largeText() ? views.column() : views.row();
                phaseCell.setGravity(Gravity.CENTER);
                MoonPhaseView glyph = new MoonPhaseView(activity, phase, latitude < 0);
                glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                phaseCell.addView(glyph, new LinearLayout.LayoutParams(views.dp(21), views.dp(21)));
                String amount = formats().percent(100 * MoonPhaseView.illumination(phase));
                TextView illumination = views.styled(R.style.SkyText_Micro_Muted, amount);
                if (!views.largeText()) illumination.setPadding(views.dp(4), 0, 0, 0);
                illumination.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                phaseCell.addView(illumination);
                String phaseName = activity.getString(MOON_PHASE_NAMES[moonPhaseIndex(phase, day, zone)]);
                phaseCell.setContentDescription(phaseName + ", " + activity.getString(R.string.moon_illuminated, amount));
                phaseIcon = phaseCell;
            } else {
                phaseIcon = views.styled(R.style.SkyText_Caption_Muted, "—");
                ((TextView) phaseIcon).setGravity(Gravity.CENTER);
                phaseIcon.setContentDescription(activity.getString(R.string.phase_unavailable));
            }
            String riseTime = at(daily, rise, i);
            LocalDateTime moonrise = riseTime.length() >= 16 ? LocalDateTime.parse(riseTime) : null;
            LocalDateTime moonset = null;
            if (moonrise != null) {
                moonset = nextLunarEvent(daily, set, i, moonrise);
                if (moonset == null && lunarNeighbor != null) moonset = nextLunarEvent(lunarNeighbor, set, 0, moonrise);
            } else {
                String timestamp = at(daily, set, i);
                if (timestamp.length() >= 16) {
                    moonset = LocalDateTime.parse(timestamp);
                    moonrise = previousMoonrise(daily, moonset);
                    if (moonrise == null && lunarNeighbor != null) moonrise = previousMoonrise(lunarNeighbor, moonset);
                }
            }
            DateTimeFormatter timeFormat = formats().secondsClockFormat();
            String rising = moonrise == null ? "—" : moonrise.format(timeFormat);
            String setTime = moonset == null ? "—" : moonset.format(timeFormat);
            LinearLayout line = addEventTableRow(table, date, phaseIcon, views.ink, rising, setTime);
            addLunarDateOffset((TextView) line.getChildAt(2), rising, day, moonrise, dateFormat);
            addLunarDateOffset((TextView) line.getChildAt(3), setTime, day, moonset, dateFormat);
        }
    }

    private LocalDateTime previousMoonrise(JSONObject daily, LocalDateTime moonset) {
        for (int i = length(daily) - 1; i >= 0; i--) {
            String timestamp = at(daily, "moonrise", i);
            if (timestamp.length() < 16) continue;
            LocalDateTime moonrise = LocalDateTime.parse(timestamp);
            if (moonrise.isBefore(moonset)) return moonrise;
        }
        return null;
    }

    private void addLunarDateOffset(TextView cell, String time, LocalDate day, LocalDateTime event,
                                    DateTimeFormatter dateFormat) {
        if (event == null) return;
        long offset = ChronoUnit.DAYS.between(day, event.toLocalDate());
        if (offset == 0) return;
        String suffix = (offset < 0 ? "−" : "+") + Math.abs(offset);
        android.text.SpannableString reading = new android.text.SpannableString(time + suffix);
        int flags = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        reading.setSpan(new android.text.style.SuperscriptSpan(), time.length(), reading.length(), flags);
        reading.setSpan(new android.text.style.RelativeSizeSpan(0.7f), time.length(), reading.length(), flags);
        cell.setText(reading);
        cell.setContentDescription(time + " · " + event.toLocalDate().format(dateFormat));
    }

    private void highlightSolarExtremum(TextView cell, java.util.function.IntToLongFunction reading, int index, int end) {
        long value = reading.applyAsLong(index);
        if (value < 0 || index == 0) return;
        long previous = reading.applyAsLong(index - 1);
        if (previous < 0 || previous == value) return;
        int after = index + 1;
        while (after < end && reading.applyAsLong(after) == value) after++;
        if (after >= end) return;
        long next = reading.applyAsLong(after);
        if (next < 0) return;
        if (value < previous && value < next) {
            cell.setTextColor(activity.getColor(R.color.sky_solar_minimum));
            cell.setTypeface(cell.getTypeface(), Typeface.BOLD);
        } else if (value > previous && value > next) {
            cell.setTextColor(activity.getColor(R.color.sky_solar_maximum));
            cell.setTypeface(cell.getTypeface(), Typeface.BOLD);
        }
    }

    private long solarTableTime(JSONObject daily, String event, int index) {
        String timestamp = at(daily, event, index);
        if (timestamp.length() < 16 || isPolarDaylight(daylightSeconds(daily, index))) return -1;
        return LocalDateTime.parse(timestamp).toLocalTime().toSecondOfDay();
    }

    private void sizeSolarColumns(LinearLayout table, LinearLayout tile) {
        LinearLayout heading = (LinearLayout) table.getChildAt(0);
        int[] widths = new int[heading.getChildCount()];
        int available = views.dp(activity.getResources().getConfiguration().screenWidthDp)
                - page.getPaddingLeft() - page.getPaddingRight() - tile.getPaddingLeft() - tile.getPaddingRight();
        int minimumDateWidth = 0;
        for (int row = 1; row < table.getChildCount(); row++) {
            LinearLayout line = (LinearLayout) table.getChildAt(row);
            for (int col = 0; col < widths.length; col++) {
                TextView cell = (TextView) line.getChildAt(col);
                String value = cell.getText().toString();
                widths[col] = Math.max(widths[col], views.textWidth(cell, value) + cell.getPaddingLeft() + views.dp(1));
                if (col == 0) {
                    for (String word : value.split(" ")) {
                        minimumDateWidth = Math.max(minimumDateWidth, views.textWidth(cell, word) + views.dp(1));
                    }
                }
            }
        }
        for (int col = 0; col < widths.length; col++) {
            TextView cell = (TextView) heading.getChildAt(col);
            for (String word : cell.getText().toString().split(" ")) {
                widths[col] = Math.max(widths[col], views.textWidth(cell, word) + cell.getPaddingLeft() + views.dp(1));
            }
        }
        int total = 0;
        for (int width : widths) total += width;
        widths[0] -= Math.max(0, total - available);
        if (widths[0] < minimumDateWidth) {
            table.removeViewAt(0);
            for (int row = 0; row < table.getChildCount(); row++) {
                LinearLayout line = (LinearLayout) table.getChildAt(row);
                line.setOrientation(LinearLayout.VERTICAL);
                line.setGravity(Gravity.START);
                TextView date = (TextView) line.getChildAt(0);
                date.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
                date.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                for (int col = 1; col < widths.length; col++) {
                    TextView value = (TextView) line.getChildAt(col);
                    TextView key = (TextView) heading.getChildAt(col);
                    value.setText(key.getText() + "  " + value.getText());
                    value.setGravity(Gravity.START);
                    value.setPadding(0, views.dp(3), 0, 0);
                    value.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
                }
            }
            return;
        }
        for (int row = 0; row < table.getChildCount(); row++) {
            LinearLayout line = (LinearLayout) table.getChildAt(row);
            for (int col = 0; col < widths.length; col++) {
                line.getChildAt(col).setLayoutParams(new LinearLayout.LayoutParams(widths[col], -2, 1));
            }
        }
    }

    private LinearLayout addEventTableRow(LinearLayout table, String date, View phase, int color, String... readings) {
        LinearLayout line = views.row();
        line.setPadding(0, views.dp(5), 0, views.dp(5));
        TextView dateLabel = views.label(date, 13, color);
        line.addView(dateLabel, new LinearLayout.LayoutParams(0, -2, 1.3f));
        if (phase != null) {
            if (phase instanceof TextView) ((TextView) phase).setGravity(Gravity.CENTER);
            line.addView(phase, new LinearLayout.LayoutParams(views.dp(72), -2));
        }
        for (String time : readings) {
            TextView value = views.label(time, 13, color);
            value.setGravity(Gravity.END);
            if (phase == null) value.setPadding(views.dp(6), 0, 0, 0);
            line.addView(value, new LinearLayout.LayoutParams(0, -2, 1));
        }
        table.addView(line);
        return line;
    }
}
