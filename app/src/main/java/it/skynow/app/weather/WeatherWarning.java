package it.skynow.app.weather;

import java.time.Instant;

/** An official weather warning, with its source and validity period. */
public class WeatherWarning {
    public final String area, event, source;
    public final Instant start, expires;
    private final String link;

    public WeatherWarning(String area, String event, String source, String link, Instant start, Instant expires) {
        this.area = area;
        this.event = event;
        this.source = source;
        this.link = link;
        this.start = start;
        this.expires = expires;
    }

    public String url() { return link; }
}
