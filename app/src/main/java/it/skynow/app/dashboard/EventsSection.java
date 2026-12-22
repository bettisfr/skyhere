package it.skynow.app.dashboard;

import it.skynow.app.net.Background;
import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.*;
import android.widget.ScrollView;
import it.skynow.app.R;
import it.skynow.app.astronomy.EclipseCatalog;
import it.skynow.app.astronomy.EclipseIcon;
import it.skynow.app.astronomy.TransitCatalog;
import it.skynow.app.maps.RadarActivity;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.SkyOutlook;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.json.JSONObject;

/** Eclipse and transit accordions of the Astronomy tab, including the section opened from a notification. */
final class EventsSection {
    private final Activity activity;
    private final SkyViews views;
    private final AstronomyTab.Host host;
    private final AstronomyWidgets widgets;
    /** The tab's live "visible now" badges, refreshed by {@link #refreshVisibility}. */
    private final List<AstronomyTab.VisibilityBadge> visibilityBadges;
    private final Runnable refreshVisibility;

    // The forecast the section was last attached with; data is null when only events are shown.
    private LinearLayout page;
    private ScrollView scroll;
    private JSONObject data;
    private double latitude;
    private double longitude;
    private String place;

    private String pendingAstronomyEventSection;
    private ZoneId astronomyNotificationZone;
    private boolean solarEclipsesExpanded;
    private boolean lunarEclipsesExpanded;
    private boolean transitsExpanded;

    EventsSection(Activity activity, SkyViews views, AstronomyTab.Host host, AstronomyWidgets widgets,
                  List<AstronomyTab.VisibilityBadge> visibilityBadges, Runnable refreshVisibility) {
        this.activity = activity;
        this.views = views;
        this.host = host;
        this.widgets = widgets;
        this.visibilityBadges = visibilityBadges;
        this.refreshVisibility = refreshVisibility;
    }

    private Formats formats() {
        return host.formats();
    }

    /** Sets the forecast and place that event rows refer to; call it before adding any of them. */
    void show(LinearLayout page, ScrollView scroll, JSONObject data, double latitude, double longitude, String place) {
        this.page = page;
        this.scroll = scroll;
        this.data = data;
        this.latitude = latitude;
        this.longitude = longitude;
        this.place = place;
    }

    /**
     * Adds the solar eclipse, lunar eclipse and transit cards to the end of the page.
     *
     * @param upcoming the card a conjunction, opposition or meteor shower alert scrolls to
     */
    void attach(View upcoming) {
        eclipsesAndTransits(upcoming);
    }

    void setPendingEventSection(String section) {
        pendingAstronomyEventSection = section;
    }

    boolean hasPendingEventSection() {
        return pendingAstronomyEventSection != null;
    }

    /** Whether an alert is opening an event of the upcoming list rather than an eclipse or a transit. */
    boolean hasPendingUpcomingEvent() {
        return pendingAstronomyEventSection != null
                && !List.of("SOLAR", "LUNAR", "TRANSIT").contains(pendingAstronomyEventSection);
    }

    void setNotificationZone(ZoneId zone) {
        astronomyNotificationZone = zone;
    }

    ZoneId notificationZone() {
        return astronomyNotificationZone;
    }

    private void eclipsesAndTransits(View upcoming) {
        double lat = latitude;
        double lon = longitude;
        ZoneId zone = astronomyEventZone();
        boolean openFromNotification = pendingAstronomyEventSection != null;
        boolean openTransits = "TRANSIT".equals(pendingAstronomyEventSection);
        boolean openLunar = "LUNAR".equals(pendingAstronomyEventSection);
        solarEclipsesExpanded |= "SOLAR".equals(pendingAstronomyEventSection);
        lunarEclipsesExpanded |= openLunar;
        transitsExpanded |= openTransits;
        LinearLayout solarEclipses = widgets.astronomyAccordion(R.string.solar_eclipses, solarEclipsesExpanded,
                expanded -> solarEclipsesExpanded = expanded,
                content -> new EclipseList(content, false, lat, lon, zone).showNext());
        LinearLayout lunarEclipses = widgets.astronomyAccordion(R.string.lunar_eclipses, lunarEclipsesExpanded,
                expanded -> lunarEclipsesExpanded = expanded,
                content -> new EclipseList(content, true, lat, lon, zone).showNext());
        views.addSpaced(page, solarEclipses, 9);
        views.addSpaced(page, lunarEclipses, 9);
        LinearLayout transitsCard = widgets.astronomyAccordion(R.string.planetary_transits, transitsExpanded,
                expanded -> transitsExpanded = expanded, content -> {
            List<TransitCatalog.Event> transits = TransitCatalog.upcoming(lat, lon, Instant.now());
            if (transits.isEmpty()) content.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(R.string.no_transits)));
            else appendTransits(content, transits, zone, 0);
        });
        views.addSpaced(page, transitsCard, 9);
        if (openFromNotification) {
            View section = openTransits ? transitsCard : openLunar ? lunarEclipses
                    : "SOLAR".equals(pendingAstronomyEventSection) ? solarEclipses : upcoming;
            ScrollView target = scroll;
            LinearLayout eventPage = page;
            Runnable reveal = () -> {
                if (pendingAstronomyEventSection == null || !section.isAttachedToWindow()) return;
                android.graphics.Rect bounds = new android.graphics.Rect();
                section.getDrawingRect(bounds);
                eventPage.offsetDescendantRectToMyCoords(section, bounds);
                target.scrollTo(0, bounds.top);
            };
            section.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                    target.post(reveal));
            target.post(reveal);
        }
    }

    private void appendTransits(LinearLayout list, List<TransitCatalog.Event> items, ZoneId zone, int start) {
        int end = Math.min(items.size(), start + AstronomyTab.ASTRONOMY_PAGE_SIZE);
        for (int i = start; i < end; i++) addTransit(list, items.get(i), zone);
        refreshVisibility.run();
        if (end >= items.size()) return;
        Button more = views.moreButton();
        more.setContentDescription(activity.getString(R.string.more_transits));
        more.setOnClickListener(v -> {
            list.removeView(more);
            appendTransits(list, items, zone, end);
        });
        list.addView(more);
    }

    private final class EclipseList {
        private final LinearLayout events;
        private final LinearLayout footer;
        private final List<EclipseCatalog.Event> items = new ArrayList<>();
        private final boolean lunar;
        private final double latitude;
        private final double longitude;
        private final ZoneId zone;
        private int year;
        private int shown;
        private int goal;

        EclipseList(LinearLayout parent, boolean lunar, double latitude, double longitude, ZoneId zone) {
            this.lunar = lunar;
            this.latitude = latitude;
            this.longitude = longitude;
            this.zone = zone;
            year = Instant.now().atZone(zone).getYear();
            events = views.column();
            footer = views.column();
            parent.addView(events);
            parent.addView(footer);
        }

        void showNext() {
            goal = shown + AstronomyTab.ASTRONOMY_PAGE_SIZE;
            fill(2);
        }

        private void fill(int requestsLeft) {
            footer.removeAllViews();
            int available = Math.min(goal, items.size());
            while (shown < available) addEclipse(events, items.get(shown++), zone);
            refreshVisibility.run();
            int catalogLastYear = lunar ? EclipseCatalog.LAST_OFFLINE_LUNAR_YEAR : EclipseCatalog.LAST_OFFLINE_SOLAR_YEAR;
            boolean hasMoreYears = year <= catalogLastYear;
            if (shown < goal && requestsLeft > 0 && hasMoreYears) {
                fetch(requestsLeft);
                return;
            }
            if (shown == 0) {
                int lastYear = Math.min(year - 1, catalogLastYear);
                footer.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(R.string.no_eclipses_until, lastYear)));
            }
            if (!hasMoreYears && shown >= items.size()) return;
            Button more = views.moreButton();
            more.setOnClickListener(v -> showNext());
            more.setContentDescription(lunar ? activity.getString(R.string.more_lunar_eclipses) : activity.getString(R.string.more_solar_eclipses));
            footer.addView(more);
        }

        private void fetch(int requestsLeft) {
            footer.addView(views.loadingStatus(activity.getString(R.string.loading_eclipses)));
            int startYear = year;
            CompletableFuture.supplyAsync(() -> {
                try {
                    return EclipseCatalog.upcoming(activity.getApplicationContext(), lunar, startYear, latitude, longitude, Instant.now());
                } catch (Exception error) {
                    android.util.Log.w("SkyHere", "Eclipse catalog unavailable: " + error, error);
                    return null;
                }
            }, Background.IO).thenAccept(results -> activity.runOnUiThread(() -> {
                if (activity.isDestroyed() || !footer.isAttachedToWindow()) return;
                if (results == null) {
                    footer.removeAllViews();
                    footer.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(R.string.eclipse_data_unavailable)));
                    footer.addView(views.button(activity.getString(R.string.retry), () -> fill(requestsLeft)));
                    return;
                }
                year += EclipseCatalog.yearsPerRequest(lunar);
                items.addAll(results);
                fill(requestsLeft - 1);
            }));
        }
    }

    /** An eclipse or transit entry from astronomy_event.xml, with its drawing and a "Now" badge while visible. */
    View eventEntry(LinearLayout parent, View icon, String title, String date, Instant start, Instant end) {
        View entry = activity.getLayoutInflater().inflate(R.layout.astronomy_event, parent, false);
        ((android.widget.FrameLayout) entry.findViewById(R.id.event_icon)).addView(icon);
        ((TextView) entry.findViewById(R.id.event_title)).setText(title);
        ((TextView) entry.findViewById(R.id.event_date)).setText(date);
        LinearLayout heading = entry.findViewById(R.id.event_heading);
        View arrow = entry.findViewById(R.id.event_arrow);
        TextView live = widgets.nowActionBadge(entry::performClick);
        live.setVisibility(View.GONE);
        LinearLayout.LayoutParams liveSize = new LinearLayout.LayoutParams(-2, -2);
        liveSize.setMarginStart(views.dp(6));
        heading.addView(live, heading.indexOfChild(arrow), liveSize);
        visibilityBadges.add(new AstronomyTab.VisibilityBadge(start.getEpochSecond(), end.getEpochSecond(), live, arrow));
        return entry;
    }

    private static void showLine(View entry, int id, String text) {
        TextView line = entry.findViewById(id);
        line.setText(text);
        line.setVisibility(View.VISIBLE);
    }

    private void addEclipse(LinearLayout parent, EclipseCatalog.Event event, ZoneId zone) {
        addEclipse(parent, event, zone, Runnable::run);
    }

    /** Adds an eclipse row; {@code open} is called when it is tapped, with the action that opens its map. */
    void addEclipse(LinearLayout parent, EclipseCatalog.Event event, ZoneId zone, Consumer<Runnable> open) {
        String eventUrl = event.detailsUrl(latitude, longitude);
        ArrayList<String> localDetails = new ArrayList<>();
        ZonedDateTime start = event.start.atZone(zone);
        ZonedDateTime end = event.end.atZone(zone);
        String type = EclipseCatalog.label(activity, event);
        String when = start.format(formats().shortDate(true));
        View entry = eventEntry(parent, new EclipseIcon(activity, event), type, when, event.start, event.end);
        if (event.isTotal()) {
            TextView title = entry.findViewById(R.id.event_title);
            title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        }
        localDetails.add(type + " · " + when);
        String range = start.format(formats().clockFormat()) + " – " + end.format(formats().clockFormat());
        if (!start.toLocalDate().equals(end.toLocalDate())) range += activity.getString(R.string.next_day_suffix);
        String visible = activity.getString(R.string.visible_range, range);
        showLine(entry, R.id.event_visible, visible);
        localDetails.add(visible);
        Duration duration = Duration.between(event.start, event.end);
        long minutes = Math.max(1, Math.round(duration.getSeconds() / 60.0));
        String durationText = formats().durationText(minutes);
        String durationLabel = activity.getString(event.horizonLimited ? R.string.estimated_duration : R.string.duration_value, durationText);
        durationLabel += " · " + activity.getString(event.estimatedPeak ? R.string.best_visible : R.string.peak_time,
                event.maximum.atZone(zone).format(formats().clockFormat()));
        showLine(entry, R.id.event_duration, durationLabel);
        localDetails.add(durationLabel);
        String centralDuration = EclipseCatalog.centralPhaseDuration(activity, event);
        if (centralDuration != null) {
            showLine(entry, R.id.event_central, centralDuration);
            localDetails.add(centralDuration);
        }
        if (Double.isFinite(event.obscuration)) {
            int disk = event.lunar ? (event.penumbral ? R.string.moon_penumbra : R.string.moon_shadow) : R.string.sun_covered;
            String coverageText = activity.getString(disk, event.formattedObscuration(formats().appLocale()));
            if (event.estimatedPeak) coverageText = activity.getString(R.string.approximate_value, coverageText);
            showLine(entry, R.id.event_coverage, coverageText);
            localDetails.add(coverageText);
        }
        // A penumbral eclipse only dims the Moon slightly, even in a clear sky.
        widgets.showOutlook(entry, data, event.maximum, event.penumbral ? SkyOutlook.Level.FAIR : SkyOutlook.Level.GREAT);
        entry.setOnClickListener(v -> open.accept(() -> openEclipseMap(event, eventUrl, localDetails)));
        parent.addView(entry);
    }

    private void openEclipseMap(EclipseCatalog.Event event, String url, ArrayList<String> localDetails) {
        try {
            activity.startActivity(visibilityMapIntent(event.catalogDate(), url, localDetails)
                    .putExtra("visibilityKind", event.lunar ? "lunar" : "solar")
                    .putExtra("visibilitySamples", event.lunarVisibilitySamples().toString()));
        } catch (org.json.JSONException error) {
            widgets.openAstronomyPage(url);
        }
    }

    private android.content.Intent visibilityMapIntent(LocalDate date, String url, ArrayList<String> localDetails) {
        return new android.content.Intent(activity, RadarActivity.class)
                .putExtra("layer", RadarActivity.Layer.ECLIPSE.name())
                .putExtra("place", place).putExtra("lat", latitude).putExtra("lon", longitude)
                .putExtra("timeZone", astronomyEventZone().getId())
                .putExtra("clock24", formats().clock24)
                .putExtra("eventDate", date.toString()).putExtra("detailsUrl", url)
                .putStringArrayListExtra("localDetails", localDetails);
    }

    private void addTransit(LinearLayout parent, TransitCatalog.Event event, ZoneId zone) {
        addTransit(parent, event, zone, Runnable::run);
    }

    /** Adds a transit row; {@code open} is called when it is tapped, with the action that opens its map. */
    void addTransit(LinearLayout parent, TransitCatalog.Event event, ZoneId zone, Consumer<Runnable> open) {
        String eventUrl = event.detailsUrl(latitude, longitude);
        String transitName = activity.getString(R.string.transit_of,
                activity.getString(event.transit.planet.equals("Mercury") ? R.string.mercury : R.string.venus));
        TransitCatalog.DiskPosition position = event.transit.diskPosition(event.visibleStart, event.visibleEnd);

        View icon = new View(activity) {
            private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas) {
                float x = getWidth() / 2f;
                float y = getHeight() / 2f;
                // No halo around the disk: the planet at the limb must read as on the Sun, not beside it.
                float radius = Math.min(x, y) * .9f;
                paint.setColor(getContext().getColor(R.color.solar_event_disk));
                canvas.drawCircle(x, y, radius, paint);
                // Keep the whole planet on the disk when the shown moment is at the limb.
                float planet = radius * (event.transit.planet.equals("Mercury") ? .10f : .18f);
                float offset = radius * (float) Math.hypot(position.x, position.y);
                float scale = offset > radius - planet ? (radius - planet) / offset : 1;
                paint.setColor(getContext().getColor(R.color.solar_event_shadow));
                canvas.drawCircle(x + radius * (float) position.x * scale, y + radius * (float) position.y * scale,
                        planet, paint);
            }
        };
        String when = event.visibleStart.atZone(zone).format(formats().shortDate(true));
        View entry = eventEntry(parent, icon, transitName, when, event.visibleStart, event.visibleEnd);
        ZonedDateTime start = event.visibleStart.atZone(zone);
        ZonedDateTime end = event.visibleEnd.atZone(zone);
        String range = start.format(formats().clockFormat()) + " – " + end.format(formats().clockFormat());
        if (!start.toLocalDate().equals(end.toLocalDate())) range += activity.getString(R.string.next_day_suffix);
        String visible = activity.getString(R.string.estimated_visible_range, range);
        showLine(entry, R.id.event_visible, visible);
        long minutes = Math.max(1, Math.round(Duration.between(event.visibleStart, event.visibleEnd).getSeconds() / 60.0));
        String details = activity.getString(R.string.estimated_duration, formats().durationText(minutes));
        showLine(entry, R.id.event_duration, details);
        ArrayList<String> localDetails = new ArrayList<>();
        localDetails.add(transitName + " · " + when);
        localDetails.add(visible);
        localDetails.add(details);
        widgets.showOutlook(entry, data, event.bestVisible(), SkyOutlook.Level.GREAT);
        entry.setOnClickListener(v -> open.accept(() -> {
            try {
                activity.startActivity(visibilityMapIntent(event.catalogDate(), eventUrl, localDetails)
                        .putExtra("visibilityKind", "transit").putExtra("transitName", transitName)
                        .putExtra("catalogUrl", event.catalogUrl())
                        .putExtra("visibilitySamples", event.visibilitySamples().toString()));
            } catch (org.json.JSONException error) {
                widgets.openAstronomyPage(eventUrl);
            }
        }));
        parent.addView(entry);
    }

    ZoneId astronomyEventZone() {
        if (data != null) return ZoneId.of(data.optString("timezone", "UTC"));
        return astronomyNotificationZone == null ? ZoneId.systemDefault() : astronomyNotificationZone;
    }
}
