package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import it.skynow.app.R;

/**
 * The nearest and farthest points of Earth's orbit around the Sun, or of the Moon's around Earth: either the orbit
 * with both distances, or the size of the Sun or Moon in the sky at each, in true proportion.
 */
public final class ApsisDiagram extends View {
    private static final float MAX_WIDTH = 400;
    /** The drawn orbit is far more stretched than the real ones, 0.017 and 0.055, which would look like circles. */
    private static final double ECCENTRICITY = .24;
    /** The orbit is seen from the north and a little from the side. */
    private static final float SQUASH = .56f;
    /** Positions at equal intervals of time. */
    private static final int MOMENTS = 24, MIDDLE = 5;
    private static final float DISC = 58;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DiagramBodies drawings;
    private final float density;
    private final boolean moon, size, near;
    private final double ratio;
    /** For the nearest and the farthest point: its name, and the distance or the apparent diameter. */
    private final String[] names, values;
    private final String note;

    /**
     * @param size  the apparent size instead of the orbit
     * @param near  whether the event is the nearest point
     * @param ratio the nearest distance over the farthest
     */
    public ApsisDiagram(Context context, boolean moon, boolean size, boolean near, double ratio,
                        String[] names, String[] values, String note) {
        super(context);
        this.moon = moon;
        this.size = size;
        this.near = near;
        this.ratio = ratio;
        this.names = names;
        this.values = values;
        this.note = note;
        drawings = new DiagramBodies(context);
        density = getResources().getDisplayMetrics().density;
    }

    /** Height that suits the drawing, in dp. */
    public int height() {
        return size ? 168 : 212;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int saved = canvas.save();
        canvas.scale(density, density);
        float width = getWidth() / density;
        float drawn = Math.min(width, MAX_WIDTH);
        canvas.translate((width - drawn) / 2, 0);
        if (size) drawSize(canvas, drawn);
        else drawOrbit(canvas, drawn);
        label(canvas, note, drawn - 12, height() - 9, Paint.Align.RIGHT, 10, R.color.sky_muted, false);
        canvas.restoreToCount(saved);
    }

    private void drawOrbit(Canvas canvas, float width) {
        float half = width / 2 - 26;
        float x = width / 2;
        float y = 99;
        // The nearest point is at the left, so the Sun or Earth is left of the middle.
        float focus = x - half * (float) ECCENTRICITY;
        float tall = half * (float) Math.sqrt(1 - ECCENTRICITY * ECCENTRICITY) * SQUASH;
        int accent = getContext().getColor(R.color.sky_accent);
        int outline = getContext().getColor(R.color.sky_path_outline);

        stroke(1.2f, outline & 0xffffff | 0x90000000);
        canvas.drawOval(x - half, y - tall, x + half, y + tall, paint);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < MOMENTS; i++) {
            if (i == 0 || i == MOMENTS / 2) continue;
            double eccentric = SkyPosition.eccentricAnomaly(2 * Math.PI * i / MOMENTS, ECCENTRICITY);
            float dotX = x - half * (float) Math.cos(eccentric);
            float dotY = y + tall * (float) Math.sin(eccentric);
            // An arrow takes the place of the dot nearest to the middle, on each side: counterclockwise, as seen
            // from the north.
            if (i == MIDDLE || i == MOMENTS - MIDDLE) {
                arrow(canvas, dotX, dotY, i == MIDDLE ? 1 : -1, accent);
                continue;
            }
            paint.setColor(outline);
            canvas.drawCircle(dotX, dotY, 2.2f, paint);
        }

        float centre = moon ? 15 : 17;
        float body = moon ? 9 : 11;
        for (int i = 0; i < 2; i++) {
            boolean nearest = i == 0;
            boolean event = nearest == near;
            float end = nearest ? x - half : x + half;
            float side = nearest ? -1 : 1;
            int color = event ? accent : outline;
            float from = focus + side * (centre + 5);
            float to = end - side * (body + 5);
            if (!event) paint.setPathEffect(new DashPathEffect(new float[]{4, 3}, 0));
            line(canvas, from, y, to, y, event ? 2 : 1.3f, color);
            paint.setPathEffect(null);
            float middle = (from + to) / 2;
            label(canvas, names[i], middle, y - 9, Paint.Align.CENTER, 12, event ? R.color.sky_text : R.color.sky_muted, event);
            label(canvas, values[i], middle, y + 18, Paint.Align.CENTER, 12, event ? R.color.sky_accent : R.color.sky_muted, event);
            if (event) {
                drawings.glow(canvas, end, y, body * 2.1f, accent & 0xffffff | 0x70000000);
                drawBody(canvas, end, y, body, focus);
            } else {
                int layer = canvas.saveLayerAlpha(end - body - 2, y - body - 2, end + body + 2, y + body + 2, 110);
                drawBody(canvas, end, y, body, focus);
                canvas.restoreToCount(layer);
            }
        }
        drawings.draw(canvas, moon ? "Earth" : "Sun", focus, y, centre);
    }

    private void drawBody(Canvas canvas, float x, float y, float radius, float focus) {
        drawings.draw(canvas, moon ? "Moon" : "Earth", x, y, radius);
        // The Moon's night side depends on its phase, not on Earth.
        if (!moon) drawings.night(canvas, "Earth", x, y, radius, focus, y);
        else moonEdge(canvas, x, y, radius);
    }

    /** Sets the pale Moon off from a light card. */
    private void moonEdge(Canvas canvas, float x, float y, float radius) {
        stroke(1, 0xff8f98a8);
        canvas.drawCircle(x, y, radius - .5f, paint);
    }

    /** Half the disc as it looks from the nearest point beside half of it from the farthest. */
    private void drawSize(Canvas canvas, float width) {
        float x = width / 2;
        float y = 74;
        float far = DISC * (float) ratio;
        String body = moon ? "Moon" : "Sun";
        for (int i = 0; i < 2; i++) {
            canvas.save();
            canvas.clipRect(i == 0 ? 0 : x, 0, i == 0 ? x : width, 2 * y);
            canvas.translate(x, y);
            drawings.drawPlain(canvas, body, i == 0 ? DISC : far);
            if (moon) moonEdge(canvas, 0, 0, i == 0 ? DISC : far);
            canvas.restore();
        }
        int accent = getContext().getColor(R.color.sky_accent);
        // The larger size carried on around the smaller half, and where the two meet.
        stroke(1.3f, accent);
        paint.setPathEffect(new DashPathEffect(new float[]{3, 3}, 0));
        canvas.drawArc(x - DISC, y - DISC, x + DISC, y + DISC, -90, 180, false, paint);
        paint.setPathEffect(null);
        line(canvas, x, y - DISC - 6, x, y + DISC + 6, 1.3f, getContext().getColor(R.color.sky_card));
        for (int i = 0; i < 2; i++) {
            boolean event = i == 0 == near;
            float side = i == 0 ? (x - DISC) / 2 : (x + DISC + width) / 2;
            label(canvas, names[i], side, y - 2, Paint.Align.CENTER, 13, event ? R.color.sky_text : R.color.sky_muted, event);
            label(canvas, values[i], side, y + 15, Paint.Align.CENTER, 12, event ? R.color.sky_accent : R.color.sky_muted, event);
        }
    }

    private void arrow(Canvas canvas, float x, float y, int direction, int color) {
        Path head = new Path();
        head.moveTo(x + 6 * direction, y);
        head.lineTo(x - 5 * direction, y - 5);
        head.lineTo(x - 5 * direction, y + 5);
        head.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawPath(head, paint);
    }

    private void stroke(float weight, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(weight);
        paint.setColor(color);
    }

    private void line(Canvas canvas, float fromX, float fromY, float toX, float toY, float weight, int color) {
        stroke(weight, color);
        canvas.drawLine(fromX, fromY, toX, toY, paint);
    }

    private void label(Canvas canvas, String text, float x, float y, Paint.Align align, float size, int color, boolean bold) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(color));
        paint.setTextSize(size);
        paint.setTextAlign(align);
        paint.setFakeBoldText(bold);
        canvas.drawText(text, x, y, paint);
        paint.setFakeBoldText(false);
    }
}
