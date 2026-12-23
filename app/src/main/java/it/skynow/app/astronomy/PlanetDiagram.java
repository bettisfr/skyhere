package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.view.View;
import it.skynow.app.R;
import java.time.Instant;

/** A planet or the Sun: either where it and Earth are around the Sun, seen from the north, or its size next to Earth's. */
public final class PlanetDiagram extends View {
    private static final String[] ORDER = {"Mercury", "Venus", "Earth", "Mars", "Jupiter", "Saturn", "Uranus", "Neptune"};
    private static final float MAX_WIDTH = 400, INNER = 25, STEP = 12.5f, LARGEST = 50;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DiagramBodies drawings;
    private final float density;
    private final boolean size;
    private final String planet, note;
    private final double earthPerPlanet;
    private final double[] longitudes = new double[ORDER.length];

    private PlanetDiagram(Context context, boolean size, String body, double diameterKm, Instant now, String note) {
        super(context);
        this.size = size;
        this.note = note;
        planet = body;
        earthPerPlanet = PlanetFacts.EARTH_DIAMETER_KM / diameterKm;
        for (int i = 0; i < ORDER.length; i++) longitudes[i] = PlanetFacts.longitude(ORDER[i], now);
        drawings = new DiagramBodies(context);
        density = getResources().getDisplayMetrics().density;
    }

    /** The planets around the Sun, with the line from Earth to {@code body}: a planet or the Sun. */
    public static PlanetDiagram orbits(Context context, String body, Instant now, String note) {
        return new PlanetDiagram(context, false, body, 1, now, note);
    }

    /** {@code body} next to Earth: a planet, the Sun or the Moon. */
    public static PlanetDiagram size(Context context, String body, double diameterKm, Instant now, String note) {
        return new PlanetDiagram(context, true, body, diameterKm, now, note);
    }

    /** Height that suits the drawing, in dp. */
    public int height() {
        return size ? 164 : 264;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int saved = canvas.save();
        canvas.scale(density, density);
        float width = getWidth() / density;
        float drawn = Math.min(width, MAX_WIDTH);
        canvas.translate((width - drawn) / 2, 0);
        if (size) drawSize(canvas, drawn);
        else drawOrbits(canvas, drawn);
        // The Sun fills the right of its card.
        boolean left = size && planet.equals("Sun");
        label(canvas, note, left ? 12 : drawn - 12, height() - 9, left ? Paint.Align.LEFT : Paint.Align.RIGHT, 10,
                R.color.sky_muted, false);
        canvas.restoreToCount(saved);
    }

    private void drawOrbits(Canvas canvas, float width) {
        float x = width / 2, y = 122;
        int outline = getContext().getColor(R.color.sky_path_outline);
        int accent = getContext().getColor(R.color.sky_accent);
        float[][] at = new float[ORDER.length][];
        boolean sun = planet.equals("Sun");
        int target = 0;
        for (int i = 0; i < ORDER.length; i++) {
            float radius = INNER + i * STEP;
            double angle = Math.toRadians(longitudes[i]);
            at[i] = new float[]{x + radius * (float) Math.cos(angle), y - radius * (float) Math.sin(angle)};
            boolean main = ORDER[i].equals(sun ? "Earth" : planet);
            if (main) target = i;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(main ? 1.6f : 1);
            paint.setColor(main ? accent : outline & 0xffffff | 0x60000000);
            canvas.drawCircle(x, y, radius, paint);
        }
        drawings.draw(canvas, "Sun", x, y, 11);
        for (int i = 0; i < ORDER.length; i++) {
            if (i == target || i == 2) continue;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(getContext().getColor(R.color.sky_muted) & 0xffffff | 0xa0000000);
            canvas.drawCircle(at[i][0], at[i][1], 2.6f, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.6f);
        paint.setColor(accent);
        paint.setPathEffect(new DashPathEffect(new float[]{4, 3}, 0));
        float[] end = sun ? new float[]{x, y} : at[target];
        canvas.drawLine(at[2][0], at[2][1], end[0], end[1], paint);
        paint.setPathEffect(null);
        if (sun) {
            drawings.draw(canvas, "Sun", x, y, 11);
            body(canvas, "Earth", at[2], x, y, 6);
            name(canvas, "Earth", at[2], end, 6, false);
            name(canvas, "Sun", end, at[2], 11, true);
            return;
        }
        body(canvas, "Earth", at[2], x, y, 6);
        body(canvas, planet, at[target], x, y, target > 3 ? 9 : 7);
        name(canvas, "Earth", at[2], at[target], 6, false);
        name(canvas, planet, at[target], at[2], target > 3 ? 9 : 7, true);
    }

    private void body(Canvas canvas, String name, float[] at, float sunX, float sunY, float radius) {
        drawings.draw(canvas, name, at[0], at[1], radius);
        drawings.night(canvas, name, at[0], at[1], radius, sunX, sunY);
    }

    /** Names a body on the side away from the other one, over the orbits. */
    private void name(Canvas canvas, String body, float[] at, float[] other, float radius, boolean main) {
        boolean right = at[0] >= other[0];
        float gap = radius * (body.equals("Saturn") ? 1.8f : 1) + 5;
        float x = at[0] + (right ? gap : -gap), y = at[1] + 4;
        Paint.Align align = right ? Paint.Align.LEFT : Paint.Align.RIGHT;
        String text = drawings.name(body);
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(getContext().getColor(R.color.sky_subtle));
        paint.setTextSize(12);
        paint.setTextAlign(align);
        paint.setFakeBoldText(main);
        canvas.drawText(text, x, y, paint);
        label(canvas, text, x, y, align, 12, main ? R.color.sky_text : R.color.sky_muted, main);
    }

    private void drawSize(Canvas canvas, float width) {
        if (planet.equals("Sun")) {
            drawSunSize(canvas, width);
            return;
        }
        // The upright ring of Uranus needs room above and below.
        float largest = planet.equals("Uranus") ? 36 : LARGEST;
        float planetRadius = (float) (largest / Math.max(1, earthPerPlanet));
        float earthRadius = (float) (planetRadius * earthPerPlanet);
        float y = 64;
        String[] bodies = {"Earth", planet};
        float[] radii = {earthRadius, planetRadius};
        for (int i = 0; i < 2; i++) {
            float x = width * (i == 0 ? .27f : .68f);
            drawings.draw(canvas, bodies[i], x, y, radii[i]);
            label(canvas, drawings.name(bodies[i]), x, y + LARGEST + 20, Paint.Align.CENTER, 12,
                    i == 1 ? R.color.sky_text : R.color.sky_muted, i == 1);
        }
    }

    /** Next to an Earth that can still be seen, only the edge of the Sun fits. */
    private void drawSunSize(Canvas canvas, float width) {
        float earth = 2.2f, y = 74, x = width * .2f;
        float radius = (float) (earth / earthPerPlanet);
        canvas.save();
        canvas.translate(width * .42f + radius, y);
        drawings.drawPlain(canvas, "Sun", radius);
        canvas.restore();
        drawings.draw(canvas, "Earth", x, y, earth);
        label(canvas, drawings.name("Earth"), x, y + 20, Paint.Align.CENTER, 12, R.color.sky_muted, false);
        paint.setColor(0xff5c3a00);
        paint.setTextSize(14);
        paint.setFakeBoldText(true);
        canvas.drawText(drawings.name("Sun"), width * .72f, y + 5, paint);
        paint.setFakeBoldText(false);
    }

    private void label(Canvas canvas, String text, float x, float y, Paint.Align align, float size, int color, boolean bold) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(color));
        paint.setTextSize(size);
        paint.setTextAlign(align);
        paint.setFakeBoldText(bold);
        canvas.drawText(text, x, y, paint);
        paint.setFakeBoldText(false);
    }
}
