package it.skynow.app.notifications;

import it.skynow.app.weather.WeatherWarning;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class WeatherAlertRule {
    private WeatherAlertRule() {}

    static int severity(WeatherWarning warning) {
        String level = warning.event.toLowerCase(Locale.ROOT).split(" ", 2)[0];
        return switch (level) {
            case "yellow" -> 1;
            case "orange" -> 2;
            case "red" -> 3;
            default -> 0;
        };
    }

    // Ignore changes to expiry and color: a raised severity is handled separately.
    static String key(WeatherWarning warning) {
        String hazard = warning.event.toLowerCase(Locale.ROOT).substring(warning.event.indexOf(' ') + 1);
        return canonicalKey(warning.source + "|" + warning.area + "|" + hazard + "|" + warning.start);
    }

    /** The same affected areas may be returned in a different order by the official feed. */
    static String canonicalKey(String key) {
        String[] parts = key.split("\\|", 4);
        if (parts.length != 4) return key;
        String[] areas = parts[1].split(", ");
        Arrays.sort(areas);
        parts[1] = String.join(", ", areas);
        return String.join("|", parts);
    }

    static long mergeHistory(long first, long second) {
        return Math.max(first / 10, second / 10) * 10 + Math.max(first % 10, second % 10);
    }

    /** Only the strongest current version of each warning should be delivered in a single check. */
    static Map<String, WeatherWarning> activeWarnings(List<WeatherWarning> warnings, Instant now) {
        Map<String, WeatherWarning> result = new LinkedHashMap<>();
        for (WeatherWarning warning : warnings) {
            if (severity(warning) == 0 || !now.isBefore(warning.expires)) continue;
            result.merge(key(warning), warning, (first, second) -> {
                int firstLevel = severity(first);
                int secondLevel = severity(second);
                if (firstLevel != secondLevel) return firstLevel > secondLevel ? first : second;
                return first.expires.isAfter(second.expires) ? first : second;
            });
        }
        return result;
    }

    static boolean shouldNotify(WeatherWarning warning, Instant now, int threshold, int previousSeverity,
                                boolean established) {
        int severity = severity(warning);
        return established && threshold > 0 && severity >= threshold && severity > previousSeverity
                && now.isBefore(warning.expires);
    }
}
