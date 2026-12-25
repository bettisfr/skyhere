package it.skynow.app.dashboard;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;
import it.skynow.app.astronomy.MoonPhaseView;
import it.skynow.app.astronomy.SeasonCalendar;
import it.skynow.app.net.Background;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import it.skynow.app.weather.ForecastSeries;
import it.skynow.app.weather.OpenMeteo;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.json.JSONObject;

/**
 * The "next days" tables of the Sun and Moon cards: rise and set times, daylight and the Sun's height,
 * or the Moon's phase. Solar minima and maxima are highlighted, and Moon times on another day are marked.
 */
final class UpcomingTimesTable {
    private final Activity activity;
    private final SkyViews views;
    private final Supplier<Formats> formats;
    private final Handler main;
    /** The extra days of the last request, kept across pages for the same place and dates. */
    private String astronomyTailKey;
    private CompletableFuture<JSONObject> astronomyTail;

    // The page and place of the table being built.
    private LinearLayout page;
    private double latitude;
    private double longitude;

    UpcomingTimesTable(Activity activity, SkyViews views, Supplier<Formats> formats, Handler main) {
        this.activity = activity;
        this.views = views;
        this.formats = formats;
        this.main = main;
    }

    /**
     * Adds the "next days" accordion with Sun or Moon times to {@code tile}: today's forecast days first,
     * then more days from the seasonal API when opened.
     */
    void add(LinearLayout page, LinearLayout tile, JSONObject daily, int index, boolean moon, double currentMoonPhase,
             ZoneId zone, double latitude, double longitude) {
        this.page = page;
        this.latitude = latitude;
        this.longitude = longitude;
        int count = OpenMeteo.UPCOMING_ASTRONOMY_DAYS;
        int end = Math.min(ForecastSeries.length(daily), index + count);
        LocalDate date = LocalDate.parse(ForecastSeries.text(daily, "time", index));
        int upcomingDays = count - 1;
        LocalDate last = date.plusDays(upcomingDays);
        LocalDate firstMissing = date.plusDays(end - index);
        LocalDate tailEnd = last;
        if (moon) {
            for (int i = end - 1; i >= index; i--) {
                String rise = ForecastSeries.text(daily, "moonrise", i);
                if (rise.length() < 16) continue;
                if (SunMoonSection.nextLunarEvent(daily, "moonset", i, LocalDateTime.parse(rise)) == null) {
                    tailEnd = last.plusDays(1);
                }
                break;
            }
            if (!firstMissing.isAfter(last)) tailEnd = last.plusDays(1);
        }
        LocalDate fetchThrough = tailEnd;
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
            // Built when first opened: it takes long, and most of the time it stays closed.
            if (open && table.getChildCount() == 0) {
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
                if (extra == null || ForecastSeries.length(extra) < remaining) {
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
        DateTimeFormatter dateFormat = formats.get().shortDate(false);
        Map<LocalDate, Integer> solsticeColors = new HashMap<>();
        if (!moon && Double.isFinite(latitude) && latitude != 0) {
            for (Instant event : SeasonCalendar.events(activity)) {
                Month month = event.atOffset(ZoneOffset.UTC).getMonth();
                if (month != Month.JUNE && month != Month.DECEMBER) continue;
                boolean maximum = (month == Month.JUNE) == (latitude > 0);
                solsticeColors.put(event.atZone(zone).toLocalDate(),
                        maximum ? R.color.sky_solar_maximum : R.color.sky_solar_minimum);
            }
        }
        for (int i = from; i < end; i++) {
            LocalDate day = LocalDate.parse(ForecastSeries.text(daily, "time", i));
            String date = day.format(dateFormat);
            if (!moon) {
                long seconds = SunMoonSection.daylightSeconds(daily, i);
                String duration = seconds <= 0 ? "-" : formats.get().durationClock(seconds);
                boolean polar = SunMoonSection.isPolarDaylight(seconds);
                LinearLayout line = addEventTableRow(table, date, null, views.ink, polar ? "—" : formats.get().eventClock(ForecastSeries.text(daily, rise, i)),
                        polar ? "—" : formats.get().eventClock(ForecastSeries.text(daily, set, i)),
                        duration, SunMoonSection.solarMaximumElevation(day, zone, seconds, latitude, longitude, formats.get()));
                if (!polar) {
                    highlightSolarExtremum((TextView) line.getChildAt(1), position -> solarTableTime(daily, rise, position), i, end);
                    highlightSolarExtremum((TextView) line.getChildAt(2), position -> solarTableTime(daily, set, position), i, end);
                }
                Integer solsticeColor = solsticeColors.get(day);
                if (solsticeColor != null && seconds >= 0) {
                    styleSolarExtremum((TextView) line.getChildAt(3), solsticeColor);
                }
                continue;
            }
            View phaseIcon;
            double phase = i == from && Double.isFinite(currentMoonPhase) ? currentMoonPhase : ForecastSeries.value(daily, "moon_phase", i);
            if (Double.isFinite(phase)) {
                LinearLayout phaseCell = views.largeText() ? views.column() : views.row();
                phaseCell.setGravity(Gravity.CENTER);
                MoonPhaseView glyph = new MoonPhaseView(activity, phase, latitude < 0);
                glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                phaseCell.addView(glyph, new LinearLayout.LayoutParams(views.dp(21), views.dp(21)));
                String amount = formats.get().percent(100 * MoonPhaseView.illumination(phase));
                TextView illumination = views.styled(R.style.SkyText_Micro_Muted, amount);
                if (!views.largeText()) illumination.setPadding(views.dp(4), 0, 0, 0);
                illumination.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                phaseCell.addView(illumination);
                String phaseName = activity.getString(SunMoonSection.MOON_PHASE_NAMES[SunMoonSection.moonPhaseIndex(phase, day, zone)]);
                phaseCell.setContentDescription(phaseName + ", " + activity.getString(R.string.moon_illuminated, amount));
                phaseIcon = phaseCell;
            } else {
                phaseIcon = views.styled(R.style.SkyText_Caption_Muted, "—");
                ((TextView) phaseIcon).setGravity(Gravity.CENTER);
                phaseIcon.setContentDescription(activity.getString(R.string.phase_unavailable));
            }
            String riseTime = ForecastSeries.text(daily, rise, i);
            LocalDateTime moonrise = riseTime.length() >= 16 ? LocalDateTime.parse(riseTime) : null;
            LocalDateTime moonset = null;
            if (moonrise != null) {
                moonset = SunMoonSection.nextLunarEvent(daily, set, i, moonrise);
                if (moonset == null && lunarNeighbor != null) moonset = SunMoonSection.nextLunarEvent(lunarNeighbor, set, 0, moonrise);
            } else {
                String timestamp = ForecastSeries.text(daily, set, i);
                if (timestamp.length() >= 16) {
                    moonset = LocalDateTime.parse(timestamp);
                    moonrise = previousMoonrise(daily, moonset);
                    if (moonrise == null && lunarNeighbor != null) moonrise = previousMoonrise(lunarNeighbor, moonset);
                }
            }
            DateTimeFormatter timeFormat = formats.get().secondsClockFormat();
            String rising = moonrise == null ? "—" : moonrise.format(timeFormat);
            String setTime = moonset == null ? "—" : moonset.format(timeFormat);
            LinearLayout line = addEventTableRow(table, date, phaseIcon, views.ink, rising, setTime);
            addLunarDateOffset((TextView) line.getChildAt(2), rising, day, moonrise, dateFormat);
            addLunarDateOffset((TextView) line.getChildAt(3), setTime, day, moonset, dateFormat);
        }
    }

    private LocalDateTime previousMoonrise(JSONObject daily, LocalDateTime moonset) {
        for (int i = ForecastSeries.length(daily) - 1; i >= 0; i--) {
            String timestamp = ForecastSeries.text(daily, "moonrise", i);
            if (timestamp.length() < 16) continue;
            LocalDateTime moonrise = LocalDateTime.parse(timestamp);
            if (moonrise.isBefore(moonset)) return moonrise;
        }
        return null;
    }

    /** Adds a raised "+1" to a time that falls on the next day, "−1" on the previous one. */
    static void addLunarDateOffset(TextView cell, String time, LocalDate day, LocalDateTime event,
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
            styleSolarExtremum(cell, R.color.sky_solar_minimum);
        } else if (value > previous && value > next) {
            styleSolarExtremum(cell, R.color.sky_solar_maximum);
        }
    }

    private void styleSolarExtremum(TextView cell, int color) {
        cell.setTextColor(activity.getColor(color));
        cell.setTypeface(cell.getTypeface(), Typeface.BOLD);
    }

    private long solarTableTime(JSONObject daily, String event, int index) {
        String timestamp = ForecastSeries.text(daily, event, index);
        if (timestamp.length() < 16 || SunMoonSection.isPolarDaylight(SunMoonSection.daylightSeconds(daily, index))) return -1;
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
                date.setTypeface(date.getTypeface(), Typeface.BOLD);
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
        TextView dateLabel = views.label(date, 12, color);
        line.addView(dateLabel, new LinearLayout.LayoutParams(0, -2, 1.3f));
        if (phase != null) {
            if (phase instanceof TextView) ((TextView) phase).setGravity(Gravity.CENTER);
            line.addView(phase, new LinearLayout.LayoutParams(views.dp(72), -2));
        }
        for (String time : readings) {
            TextView value = views.label(time, 12, color);
            value.setGravity(phase != null ? Gravity.START : Gravity.END);
            if (phase == null) value.setPadding(views.dp(6), 0, 0, 0);
            line.addView(value, new LinearLayout.LayoutParams(0, -2, 1));
        }
        table.addView(line);
        return line;
    }
}
