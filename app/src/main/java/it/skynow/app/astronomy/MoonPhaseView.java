package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/** The Moon with its phase, drawn like everywhere else in the app. */
public final class MoonPhaseView extends View {
    private final DiagramBodies bodies;
    private final double phase;
    private final boolean southern;

    public MoonPhaseView(Context context, double phase, boolean southern) {
        super(context);
        bodies = new DiagramBodies(context);
        this.phase = phase;
        this.southern = southern;
    }

    public static double illumination(double phase) {
        return (1 - Math.cos(2 * Math.PI * phase)) / 2;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        float radius = Math.max(0, Math.min(x, y) - 1);
        if (radius == 0) return;

        // The waxing Moon is lit on the right, or on the left from the southern hemisphere, where it is upside down.
        bodies.moon(canvas, x, y, radius, phase, (phase < .5) != southern ? 0 : 180, southern ? 90 : -90);
    }
}
