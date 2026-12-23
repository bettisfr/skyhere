package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import it.skynow.app.R;

/**
 * Why an equinox or solstice has its day and night: either Earth's axis against the sunlight, seen from the side
 * with the Sun at the left, or the Sun's path over the place that day, seen from the east.
 */
public final class SeasonDiagram extends View {
    /** Half of the globe and of the dome, in dp. */
    private static final float GLOBE = 66, DOME = 104;
    private static final float MAX_WIDTH = 400;
    private static final int STEPS = 180;
    private static final int DAY = 0xfff6b13c, NIGHT = 0xff8fa6f2;
    /** How the dome is turned and how high it is seen from, so that east and west stand apart. */
    private static final double TURN = Math.toRadians(24), RAISE = Math.toRadians(20);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DiagramBodies drawings;
    private final float density;
    private final boolean sky;
    /** The Sun's longitude along its yearly path: 0 at the March equinox, 90 at the June solstice and so on. */
    private final int season;
    private final double latitude, tilt;
    /** The other way south of the equator, where the Sun passes in the north: its path would show edge on. */
    private final double turn;
    private final String angle, day, night;
    private final String[] months, compass;
    /** Where the last season was named on the dome. */
    private float namedX, namedY;

    /**
     * @param angle  the axial tilt for the globe, the Sun's greatest height for the sky
     * @param months short names of the seasons' months, March first
     */
    public SeasonDiagram(Context context, boolean sky, int season, double latitude, double tiltDegrees,
                         String angle, String day, String night, String[] months) {
        super(context);
        this.sky = sky;
        this.season = season;
        this.latitude = Math.toRadians(latitude);
        turn = latitude < 0 ? -TURN : TURN;
        tilt = Math.toRadians(tiltDegrees);
        this.angle = angle;
        this.day = day;
        this.night = night;
        this.months = months;
        compass = context.getResources().getStringArray(R.array.cardinal_points);
        drawings = new DiagramBodies(context);
        density = getResources().getDisplayMetrics().density;
    }

    /** Height that suits the drawing, in dp. */
    public int height() {
        return sky ? 190 : 214;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int saved = canvas.save();
        canvas.scale(density, density);
        float width = getWidth() / density;
        float drawn = Math.min(width, MAX_WIDTH);
        canvas.translate((width - drawn) / 2, 0);
        if (sky) drawSky(canvas, drawn);
        else drawGlobe(canvas, drawn);
        canvas.restoreToCount(saved);
    }

    // The globe: x to the right, away from the Sun; y up, along the axis of Earth's orbit; z towards the viewer.

    private void drawGlobe(Canvas canvas, float width) {
        float sunX = 34;
        float x = width * .64f;
        float y = 94;
        double turn = Math.toRadians(90 - season);
        double[] axis = {-Math.sin(tilt) * Math.cos(turn), Math.cos(tilt), Math.sin(tilt) * Math.sin(turn)};

        rays(canvas, sunX, x, y);
        drawings.draw(canvas, "Sun", sunX, y);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff000000);
        paint.setShader(new RadialGradient(x - GLOBE * .45f, y - GLOBE * .3f, GLOBE * 1.5f, 0xff8cc3ee, 0xff4a86c4,
                Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, GLOBE, paint);
        paint.setShader(null);
        cap(canvas, x, y, axis, 1);
        cap(canvas, x, y, axis, -1);

        // The night half, with a short twilight.
        canvas.save();
        Path disc = new Path();
        disc.addCircle(x, y, GLOBE, Path.Direction.CW);
        canvas.clipPath(disc);
        paint.setColor(0xff000000);
        paint.setShader(new LinearGradient(x - 3, 0, x + 5, 0, 0x00101a30, 0x99101a30, Shader.TileMode.CLAMP));
        canvas.drawRect(x - 3, y - GLOBE, x + GLOBE, y + GLOBE, paint);
        paint.setShader(null);
        canvas.restore();

        stroke(1.2f, 0xff3f6f9f);
        canvas.drawCircle(x, y, GLOBE, paint);

        for (double circle : new double[]{tilt, -tilt}) parallel(canvas, x, y, axis, circle, 1, 0x90ffffff, 0x90ffffff, false);
        parallel(canvas, x, y, axis, 0, 1.4f, 0xffffffff, 0xffffffff, false);
        parallel(canvas, x, y, axis, latitude, 3, DAY, NIGHT, true);

        // The axis, with the angle from the upright.
        int ink = getContext().getColor(R.color.sky_text);
        float reach = GLOBE + 17;
        for (int end = -1; end <= 1; end += 2) {
            // The end that leans away from the viewer starts behind the globe's edge.
            float from = end * axis[2] > 0 ? (float) Math.hypot(axis[0], axis[1]) * GLOBE : GLOBE;
            float length = (float) Math.hypot(axis[0], axis[1]);
            line(canvas, x + end * (float) axis[0] / length * from, y - end * (float) axis[1] / length * from,
                    x + end * (float) axis[0] * reach, y - end * (float) axis[1] * reach, 2, ink);
        }
        float poleX = x + (float) axis[0] * (reach + 8);
        float poleY = y - (float) axis[1] * (reach + 8) + 4;
        label(canvas, compass[0], poleX, poleY, Paint.Align.CENTER, 12, R.color.signal_red);
        if (Math.abs(axis[0]) > .05) {
            paint.setPathEffect(new DashPathEffect(new float[]{3, 3}, 0));
            line(canvas, x, y, x, y - reach, 1.2f, 0xccffffff);
            paint.setPathEffect(null);
            int accent = getContext().getColor(R.color.sky_accent);
            paint.setPathEffect(new DashPathEffect(new float[]{3, 3}, 0));
            line(canvas, x, y - GLOBE, x, y - reach, 1.2f, accent);
            paint.setPathEffect(null);
            stroke(1.6f, accent);
            float radius = GLOBE + 10;
            float sweep = (float) Math.toDegrees(Math.atan2(axis[0], axis[1]));
            canvas.drawArc(new RectF(x - radius, y - radius, x + radius, y + radius), -90, sweep, false, paint);
            boolean left = axis[0] < 0;
            label(canvas, angle, x + (left ? 7 : -7), y - GLOBE - 8, left ? Paint.Align.LEFT : Paint.Align.RIGHT, 12,
                    R.color.sky_accent);
        }

        // The place at noon.
        double[] noon = onGlobe(axis, latitude, 0);
        dot(canvas, x + (float) noon[0] * GLOBE, y - (float) noon[1] * GLOBE, 4.5f, getContext().getColor(R.color.signal_red));

        legend(canvas, width);
    }

    /** Sunlight from the Sun to the globe's day side, the ray that falls straight down stronger. */
    private void rays(Canvas canvas, float sunX, float x, float y) {
        int color = getContext().getColor(R.color.sky_path_sun);
        for (int i = -2; i <= 2; i++) {
            float offset = i * GLOBE * .38f;
            float end = x - (float) Math.sqrt(GLOBE * GLOBE - offset * offset) - 5;
            float start = sunX + (i == 0 ? DiagramBodies.SUN + 9 : 40);
            int shade = i == 0 ? color : color & 0xffffff | 0x99000000;
            line(canvas, start, y + offset, end, y + offset, i == 0 ? 2 : 1.3f, shade);
            Path head = new Path();
            head.moveTo(end + 3, y + offset);
            head.lineTo(end - 5, y + offset - 3.5f);
            head.lineTo(end - 5, y + offset + 3.5f);
            head.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(shade);
            canvas.drawPath(head, paint);
        }
    }

    /** A point of the globe from its latitude and hour angle, 0 where it is noon. */
    private static double[] onGlobe(double[] axis, double latitude, double hour) {
        // Towards the Sun, square to the axis; then west to east.
        double along = -axis[0];
        double[] noon = {-1 - along * axis[0], -along * axis[1], -along * axis[2]};
        double size = Math.sqrt(noon[0] * noon[0] + noon[1] * noon[1] + noon[2] * noon[2]);
        for (int i = 0; i < 3; i++) noon[i] /= size;
        double[] side = {axis[1] * noon[2] - axis[2] * noon[1], axis[2] * noon[0] - axis[0] * noon[2],
                axis[0] * noon[1] - axis[1] * noon[0]};
        double[] point = new double[3];
        for (int i = 0; i < 3; i++) {
            point[i] = Math.sin(latitude) * axis[i]
                    + Math.cos(latitude) * (Math.cos(hour) * noon[i] + Math.sin(hour) * side[i]);
        }
        return point;
    }

    /** A circle of latitude, in one color by day and another by night; its far side shows faintly when asked. */
    private void parallel(Canvas canvas, float x, float y, double[] axis, double latitude, float weight,
                          int lit, int dark, boolean farSide) {
        for (int pass = farSide ? 0 : 1; pass < 2; pass++) {
            double[] previous = onGlobe(axis, latitude, 0);
            for (int i = 1; i <= STEPS; i++) {
                double[] next = onGlobe(axis, latitude, 2 * Math.PI * i / STEPS);
                boolean near = previous[2] + next[2] >= 0;
                if (near == (pass == 1)) {
                    int color = previous[0] + next[0] < 0 ? lit : dark;
                    if (!near) color = color & 0xffffff | 0x66000000;
                    line(canvas, x + (float) previous[0] * GLOBE, y - (float) previous[1] * GLOBE,
                            x + (float) next[0] * GLOBE, y - (float) next[1] * GLOBE, near ? weight : weight * .6f, color);
                }
                previous = next;
            }
        }
    }

    /** The polar ice, as far as it is on the near side. */
    private void cap(Canvas canvas, float x, float y, double[] axis, int pole) {
        canvas.save();
        Path disc = new Path();
        disc.addCircle(x, y, GLOBE, Path.Direction.CW);
        canvas.clipPath(disc);
        Path ice = new Path();
        double edge = pole * Math.toRadians(76);
        for (int i = 0; i <= 60; i++) {
            double[] point = onGlobe(axis, edge, 2 * Math.PI * i / 60);
            // Points on the far side are carried out to the globe's edge.
            double reach = point[2] >= 0 ? 1 : 1.02 / Math.hypot(point[0], point[1]);
            float px = x + (float) (point[0] * reach) * GLOBE;
            float py = y - (float) (point[1] * reach) * GLOBE;
            if (i == 0) ice.moveTo(px, py);
            else ice.lineTo(px, py);
        }
        ice.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffd3e6f6);
        canvas.drawPath(ice, paint);
        canvas.restore();
    }

    private void legend(Canvas canvas, float width) {
        float y = 201;
        paint.setTextSize(12);
        float gap = 18;
        float total = 2 * 16 + gap + paint.measureText(day) + paint.measureText(night);
        float x = (width - total) / 2;
        for (String text : new String[]{day, night}) {
            line(canvas, x, y - 4, x + 11, y - 4, 4, text == day ? DAY : NIGHT);
            label(canvas, text, x + 17, y, Paint.Align.LEFT, 12, R.color.sky_text);
            paint.setTextSize(12);
            x += 16 + paint.measureText(text) + gap;
        }
    }

    // The dome over the place: north, west and up, seen from the east and a little above.

    private void drawSky(Canvas canvas, float width) {
        float x = width / 2;
        float y = 138;
        int outline = getContext().getColor(R.color.sky_path_outline);
        // The sky and the ground.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff000000);
        paint.setShader(new LinearGradient(0, y - DOME, 0, y, getContext().getColor(R.color.sky_card),
                getContext().getColor(R.color.sky_dome_horizon), Shader.TileMode.CLAMP));
        canvas.drawArc(x - DOME, y - DOME, x + DOME, y + DOME, 180, 180, true, paint);
        paint.setShader(null);
        float squash = DOME * (float) Math.sin(RAISE);
        paint.setColor(getContext().getColor(R.color.sky_ground));
        canvas.drawOval(x - DOME, y - squash, x + DOME, y + squash, paint);
        stroke(1.2f, outline);
        canvas.drawArc(x - DOME, y - DOME, x + DOME, y + DOME, 180, 180, false, paint);
        canvas.drawOval(x - DOME, y - squash, x + DOME, y + squash, paint);
        for (int i = 0; i < 2; i++) {
            float[] from = onDome(x, y, i == 0 ? 1 : 0, i, 0);
            float[] to = onDome(x, y, i == 0 ? -1 : 0, -i, 0);
            line(canvas, from[0], from[1], to[0], to[1], 1, outline & 0xffffff | 0x80000000);
        }
        // Where the compass points are, outside the horizon.
        double[][] points = {{1.14, 0}, {0, -1.3}, {-1.14, 0}, {0, 1.3}};
        for (int i = 0; i < 4; i++) {
            float[] point = onDome(x, y, points[i][0], points[i][1], 0);
            label(canvas, compass[i], point[0], point[1] + 4, Paint.Align.CENTER, 12, i == 0 ? R.color.signal_red : R.color.sky_text);
        }

        namedX = namedY = Float.NEGATIVE_INFINITY;
        for (int other = 0; other < 360; other += 90) {
            // Both equinoxes share a path.
            if (other == season || other == 180 || other == 0 && season == 180) continue;
            path(canvas, x, y, declination(other), 1.5f, getContext().getColor(R.color.sky_path_sun) & 0xffffff | 0x80000000, true);
            String name = other == 0 ? months[0] + " · " + months[2] : months[other / 90];
            nameNoon(canvas, x, y, declination(other), name);
        }
        double declination = declination(season);
        path(canvas, x, y, declination, 3.5f, getContext().getColor(R.color.sky_path_sun), false);

        // The Sun at noon and its height over the horizon.
        double[] noon = towardsSun(declination, 0);
        float[] centre = onDome(x, y, 0, 0, 0);
        if (noon[2] > 0) {
            int accent = getContext().getColor(R.color.sky_accent);
            float[] sun = onDome(x, y, noon[0], noon[1], noon[2]);
            double height = Math.asin(noon[2]);
            double foot = noon[0] < 0 ? -1 : 1;
            float[] ground = onDome(x, y, foot, 0, 0);
            line(canvas, centre[0], centre[1], ground[0], ground[1], 1.6f, accent);
            line(canvas, centre[0], centre[1], sun[0], sun[1], 1.6f, accent);
            Path arc = new Path();
            Path wedge = new Path();
            wedge.moveTo(centre[0], centre[1]);
            for (int i = 0; i <= 24; i++) {
                double at = height * i / 24;
                float[] point = onDome(x, y, foot * .38 * Math.cos(at), 0, .38 * Math.sin(at));
                if (i == 0) arc.moveTo(point[0], point[1]);
                else arc.lineTo(point[0], point[1]);
                wedge.lineTo(point[0], point[1]);
            }
            wedge.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(accent & 0xffffff | 0x30000000);
            canvas.drawPath(wedge, paint);
            stroke(1.6f, accent);
            canvas.drawPath(arc, paint);
            // Beside the arc, on the side away from the Sun when it is high.
            float[] text = onDome(x, y, foot * .56 * Math.cos(height / 2), 0, .56 * Math.sin(height / 2));
            halo(canvas, angle, text[0], text[1] + 4, 14);
            drawings.draw(canvas, "Sun", sun[0], sun[1], 11);
        }
        dot(canvas, centre[0], centre[1], 4.5f, getContext().getColor(R.color.signal_red));
    }

    private double declination(int season) {
        return tilt * Math.round(Math.sin(Math.toRadians(season)));
    }

    /** Where the Sun is at an hour angle: north, west and up. */
    private double[] towardsSun(double declination, double hour) {
        double sinLatitude = Math.sin(latitude), cosLatitude = Math.cos(latitude);
        double sinSun = Math.sin(declination), cosSun = Math.cos(declination);
        return new double[]{cosLatitude * sinSun - sinLatitude * cosSun * Math.cos(hour), cosSun * Math.sin(hour),
                sinLatitude * sinSun + cosLatitude * cosSun * Math.cos(hour)};
    }

    /** North to the right, west away from the viewer. */
    private float[] onDome(float x, float y, double north, double west, double up) {
        double right = north * Math.cos(turn) + west * Math.sin(turn);
        double away = west * Math.cos(turn) - north * Math.sin(turn);
        return new float[]{x + DOME * (float) right,
                y - DOME * (float) (up * Math.cos(RAISE) + away * Math.sin(RAISE))};
    }

    private void path(Canvas canvas, float x, float y, double declination, float weight, int color, boolean dashed) {
        Path path = new Path();
        boolean drawing = false;
        for (int i = 0; i <= 2 * STEPS; i++) {
            double[] point = towardsSun(declination, Math.PI * (i - STEPS) / STEPS);
            if (point[2] < 0) {
                drawing = false;
                continue;
            }
            float[] at = onDome(x, y, point[0], point[1], point[2]);
            if (drawing) path.lineTo(at[0], at[1]);
            else path.moveTo(at[0], at[1]);
            drawing = true;
        }
        stroke(weight, color);
        if (dashed) paint.setPathEffect(new DashPathEffect(new float[]{4, 3}, 0));
        canvas.drawPath(path, paint);
        paint.setPathEffect(null);
    }

    /** Names another season's path beside its highest point, outside the dome. */
    private void nameNoon(Canvas canvas, float x, float y, double declination, String name) {
        double[] noon = towardsSun(declination, 0);
        if (noon[2] <= 0) return;
        float[] point = onDome(x, y, noon[0] * 1.08, noon[1], noon[2] * 1.08);
        boolean left = point[0] < x;
        // Near the equator the paths peak close together: put the second name above the first.
        float nameY = point[1] + 2;
        if (Math.abs(point[0] - namedX) < 50 && Math.abs(nameY - namedY) < 13) nameY = namedY - 13;
        namedX = point[0];
        namedY = nameY;
        label(canvas, name, point[0] + (left ? -5 : 5), nameY, left ? Paint.Align.RIGHT : Paint.Align.LEFT, 11,
                R.color.sky_muted);
    }

    private void stroke(float weight, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeWidth(weight);
        paint.setColor(color);
    }

    private void line(Canvas canvas, float fromX, float fromY, float toX, float toY, float weight, int color) {
        stroke(weight, color);
        canvas.drawLine(fromX, fromY, toX, toY, paint);
    }

    private void dot(Canvas canvas, float x, float y, float radius, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffffffff);
        canvas.drawCircle(x, y, radius + 1.5f, paint);
        paint.setColor(color);
        canvas.drawCircle(x, y, radius, paint);
    }

    /** A label that stays readable over lines. */
    private void halo(Canvas canvas, String text, float x, float y, float size) {
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        stroke(4, getContext().getColor(R.color.sky_card));
        paint.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawText(text, x, y, paint);
        label(canvas, text, x, y, Paint.Align.CENTER, size, R.color.sky_accent);
        paint.setFakeBoldText(false);
    }

    private void label(Canvas canvas, String text, float x, float y, Paint.Align align, float size, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(color));
        paint.setTextSize(size);
        paint.setTextAlign(align);
        canvas.drawText(text, x, y, paint);
    }
}
