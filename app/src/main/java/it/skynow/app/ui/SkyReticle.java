package it.skynow.app.ui;

import android.graphics.Canvas;
import android.graphics.Paint;

/** The aiming reticle shared by the compass and sky trajectories. */
public final class SkyReticle {
    private SkyReticle() {}

    public static void draw(Canvas canvas, Paint paint, float x, float y, float density, int halo, int color) {
        canvas.save();
        canvas.translate(x, y);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4 * density);
        paint.setColor(halo);
        shape(canvas, paint, density);
        paint.setStrokeWidth(1.8f * density);
        paint.setColor(color);
        shape(canvas, paint, density);
        canvas.restore();
    }

    private static void shape(Canvas canvas, Paint paint, float density) {
        float inner = 4 * density;
        float outer = 12 * density;
        canvas.drawCircle(0, 0, 8 * density, paint);
        canvas.drawLine(-outer, 0, -inner, 0, paint);
        canvas.drawLine(inner, 0, outer, 0, paint);
        canvas.drawLine(0, -outer, 0, -inner, paint);
        canvas.drawLine(0, inner, 0, outer, paint);
    }
}
