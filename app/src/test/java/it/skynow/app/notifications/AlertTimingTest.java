package it.skynow.app.notifications;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AlertTimingTest {
    private static final long START = 1_796_141_270L;
    private static final long END = START + 300;
    private static final long LEAD = 600;

    @Test public void alertsLeadTimeBeforeTheStart() {
        long now = (START - 3600) * 1000;
        assertEquals((START - LEAD) * 1000, AlertTiming.trigger(START, END, LEAD, now, false));
    }

    @Test public void overdueAlertIsDueAtOnceWhileTheEventLasts() {
        // The alert time has passed, before the start and during the event.
        long beforeStart = (START - 60) * 1000;
        assertEquals(beforeStart, AlertTiming.trigger(START, END, LEAD, beforeStart, false));
        long during = (START + 120) * 1000;
        assertEquals(during, AlertTiming.trigger(START, END, LEAD, during, false));
    }

    @Test public void noAlertOnceShownOrOver() {
        assertEquals(AlertTiming.NONE, AlertTiming.trigger(START, END, LEAD, (START - 60) * 1000, true));
        assertEquals(AlertTiming.NONE, AlertTiming.trigger(START, END, LEAD, (END + 1) * 1000, false));
    }
}
