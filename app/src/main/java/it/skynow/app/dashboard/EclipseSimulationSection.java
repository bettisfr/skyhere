package it.skynow.app.dashboard;

import android.app.Activity;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.astronomy.EclipseCatalog;
import it.skynow.app.astronomy.EclipseSimulation;
import it.skynow.app.astronomy.EclipseSimulation.Frame;
import it.skynow.app.astronomy.EclipseSimulation.Moment;
import it.skynow.app.astronomy.EclipseSimulation.Phase;
import it.skynow.app.astronomy.EclipseTimeline;
import it.skynow.app.astronomy.EclipseView;
import it.skynow.app.astronomy.SkyEventText;
import it.skynow.app.astronomy.TransitCatalog;
import it.skynow.app.net.Background;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

/** The part of the page of an eclipse or a transit that plays it as seen from the place, with the list of its moments. */
final class EclipseSimulationSection {
    /** How long the whole eclipse and its total or annular phase take to play, in seconds. */
    private static final double DURATION = 20, CENTRAL_DURATION = 8;
    /** How long playing stops at each moment of the list, in milliseconds. */
    private static final int MOMENT_STOP = 2000;
    /** Seconds before and after totality that are slowed down with it. */
    private static final int CENTRAL_MARGIN = 20;

    /** Speeds to choose from, in seconds of the eclipse per second; 0 picks one that fits the eclipse. */
    private static final int[] SPEEDS = {0, 1, 100, 500};

    private final Activity activity;
    private final SkyViews views;
    private final AstronomyWidgets widgets;
    private final Formats formats;

    /** Null in a transit. */
    private EclipseCatalog.Event event;
    private EclipseSimulation simulation;
    private ZoneId zone;
    private DateTimeFormatter clock;
    private EclipseView scene;
    private EclipseTimeline timeline;
    private ImageButton play;
    private TextView speedLabel, coverage, reading, position;
    private double time;
    private int chosenSpeed;
    private boolean playing;
    /** Until the first use the page shows the maximum, and playing starts from the beginning. */
    private boolean untouched = true;
    private long lastTick, stoppedUntil;

    EclipseSimulationSection(Activity activity, SkyViews views, AstronomyWidgets widgets, Formats formats) {
        this.activity = activity;
        this.views = views;
        this.widgets = widgets;
        this.formats = formats;
    }

    void attach(LinearLayout panel, EclipseCatalog.Event event, ZoneId zone, double latitude, double longitude) {
        this.event = event;
        attach(panel, zone, event.lunar ? R.string.eclipse_view_lunar : R.string.eclipse_view_solar, R.string.loading_eclipses,
                () -> EclipseSimulation.of(activity.getApplicationContext(), event, latitude, longitude));
    }

    void attach(LinearLayout panel, TransitCatalog.Event transit, ZoneId zone, double latitude, double longitude) {
        attach(panel, zone, R.string.eclipse_view_transit, R.string.upcoming_events_loading,
                () -> EclipseSimulation.transit(transit, latitude, longitude));
    }

    private void attach(LinearLayout panel, ZoneId zone, int caption, int loading, Callable<EclipseSimulation> loader) {
        this.zone = zone;
        // Totality lasts minutes: its times need the seconds.
        clock = event == null || event.lunar ? formats.clockFormat() : formats.secondsClockFormat();
        UpcomingEventsSection.addDivider(activity, views, panel);
        views.addSpaced(panel, views.styled(R.style.SkyText_Heading, activity.getString(R.string.eclipse_view_title)), 8);
        views.addSpaced(panel, views.styled(R.style.SkyText_Caption,
                activity.getString(caption)), 8);
        Instant hidden = event == null ? null : event.hiddenMaximum();
        if (hidden != null) {
            views.addSpaced(panel, views.styled(R.style.SkyText_Caption, activity.getString(hidden.isBefore(event.start)
                    ? R.string.eclipse_view_before_moonrise : R.string.eclipse_view_after_moonset, clock(hidden.getEpochSecond()))), 4);
        }
        LinearLayout content = views.column();
        panel.addView(content);
        content.addView(views.loadingStatus(activity.getString(loading)));
        CompletableFuture.supplyAsync(() -> {
            try {
                return loader.call();
            } catch (Exception error) {
                android.util.Log.w("SkyHere", "Eclipse simulation unavailable", error);
                return null;
            }
        }, Background.IO).thenAccept(result -> activity.runOnUiThread(() -> {
            if (activity.isDestroyed()) return;
            content.removeAllViews();
            if (result == null) {
                content.addView(views.styled(R.style.SkyText_Body_Muted, activity.getString(R.string.eclipse_view_unavailable)));
            } else {
                simulation = result;
                show(content);
            }
        }));
    }

    private void show(LinearLayout content) {
        if (simulation.planet != null) {
            long times = Math.round(1 / simulation.at(simulation.maximum).radius());
            TextView scale = views.styled(R.style.SkyText_Caption, activity.getString(R.string.eclipse_view_transit_scale,
                    SkyEventText.body(activity, simulation.planet), times));
            scale.setPadding(0, 0, 0, views.dp(8));
            content.addView(scale);
        }
        View player = activity.getLayoutInflater().inflate(R.layout.eclipse_simulation, content, false);
        scene = new EclipseView(activity, simulation, false);
        FrameLayout frame = player.findViewById(R.id.eclipse_scene);
        frame.setBackground(views.background(activity.getColor(R.color.sky_subtle), 12));
        frame.setClipToOutline(true);
        frame.addView(scene, 0);
        coverage = player.findViewById(R.id.eclipse_coverage);
        coverage.setBackground(views.background(activity.getColor(R.color.sky_card), 10));
        play = player.findViewById(R.id.eclipse_play);
        timeline = player.findViewById(R.id.eclipse_time);
        speedLabel = player.findViewById(R.id.eclipse_speed);
        reading = player.findViewById(R.id.eclipse_reading);
        position = player.findViewById(R.id.eclipse_position);
        speedLabel.setSelected(true);
        speedLabel.setOnClickListener(v -> nextSpeed());
        showSpeed();
        timeline.setSimulation(simulation);
        timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                pause();
                moveTo(simulation.start + progress);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {
                pause();
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        play.setOnClickListener(v -> {
            if (playing) pause();
            else play();
        });
        scene.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) {
                pause();
            }
        });
        LinearLayout moments = player.findViewById(R.id.eclipse_moments);
        for (int i = 0; i < simulation.moments.size(); i++) addMoment(moments, i);
        content.addView(player);
        moveTo(simulation.maximum);
        untouched = true;
    }

    private void nextSpeed() {
        int index = 0;
        while (SPEEDS[index] != chosenSpeed) index++;
        chosenSpeed = SPEEDS[(index + 1) % SPEEDS.length];
        showSpeed();
    }

    private void showSpeed() {
        String text = activity.getString(chosenSpeed == 0 ? R.string.eclipse_view_speed_auto : R.string.eclipse_view_speed, chosenSpeed);
        speedLabel.setText(text);
        speedLabel.setContentDescription(activity.getString(R.string.eclipse_view_speed_name, text));
    }

    private void addMoment(LinearLayout list, int index) {
        Moment moment = simulation.moments.get(index);
        Frame frame = simulation.at(moment.time());
        View row = activity.getLayoutInflater().inflate(R.layout.tonight_row, list, false);
        EclipseView icon = new EclipseView(activity, simulation, true);
        icon.show(frame);
        ((FrameLayout) row.findViewById(R.id.row_icon)).addView(icon);
        ((TextView) row.findViewById(R.id.row_title)).setText(name(moment, index));
        ((TextView) row.findViewById(R.id.row_detail)).setText(moment.time() == simulation.maximum && simulation.planet == null && frame.covered() > 0
                ? emphasized(place(frame) + " · " + percent(frame), percent(frame), 1) : place(frame));
        ((TextView) row.findViewById(R.id.row_value)).setText(clock(moment.time()));
        row.setBackgroundResource(rippleBackground());
        row.setOnClickListener(v -> {
            pause();
            moveTo(moment.time());
        });
        list.addView(row);
    }

    private int rippleBackground() {
        android.util.TypedValue value = new android.util.TypedValue();
        activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }

    private int name(Moment moment, int index) {
        if (simulation.planet != null) return transitName(moment, index);
        if (moment.from() == null) {
            return event.estimatedPeak ? R.string.eclipse_view_maximum_visible : R.string.eclipse_view_maximum;
        }
        boolean first = index == 0;
        if (first || index == simulation.moments.size() - 1) {
            if (simulation.touches(moment.time())) return first ? R.string.eclipse_view_start : R.string.eclipse_view_end;
            if (event.lunar) return first ? R.string.eclipse_view_rises_moon : R.string.eclipse_view_sets_moon;
            return first ? R.string.eclipse_view_rises_sun : R.string.eclipse_view_sets_sun;
        }
        if (moment.to() == Phase.TOTAL) return R.string.eclipse_view_total_start;
        if (moment.from() == Phase.TOTAL) return R.string.eclipse_view_total_end;
        if (moment.to() == Phase.ANNULAR) return R.string.eclipse_view_annular_start;
        if (moment.from() == Phase.ANNULAR) return R.string.eclipse_view_annular_end;
        return moment.to() == Phase.PARTIAL ? R.string.eclipse_view_partial_start : R.string.eclipse_view_partial_end;
    }

    private int transitName(Moment moment, int index) {
        if (moment.from() == null) return R.string.eclipse_view_transit_closest;
        boolean first = index == 0;
        if (first || index == simulation.moments.size() - 1) {
            if (simulation.touches(moment.time())) return first ? R.string.eclipse_view_transit_start : R.string.eclipse_view_transit_end;
            return first ? R.string.eclipse_view_transit_sunrise : R.string.eclipse_view_transit_sunset;
        }
        return moment.to() == Phase.ANNULAR ? R.string.eclipse_view_transit_inside : R.string.eclipse_view_transit_leaving;
    }

    private String clock(long second) {
        return Instant.ofEpochSecond(second).atZone(zone).format(clock);
    }

    private String place(Frame frame) {
        return activity.getString(R.string.tonight_page_position, widgets.issBearing(frame.azimuth()),
                Math.max(0, Math.round(frame.altitude())));
    }

    /** How much of the Sun or the Moon is covered; 100% only in totality. */
    private String percent(Frame frame) {
        boolean total = frame.phase() == Phase.TOTAL;
        return formats.number(total ? 100 : Math.min(99.9, frame.covered()), total ? "%.0f" : "%.1f") + "%";
    }

    /** {@code text} with {@code part} in bold and {@code size} times as large. */
    private static CharSequence emphasized(String text, String part, float size) {
        android.text.SpannableString result = new android.text.SpannableString(text);
        int from = text.lastIndexOf(part);
        if (from < 0) return result;
        int flags = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        result.setSpan(new android.text.style.RelativeSizeSpan(size), from, from + part.length(), flags);
        result.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), from, from + part.length(), flags);
        return result;
    }

    private void moveTo(double second) {
        untouched = false;
        time = Math.max(simulation.start, Math.min(simulation.end, second));
        long shown = Math.round(time);
        Frame frame = simulation.at(shown);
        scene.show(frame);
        timeline.setProgress((int) (shown - simulation.start));
        String state;
        if (simulation.planet != null) {
            state = activity.getString(frame.phase() == Phase.ANNULAR ? R.string.eclipse_view_transit_on_sun
                    : R.string.eclipse_view_transit_on_edge, SkyEventText.body(activity, simulation.planet));
            coverage.setText(state);
        } else if (event.lunar && frame.covered() <= 0) {
            state = activity.getString(R.string.eclipse_view_penumbra);
            coverage.setText(state);
        } else {
            String percent = percent(frame);
            state = activity.getString(event.lunar ? R.string.moon_shadow : R.string.sun_covered, percent);
            coverage.setText(emphasized(state, percent, 1.6f));
        }
        // With seconds, or in real time it would seem to stand still.
        reading.setText(Instant.ofEpochSecond(shown).atZone(zone).format(formats.secondsClockFormat()));
        position.setText(place(frame));
        if (android.os.Build.VERSION.SDK_INT >= 30) timeline.setStateDescription(clock(shown) + " · " + state);
    }

    /** Seconds of the eclipse per second of playing: the chosen speed, or one that is slower while the Sun is totally or annularly eclipsed. */
    private double speed() {
        if (chosenSpeed > 0) return chosenSpeed;
        double normal = (simulation.end - simulation.start) / DURATION;
        if (event == null) return normal;
        long central = event.totalitySeconds + event.annularitySeconds;
        if (event.lunar || central == 0) return normal;
        for (Moment moment : simulation.moments) {
            if (moment.to() != Phase.TOTAL && moment.to() != Phase.ANNULAR) continue;
            if (time >= moment.time() - CENTRAL_MARGIN && time < moment.time() + central + CENTRAL_MARGIN) {
                return Math.min(normal, (central + 2 * CENTRAL_MARGIN) / CENTRAL_DURATION);
            }
        }
        return normal;
    }

    private void play() {
        if (untouched || time >= simulation.end) moveTo(simulation.start);
        playing = true;
        lastTick = SystemClock.uptimeMillis();
        stoppedUntil = 0;
        updateButton();
        scene.setKeepScreenOn(true);
        scene.postOnAnimation(tick);
    }

    private void pause() {
        if (!playing) return;
        playing = false;
        scene.removeCallbacks(tick);
        scene.setKeepScreenOn(false);
        updateButton();
    }

    private final Runnable tick = this::advance;

    private void advance() {
        if (!playing) return;
        long now = SystemClock.uptimeMillis();
        // A pause of the drawing, as when the app is in the background, must not skip part of the eclipse.
        double elapsed = Math.min(100, now - lastTick) / 1000.0;
        lastTick = now;
        if (now >= stoppedUntil) {
            double next = time + elapsed * speed();
            // In real time each moment lasts long enough by itself.
            if (chosenSpeed != 1) {
                for (Moment moment : simulation.moments) {
                    if (moment.time() <= time || moment.time() > next) continue;
                    next = moment.time();
                    stoppedUntil = now + MOMENT_STOP;
                    break;
                }
            }
            moveTo(next);
        }
        if (time >= simulation.end) pause();
        else scene.postOnAnimation(tick);
    }

    private void updateButton() {
        play.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(activity.getString(playing ? R.string.eclipse_view_pause : R.string.eclipse_view_play));
    }
}
