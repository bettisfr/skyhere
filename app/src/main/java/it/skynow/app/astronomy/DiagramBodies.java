package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import it.skynow.app.R;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Draws the Sun, Moon, planets and stars of the event diagrams, in units of dp. Sizes keep the real order, not the scale. */
final class DiagramBodies {
    /** Name of the International Space Station among the bodies. */
    static final String ISS = "ISS";
    static final float SUN = 19, EARTH = 9;
    private static final int ICON = 32;

    private final Context context;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Map<String, PlanetIcon> planets = new HashMap<>();

    DiagramBodies(Context context) {
        this.context = context;
    }

    static float radius(String body) {
        return switch (body) {
            case "Sun" -> SUN;
            case "Earth" -> EARTH;
            case "Moon" -> 4.5f;
            case "Mercury" -> 5;
            case "Venus" -> 8.5f;
            case "Mars" -> 6.5f;
            case "Jupiter" -> 15;
            case "Saturn" -> 12;
            case "Uranus", "Neptune" -> 11;
            default -> 7;
        };
    }

    String name(String body) {
        return switch (body) {
            case "Sun" -> context.getString(R.string.sun);
            case "Earth" -> context.getString(R.string.event_diagram_earth);
            default -> SkyEventText.body(context, body);
        };
    }

    void draw(Canvas canvas, String body, float x, float y) {
        draw(canvas, body, x, y, radius(body));
    }

    void draw(Canvas canvas, String body, float x, float y, float radius) {
        switch (body) {
            case "Sun" -> sun(canvas, x, y, radius);
            case "Earth" -> earth(canvas, x, y, radius);
            case "Moon" -> moon(canvas, x, y, radius);
            case ISS -> station(canvas, x, y, radius);
            default -> {
                PlanetIcon planet = planet(body);
                if (planet == null) star(canvas, x, y, radius, context.getColor(R.color.solar_event_disk));
                else {
                    float scale = radius / PlanetIcon.discRadius(planet.body);
                    int saved = canvas.save();
                    canvas.translate(x - ICON / 2f * scale, y - ICON / 2f * scale);
                    canvas.scale(scale, scale);
                    planet.draw(canvas);
                    canvas.restoreToCount(saved);
                }
            }
        }
    }

    /** Draws a body at the origin, without the glow around the Sun. */
    void drawPlain(Canvas canvas, String body, float radius) {
        if (body.equals("Sun")) disc(canvas, 0, 0, radius);
        else draw(canvas, body, 0, 0, radius);
    }

    /** Darkens the half of a body that faces away from the Sun at {@code sunX}, {@code sunY}. */
    void night(Canvas canvas, String body, float x, float y, float radius, float sunX, float sunY) {
        if (!body.equals("Earth") && !body.equals("Moon") && planet(body) == null) return;
        float away = (float) Math.toDegrees(Math.atan2(y - sunY, x - sunX));
        paint.setColor(0x80101a30);
        canvas.drawArc(x - radius, y - radius, x + radius, y + radius, away - 90, 180, true, paint);
    }

    void star(Canvas canvas, float x, float y, float radius, int color) {
        paint.setColor(color);
        Path star = new Path();
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI / 4 * i;
            float length = i % 2 == 0 ? radius : radius * .38f;
            float pointX = x + length * (float) Math.cos(angle);
            float pointY = y + length * (float) Math.sin(angle);
            if (i == 0) star.moveTo(pointX, pointY);
            else star.lineTo(pointX, pointY);
        }
        star.close();
        canvas.drawPath(star, paint);
    }

    /** A soft light around a point of the sky. */
    void glow(Canvas canvas, float x, float y, float radius, int color) {
        paint.setColor(0xff000000);
        paint.setShader(new RadialGradient(x, y, radius, color, color & 0xffffff, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
    }

    private void sun(Canvas canvas, float x, float y, float radius) {
        glow(canvas, x, y, radius * 1.6f, 0x80f2b84f);
        disc(canvas, x, y, radius);
    }

    private void disc(Canvas canvas, float x, float y, float radius) {
        paint.setColor(0xff000000);
        paint.setShader(new RadialGradient(x, y, radius, new int[]{0xffffe08a, 0xfff6bd52, 0xffe9a03c},
                new float[]{0, .65f, 1}, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
    }

    private void earth(Canvas canvas, float x, float y, float radius) {
        int saved = clip(canvas, x, y, radius);
        float r = radius / 10;
        canvas.drawColor(0xff4f8fce);
        paint.setColor(0xff6fb07a);
        canvas.drawOval(x - 8 * r, y - 7 * r, x + 1 * r, y + 0 * r, paint);
        canvas.drawOval(x - 5 * r, y - 2 * r, x + 0 * r, y + 7 * r, paint);
        canvas.drawOval(x + 2 * r, y - 1 * r, x + 9 * r, y + 6 * r, paint);
        paint.setColor(0xffeef5fb);
        canvas.drawOval(x - 5 * r, y - 11.5f * r, x + 5 * r, y - 7.5f * r, paint);
        canvas.drawOval(x - 5 * r, y + 8 * r, x + 5 * r, y + 12 * r, paint);
        canvas.restoreToCount(saved);
    }

    private void moon(Canvas canvas, float x, float y, float radius) {
        int saved = clip(canvas, x, y, radius);
        float r = radius / 12;
        canvas.drawColor(0xffdbd8cf);
        paint.setColor(0xffb5b1a7);
        canvas.drawOval(x - 8 * r, y - 7 * r, x - 1 * r, y - 1 * r, paint);
        canvas.drawOval(x - 1 * r, y - 8 * r, x + 5 * r, y - 3 * r, paint);
        canvas.drawOval(x + 1 * r, y + 2 * r, x + 7 * r, y + 7 * r, paint);
        canvas.drawOval(x - 9 * r, y + 1 * r, x - 4 * r, y + 5 * r, paint);
        paint.setColor(0xffeeece6);
        canvas.drawCircle(x - 2 * r, y + 8 * r, 1.4f * r, paint);
        canvas.drawCircle(x + 7 * r, y - 3 * r, 1.1f * r, paint);
        canvas.restoreToCount(saved);
    }

    /**
     * The Moon with its phase.
     *
     * @param phase 0 to 1 from one new moon to the next
     * @param sun   direction of the lit side, clockwise from the right in degrees
     * @param pole  direction of the celestial north pole, likewise
     */
    void moon(Canvas canvas, float x, float y, float radius, double phase, double sun, double pole) {
        int saved = canvas.save();
        canvas.rotate((float) pole + 90, x, y);
        moon(canvas, x, y, radius);
        canvas.restoreToCount(saved);
        saved = canvas.save();
        canvas.rotate((float) sun, x, y);
        double terminator = Math.cos(2 * Math.PI * phase);
        Path dark = new Path();
        dark.arcTo(new RectF(x - radius, y - radius, x + radius, y + radius), -90, -180, true);
        for (int i = 1; i <= 48; i++) {
            double t = 1 - i / 24.0;
            dark.lineTo(x + (float) (terminator * radius * Math.sqrt(Math.max(0, 1 - t * t))), y + (float) t * radius);
        }
        dark.close();
        // The dark part shows faintly, as with earthshine.
        paint.setColor(context.getColor(R.color.moon_phase_shadow) & 0xffffff | 0xe0000000);
        canvas.drawPath(dark, paint);
        canvas.restoreToCount(saved);
    }

    /** The space station: a truss with four pairs of solar panels and the modules across it. */
    private void station(Canvas canvas, float x, float y, float radius) {
        int saved = canvas.save();
        canvas.translate(x, y);
        canvas.rotate(-30);
        canvas.scale(radius / 10, radius / 10);
        paint.setColor(0xffe9b04a);
        for (int side = -1; side <= 1; side += 2) {
            for (float along : new float[]{5.2f, 8.4f}) {
                canvas.drawRect(side * along - 1.2f, -5.6f, side * along + 1.2f, -.9f, paint);
                canvas.drawRect(side * along - 1.2f, .9f, side * along + 1.2f, 5.6f, paint);
            }
        }
        paint.setColor(0xff8291ab);
        canvas.drawRect(-9.6f, -.6f, 9.6f, .6f, paint);
        canvas.drawRoundRect(-1.5f, -5, 1.5f, 5, 1.4f, 1.4f, paint);
        canvas.drawRoundRect(-3.2f, 1.2f, 3.2f, 3.2f, 1, 1, paint);
        canvas.restoreToCount(saved);
    }

    private static int clip(Canvas canvas, float x, float y, float radius) {
        int saved = canvas.save();
        Path disc = new Path();
        disc.addCircle(x, y, radius, Path.Direction.CW);
        canvas.clipPath(disc);
        return saved;
    }

    private PlanetIcon planet(String body) {
        for (Planets.Body planet : Planets.Body.values()) {
            if (!planet.name().equals(body.toUpperCase(Locale.ROOT))) continue;
            return planets.computeIfAbsent(body, key -> {
                PlanetIcon icon = new PlanetIcon(context, planet);
                icon.layout(0, 0, ICON, ICON);
                return icon;
            });
        }
        return null;
    }
}
