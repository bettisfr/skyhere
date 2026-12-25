package it.skynow.app.astronomy;

import it.skynow.app.R;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class EclipseCatalog {
    public static final int LAST_OFFLINE_SOLAR_YEAR = SolarEclipses.LAST_YEAR;
    public static final int LAST_OFFLINE_LUNAR_YEAR = 2100;
    private static JSONArray lunarContacts;
    private static final double REFRACTION_DEGREES = .57;

    public static final class Event {
        public final String type;
        /** For a solar eclipse that is only partial here: A annular, T total or H hybrid where it is central; else null. */
        public String centralElsewhere;
        public final Instant start;
        public final Instant maximum;
        public final Instant end;
        public final boolean horizonLimited;
        public final boolean lunar;
        public final boolean penumbral;
        public final boolean estimatedPeak;
        public final double obscuration;
        public final long totalitySeconds;
        public final long annularitySeconds;
        final double shadowX;
        final double shadowY;
        final double shadowRadius;
        final LocalDate catalogDate;
        private final List<Contact> contacts;

        Event(String type, long start, long bestVisible, long end, boolean horizonLimited,
              boolean lunar, boolean penumbral, boolean estimatedPeak, double obscuration, long totalitySeconds,
              long annularitySeconds,
              double shadowX, double shadowY, double shadowRadius, LocalDate catalogDate, List<Contact> contacts) {
            this.type = type;
            this.start = Instant.ofEpochSecond(start);
            this.maximum = Instant.ofEpochSecond(bestVisible);
            this.end = Instant.ofEpochSecond(end);
            this.horizonLimited = horizonLimited;
            this.lunar = lunar;
            this.penumbral = penumbral;
            this.estimatedPeak = estimatedPeak;
            this.obscuration = obscuration;
            this.totalitySeconds = totalitySeconds;
            this.annularitySeconds = annularitySeconds;
            this.shadowX = shadowX;
            this.shadowY = shadowY;
            this.shadowRadius = shadowRadius;
            this.catalogDate = catalogDate;
            this.contacts = lunar ? new ArrayList<>(contacts) : java.util.Collections.emptyList();
        }

        public String detailsUrl(double latitude, double longitude) {
            return localDetailsUrl(catalogDate, latitude, longitude);
        }

        public LocalDate catalogDate() {
            return catalogDate;
        }

        /** Whether the eclipse is total as seen from the place: totality is above the horizon there. */
        public boolean isTotal() {
            return totalitySeconds > 0 || type.startsWith("Total");
        }

        /** The maximum of a lunar eclipse when the Moon is below the horizon at that time; else null. */
        public Instant hiddenMaximum() {
            if (!lunar || !estimatedPeak) return null;
            return Instant.ofEpochSecond(java.util.Collections.min(contacts, Comparator.comparingDouble(
                    contact -> Math.hypot(contact.separationX, contact.separationY))).time);
        }

        public String formattedObscuration(Locale locale) {
            if (lunar) return String.format(locale, "%.0f%%", obscuration);
            boolean total = totalitySeconds > 0 || (!estimatedPeak && "Total solar eclipse".equals(type));
            double coverage = total ? 100 : Math.min(99.9, obscuration);
            return String.format(locale, "%.1f%%", coverage);
        }

        public JSONArray lunarVisibilitySamples() throws org.json.JSONException {
            JSONArray samples = new JSONArray();
            if (contacts.isEmpty()) return samples;
            long start = contacts.get(0).time;
            long end = contacts.get(contacts.size() - 1).time;
            int segment = 0;
            for (long time = start; ; time = Math.min(end, time + 300)) {
                while (segment + 1 < contacts.size() - 1 && contacts.get(segment + 1).time <= time) segment++;
                Contact first = contacts.get(segment);
                Contact last = contacts.get(segment + 1);
                double step = last.time == first.time ? 0 : (double) (time - first.time) / (last.time - first.time);
                double longitude = first.longitude + Math.IEEEremainder(last.longitude - first.longitude, 360) * step;
                samples.put(new JSONArray().put(interpolate(first.latitude, last.latitude, step)).put(longitude)
                        .put(interpolate(first.horizon, last.horizon, step)));
                if (time == end) return samples;
            }
        }
    }

    public static String localDetailsUrl(LocalDate date, double latitude, double longitude) {
        return String.format(Locale.US, "https://www.timeanddate.com/eclipse/in/@%.5f,%.5f?iso=%s",
                latitude, longitude, date.format(DateTimeFormatter.BASIC_ISO_DATE));
    }

    private static final class Contact {
        final long time;
        final double elevation;
        final double longitude;
        final double latitude;
        final double horizon;
        final double separationX;
        final double separationY;
        final double moonRadius;
        final double sunRadius;

        Contact(long time, double elevation, double longitude, double latitude, double horizon,
                double separationX, double separationY, double moonRadius, double sunRadius) {
            this.time = time;
            this.elevation = elevation;
            this.longitude = longitude;
            this.latitude = latitude;
            this.horizon = horizon;
            this.separationX = separationX;
            this.separationY = separationY;
            this.moonRadius = moonRadius;
            this.sunRadius = sunRadius;
        }
    }

    private EclipseCatalog() {}

    /** The eclipse's name as seen from the place, with what it is elsewhere when it is only partial here. */
    public static String label(Context context, Event event) {
        String name = typeLabel(context, event.type);
        if (event.centralElsewhere == null || !"Partial solar eclipse".equals(event.type)) return name;
        int elsewhere;
        switch (event.centralElsewhere) {
            case "A": elsewhere = R.string.eclipse_annular_elsewhere; break;
            case "T": elsewhere = R.string.eclipse_total_elsewhere; break;
            case "H": elsewhere = R.string.eclipse_hybrid_elsewhere; break;
            default: return name;
        }
        return name + " (" + context.getString(elsewhere) + ")";
    }

    public static String typeLabel(Context context, String type) {
        switch (type) {
            case "Partial solar eclipse": return context.getString(R.string.eclipse_partial_solar);
            case "Annular solar eclipse": return context.getString(R.string.eclipse_annular_solar);
            case "Total solar eclipse": return context.getString(R.string.eclipse_total_solar);
            case "Hybrid solar eclipse": return context.getString(R.string.eclipse_hybrid_solar);
            case "Partial lunar eclipse": return context.getString(R.string.eclipse_partial_lunar);
            case "Total lunar eclipse": return context.getString(R.string.eclipse_total_lunar);
            case "Penumbral lunar eclipse": return context.getString(R.string.eclipse_penumbral_lunar);
            default: return type;
        }
    }

    public static int yearsPerRequest(boolean lunar) {
        return lunar ? 3 : 10;
    }

    public static List<Event> upcoming(Context context, boolean lunar, int year, double latitude, double longitude,
                                Instant now) throws Exception {
        if (!lunar) {
            List<Event> result = new ArrayList<>();
            LocalDate start = LocalDate.of(year, 1, 1);
            LocalDate end = start.plusYears(yearsPerRequest(false));
            for (SolarEclipses.Elements elements : SolarEclipses.catalog(context).subMap(start, true, end, false).values()) {
                Event event = elements.at(latitude, longitude);
                if (event != null && !event.end.isBefore(now)) result.add(event);
            }
            return result;
        }
        JSONArray rows = lunarRows(context);
        List<Event> result = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            int eventYear = LocalDate.parse(row.getString("calendarDate")).getYear();
            if (eventYear < year || eventYear >= year + yearsPerRequest(true)) continue;
            Event event = visibleEvent(row, true, latitude, longitude);
            if (event != null && !event.end.isBefore(now)) result.add(event);
        }
        result.sort(Comparator.comparing(event -> event.start));
        return result;
    }

    public static Event atDate(Context context, LocalDate date, boolean lunar, double latitude, double longitude)
            throws Exception {
        if (!lunar) {
            SolarEclipses.Elements elements = SolarEclipses.catalog(context).get(date);
            return elements == null ? null : elements.at(latitude, longitude);
        }
        JSONArray rows = lunarRows(context);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            if (date.toString().equals(row.getString("calendarDate"))) {
                return visibleEvent(row, true, latitude, longitude);
            }
        }
        return null;
    }

    private static synchronized JSONArray lunarRows(Context context) throws IOException, org.json.JSONException {
        if (lunarContacts != null) return lunarContacts;
        try (InputStream stream = context.getAssets().open("lunar-eclipse-contacts.json");
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = stream.read(buffer)) != -1) bytes.write(buffer, 0, count);
            lunarContacts = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8))
                    .getJSONArray("events");
            return lunarContacts;
        }
    }

    public static String centralPhaseDuration(Context context, Event event) {
        boolean annular = event.annularitySeconds > 0;
        long seconds = annular ? event.annularitySeconds : event.totalitySeconds;
        if (seconds <= 0) return null;
        if (seconds >= 3600) {
            return context.getString(annular ? R.string.annularity_hours : R.string.totality_hours,
                    seconds / 3600, seconds / 60 % 60, seconds % 60);
        }
        return context.getString(annular ? R.string.annularity_minutes : R.string.totality_minutes,
                seconds / 60, seconds % 60);
    }

    static Event visibleEvent(JSONObject row, boolean lunar, double latitude, double longitude) throws org.json.JSONException {
        JSONObject events = row.optJSONObject("events");
        if (events == null) return null;
        Contact start = contact(events.optJSONObject("P1"), lunar, latitude, longitude);
        Contact end = contact(events.optJSONObject(lunar ? "P2" : "P4"), lunar, latitude, longitude);
        Contact peak = contact(events.optJSONObject("greatest"), lunar, latitude, longitude);
        if (start == null || end == null || peak == null) return null;

        List<Contact> contacts = new ArrayList<>();
        contacts.add(start);
        contacts.add(peak);
        contacts.add(end);
        for (String key : new String[]{"U1", "U2", "U3", "U4"}) {
            Contact contact = contact(events.optJSONObject(key), lunar, latitude, longitude);
            if (contact != null && contact.time > start.time && contact.time < end.time) contacts.add(contact);
        }
        contacts.sort(Comparator.comparingLong(contact -> contact.time));
        long visibleStart = -1;
        long visibleEnd = -1;
        int segment = 0;
        long previousTime = start.time;
        boolean previousVisible = altitude(start, start, previousTime, lunar, latitude, longitude) >= 0;
        if (previousVisible) visibleStart = start.time;
        for (long time = Math.min(start.time + 60, end.time); time > previousTime; time = Math.min(time + 60, end.time)) {
            while (segment + 1 < contacts.size() - 1 && contacts.get(segment + 1).time <= time) segment++;
            boolean visible = altitude(contacts.get(segment), contacts.get(segment + 1), time, lunar, latitude, longitude) >= 0;
            if (visible != previousVisible) {
                long crossing = crossing(contacts, segment, previousTime, time, lunar, latitude, longitude, visible);
                if (visible) {
                    if (visibleStart < 0) visibleStart = crossing;
                } else {
                    visibleEnd = crossing;
                }
            }
            if (visible && time == end.time) visibleEnd = end.time;
            previousVisible = visible;
            previousTime = time;
        }
        if (visibleStart < 0 || visibleEnd <= visibleStart) return null;

        long bestVisible = Math.max(visibleStart, Math.min(peak.time, visibleEnd));
        boolean estimatedPeak = bestVisible != peak.time;
        String type = eclipseType(row.optString("type"), lunar, !estimatedPeak);
        Contact before = contacts.get(0);
        Contact after = contacts.get(1);
        for (int i = 1; i < contacts.size() - 1 && after.time < bestVisible; i++) {
            before = after;
            after = contacts.get(i + 1);
        }
        double fraction = after.time == before.time ? 0 : (double) (bestVisible - before.time) / (after.time - before.time);
        double x = interpolate(before.separationX, after.separationX, fraction);
        double y = interpolate(before.separationY, after.separationY, fraction);
        double separation = Math.hypot(x, y);
        if (lunar && separation > 0) {
            // Seen from the ground the shadow also turns around the Moon between two contacts, and a straight
            // line would bring it too close: its distance follows from its even motion past the closest point.
            double exact = separationAt(before, after, peak.time, bestVisible);
            x *= exact / separation;
            y *= exact / separation;
            separation = exact;
        }
        double moonRadius = interpolate(before.moonRadius, after.moonRadius, fraction);
        double diskRadius = lunar ? moonRadius : interpolate(before.sunRadius, after.sunRadius, fraction);
        double shadowRadius = moonRadius;
        boolean penumbral = false;
        double obscuration;
        if (lunar) {
            JSONObject radius = row.optJSONObject("radius");
            double umbra = radius == null ? Double.NaN : radius.optDouble("umbra");
            double penumbra = radius == null ? Double.NaN : radius.optDouble("penumbra");
            shadowRadius = umbra;
            obscuration = diskCoverage(diskRadius, shadowRadius, separation);
            penumbral = type.startsWith("Penumbral") || obscuration == 0;
            if (penumbral) {
                shadowRadius = penumbra;
                obscuration = diskCoverage(diskRadius, shadowRadius, separation);
                type = "Penumbral lunar eclipse";
            } else if (estimatedPeak && obscuration < 99.95) {
                type = "Partial lunar eclipse";
            }
        } else {
            obscuration = row.optDouble("obscuration");
            if (estimatedPeak || !Double.isFinite(obscuration)) {
                obscuration = diskCoverage(diskRadius, shadowRadius, separation);
            }
        }
        long totalitySeconds = 0;
        if (row.optString("type").toLowerCase(Locale.ROOT).contains("total")) {
            Contact totalityStart = contact(events.optJSONObject(lunar ? "U2" : "U1"), lunar, latitude, longitude);
            Contact totalityEnd = contact(events.optJSONObject(lunar ? "U3" : "U4"), lunar, latitude, longitude);
            if (totalityStart != null && totalityEnd != null) {
                totalitySeconds = Math.max(0, Math.min(visibleEnd, totalityEnd.time)
                        - Math.max(visibleStart, totalityStart.time));
                if (totalitySeconds > 0) type = eclipseType(row.optString("type"), lunar, true);
            }
        }
        String date = row.optString("calendarDate");
        LocalDate catalogDate = date.isEmpty()
                ? Instant.ofEpochSecond(peak.time).atOffset(ZoneOffset.UTC).toLocalDate() : LocalDate.parse(date);
        return new Event(type, visibleStart, bestVisible, visibleEnd, visibleStart > start.time || visibleEnd < end.time,
                lunar, penumbral, estimatedPeak, obscuration, totalitySeconds, 0, x / diskRadius, y / diskRadius,
                shadowRadius / diskRadius, catalogDate, contacts);
    }

    private static Contact contact(JSONObject event, boolean lunar, double latitude, double longitude) throws org.json.JSONException {
        if (event == null || event.optString("date").isEmpty()) return null;
        long time = LocalDateTime.parse(event.optString("date")).toEpochSecond(ZoneOffset.UTC);
        JSONObject moon = event.optJSONObject("Moon");
        if (!lunar) {
            JSONObject sun = event.optJSONObject("Sun");
            if (sun == null || !Double.isFinite(sun.optDouble("elevation"))) return null;
            double sunRadius = sun.optDouble("radius", .266);
            double elevation = sun.optDouble("elevation");
            double moonElevation = moon == null ? Double.NaN : moon.optDouble("elevation");
            double azimuthDifference = moon == null ? Double.NaN : moon.optDouble("azimuth") - sun.optDouble("azimuth");
            double x = azimuthOffset(azimuthDifference, elevation, moonElevation);
            return new Contact(time, elevation, 0, 0, -REFRACTION_DEGREES - sunRadius,
                    x, moonElevation - elevation, moon == null ? Double.NaN : moon.optDouble("radius"), sunRadius);
        }
        JSONObject zenith = event.optJSONObject("zenith");
        JSONObject geometry = zenith == null ? null : zenith.optJSONObject("geometry");
        JSONArray point = geometry == null ? null : geometry.optJSONArray("coordinates");
        if (moon == null || point == null || !Double.isFinite(point.optDouble(0)) || !Double.isFinite(point.optDouble(1))) return null;
        double moonRadius = moon.optDouble("radius", .26);
        double horizon = moon.optDouble("parallax", .95) - moonRadius - REFRACTION_DEGREES;
        double moonLongitude = point.getDouble(0);
        double moonLatitude = point.getDouble(1);
        double axis = event.optDouble("axis");
        JSONObject sun = event.optJSONObject("Sun");
        double x = Double.NaN;
        double y = Double.NaN;
        if (sun != null) {
            double shadowLongitude = moonLongitude + Math.IEEEremainder((sun.optDouble("RA") - moon.optDouble("RA")) * 15 + 180, 360);
            double[] moonAngles = horizontal(moonLatitude, moonLongitude, latitude, longitude);
            double[] shadowAngles = horizontal(-sun.optDouble("DEC"), shadowLongitude, latitude, longitude);
            x = azimuthOffset(shadowAngles[0] - moonAngles[0], moonAngles[1], shadowAngles[1]);
            y = shadowAngles[1] - moonAngles[1];
            double projected = Math.hypot(x, y);
            if (projected > 0) {
                x *= axis / projected;
                y *= axis / projected;
            }
        }
        // Preserve the shadow separation if the position angle is unavailable.
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            x = axis;
            y = 0;
        }
        return new Contact(time, 0, moonLongitude, moonLatitude, horizon, x, y, moonRadius, Double.NaN);
    }

    private static double azimuthOffset(double deltaAzimuth, double firstElevation, double secondElevation) {
        return Math.IEEEremainder(deltaAzimuth, 360) * Math.cos(Math.toRadians((firstElevation + secondElevation) / 2));
    }

    private static double[] horizontal(double targetLatitude, double targetLongitude, double latitude, double longitude) {
        double declination = Math.toRadians(targetLatitude);
        double observer = Math.toRadians(latitude);
        double offset = Math.toRadians(targetLongitude - longitude);
        double east = Math.cos(declination) * Math.sin(offset);
        double north = Math.cos(observer) * Math.sin(declination) - Math.sin(observer) * Math.cos(declination) * Math.cos(offset);
        double up = Math.sin(observer) * Math.sin(declination) + Math.cos(observer) * Math.cos(declination) * Math.cos(offset);
        return new double[]{Math.toDegrees(Math.atan2(east, north)), Math.toDegrees(Math.atan2(up, Math.hypot(east, north)))};
    }

    static double diskCoverage(double disk, double shadow, double distance) {
        if (!Double.isFinite(disk) || !Double.isFinite(shadow) || !Double.isFinite(distance) || disk <= 0 || shadow <= 0) return Double.NaN;
        if (distance >= disk + shadow) return 0;
        if (distance <= Math.abs(disk - shadow)) return 100 * Math.pow(Math.min(disk, shadow) / disk, 2);
        double d2 = distance * distance;
        double a2 = disk * disk;
        double b2 = shadow * shadow;
        double sectorA = Math.acos(Math.max(-1, Math.min(1, (d2 + a2 - b2) / (2 * distance * disk))));
        double sectorB = Math.acos(Math.max(-1, Math.min(1, (d2 + b2 - a2) / (2 * distance * shadow))));
        double area = a2 * (sectorA - Math.sin(2 * sectorA) / 2)
                + b2 * (sectorB - Math.sin(2 * sectorB) / 2);
        return Math.max(0, Math.min(100, 100 * area / (Math.PI * a2)));
    }

    private static long crossing(List<Contact> contacts, int segment, long low, long high,
                                 boolean lunar, double latitude, double longitude, boolean rises) {
        while (high - low > 1) {
            long middle = (low + high) / 2;
            while (segment > 0 && contacts.get(segment).time > middle) segment--;
            while (segment + 1 < contacts.size() - 1 && contacts.get(segment + 1).time <= middle) segment++;
            boolean above = altitude(contacts.get(segment), contacts.get(segment + 1), middle, lunar, latitude, longitude) >= 0;
            if (above == rises) high = middle;
            else low = middle;
        }
        return high;
    }

    private static double altitude(Contact first, Contact last, long time, boolean lunar, double latitude, double longitude) {
        double progress = last.time == first.time ? 0 : (double) (time - first.time) / (last.time - first.time);
        double horizon = interpolate(first.horizon, last.horizon, progress);
        if (!lunar) return interpolate(first.elevation, last.elevation, progress) - horizon;

        // Interpolate the sublunar point through the published eclipse contacts.
        double lon = first.longitude + Math.IEEEremainder(last.longitude - first.longitude, 360) * progress;
        double declination = Math.toRadians(interpolate(first.latitude, last.latitude, progress));
        double observer = Math.toRadians(latitude);
        double hourAngle = Math.toRadians(longitude - lon);
        double sine = Math.sin(observer) * Math.sin(declination)
                + Math.cos(observer) * Math.cos(declination) * Math.cos(hourAngle);
        return Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, sine)))) - horizon;
    }

    private static double separationAt(Contact before, Contact after, long closest, long time) {
        double first = Math.pow(before.time - closest, 2), last = Math.pow(after.time - closest, 2);
        double fraction = first == last ? 0 : (Math.pow(time - closest, 2) - first) / (last - first);
        return Math.sqrt(interpolate(Math.pow(Math.hypot(before.separationX, before.separationY), 2),
                Math.pow(Math.hypot(after.separationX, after.separationY), 2), fraction));
    }

    private static double interpolate(double first, double last, double progress) {
        return first + (last - first) * progress;
    }

    private static String eclipseType(String type, boolean lunar, boolean visibleMaximum) {
        String code = type.toLowerCase(Locale.ROOT);
        String kind;
        if (code.contains("penumbral")) kind = "Penumbral";
        else if (!lunar && !visibleMaximum) kind = "Partial";
        else if (code.contains("annular")) kind = "Annular";
        else if (code.contains("hybrid")) kind = "Hybrid";
        else if (code.contains("total")) kind = "Total";
        else kind = "Partial";
        return kind + (lunar ? " lunar eclipse" : " solar eclipse");
    }

}
