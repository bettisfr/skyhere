package it.skynow.app.notifications;

/** When to alert for an ISS pass, eclipse or transit. */
final class AlertTiming {
    /** No alert is due for the event. */
    static final long NONE = -1;

    private AlertTiming() {}

    /**
     * The time in milliseconds to alert for an event visible from {@code startSecond} to {@code endSecond},
     * {@code leadSeconds} before it starts, or {@link #NONE}.
     *
     * <p>An alert whose time has passed is due at once while the event lasts, unless it was already shown:
     * rescheduling must not drop an alarm that Android was still holding back.
     */
    static long trigger(long startSecond, long endSecond, long leadSeconds, long nowMillis, boolean shown) {
        if (shown || nowMillis > endSecond * 1000) return NONE;
        return Math.max((startSecond - leadSeconds) * 1000, nowMillis);
    }
}
