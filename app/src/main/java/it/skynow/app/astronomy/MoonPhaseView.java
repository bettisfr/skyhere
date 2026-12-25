package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import it.skynow.app.R;

/** The Moon with its phase, drawn like everywhere else in the app. */
public final class MoonPhaseView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path dark = new Path();
    private final DiagramBodies bodies;
    private final RectF disk = new RectF();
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

        int saved = canvas.save();
        // From the southern hemisphere the Moon is upside down.
        if (southern) canvas.rotate(180, x, y);
        bodies.draw(canvas, "Moon", x, y, radius);
        canvas.restoreToCount(saved);
        double terminator = Math.cos(2 * Math.PI * phase);
        float side = (phase < .5) != southern ? 1 : -1;
        disk.set(x - radius, y - radius, x + radius, y + radius);
        dark.reset();
        dark.arcTo(disk, -90, -side * 180, true);
        for (int i = 1; i <= 48; i++) {
            double t = 1 - i / 24.0;
            float dx = (float) (side * terminator * radius * Math.sqrt(Math.max(0, 1 - t * t)));
            dark.lineTo(x + dx, y + (float) t * radius);
        }
        dark.close();
        // The dark part shows faintly, as with earthshine.
        paint.setColor(getContext().getColor(R.color.moon_phase_shadow) & 0xffffff | 0xe0000000);
        canvas.drawPath(dark, paint);
    }
}
