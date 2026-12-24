package it.skynow.app.weather.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import it.skynow.app.R;
import it.skynow.app.astronomy.Diagram;

/** The drawings on the page of the humidity. */
public final class HumidityDiagram extends Diagram {
    /** The dew points, in °C, between the levels of muggy air. */
    public static final int[] MUGGY = {10, 16, 20, 24};

    private static final float BOTTOM = 160, HALF = 38, SKIN = 96;

    private final boolean muggy;
    private final double[] values;
    private final String[] labels;

    private HumidityDiagram(Context context, boolean muggy, String[] labels, double... values) {
        super(context, "");
        this.muggy = muggy;
        this.labels = labels;
        this.values = values;
    }

    /**
     * The same {@code water} in the air outside and indoors, which can hold {@code outside} and {@code inside} grams.
     * Labels: water, then for each of the two its percentage, its name and what it holds.
     */
    public static HumidityDiagram glasses(Context context, double water, double outside, double inside, String... labels) {
        return new HumidityDiagram(context, false, labels, water, outside, inside);
    }

    /** How sweat evaporates, and {@code dewPoint} on the scale of muggy air, with labels for {@link #MUGGY}. */
    public static HumidityDiagram muggy(Context context, double dewPoint, String[] scale) {
        return new HumidityDiagram(context, true, scale, dewPoint);
    }

    @Override public int height() {
        return muggy ? 196 : 218;
    }

    @Override protected void drawContent(Canvas canvas, float width) {
        if (muggy) drawMuggy(canvas, width);
        else drawGlasses(canvas, width);
    }

    private void drawGlasses(Canvas canvas, float width) {
        float unit = 136 / (float) Math.max(values[1], values[2]), level = BOTTOM - (float) values[0] * unit;
        for (int i = 0; i < 2; i++) {
            float x = width * (i == 0 ? .27f : .73f), top = Math.min(level, BOTTOM - (float) values[1 + i] * unit);
            Path glass = new Path();
            glass.addRoundRect(x - HALF, top, x + HALF, BOTTOM, 7, 7, Path.Direction.CW);
            fill(color(R.color.sky_card));
            canvas.drawPath(glass, paint);
            canvas.save();
            canvas.clipPath(glass);
            gradient(0, level, 0, BOTTOM, color(R.color.weather_water_top), color(R.color.weather_water));
            canvas.drawRect(x - HALF, level, x + HALF, BOTTOM, paint);
            paint.setShader(null);
            canvas.restore();
            stroke(1.8f, color(i == 0 ? R.color.sky_path_below : R.color.sky_path_sun));
            canvas.drawPath(glass, paint);
            // In freezing air there is too little water to write on it.
            float label = i == 1 ? level - 10 : BOTTOM - level < 24 ? top - 10 : (level + BOTTOM) / 2 + 6;
            text(canvas, labels[1 + i * 3], x, label, Paint.Align.CENTER, 17, R.color.sky_text, true);
            text(canvas, labels[2 + i * 3], x, BOTTOM + 20, Paint.Align.CENTER, 13, R.color.sky_text, true);
            text(canvas, labels[3 + i * 3], x, BOTTOM + 36, Paint.Align.CENTER, 11, R.color.sky_muted, false);
        }
        dashed(canvas, width * .27f + 42, level, width * .73f - 42, level, 1.2f, color(R.color.sky_muted));
        text(canvas, getContext().getString(R.string.humidity_same_water), width / 2, level - 7, Paint.Align.CENTER, 11, R.color.sky_text, false);
        text(canvas, labels[0], width / 2, level + 14, Paint.Align.CENTER, 11, R.color.sky_muted, false);
    }

    private void drawMuggy(Canvas canvas, float width) {
        for (int i = 0; i < 2; i++) {
            boolean damp = i == 1;
            float x = width * (damp ? .74f : .26f);
            fill(color(R.color.weather_skin));
            canvas.drawRoundRect(x - 62, SKIN, x + 62, SKIN + 12, 6, 6, paint);
            for (int k = -1; k <= 1; k++) drop(canvas, x + k * 34, SKIN + 1, damp ? 8 : 4.5f);
            if (damp) {
                fill(color(R.color.weather_cloud));
                for (int k = 0; k < 14; k++) canvas.drawCircle(x - 55 + k * 8.4f, 22 + k * 17 % 40, 2.4f, paint);
            } else {
                for (int k = -1; k <= 1; k++) arrow(canvas, x + k * 34, 76, x + k * 34, 26, 2.4f, color(R.color.weather_high));
            }
            text(canvas, getContext().getString(damp ? R.string.humidity_damp_air : R.string.humidity_dry_air), x, SKIN + 29,
                    Paint.Align.CENTER, 11, R.color.sky_text, false);
        }
        int[] colors = colors(R.array.weather_muggy_scale);
        String[] names = getResources().getStringArray(R.array.humidity_muggy_levels);
        float from = 14, step = (width - 28) / names.length, y = 160, place = 0;
        int active = 0;
        while (active < MUGGY.length && values[0] >= MUGGY[active]) active++;
        for (int i = 0; i < names.length; i++) {
            fill(colors[i]);
            canvas.drawRoundRect(from + i * step + 1, y - 5, from + (i + 1) * step - 1, y + 5, 3, 3, paint);
            text(canvas, names[i], from + (i + .5f) * step, y + 20, Paint.Align.CENTER, 11, R.color.sky_text, i == active);
            if (i > 0) text(canvas, labels[i - 1], from + i * step, y - 9, Paint.Align.CENTER, 10, R.color.sky_muted, false);
            if (i == active) {
                double low = i == 0 ? 0 : MUGGY[i - 1], high = i == MUGGY.length ? 28 : MUGGY[i];
                place = from + (i + (float) Math.max(.08, Math.min(.92, (values[0] - low) / (high - low)))) * step;
            }
        }
        dot(canvas, place, y, 6);
    }

    /** A drop of water standing on {@code bottom}. */
    private void drop(Canvas canvas, float x, float bottom, float radius) {
        Path drop = new Path();
        drop.moveTo(x, bottom - radius * 2.8f);
        drop.quadTo(x + radius, bottom - radius * 1.7f, x + radius, bottom - radius);
        drop.arcTo(x - radius, bottom - 2 * radius, x + radius, bottom, 0, 180, false);
        drop.quadTo(x - radius, bottom - radius * 1.7f, x, bottom - radius * 2.8f);
        drop.close();
        fill(color(R.color.weather_high));
        canvas.drawPath(drop, paint);
    }
}
