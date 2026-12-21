package it.skynow.app.dashboard;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.net.Background;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SignalColors;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.MeteoAlarm;
import it.skynow.app.weather.WarningTitles;
import it.skynow.app.weather.WeatherWarning;
import it.skynow.app.weather.RegionalWarnings;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

final class WeatherWarnings {
    private static final long REFRESH_INTERVAL_MS = 15 * 60 * 1000L;
    private static final ZoneId ITALY = ZoneId.of("Europe/Rome");

    private final Activity activity;
    private final SkyViews views;
    private final WeatherTab.Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout regionalWarnings;
    private List<WeatherWarning> warnings = List.of();
    private Request requested;
    private long warningsAttempt;
    private boolean warningsLoading;
    private Instant nextWarningChange;

    WeatherWarnings(Activity activity, SkyViews views, WeatherTab.Host host) {
        this.activity = activity;
        this.views = views;
        this.host = host;
    }

    void attach(LinearLayout page, Instant now) {
        regionalWarnings = views.column();
        page.addView(regionalWarnings);
        render(now);
        refresh();
    }

    void detach() {
        regionalWarnings = null;
    }

    void tick(Instant now) {
        if (nextWarningChange != null && !now.isBefore(nextWarningChange)) render(now);
        refresh();
    }

    void resetRefreshThrottle() {
        warningsAttempt = 0;
    }

    private record Request(String region, double latitude, double longitude, LocalDate date) {
        boolean sameLocation(Request other) {
            return other != null && region.equals(other.region)
                    && latitude == other.latitude && longitude == other.longitude;
        }
    }

    private Request selection() {
        if (!host.inItaly() || host.selectedRegion().isEmpty()) return null;
        String region = MeteoAlarm.regionKey(host.selectedRegion());
        boolean umbria = region.equals("umbria");
        return new Request(region, umbria ? host.selectedLatitude() : 0,
                umbria ? host.selectedLongitude() : 0, LocalDate.now(ITALY));
    }

    private List<WeatherWarning> fetch(Request request) {
        try {
            return RegionalWarnings.fetch(request.region, request.latitude, request.longitude, request.date).warnings();
        } catch (Exception error) {
            android.util.Log.w("MeteoAlarm", "Warning feed unavailable", error);
            return null;
        }
    }

    void refresh() {
        Request selected = selection();
        if (selected == null) {
            requested = null;
            warningsLoading = false;
            warnings = List.of();
            if (regionalWarnings != null) regionalWarnings.removeAllViews();
            return;
        }
        long elapsed = SystemClock.elapsedRealtime();
        if (selected.equals(requested)) {
            if (warningsLoading || (warningsAttempt != 0 && elapsed - warningsAttempt < REFRESH_INTERVAL_MS)) return;
        } else if (!selected.sameLocation(requested)) {
            warnings = List.of();
        }
        boolean changed = !selected.equals(requested);
        requested = selected;
        if (changed) render(Instant.now());
        warningsAttempt = elapsed;
        warningsLoading = true;
        CompletableFuture.supplyAsync(() -> fetch(selected), Background.IO).thenAccept(result -> main.post(() -> {
            if (activity.isDestroyed() || requested != selected) return;
            warningsLoading = false;
            // Keep the last valid bulletin until its own expiry when the feed temporarily fails.
            if (result != null) warnings = result;
            render(Instant.now());
        }));
    }


    void render(Instant now) {
        nextWarningChange = null;
        if (regionalWarnings == null) return;
        regionalWarnings.removeAllViews();
        if (requested == null || !requested.equals(selection())) return;
        Formats formats = host.formats();
        DateTimeFormatter validity = DateTimeFormatter.ofPattern("EEE d MMM, " + (formats.clock24 ? "HH:mm" : "h:mm a"), formats.appLocale())
                .withZone(ITALY);
        for (WeatherWarning warning : warnings) {
            if (!now.isBefore(warning.expires)) continue;
            boolean active = !now.isBefore(warning.start);
            Instant change = active ? warning.expires : warning.start;
            if (nextWarningChange == null || change.isBefore(nextWarningChange)) {
                nextWarningChange = change;
            }
            LinearLayout banner = (LinearLayout) activity.getLayoutInflater().inflate(R.layout.weather_warning, regionalWarnings, false);
            String event = warning.event.toLowerCase(Locale.ROOT);
            int color = event.startsWith("red ") ? activity.getColor(R.color.signal_red)
                    : event.startsWith("orange ") ? activity.getColor(R.color.signal_orange) : activity.getColor(R.color.signal_yellow);
            banner.setBackground(views.background(SignalColors.tint(color), 12));
            ((TextView) banner.findViewById(R.id.warning_title)).setText(WarningTitles.title(activity, warning.event));
            if (active) {
                LinearLayout.LayoutParams badgeSize = new LinearLayout.LayoutParams(-2, -2);
                badgeSize.setMarginStart(views.dp(8));
                ((LinearLayout) banner.findViewById(R.id.warning_title_row)).addView(views.nowBadge(), badgeSize);
            }
            ((TextView) banner.findViewById(R.id.warning_details)).setText(activity.getString(R.string.regional_warning_validity,
                    warning.area, validity.format(warning.start), validity.format(warning.expires), warning.source));
            banner.setOnClickListener(v -> activity.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse(warning.url()))));
            regionalWarnings.addView(banner);
        }
    }
}
