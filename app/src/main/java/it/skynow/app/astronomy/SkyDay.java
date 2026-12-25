package it.skynow.app.astronomy;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** One day from midnight to midnight: when the Sun and the Moon are up and the planets well placed. */
public final class SkyDay {
    /** In seconds of the epoch; a day with a change of clocks is an hour shorter or longer. */
    public final Tonight.Span span;
    public final List<Tonight.Span> sun, moon;
    /** Only the planets that are well placed at some time; in order from the Sun. */
    public final Map<Planets.Body, List<Tonight.Span>> planets = new EnumMap<>(Planets.Body.class);
    /** When each planet is well placed, for all of them. */
    public final Map<Planets.Body, List<Planets.Window>> windows = new EnumMap<>(Planets.Body.class);
    final double latitude, longitude;

    public SkyDay(LocalDate date, ZoneId zone, double latitude, double longitude) {
        this.latitude = latitude;
        this.longitude = longitude;
        span = new Tonight.Span(date.atStartOfDay(zone).toEpochSecond(), date.plusDays(1).atStartOfDay(zone).toEpochSecond());
        sun = Tonight.up(span.start(), span.end(), false, latitude, longitude);
        moon = Tonight.up(span.start(), span.end(), true, latitude, longitude);
        for (Planets.Body body : Planets.Body.values()) {
            List<Tonight.Span> spans = new ArrayList<>();
            windows.put(body, Planets.windows(body, date, zone, latitude, longitude));
            for (Planets.Window window : windows.get(body)) {
                spans.add(new Tonight.Span(window.start.getEpochSecond(), window.end.getEpochSecond()));
            }
            if (!spans.isEmpty()) planets.put(body, spans);
        }
    }
}
