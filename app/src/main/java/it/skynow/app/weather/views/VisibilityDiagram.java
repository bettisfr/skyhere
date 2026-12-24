package it.skynow.app.weather.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import it.skynow.app.R;
import it.skynow.app.astronomy.Diagram;

/** Hills that fade with the distance, above the scale of the visibility. */
public final class VisibilityDiagram extends Diagram {
    private static final int[] DISTANCES = {40, 20, 10, 4, 1};
    private static final float[] TOPS = {44, 66, 88, 112, 136};
    /** The ends of the levels, in km; the last one is only where the scale stops. */
    private static final int[] ENDS = {0, 1, 5, 10, 20, 40};
    private static final float BASE = 168;

    private final double km;

    public VisibilityDiagram(Context context, double km) {
        super(context, "");
        this.km = km;
    }

    @Override public int height() {
        return 236;
    }

    @Override protected void drawContent(Canvas canvas, float width) {
        int haze = color(R.color.weather_haze);
        gradient(0, 0, 0, BASE, color(R.color.weather_sky), haze);
        canvas.drawRect(-width, 0, 2 * width, BASE, paint);
        paint.setShader(null);
        for (int i = 0; i < DISTANCES.length; i++) {
            boolean visible = DISTANCES[i] <= km;
            // Contrast falls to a twentieth at the distance called visibility.
            float contrast = (float) Math.exp(-3 * DISTANCES[i] / km);
            int hill = mix(color(R.color.weather_hill_far), color(R.color.weather_hill_near), i / 4f);
            fill(mix(haze, hill, visible ? Math.max(.16f, contrast) : Math.min(.05f, contrast)));
            canvas.drawPath(hills(i, width), paint);
            String label = DISTANCES[i] + " km";
            float half = measure(label, 11, false) / 2 + 6, x = width - 34 - i % 2 * 6, y = TOPS[i] + 16;
            fill(color(R.color.sky_card));
            if (!visible) paint.setAlpha(120);
            canvas.drawRoundRect(x - half, y - 8, x + half, y + 8, 8, 8, paint);
            text(canvas, label, x, y + 4, Paint.Align.CENTER, 11, visible ? R.color.sky_text : R.color.sky_muted, false);
        }
        fill(color(R.color.sky_subtle));
        canvas.drawRect(-width, BASE, 2 * width, height(), paint);
        drawScale(canvas, width);
    }

    private static Path hills(int row, float width) {
        Path path = new Path();
        path.moveTo(-width, BASE);
        for (float x = -width; x <= 2 * width; x += 6) {
            path.lineTo(x, TOPS[row] + 10 + (float) (Math.sin(x / (52 - row * 5) + row * 1.9) * (13 - row * 1.6)
                    + Math.sin(x / 23 + row * 3.1) * 3.5));
        }
        path.lineTo(2 * width, BASE);
        path.close();
        return path;
    }

    private void drawScale(Canvas canvas, float width) {
        int[] names = {R.string.visibility_fog, R.string.visibility_mist, R.string.weather_visibility_moderate,
                R.string.weather_visibility_good, km > 40 ? R.string.weather_visibility_excellent : R.string.weather_visibility_very_good};
        int[] colors = colors(R.array.weather_visibility_scale);
        float from = 14, step = (width - 28) / names.length, y = 196;
        int active = 0;
        while (active + 1 < names.length && km >= ENDS[active + 1]) active++;
        for (int i = 0; i < names.length; i++) {
            fill(colors[i]);
            canvas.drawRoundRect(from + i * step + 1, y - 5, from + (i + 1) * step - 1, y + 5, 3, 3, paint);
            text(canvas, getContext().getString(names[i]), from + (i + .5f) * step, y + 20, Paint.Align.CENTER, 11, R.color.sky_text, i == active);
            if (i > 0) text(canvas, ENDS[i] + (i == 1 ? " km" : ""), from + i * step, y - 10, Paint.Align.CENTER, 10, R.color.sky_muted, false);
        }
        float along = (float) Math.min(1, (km - ENDS[active]) / (ENDS[active + 1] - ENDS[active]));
        dot(canvas, from + (active + along) * step, y, 6);
    }

    private static int mix(int from, int to, float part) {
        return Color.rgb(Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * part),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * part),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * part));
    }
}
