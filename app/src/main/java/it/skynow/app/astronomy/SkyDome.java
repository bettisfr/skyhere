package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import it.skynow.app.R;

/** The sky behind a track, seen as a map: the horizon is the rim, the zenith the centre, north is up. */
final class SkyDome {
    private final Paint paint;
    private final float density;
    private final int zenith, horizon, north, ink, muted;
    private Shader sky;
    private float skyX, skyY, skyRadius;

    SkyDome(Context context) {
        paint = it.skynow.app.ui.SkyFonts.paint(context);
        density = context.getResources().getDisplayMetrics().density;
        zenith = context.getColor(R.color.sky_card);
        horizon = context.getColor(R.color.sky_dome_horizon);
        north = context.getColor(R.color.signal_red);
        ink = context.getColor(R.color.sky_text);
        muted = context.getColor(R.color.sky_muted);
    }

    void draw(Canvas canvas, float x, float y, float radius, String[] compass) {
        if (sky == null || skyX != x || skyY != y || skyRadius != radius) {
            skyX = x;
            skyY = y;
            skyRadius = radius;
            sky = new RadialGradient(x, y, radius, zenith, horizon, Shader.TileMode.CLAMP);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff000000);
        paint.setShader(sky);
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setColor(muted);
        paint.setAlpha(60);
        canvas.drawCircle(x, y, radius / 3, paint);
        canvas.drawCircle(x, y, radius * 2 / 3, paint);
        canvas.drawLine(x - radius, y, x + radius, y, paint);
        canvas.drawLine(x, y - radius, x, y + radius, paint);
        drawRim(canvas, x, y, radius);

        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(15 * density);
        for (int i = 0; i < compass.length; i++) {
            double angle = Math.PI / 2 * i;
            float distance = radius + 15 * density;
            paint.setColor(i == 0 ? north : ink);
            canvas.drawText(compass[i], x + distance * (float) Math.sin(angle),
                    y - distance * (float) Math.cos(angle) - (paint.ascent() + paint.descent()) / 2, paint);
        }
        paint.setTextSize(10 * density);
        paint.setColor(muted);
        canvas.drawText("90°", x + 12 * density, y - 4 * density, paint);
        canvas.drawText("60°", x + 12 * density, y - radius / 3 - 4 * density, paint);
        canvas.drawText("30°", x + 12 * density, y - radius * 2 / 3 - 4 * density, paint);
    }

    /** The horizon, with a tick every 10 degrees and a longer one every 30. */
    private void drawRim(Canvas canvas, float x, float y, float radius) {
        paint.setColor(muted);
        paint.setAlpha(150);
        paint.setStrokeWidth(1.2f * density);
        canvas.drawCircle(x, y, radius, paint);
        for (int degrees = 0; degrees < 360; degrees += 10) {
            boolean major = degrees % 30 == 0;
            float inner = radius - (major ? 7 : 4) * density;
            float dx = (float) Math.sin(Math.toRadians(degrees));
            float dy = -(float) Math.cos(Math.toRadians(degrees));
            paint.setStrokeWidth((major ? 1.4f : .8f) * density);
            canvas.drawLine(x + dx * inner, y + dy * inner, x + dx * radius, y + dy * radius, paint);
        }
    }
}
