package it.skynow.app.ui;

/** Shared base colors for severity, brightness, and status indicators. */
public final class SignalColors {

    private SignalColors() {}

    public static int tint(int color) {
        return (color & 0x00ffffff) | 0x40000000;
    }
}
