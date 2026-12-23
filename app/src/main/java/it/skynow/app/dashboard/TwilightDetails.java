package it.skynow.app.dashboard;

import android.app.Activity;
import it.skynow.app.R;
import it.skynow.app.astronomy.SkyPosition;
import it.skynow.app.astronomy.TwilightDiagram;
import it.skynow.app.astronomy.Twilights;
import it.skynow.app.ui.Formats;
import it.skynow.app.ui.SkyViews;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** The page of daylight and twilight: how the light goes today, and through the year. */
final class TwilightDetails {
    private final Activity activity;
    private final SkyTrackDialog pages;
    private final FactBoxes boxes;

    TwilightDetails(Activity activity, SkyViews views, AstronomyWidgets widgets, SkyTrackDialog pages) {
        this.activity = activity;
        this.pages = pages;
        boxes = new FactBoxes(activity, views, widgets);
    }

    /** {@code sunrise}, {@code sunset} and {@code daylight} are the forecast's, as on the card; null and -1 if missing. */
    void open(LocalDate date, ZoneId zone, double latitude, double longitude, LocalTime sunrise, LocalTime sunset,
              long daylight, Formats formats) {
        Twilights today = new Twilights(date, zone, latitude, longitude);
        String[] times = new String[Twilights.LIMITS.length];
        for (int i = 0; i < times.length; i++) {
            times[i] = i == 0 ? clock(sunrise, formats) + " – " + clock(sunset, formats)
                    : clock(local(today.morning[i], zone), formats) + " – " + clock(local(today.evening[i], zone), formats);
        }
        String[] names = activity.getResources().getStringArray(R.array.twilight_names);
        ZonedDateTime now = Instant.now().atZone(zone);
        pages.showPage(activity.getString(R.string.twilight_title), date.format(formats.shortDate(true)), panel -> {
            TwilightDiagram evening = new TwilightDiagram(activity, false, latitude, longitude, now, formats.appLocale(), names,
                    activity.getResources().getStringArray(R.array.twilight_remarks), times);
            pages.addDrawing(panel, activity.getString(R.string.twilight_today_title),
                    activity.getString(R.string.twilight_today), evening, evening.height());
            boxes.closeUp(evening);
            long length = daylight >= 0 ? daylight : SkyPosition.daylightSeconds(date, zone, latitude);
            long change = SkyPosition.daylightSeconds(date, zone, latitude)
                    - SkyPosition.daylightSeconds(date.minusDays(1), zone, latitude);
            Instant dark = today.evening[3], end = new Twilights(date.plusDays(1), zone, latitude, longitude).morning[3];
            boolean night = dark != null && end != null && end.isAfter(dark);
            boxes.addPair(panel,
                    boxes.fact(R.string.twilight_daylight, formats.durationText(length / 60), change == 0
                            ? activity.getString(R.string.twilight_same)
                            : activity.getString(change > 0 ? R.string.twilight_longer : R.string.twilight_shorter,
                                    minutesSeconds(Math.abs(change)))),
                    boxes.fact(R.string.twilight_dark, night
                            ? formats.durationText(Duration.between(dark, end).toMinutes()) : activity.getString(R.string.twilight_no_dark),
                            night ? clock(local(dark, zone), formats) + " – " + clock(local(end, zone), formats)
                                    : activity.getString(R.string.twilight_no_dark_hint)));
            boxes.addGap(panel);

            TwilightDiagram year = new TwilightDiagram(activity, true, latitude, longitude, now, formats.appLocale(),
                    activity.getResources().getStringArray(R.array.twilight_legend), null, null);
            pages.addDrawing(panel, activity.getString(R.string.twilight_year_title),
                    activity.getString(R.string.twilight_year), year, year.height());
            boxes.closeUp(year);
            LocalDate shortest = date.withDayOfYear(1), longest = shortest;
            long least = Long.MAX_VALUE, most = -1;
            for (LocalDate day = shortest; day.getYear() == date.getYear(); day = day.plusDays(1)) {
                long seconds = SkyPosition.daylightSeconds(day, zone, latitude);
                if (seconds < least) {
                    least = seconds;
                    shortest = day;
                }
                if (seconds > most) {
                    most = seconds;
                    longest = day;
                }
            }
            boxes.addPair(panel,
                    boxes.fact(R.string.twilight_longest, formats.durationText(most / 60), longest.format(formats.shortDate(false))),
                    boxes.fact(R.string.twilight_shortest, formats.durationText(least / 60), shortest.format(formats.shortDate(false))));
        });
    }

    static LocalTime local(Instant event, ZoneId zone) {
        return event == null ? null : event.plusSeconds(30).atZone(zone).toLocalTime();
    }

    private static String clock(LocalTime time, Formats formats) {
        return time == null ? "—" : Formats.formatTime(time, formats.clockFormat());
    }

    private static String minutesSeconds(long seconds) {
        return seconds < 60 ? seconds + " s" : seconds / 60 + " min " + seconds % 60 + " s";
    }
}
