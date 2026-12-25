package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import it.skynow.app.R;
import it.skynow.app.ui.SkyReticle;

/** Where the phone points, drawn on a round chart of the sky. */
final class PhoneAim {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float density;
    private final int card, ink;
    private double azimuth = Double.NaN, elevation = Double.NaN;

    PhoneAim(Context context) {
        density = context.getResources().getDisplayMetrics().density;
        card = context.getColor(R.color.sky_card);
        ink = context.getColor(R.color.sky_text);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Returns whether the chart has to be drawn again. */
    boolean set(double azimuth, double elevation) {
        if (Double.compare(this.azimuth, azimuth) == 0 && Double.compare(this.elevation, elevation) == 0) return false;
        this.azimuth = azimuth;
        this.elevation = elevation;
        return true;
    }

    void draw(Canvas canvas, float centerX, float centerY, float radius) {
        if (!Double.isFinite(azimuth) || !Double.isFinite(elevation)) return;
        if (elevation < 0) {
            drawBelowHorizon(canvas, centerX, centerY, radius);
            return;
        }
        double angle = Math.toRadians(azimuth);
        float distance = radius * (float) Math.max(0, 1 - elevation / 90);
        SkyReticle.draw(canvas, paint, centerX + distance * (float) Math.sin(angle),
                centerY - distance * (float) Math.cos(angle), density, card, ink);
    }

    /** While the phone points below the horizon, an arrow at the rim shows which way it faces. */
    private void drawBelowHorizon(Canvas canvas, float centerX, float centerY, float radius) {
        canvas.save();
        canvas.rotate((float) azimuth, centerX, centerY);
        canvas.translate(centerX, centerY - radius);
        path.rewind();
        path.moveTo(0, 2 * density);
        path.lineTo(-8 * density, 18 * density);
        path.lineTo(0, 14 * density);
        path.lineTo(8 * density, 18 * density);
        path.close();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4 * density);
        paint.setColor(card);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ink);
        canvas.drawPath(path, paint);
        canvas.restore();
    }
}
