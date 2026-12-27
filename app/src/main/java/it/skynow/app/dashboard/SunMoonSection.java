package it.skynow.app.dashboard;

import it.skynow.app.net.Background;
import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import it.skynow.app.R;
import it.skynow.app.astronomy.LunarPhases;
import it.skynow.app.astronomy.HorizonsDistance;
import it.skynow.app.astronomy.MoonPhaseView;
import it.skynow.app.astronomy.OrbitalApsides;
import it.skynow.app.astronomy.SkyPath;
import it.skynow.app.astronomy.SkyPosition;
import it.skynow.app.astronomy.Supermoon;
import it.skynow.app.astronomy.Twilights;
import it.skynow.app.ui.SignalColors;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.ForecastSeries;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletableFuture;
import org.json.JSONObject;
import it.skynow.app.weather.ForecastData;
import it.skynow.app.weather.ForecastDay;

final class SunMoonSection {
    private final Activity activity;
    private final SkyViews views;
    private final AstronomyWidgets widgets;
    private final java.util.function.Supplier<Formats> format;
    private final java.util.function.Consumer<Boolean> openTrack;
    private final ApsisDetails apsisDetails;
    private final MoonPhaseDetails phaseDetails;
    private final SunMoonDetails details;
    private final TwilightDetails twilightDetails;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final UpcomingTimesTable upcomingTimes;
    private LinearLayout page;
    private ForecastData forecast;
    private double latitude;
    private double longitude;
    private TextView sunCoordinates;
    private TextView moonCoordinates;
    private final LiveDistance sunDistance = new LiveDistance(HorizonsDistance.Body.SUN);
    private final LiveDistance moonDistance = new LiveDistance(HorizonsDistance.Body.MOON);
    private LinearLayout sunTrackHeading, moonTrackHeading;
    private SkyPath sunPath, moonPath;
    // Today's sunrise and sunset, and the lines under them that count down to the next one.
    private Instant sunriseAt, sunsetAt;
    private TextView sunriseCountdown, sunsetCountdown;
    static final int[] MOON_PHASE_NAMES = {R.string.moon_new, R.string.moon_waxing_crescent, R.string.moon_first_quarter,
            R.string.moon_waxing_gibbous, R.string.moon_full, R.string.moon_waning_gibbous,
            R.string.moon_last_quarter, R.string.moon_waning_crescent};

    SunMoonSection(Activity activity, SkyViews views, AstronomyWidgets widgets,
                   java.util.function.Supplier<Formats> format, java.util.function.Consumer<Boolean> openTrack,
                   ApsisDetails apsisDetails, MoonPhaseDetails phaseDetails, SunMoonDetails details,
                   TwilightDetails twilightDetails) {
        this.activity = activity;
        this.views = views;
        this.widgets = widgets;
        this.format = format;
        this.openTrack = openTrack;
        this.apsisDetails = apsisDetails;
        this.phaseDetails = phaseDetails;
        this.details = details;
        this.twilightDetails = twilightDetails;
        upcomingTimes = new UpcomingTimesTable(activity, views, format, main);
    }

    private Formats formats() { return format.get(); }

    void attach(LinearLayout page, JSONObject data, double latitude, double longitude) {
        this.page = page;
        this.forecast = new ForecastData(data);
        this.latitude = latitude;
        this.longitude = longitude;
        JSONObject daily = forecast.daily();
        sun(daily, 0);
        moon(daily, 0);
    }

    void detach() {
        sunCoordinates = moonCoordinates = null;
        sunDistance.detach();
        moonDistance.detach();
        sunTrackHeading = moonTrackHeading = null;
        sunPath = moonPath = null;
        sunriseCountdown = sunsetCountdown = null;
        page = null;
        forecast = null;
    }

    void refreshPosition(Instant now, boolean moon) {
        TextView reading = moon ? moonCoordinates : sunCoordinates;
        if (reading != null) setSkyCoordinates(reading, now, moon);
    }

    void tick(Instant now) {
        updateSunCountdown(now);
        refreshPosition(now, false);
        refreshPosition(now, true);
        sunDistance.refresh();
        moonDistance.refresh();
    }

    private static int length(JSONObject series) { return ForecastSeries.length(series); }
    private static String at(JSONObject series, String key, int index) { return ForecastSeries.text(series, key, index); }
    private static double value(JSONObject series, String key, int index) { return ForecastSeries.value(series, key, index); }

    /** Local solar noon for day {@code index} of an Open-Meteo daily series, formatted for display. */
    public static String solarNoon(JSONObject daily, int index, double longitude, ZoneId zone, Formats formats) {
        LocalDate date = LocalDate.parse(ForecastSeries.text(daily, "time", index));
        return Formats.formatTime(SkyPath.solarNoon(date, longitude, zone), formats.clockFormat());
    }

    /** Shows how long until today's sunrise, or until sunset once the Sun is up; nothing after sunset. */
    private void updateSunCountdown(Instant now) {
        if (sunriseCountdown == null) return;
        showCountdown(sunriseCountdown, sunriseAt != null && now.isBefore(sunriseAt) ? sunriseAt : null, now);
        boolean up = sunriseAt == null || !now.isBefore(sunriseAt);
        showCountdown(sunsetCountdown, up && sunsetAt != null && now.isBefore(sunsetAt) ? sunsetAt : null, now);
    }

    private void showCountdown(TextView view, Instant event, Instant now) {
        view.setVisibility(event == null ? View.GONE : View.VISIBLE);
        if (event == null) return;
        long minutes = Math.max(1, (java.time.Duration.between(now, event).getSeconds() + 59) / 60);
        view.setText(activity.getString(R.string.time_until, formats().durationText(minutes)));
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

    /** Fills a label and value from astronomy_value.xml. */
    private void bindValue(View cell, int name, String text, int alignment) {
        TextView label = cell.findViewById(R.id.value_label);
        label.setText(name);
        label.setGravity(alignment);
        TextView reading = cell.findViewById(R.id.value_text);
        reading.setText(text);
        reading.setGravity(alignment);
    }

    private void setSkyCoordinates(TextView reading, Instant now, boolean moon) {
        SkyPosition position = SkyPosition.at(now, latitude, longitude, moon);
        boolean above = moon ? moonVisible(now, position) : sunVisible(now, position);
        reading.setVisibility(above ? View.VISIBLE : View.GONE);
        if (above) {
            // Shown while the body is up, as seen through the atmosphere: never below the horizon.
            double elevation = Math.max(0, SkyPosition.apparentElevation(90 - position.zenith));
            reading.setText(widgets.skyCoordinatesText(position.azimuth, elevation));
        }
        LinearLayout heading = moon ? moonTrackHeading : sunTrackHeading;
        heading.getChildAt(heading.getChildCount() - 1).setVisibility(above ? View.VISIBLE : View.GONE);
        SkyPath path = moon ? moonPath : sunPath;
        path.updateNow(now, 90 - position.zenith);
    }

    boolean sunVisible(Instant now, SkyPosition position) {
        if (forecast != null) {
            JSONObject daily = forecast.daily();
            ZoneId zone = forecast.zone();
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

    boolean moonVisible(Instant now, SkyPosition position) {
        if (forecast == null) return position.zenith < 90;
        JSONObject daily = forecast.daily();
        ZoneId zone = forecast.zone();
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
                () -> openTrack.accept(false));
        ForecastDay selected = forecast.day(index);
        long seconds = selected.daylightSeconds();
        LocalTime sunrise = selected.sunrise() == null ? null : selected.sunrise().toLocalTime();
        LocalTime sunset = selected.sunset() == null ? null : selected.sunset().toLocalTime();
        boolean polar = isPolarDaylight(seconds);
        LocalDate date = selected.date();
        ZoneId zone = forecast.zone();
        Twilights twilights = new Twilights(date, zone, latitude, longitude);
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
            sunriseCountdown = tile.findViewById(R.id.sun_rise).findViewById(R.id.time_day);
            sunsetCountdown = tile.findViewById(R.id.sun_set).findViewById(R.id.time_day);
            sunriseAt = sunrise == null ? null : date.atTime(sunrise).atZone(zone).toInstant();
            sunsetAt = sunset == null ? null : date.atTime(sunset).atZone(zone).toInstant();
            updateSunCountdown(Instant.now());
        }
        sunPath = new SkyPath(activity, date, zone, Instant.now(), latitude, longitude, false, formats().clock24);
        if (!polar) sunPath.setHorizonTimes(sunriseAt, sunsetAt, formats().clockFormat().withZone(zone));
        ((FrameLayout) tile.findViewById(R.id.sun_chart)).addView(sunPath, 0, new FrameLayout.LayoutParams(-1, -1));
        ((TextView) tile.findViewById(R.id.sun_maximum)).setText(
                activity.getString(R.string.sun_max_today, solarMaximumElevation(date, zone, seconds)));
        bindValue(tile.findViewById(R.id.sun_daylight), R.string.daylight_column, daylightText(seconds), Gravity.START);
        // The end of civil twilight, as on the page that opens from here.
        LocalTime first = TwilightDetails.local(twilights.morning[1], zone), last = TwilightDetails.local(twilights.evening[1], zone);
        String dawn = first == null ? "—" : Formats.formatTime(first, formats().clockFormat());
        String dusk = last == null ? "—" : Formats.formatTime(last, formats().clockFormat());
        bindValue(tile.findViewById(R.id.sun_dawn), R.string.dawn, dawn, Gravity.START);
        bindValue(tile.findViewById(R.id.sun_noon), R.string.solar_noon,
                sunPath.solarNoonLabel(date, zone, longitude, formats().clockFormat()), Gravity.CENTER_HORIZONTAL);
        bindValue(tile.findViewById(R.id.sun_dusk), R.string.dusk, dusk, Gravity.END);
        if (polar) {
            tile.findViewById(R.id.sun_dawn).setVisibility(View.GONE);
            tile.findViewById(R.id.sun_dusk).setVisibility(View.GONE);
        }
        for (int id : new int[]{R.id.sun_daylight, R.id.sun_dawn, R.id.sun_dusk}) {
            View cell = tile.findViewById(id);
            TextView label = cell.findViewById(R.id.value_label);
            label.setContentDescription(label.getText());
            label.setText(label.getText() + " ›");
            cell.setForeground(activity.getDrawable(R.drawable.sky_list_item_ripple));
            cell.setOnClickListener(v -> twilightDetails.open(date, zone, latitude, longitude, sunrise, sunset, seconds, formats()));
        }
        sunCoordinates = tile.findViewById(R.id.sun_coordinates);
        setSkyCoordinates(sunCoordinates, Instant.now(), false);
        sunDistance.bind(tile.findViewById(R.id.sun_distance));
        tile.findViewById(R.id.sun_distance).setOnClickListener(
                v -> details.open(false, zone, latitude, longitude, formats()));
        addOrbitalApsides(tile, zone, false);
        upcomingTimes.add(page, tile, daily, index, false, Double.NaN, zone, latitude, longitude);
        page.addView(tile);
    }

    private String solarMaximumElevation(LocalDate date, ZoneId zone, long seconds) {
        return solarMaximumElevation(date, zone, seconds, latitude, longitude, formats());
    }

    /** The Sun's greatest height on {@code date}, never below 0° on a day the Sun rises. */
    static String solarMaximumElevation(LocalDate date, ZoneId zone, long seconds, double latitude, double longitude,
                                        Formats formats) {
        double maximum = SkyPosition.maximumSolarElevation(date, zone, latitude, longitude);
        if (seconds > 0) maximum = Math.max(0, maximum);
        return maximum < 0 && Math.round(maximum * 10) == 0 ? "<0°" : formats.number(maximum, "%.1f") + "°";
    }

    private void moon(JSONObject daily, int index) {
        LocalDate date = forecast.day(index).date();
        ZoneId zone = forecast.zone();
        double phase = moonPhaseForToday(daily, index, date, zone);
        LinearLayout tile = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.astronomy_moon, page, false);
        moonTrackHeading = addSkyTrackHeading(tile, R.drawable.ic_moon_astronomy, activity.getString(R.string.moon),
                () -> openTrack.accept(true));
        LocalDateTime moonrise = nextLunarEvent(daily, "moonrise", index, null);
        for (String field : new String[]{"moonrise", "moonset"}) {
            boolean rise = field.equals("moonrise");
            LocalDateTime eventTime = rise ? moonrise : nextLunarEvent(daily, field, index, moonrise);
            View cell = tile.findViewById(rise ? R.id.moon_rise : R.id.moon_set);
            bindRiseSet(cell, activity.getString(rise ? R.string.moonrise : R.string.moonset),
                    eventTime == null ? activity.getString(R.string.unavailable) : eventTime.format(formats().clockFormat()), !rise);
            if (eventTime != null) {
                LocalDate eventDate = eventTime.toLocalDate();
                UpcomingTimesTable.addLunarDateOffset(cell.findViewById(R.id.time_value),
                        eventTime.format(formats().clockFormat()), date, eventTime, formats().shortDate(false));
                TextView when = cell.findViewById(R.id.time_day);
                when.setText(eventDate.equals(date) ? activity.getString(R.string.today)
                        : eventDate.equals(date.plusDays(1)) ? activity.getString(R.string.tomorrow)
                        : eventDate.format(formats().shortDate(false)));
                when.setVisibility(View.VISIBLE);
            }
        }
        moonPath = new SkyPath(activity, date, zone, Instant.now(), latitude, longitude, true, formats().clock24);
        // The events of this day, which can be earlier than the next ones above.
        moonPath.setHorizonTimes(instant(at(daily, "moonrise", index), zone), instant(at(daily, "moonset", index), zone),
                formats().clockFormat().withZone(zone));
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
            phaseName.setText(R.string.phase_unavailable);
        }
        if (Supermoon.isShownOn(date, zone)) {
            View badge = tile.findViewById(R.id.moon_supermoon);
            badge.setBackground(views.background(SignalColors.tint(activity.getColor(R.color.signal_green)), 8));
            badge.setVisibility(View.VISIBLE);
        }
        moonCoordinates = tile.findViewById(R.id.moon_coordinates);
        setSkyCoordinates(moonCoordinates, Instant.now(), true);
        moonDistance.bind(tile.findViewById(R.id.moon_distance));
        tile.findViewById(R.id.moon_distance).setOnClickListener(
                v -> details.open(true, zone, latitude, longitude, formats()));
        bindMoonDate(tile.findViewById(R.id.moon_last_full), R.string.last_full_moon, LunarPhases.lastDate(date, zone, true), true, zone);
        bindMoonDate(tile.findViewById(R.id.moon_last_new), R.string.last_new_moon, LunarPhases.lastDate(date, zone, false), false, zone);
        bindMoonDate(tile.findViewById(R.id.moon_next_full), R.string.next_full_moon, LunarPhases.nextDate(date, zone, true), true, zone);
        bindMoonDate(tile.findViewById(R.id.moon_next_new), R.string.next_new_moon, LunarPhases.nextDate(date, zone, false), false, zone);
        if (views.stackedCards()) {
            widgets.stack(tile.findViewById(R.id.moon_last_dates), 8);
            widgets.stack(tile.findViewById(R.id.moon_next_dates), 8);
        }
        addOrbitalApsides(tile, zone, true);
        upcomingTimes.add(page, tile, daily, index, true, phase, zone, latitude, longitude);
        page.addView(tile);
    }

    private static Instant instant(String timestamp, ZoneId zone) {
        return timestamp.length() < 16 ? null : LocalDateTime.parse(timestamp).atZone(zone).toInstant();
    }

    private void bindMoonDate(View box, int title, LocalDate date, boolean full, ZoneId zone) {
        ((TextView) box.findViewById(R.id.moon_date_title)).setText(title);
        ((TextView) box.findViewById(R.id.moon_date_value)).setText(date.format(formats().shortDate(true)));
        box.setOnClickListener(v -> phaseDetails.open(date, full, zone, formats()));
    }

    /** A "distance from Earth" reading for the Sun or Moon card, kept current from NASA/JPL Horizons. */
    private final class LiveDistance {
        private final HorizonsDistance.Body body;
        private TextView value;
        private TextView trend;
        private View column;
        private long attempt;
        private boolean loading;

        LiveDistance(HorizonsDistance.Body body) {
            this.body = body;
        }

        /** Uses the distance views, showing placeholders until the ephemeris is available. */
        void bind(View reading) {
            column = reading;
            value = reading.findViewById(R.id.distance_value);
            trend = reading.findViewById(R.id.distance_trend);
            refresh();
        }

        void detach() {
            value = null;
            trend = null;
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
            show(now);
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
            column.setVisibility(View.VISIBLE);
            if (!Double.isFinite(km)) {
                value.setText("—");
                trend.setText("—");
                trend.setTextColor(activity.getColor(R.color.sky_muted));
                return;
            }
            value.setText(String.format(formats().appLocale(), "%,d km", Math.round(km)));
            // Whether the body is moving away (green, up) or coming closer (red, down).
            double change = table.kmPerHour(now);
            boolean known = Double.isFinite(change) && change != 0;
            if (!known) {
                trend.setText("—");
                trend.setTextColor(activity.getColor(R.color.sky_muted));
                return;
            }
            boolean away = change > 0;
            String speed = Math.abs(change) < 1 ? "<1" : String.format(formats().appLocale(), "%,d", Math.round(Math.abs(change)));
            trend.setText(activity.getString(away ? R.string.distance_growing_arrow : R.string.distance_shrinking_arrow)
                    + " · " + activity.getString(R.string.orbital_distance_rate, speed));
            trend.setTextColor(activity.getColor(away ? R.color.sky_distance_away : R.color.sky_distance_closer));
        }
    }

    static LocalDateTime nextLunarEvent(JSONObject daily, String field, int index, LocalDateTime after) {
        for (int day = index; day < length(daily); day++) {
            String timestamp = at(daily, field, day);
            if (timestamp.length() < 16) continue;
            LocalDateTime event = LocalDateTime.parse(timestamp);
            if (after == null || event.isAfter(after)) return event;
        }
        return null;
    }

    private void addOrbitalApsides(LinearLayout tile, ZoneId zone, boolean moon) {
        final OrbitalApsides.Event[] events;
        try {
            events = OrbitalApsides.upcoming(activity, Instant.now(), moon);
        } catch (java.io.IOException error) {
            android.util.Log.w("SkyHere", "Orbital apsides unavailable", error);
            return;
        }
        if (events[0] == null && events[1] == null) return;
        int[] titles = moon ? new int[]{R.string.next_perigee, R.string.next_apogee}
                : new int[]{R.string.next_perihelion, R.string.next_aphelion};
        boolean stacked = views.stackedCards();
        LinearLayout upcoming = stacked ? views.column() : views.row();
        upcoming.setGravity(Gravity.TOP);
        upcoming.setPadding(0, views.dp(8), 0, 0);
        DateTimeFormatter date = formats().shortDate(true);
        for (int i = 0; i < titles.length; i++) {
            View column = activity.getLayoutInflater().inflate(R.layout.astronomy_apsis, upcoming, false);
            TextView title = column.findViewById(R.id.apsis_title);
            title.setText(titles[i]);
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
                detail.setText(R.string.unavailable);
            }
            // The page compares the two points, so it needs both.
            if (events[0] != null && events[1] != null) {
                boolean near = i == 0;
                column.findViewById(R.id.apsis_arrow).setVisibility(View.VISIBLE);
                column.setForeground(activity.getDrawable(R.drawable.sky_list_item_ripple));
                column.setOnClickListener(v -> apsisDetails.open(events[0], events[1], near, moon, zone, formats()));
            }
            LinearLayout.LayoutParams size = stacked ? new LinearLayout.LayoutParams(-1, -2)
                    : new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) {
                if (stacked) size.topMargin = views.dp(8);
                else size.setMarginStart(views.dp(8));
            }
            upcoming.addView(column, size);
        }
        tile.addView(upcoming);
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

    static int moonPhaseIndex(double phase, LocalDate date, ZoneId zone) {
        for (int quarter = 0; quarter < 4; quarter++) {
            if (LunarPhases.nextDate(date, zone, quarter).equals(date)) return quarter * 2;
        }
        return 1 + 2 * Math.min(3, (int) (phase * 4));
    }

    public static long daylightSeconds(JSONObject daily, int index) {
        return ForecastDay.daylightSeconds(daily, index);
    }

    public static boolean isPolarDaylight(long seconds) {
        return seconds == 0 || seconds == 86400;
    }

    public static int polarDaylightLabel(long seconds) {
        return seconds == 0 ? R.string.polar_night : R.string.midnight_sun;
    }

    private String daylightText(long seconds) {
        if (seconds < 0) return "—";
        long minutes = seconds / 60;
        return minutes >= 60 ? activity.getString(R.string.daylight_hours_minutes, minutes / 60, minutes % 60)
                : formats().durationText(minutes);
    }
}
