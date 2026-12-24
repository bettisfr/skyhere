package it.skynow.app.weather.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import it.skynow.app.R;
import it.skynow.app.astronomy.Diagram;

/** The drawings on the page of the UV index. */
public final class UvDiagram extends Diagram {
    private static final int[] LEVELS = {0, 3, 6, 8, 11};
    private static final int[] NAMES = {R.string.uv_low, R.string.uv_moderate, R.string.uv_high, R.string.uv_very_high, R.string.uv_extreme};
    private static final int[] COLORS = {R.color.signal_green, R.color.signal_yellow, R.color.signal_orange, R.color.signal_red, R.color.signal_purple};
    private static final float LEFT = 30, TOP = 14, BOTTOM = 160;
    private static final int RAY = 0xfff2a93b;

    /** The index at each hour of the day; null for the drawing of what makes the rays stronger. */
    private final double[] day;
    private final double now;
    private final String[] hours;

    private UvDiagram(Context context, double[] day, double now, String[] hours) {
        super(context, "");
        this.day = day;
        this.now = now;
        this.hours = hours;
    }

    /** The index at the 24 hours of a day, with {@code now} in hours and the names of the {@code hours}. */
    public static UvDiagram today(Context context, double[] day, double now, String[] hours) {
        return new UvDiagram(context, day, now, hours);
    }

    /** Snow, height and thin clouds. */
    public static UvDiagram stronger(Context context) {
        return new UvDiagram(context, null, 0, null);
    }

    @Override public int height() {
        return day == null ? 128 : 190;
    }

    @Override protected void drawContent(Canvas canvas, float width) {
        if (day == null) drawStronger(canvas, width);
        else drawDay(canvas, width);
    }

    private void drawDay(Canvas canvas, float width) {
        float right = width - 14;
        double max = 0;
        int from = 5, to = 21;
        for (int i = 0; i < day.length; i++) {
            max = Math.max(max, day[i]);
            if (day[i] > 0) {
                from = Math.min(from, Math.max(0, i - 1));
                to = Math.max(to, Math.min(day.length - 1, i + 1));
            }
        }
        double range = max < 2.5 ? 4 : max < 5.5 ? 7 : max < 7.5 ? 9 : Math.max(12, max + 1);
        float unit = (float) ((BOTTOM - TOP) / range), step = (right - LEFT) / (to - from);
        for (int i = 0; i < LEVELS.length; i++) {
            // The index is given in whole numbers, so a level begins half a unit lower.
            double low = i == 0 ? 0 : LEVELS[i] - .5, high = i + 1 < LEVELS.length ? Math.min(range, LEVELS[i + 1] - .5) : range;
            if (low >= range) break;
            float lower = BOTTOM - (float) low * unit, upper = BOTTOM - (float) high * unit;
            fill(color(COLORS[i]) & 0xffffff | 0x40000000);
            canvas.drawRect(LEFT, upper, right, lower, paint);
            text(canvas, String.valueOf(LEVELS[i]), LEFT - 6, BOTTOM - LEVELS[i] * unit + 4, Paint.Align.RIGHT, 10, R.color.sky_muted, false);
            if (lower - upper >= 14) {
                text(canvas, getContext().getString(NAMES[i]), right - 6, upper + 12, Paint.Align.RIGHT, 10, R.color.sky_muted, false);
            }
        }
        Path curve = new Path();
        for (int i = from; i <= to; i++) {
            float x = LEFT + (i - from) * step, y = BOTTOM - (float) day[i] * unit;
            if (i == from) curve.moveTo(x, y);
            else curve.cubicTo(x - step * 2 / 3, BOTTOM - (float) (day[i - 1] + slope(i - 1) / 3) * unit,
                    x - step / 3, BOTTOM - (float) (day[i] - slope(i) / 3) * unit, x, y);
        }
        stroke(3, color(R.color.weather_uv));
        paint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawPath(curve, paint);
        paint.setStrokeCap(Paint.Cap.BUTT);
        int gap = to - from > 18 ? 3 : 2;
        for (int i = from; i <= to; i++) {
            float x = LEFT + (i - from) * step;
            if (i % gap == 0) text(canvas, hours[i], x, BOTTOM + 16, Paint.Align.CENTER, 10, R.color.sky_muted, false);
        }
        if (now >= from && now <= to) {
            dot(canvas, LEFT + (float) (now - from) * step, BOTTOM - (float) at(now) * unit, 5.5f);
        }
    }

    /** Change per hour: none at a peak or beside a flat stretch, so that the curve never overshoots. */
    private double slope(int hour) {
        if (hour <= 0 || hour + 1 >= day.length) return 0;
        double before = day[hour] - day[hour - 1], after = day[hour + 1] - day[hour];
        return before * after <= 0 ? 0 : 2 * before * after / (before + after);
    }

    /** The height of the curve at {@code time}. */
    private double at(double time) {
        int hour = (int) Math.min(day.length - 2, time);
        double t = time - hour, u = 1 - t;
        return u * u * u * day[hour] + 3 * u * u * t * (day[hour] + slope(hour) / 3)
                + 3 * u * t * t * (day[hour + 1] - slope(hour + 1) / 3) + t * t * t * day[hour + 1];
    }

    private void drawStronger(Canvas canvas, float width) {
        float cell = (width - 24) / 3, y = 46;
        drawSnow(canvas, 12 + cell * .5f, y);
        drawMountain(canvas, 12 + cell * 1.5f, y);
        drawCloud(canvas, 12 + cell * 2.5f, y);
        int[] names = {R.string.uv_snow, R.string.uv_height, R.string.uv_clouds};
        int[] hints = {R.string.uv_snow_hint, R.string.uv_height_hint, R.string.uv_clouds_hint};
        for (int i = 0; i < names.length; i++) {
            float x = 12 + cell * (i + .5f);
            text(canvas, getContext().getString(names[i]), x, 96, Paint.Align.CENTER, 12, R.color.sky_text, true);
            text(canvas, getContext().getString(hints[i]), x, 112, Paint.Align.CENTER, 10, R.color.sky_muted, false);
        }
    }

    private void drawSnow(Canvas canvas, float x, float y) {
        Path snow = new Path();
        snow.moveTo(x - 34, y + 20);
        snow.quadTo(x - 12, y + 4, x + 6, y + 12);
        snow.quadTo(x + 22, y + 18, x + 34, y + 12);
        snow.lineTo(x + 34, y + 28);
        snow.lineTo(x - 34, y + 28);
        snow.close();
        fill(color(R.color.weather_snow));
        canvas.drawPath(snow, paint);
        stroke(1, color(R.color.sky_grid));
        canvas.drawPath(snow, paint);
        arrow(canvas, x - 26, y - 26, x - 3, y + 6, 2.4f, RAY);
        arrow(canvas, x + 2, y + 6, x + 25, y - 24, 2.4f, RAY);
    }

    private void drawMountain(Canvas canvas, float x, float y) {
        Path mountain = new Path();
        mountain.moveTo(x - 32, y + 28);
        mountain.lineTo(x - 4, y - 22);
        mountain.lineTo(x + 8, y - 4);
        mountain.lineTo(x + 14, y - 10);
        mountain.lineTo(x + 34, y + 28);
        mountain.close();
        fill(color(R.color.weather_rock));
        canvas.drawPath(mountain, paint);
        Path top = new Path();
        top.moveTo(x - 4, y - 22);
        top.lineTo(x + 4, y - 10);
        top.lineTo(x - 2, y - 7);
        top.lineTo(x - 6, y - 11);
        top.lineTo(x - 11, y - 9);
        top.close();
        fill(color(R.color.weather_snow));
        canvas.drawPath(top, paint);
        arrow(canvas, x + 26, y + 2, x + 26, y - 26, 2.4f, color(R.color.weather_low));
    }

    private void drawCloud(Canvas canvas, float x, float y) {
        for (int i = -1; i <= 1; i++) {
            line(canvas, x + i * 14 + 5, y - 28, x + i * 14 + 1, y - 12, 2.4f, RAY);
            arrow(canvas, x + i * 14 - 3, y + 8, x + i * 14 - 8, y + 28, 2, RAY);
        }
        fill(color(R.color.weather_cloud));
        canvas.drawCircle(x - 13, y, 8, paint);
        canvas.drawCircle(x, y - 6, 11, paint);
        canvas.drawCircle(x + 14, y - 1, 9, paint);
        canvas.drawRoundRect(x - 21, y - 2, x + 23, y + 8, 5, 5, paint);
    }
}
