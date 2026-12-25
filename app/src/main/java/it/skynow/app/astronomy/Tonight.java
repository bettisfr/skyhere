package it.skynow.app.astronomy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** The night under way, or the next one: its light, and when the Moon and the planets can be seen. */
public final class Tonight {
    private static final int STEP = 300;
    private static final int SHORTEST_WINDOW = 10 * 60;
    /** Elevations of the Sun. */
    private static final double DUSK = -6, STARS_OUT = -8, MILKY_WAY_OUT = -15;

    /** A stretch of the night, in seconds of the epoch. */
    public record Span(long start, long end) {}

    /** How much the Moon brightens the dark hours. */
    public enum Moonlight { NONE, EVENING, MORNING, MIDDLE, ALL_NIGHT }

    /** Sunset and sunrise, or noon to noon when the Sun does not rise. */
    public final Span night;
    /** Without any twilight; null when it never gets fully dark. */
    public final Span dark;
    public final List<Span> moon;
    /** Lit part of the Moon in the middle of the night, from 0 to 1. */
    public final double moonLit;
    public final Moonlight moonlight;
    /** When each planet is well placed, only for those that are; in order from the Sun. */
    public final Map<Planets.Body, List<Span>> planets = new EnumMap<>(Planets.Body.class);
    final double latitude, longitude;

    private Tonight(LocalDate evening, ZoneId zone, double latitude, double longitude, Twilights first, Twilights second) {
        this.latitude = latitude;
        this.longitude = longitude;
        night = new Span(first.evening[0] == null ? noon(evening, zone, longitude) : first.evening[0].getEpochSecond(),
                second.morning[0] == null ? noon(evening.plusDays(1), zone, longitude) : second.morning[0].getEpochSecond());
        dark = first.evening[3] == null || second.morning[3] == null || !second.morning[3].isAfter(first.evening[3]) ? null
                : new Span(first.evening[3].getEpochSecond(), second.morning[3].getEpochSecond());
        moon = moonUp();
        Instant middle = Instant.ofEpochSecond((night.start + night.end) / 2);
        moonLit = io.github.cosinekitty.astronomy.Astronomy.illumination(io.github.cosinekitty.astronomy.Body.Moon,
                io.github.cosinekitty.astronomy.Time.fromMillisecondsSince1970(middle.toEpochMilli())).getPhaseFraction();
        moonlight = moonlight(dark == null ? night : dark, moon, moonLit);
        for (Planets.Body body : Planets.Body.values()) {
            List<Span> spans = new ArrayList<>();
            for (LocalDate day = evening; !day.isAfter(evening.plusDays(1)); day = day.plusDays(1)) {
                for (Planets.Window window : Planets.windows(body, day, zone, latitude, longitude)) {
                    long start = Math.max(night.start, window.start.getEpochSecond());
                    long end = Math.min(night.end, window.end.getEpochSecond());
                    if (end <= start) continue;
                    // A window that goes on past midnight comes in two parts.
                    Span last = spans.isEmpty() ? null : spans.get(spans.size() - 1);
                    if (last != null && start - last.end <= 60) spans.set(spans.size() - 1, new Span(last.start, end));
                    else spans.add(new Span(start, end));
                }
            }
            spans.removeIf(span -> span.end - span.start < SHORTEST_WINDOW);
            if (!spans.isEmpty()) planets.put(body, spans);
        }
    }

    /** Null when the Sun does not set. */
    public static Tonight at(Instant now, ZoneId zone, double latitude, double longitude) {
        LocalDate today = now.atZone(zone).toLocalDate();
        // Until sunrise, the night that began yesterday.
        for (LocalDate evening = today.minusDays(1); !evening.isAfter(today); evening = evening.plusDays(1)) {
            Twilights first = new Twilights(evening, zone, latitude, longitude);
            if (first.evening[0] == null
                    && Twilights.elevation(noon(evening, zone, longitude), latitude, longitude) >= Twilights.LIMITS[0]) continue;
            Twilights second = new Twilights(evening.plusDays(1), zone, latitude, longitude);
            Instant end = second.morning[0] == null ? Instant.ofEpochSecond(noon(evening.plusDays(1), zone, longitude))
                    : second.morning[0];
            if (now.isBefore(end)) return new Tonight(evening, zone, latitude, longitude, first, second);
        }
        return null;
    }

    /**
     * The moment worth showing at {@code now}: now, from dusk on; before, when the first planets and stars come out,
     * or the middle of a night that stays bright.
     */
    public long shownAt(Instant now) {
        long second = now.getEpochSecond(), middle = (night.start + night.end) / 2;
        if (second >= middle || second > night.start && Twilights.elevation(second, latitude, longitude) < DUSK) return second;
        for (long at = Math.max(night.start, second); at < middle; at += 60) {
            if (Twilights.elevation(at, latitude, longitude) < STARS_OUT) return at;
        }
        return middle;
    }

    /** Whether the Moon is bright enough to drown faint objects while it is up. */
    public boolean brightMoon() {
        return moonLit > .3;
    }

    /** Twilight or full daylight: too bright for the Milky Way. */
    public boolean bright(long second) {
        return Twilights.elevation(second, latitude, longitude) > MILKY_WAY_OUT;
    }

    private static long noon(LocalDate date, ZoneId zone, double longitude) {
        return date.atTime(SkyPath.solarNoon(date, longitude, zone)).atZone(zone).toEpochSecond();
    }

    private List<Span> moonUp() {
        List<Span> spans = new ArrayList<>();
        long open = -1;
        for (long at = night.start; ; at = Math.min(at + STEP, night.end)) {
            boolean up = SkyPosition.at(Instant.ofEpochSecond(at), latitude, longitude, true).zenith < 90;
            if (up && open < 0) open = at;
            if (open >= 0 && (!up || at == night.end)) {
                if (at > open) spans.add(new Span(open, at));
                open = -1;
            }
            if (at == night.end) return spans;
        }
    }

    static Moonlight moonlight(Span dark, List<Span> moon, double lit) {
        if (lit < .1) return Moonlight.NONE;
        long up = 0, length = dark.end - dark.start;
        for (Span span : moon) up += Math.max(0, Math.min(dark.end, span.end) - Math.max(dark.start, span.start));
        if (up < length * .05) return Moonlight.NONE;
        if (up > length * .9) return Moonlight.ALL_NIGHT;
        boolean first = false, last = false;
        for (Span span : moon) {
            first |= span.start <= dark.start && span.end > dark.start;
            last |= span.start < dark.end && span.end >= dark.end;
        }
        return first && last ? Moonlight.ALL_NIGHT : first ? Moonlight.EVENING : last ? Moonlight.MORNING : Moonlight.MIDDLE;
    }
}
