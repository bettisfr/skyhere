package it.skynow.app.weather.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import it.skynow.app.R;
import it.skynow.app.astronomy.Diagram;

/** The drawings on the page of the wind. */
public final class WindDiagram extends Diagram {
    private static final int[] SIGNS = {R.string.wind_smoke, R.string.wind_leaves, R.string.wind_branches, R.string.wind_trees};
    /** The lowest Beaufort force of each sign. */
    private static final int[] SIGN_FORCES = {0, 3, 5, 7};
    private static final float GROUND = 82, RADIUS = 62;
    private static final float[] LEAN = {0, 2, 9, 20};
    private static final float[][] FLYING = {{22, -44}, {27, -30}, {20, -20}};

    private final boolean rose;
    private final double value;
    private final String[] points;

    private WindDiagram(Context context, boolean rose, double value, String[] points) {
        super(context, "");
        this.rose = rose;
        this.value = value;
        this.points = points;
    }

    /** What moves in the wind, and {@code force} on the Beaufort scale. */
    public static WindDiagram strength(Context context, int force) {
        return new WindDiagram(context, false, force, null);
    }

    /** The names of the winds, the eight {@code points} of the compass, and an arrow coming from {@code degrees}. */
    public static WindDiagram origin(Context context, double degrees, String[] points) {
        return new WindDiagram(context, true, degrees, points);
    }

    @Override public int height() {
        return rose ? 214 : 172;
    }

    @Override protected void drawContent(Canvas canvas, float width) {
        if (rose) drawRose(canvas, width);
        else drawStrength(canvas, width);
    }

    private void drawStrength(Canvas canvas, float width) {
        int force = (int) value, active = 0;
        while (active + 1 < SIGNS.length && force >= SIGN_FORCES[active + 1]) active++;
        float cell = (width - 24) / SIGNS.length;
        for (int i = 0; i < SIGNS.length; i++) {
            float x = 12 + cell * (i + .5f);
            if (i == active) {
                fill(color(R.color.sky_selected));
                canvas.drawRoundRect(x - cell / 2 + 3, 8, x + cell / 2 - 3, 108, 10, 10, paint);
            }
            line(canvas, x - 28, GROUND, x + 28, GROUND, 2, color(R.color.weather_leaf));
            paint.setStrokeCap(Paint.Cap.ROUND);
            if (i == 0) drawHouse(canvas, x);
            else drawTree(canvas, x, i);
            paint.setStrokeCap(Paint.Cap.BUTT);
            text(canvas, getContext().getString(SIGNS[i]), x, 100, Paint.Align.CENTER, 12, R.color.sky_text, i == active);
        }
        int[] scale = colors(R.array.weather_wind_scale);
        float from = 20, step = (width - 40) / 13, y = 140;
        for (int i = 0; i <= 12; i++) {
            fill(scale[Math.min(scale.length - 1, i / 2)]);
            canvas.drawRoundRect(from + i * step + 1, y - 5, from + (i + 1) * step - 1, y + 5, 3, 3, paint);
            text(canvas, String.valueOf(i), from + (i + .5f) * step, y + 20, Paint.Align.CENTER, 10, R.color.sky_muted, i == force);
        }
        dot(canvas, from + (force + .5f) * step, y, 6);
    }

    private void drawHouse(Canvas canvas, float x) {
        fill(color(R.color.weather_wall));
        canvas.drawRect(x - 14, GROUND - 20, x + 8, GROUND - 1, paint);
        Path roof = new Path();
        roof.moveTo(x - 18, GROUND - 20);
        roof.lineTo(x - 3, GROUND - 32);
        roof.lineTo(x + 12, GROUND - 20);
        roof.close();
        fill(color(R.color.weather_roof));
        canvas.drawPath(roof, paint);
        canvas.drawRect(x + 1, GROUND - 36, x + 6, GROUND - 24, paint);
        Path smoke = new Path();
        smoke.moveTo(x + 3.5f, GROUND - 40);
        smoke.cubicTo(x - 2, GROUND - 50, x + 14, GROUND - 52, x + 9, GROUND - 64);
        stroke(3, color(R.color.weather_cloud));
        canvas.drawPath(smoke, paint);
    }

    /** A tree that leans more with a higher {@code strength}, from 1 to 3. */
    private void drawTree(Canvas canvas, float x, int strength) {
        float lean = LEAN[strength];
        Path trunk = new Path();
        trunk.moveTo(x - 8, GROUND);
        trunk.quadTo(x - 8, GROUND - 18, x - 8 + lean, GROUND - 32);
        stroke(4, color(R.color.weather_wood));
        canvas.drawPath(trunk, paint);
        fill(color(R.color.weather_leaf));
        canvas.save();
        canvas.rotate(lean * 1.2f, x - 8 + lean, GROUND - 36);
        canvas.drawOval(x - 24 + lean, GROUND - 62, x + 8 + lean + strength * 2, GROUND - 28, paint);
        canvas.restore();
        if (strength == 1) {
            for (float[] leaf : FLYING) {
                canvas.drawOval(x + leaf[0] - 3, GROUND + leaf[1] - 1.8f, x + leaf[0] + 3, GROUND + leaf[1] + 1.8f, paint);
            }
        }
        for (int i = 0; i < strength; i++) {
            float y = GROUND - 58 + i * 11;
            line(canvas, x - 30, y, x - 24 + strength * 2, y, 1.8f, color(R.color.weather_cloud));
        }
    }

    private void drawRose(Canvas canvas, float width) {
        float x = width / 2, y = height() / 2f;
        String[] names = getResources().getStringArray(R.array.wind_names);
        int active = Math.floorMod((int) Math.round(value / 45), points.length);
        fill(color(R.color.sky_card));
        canvas.drawCircle(x, y, RADIUS, paint);
        fill(color(R.color.sky_selected));
        canvas.drawArc(x - RADIUS, y - RADIUS, x + RADIUS, y + RADIUS, active * 45 - 90 - 22.5f, 45, true, paint);
        stroke(1.2f, color(R.color.sky_grid));
        canvas.drawCircle(x, y, RADIUS, paint);
        canvas.drawCircle(x, y, RADIUS * .55f, paint);
        for (int i = 0; i < points.length; i++) {
            double angle = Math.toRadians(i * 45);
            float east = (float) Math.sin(angle), south = (float) -Math.cos(angle), length = RADIUS * (i % 2 == 0 ? .82f : .55f);
            Path ray = new Path();
            ray.moveTo(x + east * length, y + south * length);
            ray.lineTo(x - south * 5, y + east * 5);
            ray.lineTo(x + south * 5, y - east * 5);
            ray.close();
            fill(color(R.color.sky_grid));
            canvas.drawPath(ray, paint);
            boolean vertical = i % 4 == 0;
            float labelX = x + east * (RADIUS + 12), labelY = y + south * (RADIUS + (vertical ? 21.5f : 12)) + 4;
            text(canvas, points[i] + " · " + names[i], labelX, labelY, vertical ? Paint.Align.CENTER
                    : i < 4 ? Paint.Align.LEFT : Paint.Align.RIGHT, 12, i == active ? R.color.sky_text : R.color.sky_muted, i == active);
        }
        double angle = Math.toRadians(value);
        float east = (float) Math.sin(angle), south = (float) -Math.cos(angle);
        arrow(canvas, x + east * (RADIUS - 2), y + south * (RADIUS - 2), x - east * 22, y - south * 22, 4, 0xffe0474c);
    }
}
