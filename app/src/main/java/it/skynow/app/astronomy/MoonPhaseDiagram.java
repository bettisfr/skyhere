package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import it.skynow.app.R;

/**
 * A full or new moon: either the Moon around Earth in the sunlight, seen from the north, or how far it passes from
 * Earth's shadow, or from the Sun, in true proportion: the reason why most are without an eclipse.
 */
public final class MoonPhaseDiagram extends View {
    private static final float MAX_WIDTH = 400;
    private static final float ORBIT = 66, MOON = 10;
    /** Angular radii in degrees. */
    private static final double SUN_RADIUS = .267;
    private static final double EARTH_RADIUS_KM = 6378.1, MOON_RADIUS_KM = 1737.4;
    /** The slope of the Moon's path to the plane of Earth's orbit, in degrees. */
    private static final float SLOPE = 5.1f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DiagramBodies drawings;
    private final float density;
    private final boolean passage, full, rising;
    private final double latitude, moonRadius, umbra, penumbra;
    private final String distance, shadow, note;
    /** Degrees of the Moon from the Sun, or NaN to draw a full or new moon. */
    private double now = Double.NaN;

    /**
     * @param passage    how the Moon passes the shadow or the Sun, instead of the geometry
     * @param latitude   degrees of the Moon north of the plane of Earth's orbit
     * @param rising     whether it is moving north
     * @param distanceKm from Earth's center
     * @param distance   {@code latitude} to be read
     * @param shadow     the name of Earth's shadow
     */
    public MoonPhaseDiagram(Context context, boolean passage, boolean full, double latitude, boolean rising,
                            double distanceKm, String distance, String shadow, String note) {
        super(context);
        this.passage = passage;
        this.full = full;
        this.latitude = latitude;
        this.rising = rising;
        this.distance = distance;
        this.shadow = shadow;
        this.note = note;
        moonRadius = Math.toDegrees(Math.asin(MOON_RADIUS_KM / distanceKm));
        // Earth's shadow where the Moon is, a hundredth larger because of the atmosphere.
        double parallax = Math.toDegrees(Math.asin(EARTH_RADIUS_KM / distanceKm));
        umbra = 1.01 * parallax - SUN_RADIUS;
        penumbra = 1.01 * parallax + SUN_RADIUS;
        drawings = new DiagramBodies(context);
        density = getResources().getDisplayMetrics().density;
    }

    /** The Moon where it is now, {@code phase} degrees past new. */
    public MoonPhaseDiagram(Context context, double phase, String note) {
        this(context, false, false, 0, false, 384_400, "", "", note);
        now = phase;
    }

    /** Height that suits the drawing, in dp. */
    public int height() {
        return passage ? 186 : 222;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int saved = canvas.save();
        canvas.scale(density, density);
        float width = getWidth() / density;
        float drawn = Math.min(width, MAX_WIDTH);
        canvas.translate((width - drawn) / 2, 0);
        if (passage) drawPassage(canvas, drawn);
        else drawGeometry(canvas, drawn);
        label(canvas, note, drawn - 12, height() - 9, Paint.Align.RIGHT, 10, R.color.sky_muted, false);
        canvas.restoreToCount(saved);
    }

    private void drawGeometry(Canvas canvas, float width) {
        float sunX = 34, x = width * .62f, y = 101;
        int sunlight = getContext().getColor(R.color.sky_path_sun);
        int accent = getContext().getColor(R.color.sky_accent);
        for (int i = -2; i <= 2; i++) {
            float at = y + i * 24;
            float start = sunX + (i == 0 ? DiagramBodies.SUN + 9 : 38);
            line(canvas, start, at, x - ORBIT - 42, at, 1.3f, sunlight & 0xffffff | 0x99000000);
            head(canvas, x - ORBIT - 39, at, 0, sunlight & 0xffffff | 0x99000000);
        }
        drawings.draw(canvas, "Sun", sunX, y);

        stroke(1.2f, getContext().getColor(R.color.sky_path_outline) & 0xffffff | 0x90000000);
        canvas.drawCircle(x, y, ORBIT, paint);
        // Counterclockwise, as seen from the north; angles from the right, clockwise on the screen.
        for (int angle : new int[]{45, 225}) {
            double at = Math.toRadians(angle);
            head(canvas, x + ORBIT * (float) Math.cos(at), y + ORBIT * (float) Math.sin(at), angle - 90, accent);
        }
        drawings.draw(canvas, "Earth", x, y, 15);
        drawings.night(canvas, "Earth", x, y, 15, x - 1000, y);

        int[] names = {R.string.moon_full, R.string.moon_first_quarter, R.string.moon_new, R.string.moon_last_quarter};
        for (int i = 0; i < 4; i++) {
            float moonX = x + (i == 0 ? ORBIT : i == 2 ? -ORBIT : 0);
            float moonY = y + (i == 1 ? ORBIT : i == 3 ? -ORBIT : 0);
            boolean event = Double.isNaN(now) && i == (full ? 0 : 2);
            if (event) {
                drawings.glow(canvas, moonX, moonY, MOON * 2.3f, accent & 0xffffff | 0x80000000);
                drawMoon(canvas, moonX, moonY);
            } else if (Double.isNaN(now) || Math.abs(Math.IEEEremainder(now - new int[]{180, 90, 0, 270}[i], 360)) > 18) {
                int layer = canvas.saveLayerAlpha(moonX - 12, moonY - 12, moonX + 12, moonY + 12, 130);
                drawMoon(canvas, moonX, moonY);
                canvas.restoreToCount(layer);
            }
            boolean side = i % 2 == 1;
            // Full and new are named on the half of the orbit where the Moon is not.
            float below = !Double.isNaN(now) && Math.sin(Math.toRadians(now)) > 0 ? -17 : 26;
            label(canvas, getContext().getString(names[i]), side ? moonX + 16 : moonX, side ? moonY + (i == 1 ? 9 : -1) : moonY + below,
                    side ? Paint.Align.LEFT : Paint.Align.CENTER, event ? 12 : 11, event ? R.color.sky_text : R.color.sky_muted, event);
        }
        if (Double.isNaN(now)) return;
        double at = Math.toRadians(180 + now);
        float moonX = x + ORBIT * (float) Math.cos(at), moonY = y - ORBIT * (float) Math.sin(at);
        drawings.glow(canvas, moonX, moonY, MOON * 2.3f, accent & 0xffffff | 0x80000000);
        drawMoon(canvas, moonX, moonY);
    }

    private void drawMoon(Canvas canvas, float x, float y) {
        drawings.draw(canvas, "Moon", x, y, MOON);
        drawings.night(canvas, "Moon", x, y, MOON, x - 1000, y);
        moonEdge(canvas, x, y, MOON);
    }

    /** The sky around the shadow or the Sun, north up: degrees to scale. */
    private void drawPassage(Canvas canvas, float width) {
        float x = width / 2;
        double target = full ? penumbra : SUN_RADIUS;
        // Room for the target and for the Moon, whichever side it passes.
        double below = Math.max(target, -latitude + moonRadius);
        double above = Math.max(target, latitude + moonRadius);
        float largest = full ? 38 : 90, top = 12, room = 130;
        float scale = (float) Math.min(room / (above + below), largest);
        boolean apart = (Math.abs(latitude) - target - moonRadius) * scale > 12;
        if (!apart) {
            // The names go above and below the two instead of beside them.
            top = 28;
            room = 110;
            scale = (float) Math.min(room / (above + below), largest);
        }
        float y = top + (room - (float) (above + below) * scale) / 2 + (float) above * scale;
        float moonY = y - (float) latitude * scale;
        int accent = getContext().getColor(R.color.sky_accent);
        int outline = getContext().getColor(R.color.sky_path_outline);

        paint.setPathEffect(new DashPathEffect(new float[]{4, 3}, 0));
        line(canvas, 12, y, width - 12, y, 1.2f, outline);
        paint.setPathEffect(null);
        if (full) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x4d060b18);
            canvas.drawCircle(x, y, (float) penumbra * scale, paint);
            paint.setColor(0xa0060b18);
            canvas.drawCircle(x, y, (float) umbra * scale, paint);
            stroke(1, outline);
            canvas.drawCircle(x, y, (float) penumbra * scale, paint);
        } else {
            drawings.glow(canvas, x, y, (float) SUN_RADIUS * scale * 2.2f, 0x80f2b84f);
            canvas.save();
            canvas.translate(x, y);
            drawings.drawPlain(canvas, "Sun", (float) SUN_RADIUS * scale);
            canvas.restore();
        }

        // The Moon goes east, to the left in a sky with north up.
        double slope = Math.toRadians(rising ? SLOPE : -SLOPE);
        float reach = width / 2 - 14;
        float drift = reach * (float) Math.tan(slope);
        line(canvas, x + reach, moonY + drift, x - reach, moonY - drift, 1.6f, accent);
        head(canvas, x - reach, moonY - drift, 180 + (rising ? SLOPE : -SLOPE), accent);
        float radius = (float) moonRadius * scale;
        drawings.draw(canvas, "Moon", x, moonY, radius);
        // Dark at new moon, and red all inside Earth's shadow.
        boolean eclipsed = full && Math.abs(latitude) + moonRadius < umbra;
        if (!full || eclipsed) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(eclipsed ? 0xb3a8432a : 0xcc2a3348);
            canvas.drawCircle(x, moonY, radius, paint);
        }
        moonEdge(canvas, x, moonY, radius);

        // The gap, beside the two, unless the Moon passes too near the middle to measure it.
        float targetRadius = (float) target * scale;
        if (Math.abs(moonY - y) >= 12) {
            float at = x + Math.max(targetRadius, radius) + 14;
            line(canvas, at, y, at, moonY, 1.4f, accent);
            line(canvas, at - 4, y, at + 4, y, 1.4f, accent);
            line(canvas, at - 4, moonY, at + 4, moonY, 1.4f, accent);
            label(canvas, distance, at + 8, (y + moonY) / 2 + 5, Paint.Align.LEFT, 14, R.color.sky_accent, true);
        }
        boolean moonAbove = latitude >= 0;
        String moon = getContext().getString(full ? R.string.moon_full : R.string.moon_new);
        String other = full ? shadow : getContext().getString(R.string.sun);
        if (apart) {
            label(canvas, moon, x - Math.max(radius, 6) - 8, moonY + (moonAbove ? 18 : -10), Paint.Align.RIGHT, 12,
                    R.color.sky_text, true);
            label(canvas, other, x - targetRadius - 10, y + (moonAbove ? 16 : -8), Paint.Align.RIGHT, 12,
                    R.color.sky_muted, false);
        } else {
            // One above both and one below, on the side each leans to.
            float over = Math.min(y - targetRadius, moonY - radius) - 8;
            float under = Math.max(y + targetRadius, moonY + radius) + 18;
            label(canvas, moon, x, moonAbove ? over : under, Paint.Align.CENTER, 12, R.color.sky_text, true);
            label(canvas, other, x, moonAbove ? under : over, Paint.Align.CENTER, 12, R.color.sky_muted, false);
        }
    }

    /** Sets the pale Moon off from a light card. */
    private void moonEdge(Canvas canvas, float x, float y, float radius) {
        stroke(1, 0xff8f98a8);
        canvas.drawCircle(x, y, radius - .5f, paint);
    }

    /** An arrowhead towards {@code degrees}, clockwise from the right. */
    private void head(Canvas canvas, float x, float y, float degrees, int color) {
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(degrees);
        Path head = new Path();
        head.moveTo(5, 0);
        head.lineTo(-4, -4);
        head.lineTo(-4, 4);
        head.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawPath(head, paint);
        canvas.restore();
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
