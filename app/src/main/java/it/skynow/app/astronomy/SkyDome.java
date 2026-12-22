package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import it.skynow.app.R;
import java.util.Random;

/** The sky behind a track, seen as a map: the horizon is the rim, the zenith the centre, north is up. */
final class SkyDome {
    static final int NIGHT = 0xff0f1a33, DAY = 0xff3b76b8;
    private static final int STARS = 110;
    private static final int GRID = 0x40ffffff;
    private static final int GRID_TEXT = 0xccffffff;

    private final boolean day;
    private final Paint paint;
    private final float density;
    private final int north, ink, muted;
    private final float[] stars = new float[STARS * 3];
    private Shader sky;
    private float skyX, skyY, skyRadius;

    SkyDome(Context context, boolean day) {
        this.day = day;
        paint = it.skynow.app.ui.SkyFonts.paint(context);
        density = context.getResources().getDisplayMetrics().density;
        north = context.getColor(R.color.signal_red);
        ink = context.getColor(R.color.sky_text);
        muted = context.getColor(R.color.sky_muted);
        Random random = new Random(11);
        for (int i = 0; i < stars.length; i += 3) {
            double angle = random.nextDouble() * 2 * Math.PI;
            double distance = Math.sqrt(random.nextDouble()) * .98;
            stars[i] = (float) (distance * Math.cos(angle));
            stars[i + 1] = (float) (distance * Math.sin(angle));
            stars[i + 2] = .4f + random.nextFloat() * .7f;
        }
    }

    /** A colour of the sky, to set marks apart from what is under them. */
    int color() {
        return day ? DAY : NIGHT;
    }

    void draw(Canvas canvas, float x, float y, float radius, String[] compass) {
        if (sky == null || skyX != x || skyY != y || skyRadius != radius) {
            skyX = x;
            skyY = y;
            skyRadius = radius;
            int[] colors = day ? new int[]{0xff2f69ad, 0xff3b76b8, 0xff6da3d6} : new int[]{0xff0a1226, NIGHT, 0xff2b3d69};
            sky = new RadialGradient(x, y, radius, colors, new float[]{0, .6f, 1}, Shader.TileMode.CLAMP);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff000000);
        paint.setShader(sky);
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
        if (!day) {
            for (int i = 0; i < stars.length; i += 3) {
                paint.setColor(i % 4 == 0 ? 0xa6ffffff : 0x59ffffff);
                canvas.drawCircle(x + stars[i] * radius, y + stars[i + 1] * radius, stars[i + 2] * density, paint);
            }
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setColor(GRID);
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
        paint.setColor(GRID_TEXT);
        canvas.drawText("90°", x + 12 * density, y - 4 * density, paint);
        canvas.drawText("60°", x + 12 * density, y - radius / 3 - 4 * density, paint);
        canvas.drawText("30°", x + 12 * density, y - radius * 2 / 3 - 4 * density, paint);
    }

    /** The horizon, with a tick every 10 degrees and a longer one every 30. */
    private void drawRim(Canvas canvas, float x, float y, float radius) {
        paint.setColor(muted);
        paint.setStrokeWidth(1.5f * density);
        canvas.drawCircle(x, y, radius, paint);
        paint.setColor(0xd9ffffff);
        for (int degrees = 0; degrees < 360; degrees += 10) {
            boolean major = degrees % 30 == 0;
            float outer = radius - density;
            float inner = outer - (major ? 7 : 4) * density;
            float dx = (float) Math.sin(Math.toRadians(degrees));
            float dy = -(float) Math.cos(Math.toRadians(degrees));
            paint.setStrokeWidth((major ? 1.6f : .9f) * density);
            canvas.drawLine(x + dx * inner, y + dy * inner, x + dx * outer, y + dy * outer, paint);
        }
    }
}
