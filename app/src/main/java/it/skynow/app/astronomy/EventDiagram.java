package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.Time;
import it.skynow.app.R;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Schematic illustrations of the geometry of the events in the observing calendar. */
public final class EventDiagram extends View {
    public enum Kind {
        CONJUNCTION(R.string.event_conjunction_meaning, R.string.event_conjunction_explanation),
        OCCULTATION(R.string.event_occultation_meaning, R.string.event_occultation_explanation),
        OPPOSITION(R.string.event_opposition_meaning, R.string.event_opposition_explanation),
        ELONGATION(R.string.event_elongation_meaning, R.string.event_elongation_explanation),
        BRIGHTNESS(R.string.event_brightness_meaning, R.string.event_brightness_explanation),
        QUADRATURE_EAST(R.string.event_quadrature_meaning, R.string.event_quadrature_explanation_east),
        QUADRATURE_WEST(R.string.event_quadrature_meaning, R.string.event_quadrature_explanation_west),
        SHOWER(R.string.event_shower_meaning, R.string.event_shower_explanation),
        SOLAR_ECLIPSE(R.string.event_solar_eclipse_meaning, R.string.event_solar_eclipse_explanation),
        LUNAR_ECLIPSE(R.string.event_lunar_eclipse_meaning, R.string.event_lunar_eclipse_explanation),
        TRANSIT(R.string.event_transit_meaning, R.string.event_transit_explanation);

        public final int title, explanation;

        Kind(int title, int explanation) {
            this.title = title;
            this.explanation = explanation;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Map<String, PlanetIcon> planets = new HashMap<>();
    public final Kind kind;
    private final String[] bodies;
    private final String angleLabel;
    private final double angle;
    private final float density;
    private final double[] brightnessSamples;

    public static EventDiagram of(Context context, SkyEvents.Event event, String angleLabel) {
        String[] bodies = event.bodies();
        double[] brightness = null;
        if (event.kind() == SkyEvents.Kind.CONJUNCTION) {
            Time time = Time.fromMillisecondsSince1970(event.best().toEpochMilli());
            double first = Astronomy.geoVector(Body.valueOf(bodies[0]), time, Aberration.Corrected).length();
            double second = Astronomy.geoVector(Body.valueOf(bodies[1]), time, Aberration.Corrected).length();
            if (first > second) bodies = new String[]{bodies[1], bodies[0]};
        }
        if (event.kind() == SkyEvents.Kind.BRIGHTNESS) {
            brightness = new double[29];
            Time peak = Time.fromMillisecondsSince1970(event.exact().toEpochMilli());
            Body planet = Body.valueOf(bodies[0]);
            for (int i = 0; i < brightness.length; i++) {
                brightness[i] = SkyEvents.apparentMagnitude(planet, peak.addDays((i - 14) / 2.0));
            }
        }
        return new EventDiagram(context, Kind.valueOf(event.kind().name()), bodies, event.value(), angleLabel, brightness);
    }

    public EventDiagram(Context context, Kind kind, String[] bodies, double angle, String angleLabel) {
        this(context, kind, bodies, angle, angleLabel, null);
    }

    private EventDiagram(Context context, Kind kind, String[] bodies, double angle, String angleLabel, double[] brightnessSamples) {
        super(context);
        this.kind = kind;
        this.bodies = bodies;
        this.angle = angle;
        this.angleLabel = angleLabel;
        this.brightnessSamples = brightnessSamples;
        density = getResources().getDisplayMetrics().density;
        int size = Math.round(34 * density);
        for (String body : bodies) {
            for (Planets.Body planet : Planets.Body.values()) {
                if (!planet.name().equals(body.toUpperCase(Locale.ROOT))) continue;
                PlanetIcon icon = new PlanetIcon(context, planet);
                icon.layout(0, 0, size, size);
                planets.put(body, icon);
            }
        }
        setContentDescription(context.getString(kind.explanation) + (!schematic() ? ""
                : " " + context.getString(R.string.event_diagram_not_to_scale)));
    }

    private boolean schematic() {
        return kind != Kind.SHOWER && kind != Kind.BRIGHTNESS;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int saved = canvas.save();
        canvas.scale(density, density);
        float width = getWidth() / density;
        float fullHeight = getHeight() / density;
        float height = schematic() ? fullHeight - 15 : fullHeight;
        switch (kind) {
            case QUADRATURE_EAST, QUADRATURE_WEST -> drawQuadrature(canvas, width, height);
            case CONJUNCTION -> drawConjunction(canvas, width, height);
            case ELONGATION -> drawElongation(canvas, width, height);
            case BRIGHTNESS -> drawBrightness(canvas, width, height);
            case OPPOSITION -> drawAlignment(canvas, width, height, "Sun", "Earth", bodies[0], true);
            case OCCULTATION -> drawAlignment(canvas, width, height, "Earth", "Moon", bodies[1], false);
            case SOLAR_ECLIPSE -> drawAlignment(canvas, width, height, "Sun", "Moon", "Earth", false);
            case LUNAR_ECLIPSE -> drawAlignment(canvas, width, height, "Sun", "Earth", "Moon", false);
            case TRANSIT -> drawAlignment(canvas, width, height, "Sun", bodies[0], "Earth", false);
            case SHOWER -> drawShower(canvas, width, height);
        }
        if (schematic()) label(canvas, getContext().getString(R.string.event_diagram_not_to_scale),
                width - 8, fullHeight - 6, Paint.Align.RIGHT, 10, R.color.sky_muted);
        canvas.restoreToCount(saved);
    }

    private void drawQuadrature(Canvas canvas, float width, float height) {
        boolean eastern = kind == Kind.QUADRATURE_EAST;
        float sunX = width * .23f;
        float earthX = width * .59f;
        float earthY = eastern ? 30 : height - 30;
        float planetY = eastern ? height - 30 : 30;
        float direction = eastern ? 1 : -1;

        linePaint();
        canvas.drawLine(sunX, earthY, earthX, earthY, paint);
        canvas.drawLine(earthX, earthY, earthX, planetY, paint);
        // The small square marks the angle between the two lines of sight.
        canvas.drawLine(earthX - 18, earthY, earthX - 18, earthY + direction * 18, paint);
        canvas.drawLine(earthX - 18, earthY + direction * 18, earthX, earthY + direction * 18, paint);
        label(canvas, "90°", earthX - 23, earthY + direction * 25 + 5, Paint.Align.RIGHT, 15, R.color.sky_accent);
        body(canvas, "Sun", sunX, earthY);
        body(canvas, "Earth", earthX, earthY);
        body(canvas, bodies[0], earthX, planetY);
        bodyLabel(canvas, "Sun", sunX, earthY + direction * 36 + (direction < 0 ? 5 : 0), Paint.Align.CENTER);
        bodyLabel(canvas, "Earth", earthX + 15, earthY + 5, Paint.Align.LEFT);
        bodyLabel(canvas, bodies[0], earthX + 20, planetY + 5, Paint.Align.LEFT);
    }

    private void drawConjunction(Canvas canvas, float width, float height) {
        float earthX = width * .16f;
        float nearerX = width * .43f;
        float fartherX = width * .78f;
        float center = height / 2;
        float nearerY = center - 23;
        float fartherY = center + 29;
        linePaint();
        canvas.drawLine(earthX, center, nearerX, nearerY, paint);
        canvas.drawLine(earthX, center, fartherX, fartherY, paint);
        float upperAngle = (float) Math.toDegrees(Math.atan2(center - nearerY, nearerX - earthX));
        float lowerAngle = (float) Math.toDegrees(Math.atan2(fartherY - center, fartherX - earthX));
        arc(canvas, earthX, center, 35, -upperAngle, upperAngle + lowerAngle);
        label(canvas, angleLabel, earthX + 52, center + 5, Paint.Align.LEFT, 15, R.color.sky_accent);
        body(canvas, "Earth", earthX, center);
        body(canvas, bodies[0], nearerX, nearerY);
        body(canvas, bodies[1], fartherX, fartherY);
        bodyLabel(canvas, "Earth", earthX, center + 30, Paint.Align.CENTER);
        bodyLabel(canvas, bodies[0], nearerX, nearerY - 23, Paint.Align.CENTER);
        bodyLabel(canvas, bodies[1], fartherX, fartherY + 28, Paint.Align.CENTER);
    }

    private void drawElongation(Canvas canvas, float width, float height) {
        float diameter = Math.min(width * .6f, (height - 50) * 1.6f);
        float sunX = (width - diameter) / 2;
        float earthX = sunX + diameter;
        float center = height - 38;
        double radians = Math.toRadians(angle);
        float planetX = sunX + diameter * (float) Math.pow(Math.sin(radians), 2);
        float planetY = center - diameter * (float) (Math.sin(radians) * Math.cos(radians));
        linePaint();
        canvas.drawLine(sunX, center, earthX, center, paint);
        canvas.drawLine(earthX, center, planetX, planetY, paint);
        float radius = angle < 30 ? 55 : 42;
        arc(canvas, earthX, center, radius, 180, (float) angle);
        float labelX = earthX - radius - 13;
        float labelY = angle < 30 ? center + 18 : center - 55 * (float) Math.sin(radians / 2) - 5;
        label(canvas, angleLabel, labelX, labelY, Paint.Align.CENTER, 15, R.color.sky_accent);
        body(canvas, "Sun", sunX, center);
        body(canvas, "Earth", earthX, center);
        body(canvas, bodies[0], planetX, planetY);
        bodyLabel(canvas, "Sun", sunX, center + 32, Paint.Align.CENTER);
        bodyLabel(canvas, "Earth", earthX, center + 32, Paint.Align.CENTER);
        bodyLabel(canvas, bodies[0], planetX, Math.max(12, planetY - 22), Paint.Align.CENTER);
    }

    private void drawAlignment(Canvas canvas, float width, float height, String first, String middle, String last,
                               boolean opposition) {
        float left = width * .19f;
        float center = width / 2;
        float right = width * .81f;
        float y = height / 2 - 7;
        if (kind == Kind.SOLAR_ECLIPSE || kind == Kind.LUNAR_ECLIPSE) {
            // The eclipsed body lies inside the obstacle's shadow.
            paint.setColor(0x40546074);
            Path shadow = new Path();
            shadow.moveTo(center, y - 10);
            shadow.lineTo(right + 14, y - 4);
            shadow.lineTo(right + 14, y + 4);
            shadow.lineTo(center, y + 10);
            shadow.close();
            canvas.drawPath(shadow, paint);
        }
        linePaint();
        canvas.drawLine(left, y, right, y, paint);
        if (opposition) {
            arc(canvas, center, y, 35, 180, 180);
            label(canvas, "180°", center, y - 43, Paint.Align.CENTER, 15, R.color.sky_accent);
        }
        body(canvas, first, left, y);
        body(canvas, middle, center, y);
        body(canvas, last, right, y);
        bodyLabel(canvas, first, left, y + 34, Paint.Align.CENTER);
        bodyLabel(canvas, middle, center, y + 34, Paint.Align.CENTER);
        bodyLabel(canvas, last, right, y + 34, Paint.Align.CENTER);
    }

    private void drawBrightness(Canvas canvas, float width, float height) {
        if (brightnessSamples == null) return;
        double minimum = brightnessSamples[0];
        double maximum = minimum;
        for (double magnitude : brightnessSamples) {
            minimum = Math.min(minimum, magnitude);
            maximum = Math.max(maximum, magnitude);
        }
        double range = Math.max(maximum - minimum, 0.000001);
        float left = 20;
        float right = width - 20;
        float top = 36;
        float bottom = height - 31;
        paint.setColor(getContext().getColor(R.color.sky_grid));
        paint.setStrokeWidth(1);
        canvas.drawLine(left, bottom, right, bottom, paint);
        Path curve = new Path();
        for (int i = 0; i < brightnessSamples.length; i++) {
            float x = left + (right - left) * i / (brightnessSamples.length - 1);
            float y = top + (bottom - top) * (float) ((brightnessSamples[i] - minimum) / range);
            if (i == 0) curve.moveTo(x, y);
            else curve.lineTo(x, y);
        }
        linePaint();
        paint.setStrokeWidth(2);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(curve, paint);
        paint.setStyle(Paint.Style.FILL);
        float peakX = width / 2;
        float peakY = top + (bottom - top) * (float) ((brightnessSamples[14] - minimum) / range);
        canvas.drawCircle(peakX, peakY, 4, paint);
        label(canvas, angleLabel, peakX, peakY - 12, Paint.Align.CENTER, 15, R.color.sky_accent);
        label(canvas, getContext().getString(R.string.event_brightness_before), left, height - 12,
                Paint.Align.LEFT, 11, R.color.sky_muted);
        label(canvas, getContext().getString(R.string.event_brightness_after), right, height - 12,
                Paint.Align.RIGHT, 11, R.color.sky_muted);
    }

    private void drawShower(Canvas canvas, float width, float height) {
        float x = width * .35f;
        float y = height * .48f;
        linePaint();
        paint.setColor(getContext().getColor(R.color.solar_event_disk));
        paint.setStrokeWidth(2.5f);
        float[] directions = {-155, -105, -55, -15, 25, 70, 145};
        for (float direction : directions) {
            double radians = Math.toRadians(direction);
            float dx = (float) Math.cos(radians);
            float dy = (float) Math.sin(radians);
            canvas.drawLine(x + dx * 22, y + dy * 22, x + dx * 50, y + dy * 50, paint);
            canvas.drawCircle(x + dx * 50, y + dy * 50, 2.5f, paint);
        }
        paint.setColor(getContext().getColor(R.color.sky_accent));
        canvas.drawCircle(x, y, 4, paint);
        label(canvas, getContext().getString(R.string.event_radiant), x + 65, y + 5, Paint.Align.LEFT, 13, R.color.sky_text);
    }

    private void linePaint() {
        paint.setColor(getContext().getColor(R.color.sky_accent));
        paint.setStrokeWidth(1.5f);
        paint.setStyle(Paint.Style.FILL);
    }

    private void arc(Canvas canvas, float x, float y, float radius, float from, float sweep) {
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawArc(new RectF(x - radius, y - radius, x + radius, y + radius), from, sweep, false, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void bodyLabel(Canvas canvas, String body, float x, float y, Paint.Align align) {
        String name = switch (body) {
            case "Sun" -> getContext().getString(R.string.sun);
            case "Earth" -> getContext().getString(R.string.event_diagram_earth);
            default -> SkyEventText.body(getContext(), body);
        };
        label(canvas, name, x, y, align, 13, R.color.sky_text);
    }

    private void label(Canvas canvas, String text, float x, float y, Paint.Align align, float size, int color) {
        paint.setColor(getContext().getColor(color));
        paint.setTextSize(size);
        paint.setTextAlign(align);
        canvas.drawText(text, x, y, paint);
    }

    private void body(Canvas canvas, String name, float x, float y) {
        switch (name) {
            case "Sun" -> {
                paint.setColor(getContext().getColor(R.color.solar_event_disk));
                canvas.drawCircle(x, y, 20, paint);
            }
            case "Earth" -> {
                paint.setColor(0xff548bc4);
                canvas.drawCircle(x, y, 10, paint);
                paint.setColor(0xff72ae79);
                canvas.drawOval(x - 6, y - 7, x + 2, y + 1, paint);
                canvas.drawOval(x + 1, y + 1, x + 6, y + 6, paint);
            }
            case "Moon" -> {
                paint.setColor(0xffb7bfcc);
                canvas.drawCircle(x, y, 12, paint);
                paint.setColor(0xff929baa);
                canvas.drawCircle(x - 4, y - 3, 3, paint);
                canvas.drawCircle(x + 4, y + 4, 2.5f, paint);
            }
            default -> {
                PlanetIcon planet = planets.get(name);
                if (planet != null) {
                    int saved = canvas.save();
                    canvas.translate(x - 17, y - 17);
                    canvas.scale(1 / density, 1 / density);
                    planet.draw(canvas);
                    canvas.restoreToCount(saved);
                } else {
                    paint.setColor(getContext().getColor(R.color.solar_event_disk));
                    Path star = new Path();
                    star.moveTo(x, y - 9);
                    star.lineTo(x + 3, y - 3);
                    star.lineTo(x + 9, y);
                    star.lineTo(x + 3, y + 3);
                    star.lineTo(x, y + 9);
                    star.lineTo(x - 3, y + 3);
                    star.lineTo(x - 9, y);
                    star.lineTo(x - 3, y - 3);
                    star.close();
                    canvas.drawPath(star, paint);
                }
            }
        }
    }
}
