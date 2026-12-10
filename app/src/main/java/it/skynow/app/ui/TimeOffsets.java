package it.skynow.app.ui;

/** Offsets from UTC and differences between clocks, written for people. */
public final class TimeOffsets {
    private TimeOffsets() {}

    /** "UTC", "UTC+3", "UTC−5" or "UTC+5:30". */
    public static String utc(int seconds) {
        if (seconds == 0) return "UTC";
        int minutes = Math.abs(seconds) / 60;
        String sign = seconds < 0 ? "−" : "+";
        return minutes % 60 == 0 ? "UTC" + sign + minutes / 60
                : String.format(java.util.Locale.ROOT, "UTC%s%d:%02d", sign, minutes / 60, minutes % 60);
    }

    /** "+6 h", "−5 h 30 min": the signed difference of {@code seconds}. */
    public static String difference(int seconds) {
        int minutes = Math.abs(seconds) / 60;
        String size = minutes % 60 == 0 ? minutes / 60 + " h" : minutes / 60 + " h " + minutes % 60 + " min";
        return (seconds < 0 ? "−" : "+") + size;
    }
}
