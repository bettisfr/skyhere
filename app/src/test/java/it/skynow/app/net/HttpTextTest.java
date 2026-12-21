package it.skynow.app.net;

import java.io.InterruptedIOException;
import org.junit.Test;
import static org.junit.Assert.*;

public class HttpTextTest {
    @Test public void cancelledThreadDoesNotOpenAnotherConnection() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(InterruptedIOException.class, () -> HttpText.read("not-a-url"));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
