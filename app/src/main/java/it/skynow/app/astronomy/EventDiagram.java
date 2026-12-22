package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import io.github.cosinekitty.astronomy.Aberration;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.Body;
import io.github.cosinekitty.astronomy.Time;
import io.github.cosinekitty.astronomy.Visibility;
import it.skynow.app.R;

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

    private static final float MARGIN = 12;
    /** Widest drawing; a wider view centres it. */
    private static final float MAX_WIDTH = 400;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DiagramBodies drawings;
    private final EventSky sky;
    public final Kind kind;
    private final String[] bodies;
    private final String angleLabel;
    private final double angle;
    private final float density;
    private final double[] brightnessSamples;
    /** Whether the planet of an elongation is seen after sunset rather than before sunrise. */
    private final boolean evening;

    public static EventDiagram of(Context context, SkyEvents.Event event, String angleLabel) {
        String[] bodies = event.bodies();
        double[] brightness = null;
        boolean evening = true;
        if (event.kind() == SkyEvents.Kind.CONJUNCTION) {
            Time time = Time.fromMillisecondsSince1970(event.best().toEpochMilli());
            double first = Astronomy.geoVector(Body.valueOf(bodies[0]), time, Aberration.Corrected).length();
            double second = Astronomy.geoVector(Body.valueOf(bodies[1]), time, Aberration.Corrected).length();
            if (first > second) bodies = new String[]{bodies[1], bodies[0]};
        }
        if (event.kind() == SkyEvents.Kind.ELONGATION) {
            evening = Astronomy.elongation(Body.valueOf(bodies[0]), Time.fromMillisecondsSince1970(event.exact().toEpochMilli()))
                    .getVisibility() == Visibility.Evening;
        }
        if (event.kind() == SkyEvents.Kind.BRIGHTNESS) {
            brightness = new double[29];
            Time peak = Time.fromMillisecondsSince1970(event.exact().toEpochMilli());
            Body planet = Body.valueOf(bodies[0]);
            for (int i = 0; i < brightness.length; i++) {
                brightness[i] = SkyEvents.apparentMagnitude(planet, peak.addDays((i - 14) / 2.0));
            }
        }
        return new EventDiagram(context, Kind.valueOf(event.kind().name()), bodies, event.value(), angleLabel, brightness, evening);
    }

    public EventDiagram(Context context, Kind kind, String[] bodies, double angle, String angleLabel) {
        this(context, kind, bodies, angle, angleLabel, null, true);
    }

    private EventDiagram(Context context, Kind kind, String[] bodies, double angle, String angleLabel,
                         double[] brightnessSamples, boolean evening) {
        super(context);
        this.kind = kind;
        this.bodies = bodies;
        this.angle = angle;
        this.angleLabel = angleLabel;
        this.brightnessSamples = brightnessSamples;
        this.evening = evening;
        drawings = new DiagramBodies(context);
        sky = new EventSky(drawings);
        density = getResources().getDisplayMetrics().density;
        setContentDescription(context.getString(kind.explanation)
                + (kind != Kind.ELONGATION ? "" : " " + context.getString(eveningText()) + ".")
                + (!schematic() ? "" : " " + context.getString(R.string.event_diagram_not_to_scale)));
    }

    /** Height that suits the drawing, in dp. */
    public int height() {
        return kind == Kind.BRIGHTNESS ? 160 : 190;
    }

    private boolean schematic() {
        return kind != Kind.SHOWER && kind != Kind.BRIGHTNESS;
    }

    /** Whether a window beside the geometry shows how the event looks. */
    private boolean hasSky() {
        return switch (kind) {
            case CONJUNCTION, OCCULTATION, TRANSIT, SOLAR_ECLIPSE, LUNAR_ECLIPSE -> true;
            default -> false;
        };
    }

    private int eveningText() {
        return evening ? R.string.event_diagram_evening : R.string.event_diagram_morning;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int saved = canvas.save();
        canvas.scale(density, density);
        float width = getWidth() / density;
        float height = getHeight() / density;
        if (kind == Kind.SHOWER) {
            sky.shower(canvas, new RectF(0, 0, width, height), getContext().getString(R.string.event_radiant));
        } else if (kind == Kind.BRIGHTNESS) {
            drawBrightness(canvas, width, height);
        } else {
            float drawn = Math.min(width, MAX_WIDTH);
            canvas.translate((width - drawn) / 2, 0);
            drawSchema(canvas, drawn, height);
        }
        canvas.restoreToCount(saved);
    }

    private void drawSchema(Canvas canvas, float width, float height) {
        float geometry = width;
        if (hasSky()) {
            float side = Math.min(width * .34f, height - 48);
            float top = (height - side - 18) / 2;
            RectF window = new RectF(width - MARGIN - side, top, width - MARGIN, top + side);
            sky.draw(canvas, kind, window, bodies, angle, angleLabel);
            label(canvas, getContext().getString(R.string.event_diagram_as_seen), window.centerX(), window.bottom + 16,
                    Paint.Align.CENTER, 11, R.color.sky_muted);
            geometry = window.left - 4;
        }
        switch (kind) {
            case OPPOSITION -> drawOpposition(canvas, width, height);
            case QUADRATURE_EAST, QUADRATURE_WEST -> drawQuadrature(canvas, width, height);
            case ELONGATION -> drawElongation(canvas, width, height);
            case CONJUNCTION -> drawConjunction(canvas, geometry, height);
            case OCCULTATION -> drawLine(canvas, geometry, height, "Earth", "Moon", bodies[1]);
            case TRANSIT -> drawLine(canvas, geometry, height, "Sun", bodies[0], "Earth");
            case SOLAR_ECLIPSE, LUNAR_ECLIPSE -> drawEclipse(canvas, geometry, height);
            default -> { }
        }
        label(canvas, getContext().getString(R.string.event_diagram_not_to_scale), hasSky() ? MARGIN : width - MARGIN,
                height - 9, hasSky() ? Paint.Align.LEFT : Paint.Align.RIGHT, 10, R.color.sky_muted);
    }

    // The orbits are seen from the north: the planets go around counterclockwise, so the evening sky is below Earth.

    private void drawOpposition(Canvas canvas, float width, float height) {
        float sunX = width * .13f;
        float earthX = width * .47f;
        float planetX = width * .8f;
        float y = height / 2;
        orbit(canvas, sunX, y, earthX - sunX);
        orbit(canvas, sunX, y, planetX - sunX);
        linePaint();
        canvas.drawLine(sunX, y, planetX, y, paint);
        arc(canvas, earthX, y, 27, 180, 180);
        label(canvas, "180°", earthX + 25, y - 22, Paint.Align.LEFT, 15, R.color.sky_accent);
        lit(canvas, "Earth", earthX, y, sunX, y);
        lit(canvas, bodies[0], planetX, y, sunX, y);
        drawings.draw(canvas, "Sun", sunX, y);
        bodyLabel(canvas, "Sun", sunX, y + 38, Paint.Align.CENTER);
        // Beside the orbits, which bend towards the Sun.
        bodyLabel(canvas, "Earth", earthX + 6, y + 26, Paint.Align.LEFT);
        bodyLabel(canvas, bodies[0], planetX + 6, y + 33, Paint.Align.LEFT);
    }

    private void drawQuadrature(Canvas canvas, float width, float height) {
        float down = kind == Kind.QUADRATURE_EAST ? 1 : -1;
        float sunX = width * .16f;
        float earthX = width * .56f;
        float y = height / 2 - down * 50;
        float planetY = y + down * 92;
        orbit(canvas, sunX, y, earthX - sunX);
        float planetOrbit = (float) Math.hypot(earthX - sunX, planetY - y);
        orbit(canvas, sunX, y, planetOrbit);
        linePaint();
        canvas.drawLine(sunX, y, earthX, y, paint);
        canvas.drawLine(earthX, y, earthX, planetY, paint);
        // The small square marks the angle between the two lines of sight.
        canvas.drawLine(earthX - 18, y, earthX - 18, y + down * 18, paint);
        canvas.drawLine(earthX - 18, y + down * 18, earthX, y + down * 18, paint);
        label(canvas, "90°", earthX - 24, y + down * 24 + 5, Paint.Align.RIGHT, 15, R.color.sky_accent);
        lit(canvas, "Earth", earthX, y, sunX, y);
        lit(canvas, bodies[0], earthX, planetY, sunX, y);
        drawings.draw(canvas, "Sun", sunX, y);
        bodyLabel(canvas, "Sun", sunX, y + down * 34 + 5, Paint.Align.CENTER);
        bodyLabel(canvas, "Earth", sunX + planetOrbit + 8, y + 5, Paint.Align.LEFT);
        bodyLabel(canvas, bodies[0], earthX + 24, planetY + 5, Paint.Align.LEFT);
    }

    /** At greatest elongation the line of sight touches the planet's orbit. */
    private void drawElongation(Canvas canvas, float width, float height) {
        float down = evening ? 1 : -1;
        float distance = Math.min(140, width * .4f);
        double radians = Math.toRadians(angle);
        float sunX = width * .24f;
        float y = height / 2 - down * 42;
        float earthX = sunX + distance;
        float planetX = sunX + distance * (float) Math.pow(Math.sin(radians), 2);
        float planetY = y + down * distance * (float) (Math.sin(radians) * Math.cos(radians));
        orbit(canvas, sunX, y, distance * (float) Math.sin(radians));
        orbit(canvas, sunX, y, distance);
        linePaint();
        canvas.drawLine(sunX, y, earthX, y, paint);
        canvas.drawLine(earthX, y, planetX, planetY, paint);
        float radius = angle < 30 ? 55 : 40;
        arc(canvas, earthX, y, radius, 180, -down * (float) angle);
        // A narrow angle has no room for its value.
        boolean narrow = angle < 30;
        double middle = radians / 2;
        label(canvas, angleLabel, narrow ? earthX - radius * .55f : earthX - (radius + 17) * (float) Math.cos(middle),
                narrow ? y - down * 14 + 5 : y + down * (radius + 17) * (float) Math.sin(middle) + 5, Paint.Align.CENTER, 15, R.color.sky_accent);
        lit(canvas, "Earth", earthX, y, sunX, y);
        lit(canvas, bodies[0], planetX, planetY, sunX, y);
        drawings.draw(canvas, "Sun", sunX, y);
        bodyLabel(canvas, "Sun", sunX, y - down * 30 + 5, Paint.Align.CENTER);
        bodyLabel(canvas, "Earth", earthX + 16, y + 5, Paint.Align.LEFT);
        bodyLabel(canvas, bodies[0], planetX, planetY + down * 22 + 5, Paint.Align.CENTER);
        label(canvas, getContext().getString(eveningText()), width - MARGIN, evening ? 22 : height - 26,
                Paint.Align.RIGHT, 12, R.color.sky_accent);
    }

    private void drawConjunction(Canvas canvas, float width, float height) {
        float earthX = 30;
        float nearerX = width * .5f;
        float fartherX = width * .82f;
        float y = height / 2;
        float slope = .24f;
        float nearerY = y + (nearerX - earthX) * slope;
        float fartherY = y - (fartherX - earthX) * slope;
        linePaint();
        canvas.drawLine(earthX, y, nearerX, nearerY, paint);
        canvas.drawLine(earthX, y, fartherX, fartherY, paint);
        float half = (float) Math.toDegrees(Math.atan(slope));
        arc(canvas, earthX, y, 40, -half, 2 * half);
        drawings.draw(canvas, "Earth", earthX, y);
        drawings.draw(canvas, bodies[0], nearerX, nearerY);
        drawings.draw(canvas, bodies[1], fartherX, fartherY);
        bodyLabel(canvas, "Earth", earthX, y + 27, Paint.Align.CENTER);
        bodyLabel(canvas, bodies[0], nearerX, nearerY + DiagramBodies.radius(bodies[0]) + 17, Paint.Align.CENTER);
        bodyLabel(canvas, bodies[1], fartherX, fartherY - DiagramBodies.radius(bodies[1]) - 8, Paint.Align.CENTER);
    }

    /** Three bodies in a row; the line of sight stops being visible behind the middle one of an occultation. */
    private void drawLine(Canvas canvas, float width, float height, String first, String middle, String last) {
        float left = 34;
        float right = width - 30;
        float center = kind == Kind.OCCULTATION ? left + (right - left) * .42f : left + (right - left) * .56f;
        float y = height / 2 - 6;
        linePaint();
        canvas.drawLine(left, y, center, y, paint);
        if (kind == Kind.OCCULTATION) paint.setPathEffect(new DashPathEffect(new float[]{4, 4}, 0));
        canvas.drawLine(center, y, right, y, paint);
        paint.setPathEffect(null);
        for (String body : new String[]{first, middle, last}) {
            float x = body.equals(first) ? left : body.equals(middle) ? center : right;
            if (kind == Kind.TRANSIT && !body.equals("Sun")) lit(canvas, body, x, y, left, y);
            else drawings.draw(canvas, body, x, y);
            bodyLabel(canvas, body, x, body.equals(middle) ? y - 20 : y + 38, Paint.Align.CENTER);
        }
    }

    private void drawEclipse(Canvas canvas, float width, float height) {
        boolean lunar = kind == Kind.LUNAR_ECLIPSE;
        float earth = 13;
        float moon = 5;
        float sunX = 32;
        float y = height / 2 - 6;
        float farther = width - 30;
        float nearer = farther - (lunar ? 48 : 42);
        float obstacle = lunar ? earth : moon;
        float reach = lunar ? width - 4 - nearer : farther - nearer;
        float length = nearer - sunX;
        // The Sun's rays that graze the obstacle bound its shadow: the umbra narrows, the penumbra widens.
        float umbra = Math.max(0, obstacle - (DiagramBodies.SUN - obstacle) * reach / length);
        float penumbra = obstacle + (DiagramBodies.SUN + obstacle) * reach / length;
        shape(canvas, 0x30f2b84f, sunX, y, DiagramBodies.SUN, nearer, obstacle);
        if (lunar) fade(nearer, nearer + reach);
        shape(canvas, 0x40060b18, nearer, y, obstacle, nearer + reach, penumbra);
        if (lunar) {
            shape(canvas, 0x90060b18, nearer, y, obstacle, nearer + reach, umbra);
            paint.setShader(null);
        } else {
            float tip = Math.min(reach, obstacle * length / (DiagramBodies.SUN - obstacle));
            shape(canvas, 0x90060b18, nearer, y, obstacle, nearer + tip, umbra);
        }
        drawings.draw(canvas, "Sun", sunX, y);
        String middle = lunar ? "Earth" : "Moon";
        String last = lunar ? "Moon" : "Earth";
        drawings.draw(canvas, middle, nearer, y, obstacle);
        drawings.night(canvas, middle, nearer, y, obstacle, sunX, y);
        drawings.draw(canvas, last, farther, y, lunar ? moon : earth);
        if (lunar) {
            paint.setColor(0xb38a3420);
            canvas.drawCircle(farther, y, moon, paint);
        } else {
            drawings.night(canvas, last, farther, y, earth, sunX, y);
            // Where the shadow falls on Earth.
            paint.setColor(0xe6101a30);
            canvas.drawOval(farther - earth, y - 3.5f, farther - earth + 4, y + 3.5f, paint);
        }
        bodyLabel(canvas, "Sun", sunX, y + 38, Paint.Align.CENTER);
        bodyLabel(canvas, middle, nearer, y - obstacle - 12, Paint.Align.CENTER);
        bodyLabel(canvas, last, farther, y + (lunar ? 46 : 38), Paint.Align.CENTER);
    }

    /** Makes the next shapes, an open-ended shadow, fade out towards {@code toX}. */
    private void fade(float fromX, float toX) {
        paint.setShader(new LinearGradient(fromX, 0, toX, 0, new int[]{0xff060b18, 0xff060b18, 0x00060b18},
                new float[]{0, .6f, 1}, Shader.TileMode.CLAMP));
    }

    /** Fills the band between two vertical segments centred on {@code y}. */
    private void shape(Canvas canvas, int color, float fromX, float y, float fromHalf, float toX, float toHalf) {
        Path band = new Path();
        band.moveTo(fromX, y - fromHalf);
        band.lineTo(toX, y - toHalf);
        band.lineTo(toX, y + toHalf);
        band.lineTo(fromX, y + fromHalf);
        band.close();
        paint.setColor(color);
        canvas.drawPath(band, paint);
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

    /** A body with its night side away from the Sun. */
    private void lit(Canvas canvas, String body, float x, float y, float sunX, float sunY) {
        drawings.draw(canvas, body, x, y);
        drawings.night(canvas, body, x, y, DiagramBodies.radius(body), sunX, sunY);
    }

    private void orbit(Canvas canvas, float x, float y, float radius) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f);
        paint.setColor(getContext().getColor(R.color.sky_muted));
        paint.setAlpha(80);
        canvas.drawCircle(x, y, radius, paint);
        paint.setStyle(Paint.Style.FILL);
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
        label(canvas, drawings.name(body), x, y, align, 13, R.color.sky_text);
    }

    private void label(Canvas canvas, String text, float x, float y, Paint.Align align, float size, int color) {
        paint.setColor(getContext().getColor(color));
        paint.setTextSize(size);
        paint.setTextAlign(align);
        canvas.drawText(text, x, y, paint);
    }
}
