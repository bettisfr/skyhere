package it.skynow.app.weather.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import it.skynow.app.R;
import it.skynow.app.astronomy.Diagram;

/** The drawings on the pages of the pressure and of the freezing level. */
public final class WeatherDiagram extends Diagram {
    private enum Kind { HIGH_LOW, SEA_LEVEL, FREEZING }

    /** The pressures at the ends and in the middle of the scale, in hPa. */
    public static final int[] PRESSURES = {986, 1013, 1040};

    private static final float GROUND = 126, SEA = 128, HILL = 84, TOP = 14, BOTTOM = 226;
    /** The mountain's left slope up to the peak: a share of the width and one of the drawn heights. */
    private static final float[][] SLOPE = {{.16f, 0}, {.30f, .105f}, {.40f, .29f}, {.47f, .375f}, {.56f, .66f},
            {.60f, .70f}, {.67f, .91f}};
    private static final float[][] FAR_SLOPE = {{.73f, .725f}, {.78f, .675f}, {.87f, .375f}, {1.5f, .175f}, {1.5f, 0}};

    private final Kind kind;
    private final String[] labels;
    private final double[] values;

    private WeatherDiagram(Context context, Kind kind, String[] labels, double... values) {
        super(context, "");
        this.kind = kind;
        this.labels = labels;
        this.values = values;
    }

    /** What high and low pressure do, and {@code hpa} on a scale labelled with {@code scale}. */
    public static WeatherDiagram highLow(Context context, double hpa, String now, String[] scale) {
        return new WeatherDiagram(context, Kind.HIGH_LOW, new String[]{now, scale[0], scale[1], scale[2]}, hpa);
    }

    /** The air above a place on a hill and above the sea, with the two readings and the height of the place. */
    public static WeatherDiagram seaLevel(Context context, String here, String place, String sea) {
        return new WeatherDiagram(context, Kind.SEA_LEVEL, new String[]{here, place, sea});
    }

    /** A mountain with the freezing level and the place; {@code snow} is NaN when no snow or rain is expected. */
    public static WeatherDiagram freezing(Context context, double zero, String zeroLabel, double snow, String snowLabel,
                                          double here, String hereLabel, String[] scale) {
        return new WeatherDiagram(context, Kind.FREEZING, new String[]{zeroLabel, snowLabel, hereLabel, scale[0], scale[1], scale[2]},
                zero, snow, here);
    }

    /** The heights marked beside the mountain, in metres, for a freezing level at {@code zero}. */
    public static int[] heights(double zero) {
        return zero > 3700 ? new int[]{2000, 4000, 6000} : new int[]{1000, 2000, 3000};
    }

    @Override public int height() {
        return switch (kind) {
            case HIGH_LOW -> 218;
            case SEA_LEVEL -> 178;
            case FREEZING -> 246;
        };
    }

    @Override protected void drawContent(Canvas canvas, float width) {
        switch (kind) {
            case HIGH_LOW -> drawHighLow(canvas, width);
            case SEA_LEVEL -> drawSeaLevel(canvas, width);
            case FREEZING -> drawFreezing(canvas, width);
        }
    }

    private String string(int id) {
        return getContext().getString(id);
    }

    private void drawHighLow(Canvas canvas, float width) {
        int high = color(R.color.weather_high), low = color(R.color.weather_low);
        float left = width * .26f, right = width * .74f;
        fill(color(R.color.sky_ground));
        canvas.drawRect(-width, GROUND, 2 * width, GROUND + 7, paint);
        sun(canvas, left, 26, 10);
        cloud(canvas, right, 26);
        for (int i = -1; i <= 1; i++) line(canvas, right + i * 11 + 2, 41, right + i * 11 - 1, 49, 2, high);
        for (int side = -1; side <= 1; side += 2) {
            arrow(canvas, left + side * 30, 50, left + side * 30, 104, 2.4f, high);
            arrow(canvas, left + side * 36, 115, left + side * 66, 115, 2.4f, high);
            arrow(canvas, right + side * 30, 104, right + side * 30, 50, 2.4f, low);
            arrow(canvas, right + side * 66, 115, right + side * 36, 115, 2.4f, low);
        }
        letter(canvas, string(R.string.pressure_high_letter), left, 82, high);
        letter(canvas, string(R.string.pressure_low_letter), right, 82, low);
        text(canvas, string(R.string.pressure_air_sinks), left, GROUND + 24, Paint.Align.CENTER, 12, R.color.sky_text, false);
        text(canvas, string(R.string.pressure_air_rises), right, GROUND + 24, Paint.Align.CENTER, 12, R.color.sky_text, false);

        float from = 24, to = width - 24, y = 188;
        gradient(from, 0, to, 0, low, color(R.color.sky_grid), high);
        canvas.drawRoundRect(from, y - 4, to, y + 4, 4, 4, paint);
        paint.setShader(null);
        for (int i = 0; i < PRESSURES.length; i++) {
            float x = from + (to - from) * onScale(PRESSURES[i]);
            line(canvas, x, y - 6, x, y + 6, 1, color(R.color.sky_muted));
            text(canvas, labels[i + 1], x, y + 20, Paint.Align.CENTER, 10, R.color.sky_muted, false);
        }
        float x = from + (to - from) * onScale(values[0]);
        dot(canvas, x, y, 6);
        // Kept inside the card at the ends of the scale.
        float half = measure(labels[0], 12, true) / 2;
        text(canvas, labels[0], Math.max(12 + half, Math.min(width - 12 - half, x)), y - 13, Paint.Align.CENTER, 12, R.color.sky_text, true);
    }

    private static float onScale(double hpa) {
        return (float) Math.max(0, Math.min(1, (hpa - 983) / 60));
    }

    private void sun(Canvas canvas, float x, float y, float radius) {
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 8; i++) {
            float cos = (float) Math.cos(i * Math.PI / 4), sin = (float) Math.sin(i * Math.PI / 4);
            line(canvas, x + cos * (radius + 4), y + sin * (radius + 4), x + cos * (radius + 8), y + sin * (radius + 8), 2, 0xfff2a93b);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
        fill(0xfff6bd4f);
        canvas.drawCircle(x, y, radius, paint);
    }

    private void cloud(Canvas canvas, float x, float y) {
        fill(color(R.color.weather_cloud));
        canvas.drawCircle(x - 13, y + 2, 9, paint);
        canvas.drawCircle(x, y - 5, 12.5f, paint);
        canvas.drawCircle(x + 14, y + 1, 10, paint);
        canvas.drawRoundRect(x - 22, y + 1, x + 24, y + 11.5f, 5.5f, 5.5f, paint);
    }

    private void letter(Canvas canvas, String letter, float x, float y, int color) {
        fill(color);
        canvas.drawCircle(x, y, 15, paint);
        text(canvas, letter, x, y + 6.5f, Paint.Align.CENTER, 18, R.color.sky_card, true);
    }

    private void drawSeaLevel(Canvas canvas, float width) {
        float place = width * .27f, sea = width * .74f;
        int air = color(R.color.weather_high);
        for (int i = 0; i < 2; i++) {
            float x = i == 0 ? place : sea, end = i == 0 ? HILL : SEA;
            gradient(0, 10, 0, SEA, air & 0xffffff | 0x10000000, air & 0xffffff | 0x80000000);
            canvas.drawRect(x - 24, 10, x + 24, end, paint);
            paint.setShader(null);
            arrow(canvas, x, 24, x, end - 8, 2.4f, air);
        }
        fill(color(R.color.weather_sea));
        canvas.drawRect(width * .5f, SEA, 2 * width, height(), paint);
        Path hill = new Path();
        hill.moveTo(-width, height());
        hill.lineTo(-width, 104);
        hill.lineTo(0, 100);
        hill.cubicTo(width * .12f, 96, width * .14f, HILL, place, HILL);
        hill.cubicTo(width * .42f, HILL, width * .44f, SEA + 2, width * .54f, SEA + 6);
        hill.cubicTo(width * .57f, SEA + 10, width * .55f, height(), width * .60f, height());
        hill.close();
        fill(color(R.color.sky_ground));
        canvas.drawPath(hill, paint);
        dashed(canvas, 0, SEA, width * .48f, SEA, 1, color(R.color.sky_muted));
        dot(canvas, place, HILL, 5);
        text(canvas, labels[0], place, 112, Paint.Align.CENTER, 14, R.color.sky_text, true);
        text(canvas, labels[1], place, 146, Paint.Align.CENTER, 11, R.color.sky_text, false);
        text(canvas, labels[2], sea, 150, Paint.Align.CENTER, 14, R.color.sky_text, true);
        text(canvas, string(R.string.pressure_at_sea_level), sea, 166, Paint.Align.CENTER, 11, R.color.sky_text, false);
    }

    /** The highest point drawn beside the mountain, in metres. */
    private double range() {
        return heights(values[0])[2] * 4 / 3.;
    }

    private float y(double metres) {
        return BOTTOM - (BOTTOM - TOP) * (float) Math.max(0, Math.min(1, metres / range()));
    }

    /** Where the left slope is at {@code metres}, as a share of the width. */
    private float slope(double metres) {
        float part = (float) (metres / range());
        for (int i = 1; i < SLOPE.length; i++) {
            if (part > SLOPE[i][1]) continue;
            float along = Math.max(0, (part - SLOPE[i - 1][1]) / (SLOPE[i][1] - SLOPE[i - 1][1]));
            return SLOPE[i - 1][0] + along * (SLOPE[i][0] - SLOPE[i - 1][0]);
        }
        return SLOPE[SLOPE.length - 1][0];
    }

    private void drawFreezing(Canvas canvas, float width) {
        float zero = y(values[0]), snow = y(values[1]), here = y(values[2]);
        boolean snowy = Double.isFinite(values[1]);
        gradient(0, zero - 26, 0, zero + 26, color(R.color.weather_cold_air), color(R.color.weather_mild_air));
        canvas.drawRect(-width, 0, 2 * width, height(), paint);
        paint.setShader(null);

        Path mountain = new Path();
        mountain.moveTo(width * SLOPE[0][0], BOTTOM);
        for (float[] point : SLOPE) mountain.lineTo(width * point[0], BOTTOM - (BOTTOM - TOP) * point[1]);
        for (float[] point : FAR_SLOPE) mountain.lineTo(width * point[0], BOTTOM - (BOTTOM - TOP) * point[1]);
        mountain.close();
        gradient(0, TOP + 70, 0, TOP + 110, color(R.color.weather_rock), color(R.color.weather_slope));
        canvas.drawPath(mountain, paint);
        paint.setShader(null);
        if (snowy) {
            canvas.save();
            canvas.clipPath(mountain);
            Path cover = new Path();
            cover.moveTo(0, 0);
            for (int i = 0; i <= 24; i++) cover.lineTo(width * i / 24, snow + (i % 2 == 0 ? 5 : -5));
            cover.lineTo(2 * width, snow);
            cover.lineTo(2 * width, 0);
            cover.close();
            fill(color(R.color.weather_snow));
            canvas.drawPath(cover, paint);
            canvas.restore();
        }
        stroke(1.2f, color(R.color.sky_path_outline));
        canvas.drawPath(mountain, paint);
        fill(color(R.color.sky_ground));
        canvas.drawRect(-width, BOTTOM, 2 * width, height(), paint);

        int[] heights = heights(values[0]);
        for (int i = 0; i < heights.length; i++) {
            float y = y(heights[i]);
            line(canvas, 8, y, 13, y, 1, color(R.color.sky_muted));
            text(canvas, labels[3 + i], 17, y + 3.5f, Paint.Align.LEFT, 10, R.color.sky_muted, false);
        }
        // Labels go to the right when the place, or the other label, is at about the same height.
        boolean zeroRight = Math.abs(zero - here) < 24;
        dashed(canvas, 48, zero, width, zero, 1.8f, color(R.color.sky_freezing_level_line));
        if (snowy) {
            boolean close = Math.abs(snow - zero) < 22;
            boolean snowRight = Math.abs(snow - here) < 24 || close && !zeroRight;
            dashed(canvas, 48, snow, width, snow, 1.4f, color(R.color.sky_muted));
            chip(canvas, labels[1], snowRight ? width - 8 : 50, close && snowRight == zeroRight ? zero + 22 : snow, snowRight, true);
        }
        chip(canvas, labels[0], zeroRight ? width - 8 : 50, zero, zeroRight, true);
        float x = width * slope(values[2]);
        // Far up the slope there is room for the place's label before it, clear of those on the right.
        boolean before = x - 9 - measure(labels[2], 11, false) - 14 > 48;
        chip(canvas, labels[2], before ? x - 9 : x + 9, here, before, false);
        dot(canvas, x, here, 5);
        if (zero > 48) text(canvas, string(R.string.freezing_below_zero), 50, 26, Paint.Align.LEFT, 12, R.color.sky_text, false);
    }

    /** A label on a rounded plate, starting at {@code x} or ending there. */
    private void chip(Canvas canvas, String label, float x, float y, boolean end, boolean bold) {
        float size = bold ? 12 : 11, wide = measure(label, size, bold) + 14, half = bold ? 10 : 9;
        float left = end ? x - wide : x;
        fill(color(R.color.sky_card));
        canvas.drawRoundRect(left, y - half, left + wide, y + half, half, half, paint);
        text(canvas, label, left + 7, y + 4.2f, Paint.Align.LEFT, size, R.color.sky_text, bold);
    }
}
