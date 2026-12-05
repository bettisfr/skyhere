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
import java.time.Instant;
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
    private List<MeteoAlarm.Warning> warnings = List.of();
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

    void refresh() {
        long elapsed = SystemClock.elapsedRealtime();
        if (!host.inItaly() || host.selectedRegion().isEmpty() || warningsLoading
                || (warningsAttempt != 0 && elapsed - warningsAttempt < REFRESH_INTERVAL_MS)) return;
        warningsAttempt = elapsed;
        warningsLoading = true;
        CompletableFuture.supplyAsync(() -> {
            try {
                return MeteoAlarm.warnings();
            } catch (Exception error) {
                android.util.Log.w("MeteoAlarm", "Warning feed unavailable", error);
                return null;
            }
        }, Background.IO).thenAccept(result -> main.post(() -> {
            if (activity.isDestroyed()) return;
            warningsLoading = false;
            warnings = result == null ? List.of() : result;
            render(Instant.now());
        }));
    }


    void render(Instant now) {
        nextWarningChange = null;
        if (regionalWarnings == null) return;
        regionalWarnings.removeAllViews();
        if (!host.inItaly() || host.selectedRegion().isEmpty()) return;
        String region = MeteoAlarm.regionKey(host.selectedRegion());
        Formats formats = host.formats();
        DateTimeFormatter validity = DateTimeFormatter.ofPattern("EEE d MMM, " + (formats.clock24 ? "HH:mm" : "h:mm a"), formats.appLocale())
                .withZone(ITALY);
        for (MeteoAlarm.Warning warning : warnings) {
            if (!MeteoAlarm.regionKey(warning.area).equals(region) || !now.isBefore(warning.expires)) continue;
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
                    warning.area, validity.format(warning.start), validity.format(warning.expires)));
            banner.setOnClickListener(v -> activity.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse(warning.url()))));
            regionalWarnings.addView(banner);
        }
    }
}
