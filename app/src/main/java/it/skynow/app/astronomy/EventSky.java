package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import it.skynow.app.R;
import java.util.Arrays;
import java.util.Random;

/** Draws how an event looks to an observer, in a window beside its geometry or on the whole diagram, in units of dp. */
final class EventSky {
    private static final int LINE = 0xb3dbe6ff;
    private final DiagramBodies bodies;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int gold, haze, hill, accent, ink, muted;

    EventSky(Context context, DiagramBodies bodies) {
        this.bodies = bodies;
        gold = context.getColor(R.color.sky_path_sun);
        haze = context.getColor(R.color.sky_dome_horizon);
        hill = context.getColor(R.color.sky_path_below);
        accent = context.getColor(R.color.sky_accent);
        ink = context.getColor(R.color.sky_text);
        muted = context.getColor(R.color.sky_muted);
    }

    void draw(Canvas canvas, EventDiagram.Kind kind, RectF window, String[] subjects, double angle, String angleLabel,
              EventAppearance appearance) {
        int saved = open(canvas, window, kind == EventDiagram.Kind.TRANSIT || kind == EventDiagram.Kind.SOLAR_ECLIPSE
                ? 0xff1a2338 : 0xff0f1a33);
        float x = window.centerX();
        float y = window.centerY();
        switch (kind) {
            case CONJUNCTION -> conjunction(canvas, window, subjects, angle, angleLabel, appearance);
            case OCCULTATION -> occultation(canvas, window, subjects[1], appearance);
            case TRANSIT -> {
                bodies.draw(canvas, "Sun", x, y, window.width() * .36f);
                float chord = y - window.width() * .11f;
                dashed(canvas, x - window.width() * .34f, chord + 5, x + window.width() * .34f, chord - 5, 0x99703a10);
                paint.setColor(0xff1b1420);
                canvas.drawCircle(x + 9, chord - 1.3f, 3.6f, paint);
            }
            case SOLAR_ECLIPSE -> {
                float radius = window.width() * .29f;
                bodies.draw(canvas, "Sun", x, y, radius);
                paint.setColor(0xff1a2338);
                canvas.drawCircle(x + radius * .5f, y - radius * .28f, radius * .97f, paint);
            }
            case LUNAR_ECLIPSE -> lunarEclipse(canvas, window);
            default -> { }
        }
        canvas.restoreToCount(saved);
    }

    /** A meteor shower over the horizon, with the meteors leaving the radiant. */
    void shower(Canvas canvas, RectF window, String radiant) {
        paint.setColor(0xff000000);
        paint.setShader(new LinearGradient(0, window.top, 0, window.bottom, haze & 0xffffff, haze, Shader.TileMode.CLAMP));
        canvas.drawRect(window, paint);
        paint.setShader(null);
        float x = window.left + window.width() * .42f;
        float y = window.top + window.height() * .36f;
        // Direction, distance from the radiant and length: the farther from it, the longer the trail.
        float[][] meteors = {{-160, 40, 34}, {-128, 24, 20}, {-32, 34, 26}, {-8, 72, 52}, {22, 38, 34}, {27, 112, 50},
                {66, 30, 28}, {112, 32, 34}, {146, 58, 48}, {176, 82, 44}};
        for (float[] meteor : meteors) {
            double direction = Math.toRadians(meteor[0]);
            float dx = (float) Math.cos(direction);
            float dy = (float) Math.sin(direction);
            float headX = x + dx * (meteor[1] + meteor[2]);
            float headY = y + dy * (meteor[1] + meteor[2]);
            float tailX = x + dx * meteor[1];
            float tailY = y + dy * meteor[1];
            paint.setColor(0xff000000);
            paint.setShader(new LinearGradient(tailX, tailY, headX, headY, gold & 0xffffff, gold, Shader.TileMode.CLAMP));
            paint.setStrokeWidth(2);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(tailX, tailY, headX, headY, paint);
            paint.setShader(null);
            paint.setColor(gold);
            canvas.drawCircle(headX, headY, 2.2f, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.3f);
        paint.setColor(accent);
        paint.setPathEffect(new DashPathEffect(new float[]{3, 3}, 0));
        canvas.drawCircle(x, y, 10, paint);
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.FILL);
        label(canvas, radiant, x, y + 26, 13, ink);
        hills(canvas, window, 34, 16, .22f, 0x30);
        hills(canvas, window, 16, 30, .6f, 0x59);
    }

    /** A soft line of hills, from {@code left} to {@code right} dp high at the sides, with its top at {@code peak}. */
    private void hills(Canvas canvas, RectF window, float left, float right, float peak, int alpha) {
        float x = window.left + window.width() * peak;
        float top = window.bottom - 46;
        Path shape = new Path();
        shape.moveTo(window.left, window.bottom);
        shape.lineTo(window.left, window.bottom - left);
        shape.cubicTo(x - 50, top, x + 50, top, window.right, window.bottom - right);
        shape.lineTo(window.right, window.bottom);
        shape.close();
        paint.setColor(hill);
        paint.setAlpha(alpha);
        canvas.drawPath(shape, paint);
    }

    /** The planet along its curve of brightness, given as magnitudes: the lower the value, the higher and brighter. */
    void brightness(Canvas canvas, RectF window, String planet, double[] magnitudes, String[] labels, String before, String after) {
        double brightest = Arrays.stream(magnitudes).min().orElse(0);
        double range = Math.max(Arrays.stream(magnitudes).max().orElse(0) - brightest, 0.000001);
        int last = magnitudes.length - 1;
        float left = window.left + 44;
        float right = window.right - 44;
        float top = window.top + 62;
        float bottom = window.bottom - 64;
        float[] x = new float[magnitudes.length];
        float[] y = new float[magnitudes.length];
        Path curve = new Path();
        for (int i = 0; i <= last; i++) {
            x[i] = left + (right - left) * i / last;
            y[i] = top + (bottom - top) * (float) ((magnitudes[i] - brightest) / range);
            if (i == 0) curve.moveTo(x[i], y[i]);
            else curve.lineTo(x[i], y[i]);
        }
        Path area = new Path(curve);
        area.lineTo(right, window.bottom - 28);
        area.lineTo(left, window.bottom - 28);
        area.close();
        paint.setColor(0xff000000);
        paint.setShader(new LinearGradient(0, top, 0, window.bottom - 28, gold & 0xffffff | 0x73000000, gold & 0xffffff, Shader.TileMode.CLAMP));
        canvas.drawPath(area, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setColor(gold);
        canvas.drawPath(curve, paint);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i <= last; i += last / 4) {
            float light = (float) (1 - (magnitudes[i] - brightest) / range);
            bodies.glow(canvas, x[i], y[i], 11 + 19 * light, Math.round(50 + 110 * light) << 24 | gold & 0xffffff);
            bodies.draw(canvas, planet, x[i], y[i], i == last / 2 ? 10 : 5 + 2 * light);
        }
        label(canvas, labels[1], x[last / 2], top - 32, 15, accent);
        label(canvas, labels[0], x[0], y[0] + 24, 12, ink);
        label(canvas, labels[2], x[last], y[last] + 24, 12, ink);
        label(canvas, before, x[0] + 8, window.bottom - 11, 11, muted);
        label(canvas, after, x[last] - 8, window.bottom - 11, 11, muted);
    }

    /** The pair as it is placed in the sky; sizes and distance are not to scale. */
    private void conjunction(Canvas canvas, RectF window, String[] subjects, double angle, String angleLabel,
                             EventAppearance appearance) {
        float x = window.centerX();
        float y = window.centerY() - 8;
        // Closer pairs are drawn closer, within what the window can show.
        float half = (float) Math.max(13, Math.min(27, 10 + angle * 3));
        float dx = half * (float) Math.cos(Math.toRadians(appearance.other()));
        float dy = half * (float) Math.sin(Math.toRadians(appearance.other()));
        dashed(canvas, x - dx, y - dy, x + dx, y + dy, LINE);
        inSky(canvas, subjects[0], x - dx, y - dy, appearance);
        inSky(canvas, subjects[1], x + dx, y + dy, appearance);
        text(canvas, angleLabel, x, window.bottom - 10, 14);
    }

    private void inSky(Canvas canvas, String body, float x, float y, EventAppearance appearance) {
        if (body.equals("Moon")) {
            bodies.glow(canvas, x, y, 24, 0x40dfe6f5);
            bodies.moon(canvas, x, y, 14, appearance.phase(), appearance.sun(), appearance.pole());
        } else {
            bodies.glow(canvas, x, y, 12, 0x99fff0cf);
            bodies.draw(canvas, body, x, y, 5);
        }
    }

    /** The hidden body at the edge of the Moon where it disappears, or reappears when only that is seen, and its path. */
    private void occultation(Canvas canvas, RectF window, String hidden, EventAppearance appearance) {
        float radius = window.width() * .31f;
        float x = window.centerX();
        float y = window.centerY();
        double enters = Math.toRadians(appearance.enters());
        double leaves = Math.toRadians(appearance.leaves());
        float fromX = x + radius * (float) Math.cos(enters), fromY = y + radius * (float) Math.sin(enters);
        float toX = x + radius * (float) Math.cos(leaves), toY = y + radius * (float) Math.sin(leaves);
        // Long enough to leave the window even when the body only grazes the Moon.
        float chord = Math.max(1, (float) Math.hypot(toX - fromX, toY - fromY));
        float beyondX = (toX - fromX) / chord * window.width(), beyondY = (toY - fromY) / chord * window.width();
        dashed(canvas, fromX, fromY, fromX - beyondX, fromY - beyondY, LINE);
        dashed(canvas, toX, toY, toX + beyondX, toY + beyondY, LINE);
        bodies.moon(canvas, x, y, radius, appearance.phase(), appearance.sun(), appearance.pole());
        dashed(canvas, fromX, fromY, toX, toY, 0x80a0acc8);
        double edge = appearance.leaving() ? leaves : enters;
        float bodyX = x + (radius + 3) * (float) Math.cos(edge), bodyY = y + (radius + 3) * (float) Math.sin(edge);
        bodies.glow(canvas, bodyX, bodyY, 13, 0x99fff0cf);
        bodies.draw(canvas, hidden, bodyX, bodyY, 5);
    }

    private void lunarEclipse(Canvas canvas, RectF window) {
        float radius = window.width() * .29f;
        float x = window.centerX();
        float y = window.centerY();
        bodies.glow(canvas, x, y, radius * 1.5f, 0x40dfe6f5);
        bodies.draw(canvas, "Moon", x, y, radius);
        int saved = canvas.save();
        Path disc = new Path();
        disc.addCircle(x, y, radius, Path.Direction.CW);
        canvas.clipPath(disc);
        // Earth's shadow is about 2.7 times as wide as the Moon.
        paint.setColor(0xd98a3420);
        canvas.drawCircle(x + radius * 2.15f, y - radius * .9f, radius * 2.7f, paint);
        canvas.restoreToCount(saved);
    }

    /** Clips to the window and fills it with a starry sky. */
    private int open(Canvas canvas, RectF window, int color) {
        int saved = canvas.save();
        Path shape = new Path();
        shape.addRoundRect(window, 10, 10, Path.Direction.CW);
        canvas.clipPath(shape);
        canvas.drawColor(color);
        Random random = new Random(7);
        int stars = Math.round(window.width() * window.height() / 420);
        for (int i = 0; i < stars; i++) {
            paint.setColor(random.nextInt(3) == 0 ? 0xb3ffffff : 0x59ffffff);
            canvas.drawCircle(window.left + random.nextFloat() * window.width(),
                    window.top + random.nextFloat() * window.height(), .5f + random.nextFloat() * .5f, paint);
        }
        return saved;
    }

    private void dashed(Canvas canvas, float fromX, float fromY, float toX, float toY, int color) {
        paint.setColor(color);
        paint.setStrokeWidth(1.2f);
        paint.setPathEffect(new DashPathEffect(new float[]{3, 3}, 0));
        canvas.drawLine(fromX, fromY, toX, toY, paint);
        paint.setPathEffect(null);
    }

    private void label(Canvas canvas, String text, float x, float y, float size, int color) {
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(text, x, y, paint);
    }

    /** Text over a night sky. */
    private void text(Canvas canvas, String text, float x, float y, float size) {
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        // Hides the stars around the text, which could pass for decimal points.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(5);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(0xff0f1a33);
        canvas.drawText(text, x, y, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffeaf0ff);
        canvas.drawText(text, x, y, paint);
    }
}
