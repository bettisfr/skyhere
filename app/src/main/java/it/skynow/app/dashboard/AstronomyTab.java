package it.skynow.app.dashboard;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.*;
import android.widget.ScrollView;
import it.skynow.app.R;
import it.skynow.app.astronomy.IssPasses;
import it.skynow.app.astronomy.LunarPhases;
import it.skynow.app.astronomy.Planets;
import it.skynow.app.astronomy.SeasonCalendar;
import it.skynow.app.astronomy.SkyPosition;
import it.skynow.app.astronomy.SkyToday;
import it.skynow.app.astronomy.SkyTrack;
import it.skynow.app.astronomy.SkyTrajectory;
import it.skynow.app.maps.RadarActivity;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.ForecastSeries;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/**
 * The two astronomy tabs of the dashboard. Sky: Sun, Moon, planets, aurora and seasons. Events: upcoming events,
 * ISS passes, eclipses and transits.
 */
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
    private final UpcomingEventsSection upcoming;
    private final SkyTrackDialog skyTrack;
    private final SeasonDetails seasonDetails;
    private final EarthDetails earthDetails;
    private final TonightSection tonight;
    /** The night's page has its own dialog: the page of a single object opens over it. */
    private final SkyTrackDialog tonightPage;
    private final SunMoonSection sunMoon;
    private final PlanetsSection planets;
    private final IssSection iss;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean resumed;

    // The forecast the tab was last attached with; data is null when only events are shown.
    private LinearLayout page;
    private JSONObject data;
    private double latitude;
    private double longitude;
    private String place;

    private final List<VisibilityBadge> visibilityBadges = new ArrayList<>();
    private final Runnable updateAstronomyVisibility = this::refreshAstronomyVisibility;
    static final int ASTRONOMY_PAGE_SIZE = 4;


    public AstronomyTab(Activity activity, SkyViews views, Host host) {
        this.activity = activity;
        this.views = views;
        this.host = host;
        widgets = new AstronomyWidgets(activity, views, this::formats);
        skyTrack = new SkyTrackDialog(activity, views, host, widgets, this::refreshAstronomyVisibility);
        auroraSection = new AuroraSection(activity, views, host, widgets,
                new AuroraDetails(activity, views, widgets, skyTrack));
        earthDetails = new EarthDetails(activity, views, widgets, skyTrack);
        seasonDetails = new SeasonDetails(activity, views, skyTrack);
        events = new EventsSection(activity, views, host, widgets, visibilityBadges, this::refreshAstronomyVisibility);
        upcoming = new UpcomingEventsSection(activity, views, widgets, this::formats, events, skyTrack,
                this::refreshAstronomyVisibility);
        tonightPage = new SkyTrackDialog(activity, views, host, widgets, () -> {});
        tonight = new TonightSection(activity, views, widgets, this::formats, tonightPage, new TonightDetails.Open() {
            @Override public void sun() { showDailySkyTrack(activity.getString(R.string.sun), false, null, null); }
            @Override public void moon() { showDailySkyTrack(activity.getString(R.string.moon), true, null, null); }
            @Override public void planet(String name, Planets.Body body) { showDailySkyTrack(name, false, body, null); }
            @Override public void pass(IssPasses.Pass pass) { iss.showIssPass(pass, latitude, longitude, place, data); }
        });
        sunMoon = new SunMoonSection(activity, views, widgets, this::formats, moon ->
                showDailySkyTrack(activity.getString(moon ? R.string.moon : R.string.sun), moon, null, null),
                new ApsisDetails(activity, skyTrack), new MoonPhaseDetails(activity, skyTrack),
                new SunMoonDetails(activity, views, widgets, skyTrack),
                new TwilightDetails(activity, views, widgets, skyTrack));
        planets = new PlanetsSection(activity, views, widgets, this::formats,
                (name, body, windows) -> showDailySkyTrack(name, false, body, windows));
        iss = new IssSection(activity, views, widgets, skyTrack, this::formats,
                visibilityBadges, this::refreshAstronomyVisibility);
    }

    private Formats formats() {
        return host.formats();
    }

    private static int length(JSONObject series) { return ForecastSeries.length(series); }
    private static String at(JSONObject series, String key, int index) { return ForecastSeries.text(series, key, index); }

    /** Builds the Sky tab at the end of {@code page} for the given forecast. */
    public void attachSky(LinearLayout page, JSONObject data, double latitude, double longitude, String place) {
        show(page, data, latitude, longitude, place);
        sunMoon.attach(page, data, latitude, longitude);
        tonight.attach(page, data, latitude, longitude, place);
        planets.attach(page, ZoneId.of(data.optString("timezone", "UTC")), latitude, longitude);
        auroraSection.attach(page, data, latitude, longitude, place);
        astronomicalSeasons();
    }

    /** Works out in the background what the Sky tab needs, so that it opens at once. */
    public static void prepareSky(JSONObject data, double latitude, double longitude) {
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        it.skynow.app.net.Background.IO.execute(() -> SkyToday.at(Instant.now(), zone, latitude, longitude));
    }

    /** Builds the Events tab at the end of {@code page} for the given forecast. */
    public void attachEvents(LinearLayout page, ScrollView scroll, JSONObject data, double latitude, double longitude,
                             String place) {
        show(page, data, latitude, longitude, place);
        events.show(page, scroll, data, latitude, longitude, place);
        View upcomingCard = upcoming.attach(page, events.astronomyEventZone(), latitude, longitude, data,
                events.hasPendingUpcomingEvent());
        iss.attach(page, latitude, longitude, place, data);
        events.attach(upcomingCard);
    }

    /** Shows only the events, for a notification opened before the forecast has loaded. */
    public void attachEvents(LinearLayout page, ScrollView scroll, double latitude, double longitude, String place) {
        show(page, null, latitude, longitude, place);
        events.show(page, scroll, data, latitude, longitude, place);
        events.attach(upcoming.attach(page, events.astronomyEventZone(), latitude, longitude, data,
                events.hasPendingUpcomingEvent()));
    }

    private void show(LinearLayout page, JSONObject data, double latitude, double longitude,
                      String place) {
        this.page = page;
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
        sunMoon.detach();
        planets.detach();
        tonight.detach();
    }

    public void onResume() {
        resumed = true;
        refreshAstronomyVisibility();
        skyTrack.onResume();
        tonightPage.onResume();
    }

    public void onPause() {
        resumed = false;
        main.removeCallbacks(updateAstronomyVisibility);
        skyTrack.onPause();
        tonightPage.onPause();
    }

    /** Minute update of live positions and the aurora outlook. */
    public void tick(Instant now) {
        sunMoon.tick(now);
        planets.tick(now);
        tonight.tick(now);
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
        tonightPage.setMagneticDeclination(degrees);
    }

    /** Time zone for event times while no forecast is loaded. */
    public void setNotificationZone(ZoneId zone) {
        events.setNotificationZone(zone);
    }

    public ZoneId notificationZone() {
        return events.notificationZone();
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

    public void showIssPass(IssPasses.Pass pass, ZoneId zone, String period, String url) {
        iss.showIssPass(pass, zone, period, url);
    }

    public String issPassUrl(IssPasses.Pass pass, ZoneId zone, double lat, double lon, double altitude, String place) {
        return iss.issPassUrl(pass, zone, lat, lon, altitude, place);
    }

    private void showDailySkyTrack(String name, boolean moon, Planets.Body planet, CharSequence observingWindows) {
        ZoneId zone = ZoneId.of(data.optString("timezone", "UTC"));
        Instant now = Instant.now();
        SkyPosition sun = SkyPosition.at(now, latitude, longitude, false);
        SkyPosition body = moon ? SkyPosition.at(now, latitude, longitude, true) : sun;
        if (planet == null && !(moon ? sunMoon.moonVisible(now, body) : sunMoon.sunVisible(now, sun))) {
            sunMoon.refreshPosition(now, moon);
            return;
        }
        double magnitude;
        if (planet != null) {
            Planets.Reading reading = Planets.at(planet, now, latitude, longitude);
            magnitude = reading.elevation > 0 && !sun.up() ? reading.magnitude : Double.NaN;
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
            LocalDateTime set = SunMoonSection.nextLunarEvent(daily, "moonset", 0, local);
            track = SkyTrajectory.lunarPass(now, zone, latitude, longitude, rise,
                    set == null ? null : set.atZone(zone).toInstant());
        } else if (planet == null) {
            // The same times as the card; none where the Sun stays up or down all day.
            Instant[] times = sunTimes(data.optJSONObject("daily"), now.atZone(zone).toLocalDate(), zone);
            track = SkyTrajectory.sunToday(now, zone, latitude, longitude, times[0], times[1]);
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
        skyTrack.showSkyTrack(planet != null ? name : activity.getString(R.string.daily_sky_track, name), period, magnitude,
                widgets.magnitudeColor(magnitude), panel -> {
            skyTrack.trackCelestial(second -> {
                if (second > trackEnd) return null;
                if (planet != null) return SkyTrajectory.positionAt(second, lat, lon, false, planet);
                Instant instant = Instant.ofEpochSecond(second);
                SkyPosition position = SkyPosition.at(instant, lat, lon, moon);
                return (moon ? sunMoon.moonVisible(instant, position) : sunMoon.sunVisible(instant, position))
                        ? new SkyTrajectory.Point(second, position.azimuth, Math.max(0, position.apparentElevation()))
                        : null;
            });
            if (observingWindows != null) {
                views.addSpaced(panel, views.styled(R.style.SkyText_Caption_Accent, observingWindows.toString()), 6);
            }
            skyTrack.addSkyTrack(panel, track.points, track.rise, track.peak, track.set, track.now, null,
                    planet != null ? planet.name() : moon ? "Moon" : "Sun");
            if (track.peak == null) {
                int message = nightOnly ? R.string.sky_track_no_night_path : R.string.sky_track_no_path;
                panel.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(message)));
            }
            skyTrack.addSkyTrackPoint(panel, nightOnly ? R.string.iss_track_start : R.string.sky_track_rise,
                    track.rise, activity.getColor(SkyTrack.START_COLOR_RES), zone, date);
            skyTrack.addSkyTrackPoint(panel, R.string.iss_track_peak, track.peak, activity.getColor(SkyTrack.MAX_COLOR_RES), zone, date);
            skyTrack.addSkyTrackPoint(panel, nightOnly ? R.string.iss_track_end : R.string.sky_track_set,
                    track.set, activity.getColor(SkyTrack.END_COLOR_RES), zone, date);
            if (planet != null) {
                new PlanetDetails(activity, views, widgets, skyTrack).addTo(panel, planet, now, zone, lat, lon, formats());
            }
        });
        refreshAstronomyVisibility();
    }

    /** The forecast's sunrise and sunset of a day; both null when it has none or the Sun does not cross the horizon. */
    private static Instant[] sunTimes(JSONObject daily, LocalDate date, ZoneId zone) {
        for (int i = 0; i < length(daily); i++) {
            if (!date.toString().equals(at(daily, "time", i))) continue;
            String rise = at(daily, "sunrise", i), set = at(daily, "sunset", i);
            if (rise.length() < 16 || set.length() < 16) break;
            Instant sunrise = LocalDateTime.parse(rise).atZone(zone).toInstant();
            Instant sunset = LocalDateTime.parse(set).atZone(zone).toInstant();
            long seconds = sunset.getEpochSecond() - sunrise.getEpochSecond();
            if (seconds > 0 && seconds < 86_400) return new Instant[]{sunrise, sunset};
            break;
        }
        return new Instant[2];
    }

    /**
     * The length of the day of an equinox or solstice: the forecast's own sunrise and sunset when the day is
     * in it, so it matches the Sun card and its table, otherwise the app's estimate.
     */
    private long seasonDaylight(java.time.LocalDate date, java.time.ZoneId zone) {
        org.json.JSONObject daily = data == null ? null : data.optJSONObject("daily");
        if (daily != null) {
            for (int i = 0; i < it.skynow.app.weather.ForecastSeries.length(daily); i++) {
                if (!date.toString().equals(it.skynow.app.weather.ForecastSeries.text(daily, "time", i))) continue;
                long forecast = SunMoonSection.daylightSeconds(daily, i);
                if (forecast >= 0) return forecast;
                break;
            }
        }
        return SkyPosition.daylightSeconds(date, zone, latitude);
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
        for (Instant event : SeasonCalendar.events(activity)) {
            if (content.getChildCount() >= 4) break;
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
            ((TextView) item.findViewById(R.id.season_date)).setText(date.format(local));
            ((TextView) item.findViewById(R.id.season_time)).setText(time.format(local));
            long daylight = seasonDaylight(eventDate, zone);
            ((TextView) item.findViewById(R.id.season_day)).setText(
                    activity.getString(R.string.season_day, formats().durationClock(daylight)));
            ((TextView) item.findViewById(R.id.season_night)).setText(
                    activity.getString(R.string.season_night, formats().durationClock(86_400 - daylight)));
            if (views.stackedCards()) {
                widgets.stack((LinearLayout) item, 4);
                ((LinearLayout) item.findViewById(R.id.season_lengths)).setGravity(android.view.Gravity.START);
                item.findViewById(R.id.season_arrow).setVisibility(View.GONE);
            }
            item.setOnClickListener(v -> seasonDetails.open(activity.getString(title), event, zone, latitude, longitude,
                    place, daylight, formats()));
            content.addView(item);
        }
        if (content.getChildCount() == 0) content.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(R.string.unavailable)));
        View location = seasons.findViewById(R.id.seasons_place);
        ((TextView) location.findViewById(R.id.value_label)).setText(place);
        ((TextView) location.findViewById(R.id.value_text)).setText(activity.getString(R.string.season_coordinates,
                formats().number(latitude, "%.4f"), formats().number(longitude, "%.4f")));
        bindFact(seasons.findViewById(R.id.seasons_rotation), R.string.earth_rotation,
                formats().number(SkyPosition.rotationSpeedKmh(latitude), "%,.0f") + " km/h",
                activity.getString(R.string.earth_rotation_eastward));
        // With the year's range, so the value can be read: the declination swings between ± the axial tilt.
        double tilt = SkyPosition.obliquityDegrees(Instant.now());
        bindFact(seasons.findViewById(R.id.seasons_declination), R.string.solar_declination,
                formats().number(SkyPosition.solarDeclinationDegrees(Instant.now()), "%.2f") + "°",
                activity.getString(R.string.solar_declination_range,
                        formats().number(-tilt, "%.2f"), formats().number(tilt, "%+.2f")));
        widgets.opens(seasons.findViewById(R.id.seasons_rotation),
                () -> earthDetails.openRotation(latitude, longitude, place, formats()));
        widgets.opens(seasons.findViewById(R.id.seasons_declination),
                () -> earthDetails.openDeclination(latitude, longitude, place, formats()));
        if (views.stackedCards()) widgets.stack(seasons.findViewById(R.id.seasons_facts), 8);
        page.addView(seasons);
        refreshAstronomyVisibility();
    }

    /** Fills a box from astronomy_apsis.xml with something other than an apsis. */
    private void bindFact(View box, int title, String reading, String detail) {
        ((TextView) box.findViewById(R.id.apsis_title)).setText(title);
        ((TextView) box.findViewById(R.id.apsis_date)).setText(reading);
        ((TextView) box.findViewById(R.id.apsis_detail)).setText(detail);
    }
}
