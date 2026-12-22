package it.skynow.app.dashboard;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.astronomy.EclipseCatalog;
import it.skynow.app.astronomy.MoonPhaseView;
import it.skynow.app.astronomy.PlanetIcon;
import it.skynow.app.astronomy.Planets;
import it.skynow.app.astronomy.SkyEventPath;
import it.skynow.app.astronomy.SkyEventText;
import it.skynow.app.astronomy.SkyEvents;
import it.skynow.app.astronomy.TransitCatalog;
import it.skynow.app.net.Background;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.SkyOutlook;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.json.JSONObject;

/** The card listing what can be seen in the next twelve months: sky events, eclipses and transits by date. */
final class UpcomingEventsSection {
    private static final int PAGE_SIZE = 5;

    /** An entry of the list: when it is best seen, and how to add its row. */
    private record Item(Instant when, Consumer<LinearLayout> add) {}

    private final Activity activity;
    private final SkyViews views;
    private final AstronomyWidgets widgets;
    private final Supplier<Formats> format;
    private final EventsSection eclipses;
    private final SkyTrackDialog skyTrack;
    private final Runnable refreshVisibility;
    private boolean expanded = true;
    private JSONObject data;

    UpcomingEventsSection(Activity activity, SkyViews views, AstronomyWidgets widgets, Supplier<Formats> format,
                          EventsSection eclipses, SkyTrackDialog skyTrack, Runnable refreshVisibility) {
        this.activity = activity;
        this.views = views;
        this.widgets = widgets;
        this.format = format;
        this.eclipses = eclipses;
        this.skyTrack = skyTrack;
        this.refreshVisibility = refreshVisibility;
    }

    /**
     * Adds the card to {@code page}; its list is calculated when it is open.
     *
     * @param data the forecast, or null while it has not loaded
     * @param open whether to open it even if the user closed it, for an alert about one of its events
     */
    View attach(LinearLayout page, ZoneId zone, double latitude, double longitude, JSONObject data,
                boolean open) {
        this.data = data;
        expanded |= open;
        LinearLayout card = widgets.astronomyAccordion(R.string.upcoming_events, expanded, value -> expanded = value,
                content -> {
                    activity.getLayoutInflater().inflate(R.layout.astronomy_upcoming, content, true);
                    load(content.findViewById(R.id.upcoming_list), zone, latitude, longitude);
                });
        views.addSpaced(page, card, 9);
        return card;
    }

    private void load(LinearLayout list, ZoneId zone, double latitude, double longitude) {
        list.removeAllViews();
        list.addView(views.loadingStatus(activity.getString(R.string.upcoming_events_loading)));
        CompletableFuture.supplyAsync(() -> {
            try {
                return items(zone, latitude, longitude, Instant.now());
            } catch (Exception error) {
                android.util.Log.w("SkyHere", "Upcoming events unavailable", error);
                return null;
            }
        }, Background.IO).thenAccept(items -> activity.runOnUiThread(() -> {
            if (activity.isDestroyed() || !list.isAttachedToWindow()) return;
            list.removeAllViews();
            if (items == null) {
                list.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(R.string.upcoming_events_unavailable)));
                list.addView(views.button(activity.getString(R.string.retry), () -> load(list, zone, latitude, longitude)));
            } else if (items.isEmpty()) {
                list.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(R.string.upcoming_events_none)));
            } else {
                append(list, items, 0);
            }
        }));
    }

    private void append(LinearLayout list, List<Item> items, int start) {
        int end = Math.min(items.size(), start + PAGE_SIZE);
        for (Item item : items.subList(start, end)) item.add.accept(list);
        refreshVisibility.run();
        if (end >= items.size()) return;
        Button more = views.moreButton();
        more.setContentDescription(activity.getString(R.string.more_upcoming_events));
        more.setOnClickListener(v -> {
            list.removeView(more);
            append(list, items, end);
        });
        list.addView(more);
    }

    private List<Item> items(ZoneId zone, double latitude, double longitude, Instant now) throws Exception {
        Instant limit = now.plus(Duration.ofDays(SkyEvents.DAYS));
        int year = now.atZone(zone).getYear();
        List<Item> items = new ArrayList<>();
        for (SkyEvents.Event event : SkyEvents.upcoming(latitude, longitude, now)) {
            if (event.best().isBefore(limit)) items.add(new Item(event.best(), list -> addEvent(list, event, zone, latitude, longitude)));
        }
        for (boolean lunar : new boolean[]{false, true}) {
            for (EclipseCatalog.Event event : EclipseCatalog.upcoming(activity.getApplicationContext(), lunar, year,
                    latitude, longitude, now)) {
                if (!event.start.isBefore(limit)) continue;
                items.add(new Item(event.start, list -> eclipses.addEclipse(list, event, zone, map ->
                        openTrack(EclipseCatalog.label(activity, event), SkyEventPath.of(event.lunar, event.start,
                                event.maximum, event.end, latitude, longitude), zone, Double.NaN, null, null,
                                event.lunar ? null : activity.getString(R.string.event_sun_safety), map))));
            }
        }
        for (TransitCatalog.Event event : TransitCatalog.upcoming(latitude, longitude, now)) {
            if (event.visibleStart.isBefore(limit)) {
                items.add(new Item(event.visibleStart, list -> eclipses.addTransit(list, event, zone, map ->
                        openTrack(activity.getString(R.string.transit_of, SkyEventText.body(activity, event.transit.planet)),
                                SkyEventPath.of(false, event.visibleStart, event.bestVisible(), event.visibleEnd,
                                        latitude, longitude), zone, Double.NaN, null, null,
                                activity.getString(R.string.event_sun_safety), map))));
            }
        }
        items.sort(Comparator.comparing(Item::when));
        return items;
    }

    private void addEvent(LinearLayout list, SkyEvents.Event event, ZoneId zone, double latitude, double longitude) {
        FrameLayout icon = new FrameLayout(activity);
        addIcon(icon, event, latitude < 0);
        String title = SkyEventText.title(activity, event.kind(), event.subject());
        View entry = eclipses.eventEntry(list, icon, title, event.best().atZone(zone).format(format.get().shortDate(true)),
                event.start(), event.end());
        String bestView = activity.getString(R.string.event_best_view,
                event.best().atZone(zone).format(format.get().clockFormat()), widgets.compassDirection(event.azimuth()),
                Math.round(event.altitude()));
        setText(entry, R.id.event_visible, bestView);
        setText(entry, R.id.event_duration, details(event, zone));
        TextView rating = entry.findViewById(R.id.event_coverage);
        // With a forecast, the outlook already includes this rating.
        boolean forecast = widgets.showOutlook(entry, data, event.best(), switch (event.rating()) {
            case GOOD -> SkyOutlook.Level.GREAT;
            case FAIR -> SkyOutlook.Level.GOOD;
            case POOR -> SkyOutlook.Level.FAIR;
        });
        rating.setVisibility(forecast ? View.GONE : View.VISIBLE);
        rating.setText(switch (event.rating()) {
            case GOOD -> R.string.event_view_good;
            case FAIR -> R.string.event_view_fair;
            case POOR -> R.string.event_view_poor;
        });
        double magnitude = event.kind() == SkyEvents.Kind.OPPOSITION ? event.value() : Double.NaN;
        String[] bodies = event.kind() == SkyEvents.Kind.SHOWER
                ? new String[]{activity.getString(R.string.moon), activity.getString(R.string.event_radiant)}
                : event.bodies().length < 2 ? null : new String[]{
                        SkyEventText.body(activity, event.bodies()[0]), SkyEventText.body(activity, event.bodies()[1])};
        String note = event.kind() == SkyEvents.Kind.SHOWER ? activity.getString(R.string.event_radiant_note) : null;
        entry.setOnClickListener(v -> openTrack(title, SkyEventPath.of(event, latitude, longitude), zone, magnitude,
                bodies, details(event, zone), note, null));
        list.addView(entry);
    }

    /** Shows where in the sky the event is seen; {@code map} adds a button for the map of an eclipse or transit. */
    private void openTrack(String title, SkyEventPath path, ZoneId zone, double magnitude, String[] bodies,
                           String details, String note, Runnable map) {
        LocalDate date = Instant.ofEpochSecond(path.best.time).atZone(zone).toLocalDate();
        LocalDate first = Instant.ofEpochSecond(path.start.time).atZone(zone).toLocalDate();
        LocalDate last = Instant.ofEpochSecond(path.end.time).atZone(zone).toLocalDate();
        // Over midnight both times carry their day.
        String period = first.equals(last)
                ? date.format(format.get().shortDate(true)) + " · " + skyTrack.skyTrackTime(path.start, zone, first)
                        + " – " + skyTrack.skyTrackTime(path.end, zone, last)
                : skyTrack.skyTrackTime(path.start, zone, last) + " – " + skyTrack.skyTrackTime(path.end, zone, first);
        skyTrack.showSkyTrack(title, period, magnitude, widgets.magnitudeColor(magnitude), panel -> {
            skyTrack.trackCelestial(path::during);
            if (details != null) views.addSpaced(panel, views.styled(R.style.SkyText_Caption_Accent, details), 6);
            skyTrack.addEventTrack(panel, path, bodies, zone, date);
            if (note != null) views.addSpaced(panel, views.styled(R.style.SkyText_Footnote_Muted, note), 8);
            if (map != null) {
                views.addSpaced(panel, views.iconActionButton(R.string.event_visibility_map, R.drawable.ic_map_day_night, map), 10);
            }
        });
        refreshVisibility.run();
    }

    private static void setText(View entry, int id, String text) {
        ((TextView) entry.findViewById(id)).setText(text);
    }

    private String details(SkyEvents.Event event, ZoneId zone) {
        Formats formats = format.get();
        return switch (event.kind()) {
            case CONJUNCTION -> activity.getString(R.string.event_separation, formats.number(event.value(), "%.1f"));
            case OCCULTATION -> {
                String text = activity.getString(R.string.event_occultation_details,
                        event.start().atZone(zone).format(formats.clockFormat()),
                        event.end().atZone(zone).format(formats.clockFormat()));
                String body = event.bodies()[1];
                if (event.value() > -6) text += " · " + activity.getString(R.string.event_daylight_binoculars);
                else if (body.equals("Uranus") || body.equals("Neptune")) text += " · " + activity.getString(R.string.neptune_binoculars);
                yield text;
            }
            case OPPOSITION -> {
                String text = activity.getString(R.string.event_opposition_details, formats.number(event.value(), "%+.1f"));
                yield switch (event.subject()) {
                    case "Uranus" -> text + " · " + activity.getString(R.string.uranus_binoculars);
                    case "Neptune" -> text + " · " + activity.getString(R.string.neptune_binoculars);
                    default -> text;
                };
            }
            case ELONGATION -> activity.getString(R.string.event_elongation_details, Math.round(event.value()));
            case SHOWER -> activity.getString(R.string.event_shower_details, Math.round(event.value()),
                    Math.round(100 * MoonPhaseView.illumination(event.moonPhase())));
        };
    }

    private void addIcon(FrameLayout frame, SkyEvents.Event event, boolean southern) {
        if (event.kind() == SkyEvents.Kind.SHOWER) {
            ImageView meteor = new ImageView(activity);
            meteor.setImageResource(R.drawable.ic_meteor_astronomy);
            frame.addView(meteor);
            return;
        }
        String[] bodies = event.bodies();
        if (bodies.length == 1) {
            frame.addView(disk(bodies[0], event, southern),
                    new FrameLayout.LayoutParams(views.dp(28), views.dp(28), android.view.Gravity.CENTER));
            return;
        }
        frame.addView(disk(bodies[0], event, southern),
                new FrameLayout.LayoutParams(views.dp(22), views.dp(22), android.view.Gravity.TOP | android.view.Gravity.START));
        frame.addView(disk(bodies[1], event, southern),
                new FrameLayout.LayoutParams(views.dp(17), views.dp(17), android.view.Gravity.BOTTOM | android.view.Gravity.END));
    }

    private View disk(String body, SkyEvents.Event event, boolean southern) {
        if (body.equals("Moon")) return new MoonPhaseView(activity, event.moonPhase(), southern);
        for (Planets.Body planet : Planets.Body.values()) {
            if (planet.name().equals(body.toUpperCase(Locale.ROOT))) return new PlanetIcon(activity, planet);
        }
        ImageView star = new ImageView(activity);
        star.setImageResource(R.drawable.ic_star_astronomy);
        return star;
    }
}
