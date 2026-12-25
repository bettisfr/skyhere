package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;
import it.skynow.app.R;

/** One moment of an eclipse or a transit: the Moon or a planet in front of the Sun, or Earth's shadow over the Moon. */
public final class EclipseView extends View {
    /** Width of the ring of penumbra around the umbra: twice the Sun's radius, in radii of the Moon. */
    private static final double PENUMBRA_WIDTH = 2.05;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DiagramBodies bodies;
    private final boolean lunar, transit, small;
    private final int day, dark, night, outline, ground;
    private final float density;
    private EclipseSimulation.Frame frame;

    /** {@code small} draws only the disk, as an icon, without the sky around it. */
    public EclipseView(Context context, EclipseSimulation simulation, boolean small) {
        this(context, simulation.lunar, simulation.planet != null, small);
    }

    /** The icon of an eclipse in a list: how it looks at its visible maximum. */
    public static EclipseView icon(Context context, EclipseCatalog.Event event) {
        EclipseView icon = new EclipseView(context, event.lunar, false, true);
        double umbra = event.shadowRadius, penumbra = 0;
        if (event.lunar) {
            // The event only has the shadow that covers the Moon.
            if (event.penumbral) umbra -= PENUMBRA_WIDTH;
            penumbra = umbra + PENUMBRA_WIDTH;
        }
        icon.show(new EclipseSimulation.Frame(event.maximum.getEpochSecond(), event.lunar ? event.shadowX : -event.shadowX,
                event.shadowY, umbra, penumbra, event.penumbral ? 0 : event.obscuration, 90, 0, 1));
        return icon;
    }

    /** The icon of a transit in a list. */
    public static EclipseView icon(Context context, TransitCatalog.Event event) {
        EclipseView icon = new EclipseView(context, false, true, true);
        TransitCatalog.DiskPosition position = event.transit.diskPosition(event.visibleStart, event.visibleEnd);
        icon.show(new EclipseSimulation.Frame(event.bestVisible().getEpochSecond(), position.x, -position.y,
                event.transit.planet.equals("Mercury") ? .005 : .03, 0, 0, 90, 0, 1));
        return icon;
    }

    private EclipseView(Context context, boolean lunar, boolean transit, boolean small) {
        super(context);
        this.lunar = lunar;
        this.transit = transit;
        this.small = small;
        bodies = new DiagramBodies(context);
        day = context.getColor(R.color.eclipse_sky_day);
        dark = context.getColor(R.color.eclipse_sky_dark);
        night = context.getColor(R.color.eclipse_sky_night);
        outline = context.getColor(R.color.eclipse_sky_moon);
        ground = context.getColor(R.color.sky_ground);
        density = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void show(EclipseSimulation.Frame frame) {
        this.frame = frame;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (frame == null) return;
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        float radius = small ? Math.min(x, y) * .9f : getHeight() * (lunar ? .17f : transit ? .4f : .235f);
        scene(canvas, x, y, radius);
        if (small) return;
        // The horizon is only in sight when the Sun or the Moon is about to rise or set.
        float horizon = y + (float) (frame.altitude() / frame.degrees()) * radius;
        if (horizon < getHeight()) {
            // What is still below the horizon shows faintly, or a rising Moon would be almost out of sight.
            paint.setColor(ground & 0xffffff | 0xb3000000);
            canvas.drawRect(0, horizon, getWidth(), getHeight(), paint);
        }
    }

    private void scene(Canvas canvas, float x, float y, float radius) {
        if (lunar) moon(canvas, x, y, radius);
        else sun(canvas, x, y, radius);
    }

    private void sun(Canvas canvas, float x, float y, float radius) {
        double left = 1 - Math.min(100, Math.max(0, frame.covered())) / 100;
        // Daylight drops little until only a thin part of the Sun is left.
        float darkness = 1 - (float) Math.pow(left, .25);
        int sky = mix(day, dark, darkness);
        if (!small) canvas.drawColor(sky);
        boolean total = frame.phase() == EclipseSimulation.Phase.TOTAL;
        float moonX = x + (float) frame.x() * radius;
        float moonY = y - (float) frame.y() * radius;
        float moonRadius = (float) frame.radius() * radius;
        if (!small) {
            // In totality only the corona is left; otherwise the glare of what the Moon leaves uncovered.
            if (total) {
                glow(canvas, x, y, radius * 2.3f, .43f, 0xd9ffffff);
                glow(canvas, x, y, radius * 1.35f, .74f, 0xffffffff);
            } else {
                int alpha = Math.round(225 * (float) Math.pow(left, .2));
                glow(canvas, x, y, radius * (transit ? 1.5f : 2.1f), transit ? .66f : .45f, alpha << 24 | 0xfff3cf);
            }
        }
        paint.setShader(new RadialGradient(x, y, radius, new int[]{0xfffff3c9, 0xffffe49a, 0xfffbcf62},
                new float[]{0, .7f, 1}, Shader.TileMode.CLAMP));
        paint.setColor(0xff000000);
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
        if (transit) {
            planet(canvas, x, y, radius, moonX, moonY, moonRadius);
            return;
        }
        if (small) {
            // Only what covers the Sun, without the sky around it, like the icons in the lists.
            int saved = canvas.save();
            Path disk = new Path();
            disk.addCircle(x, y, radius, Path.Direction.CW);
            canvas.clipPath(disk);
            paint.setColor(getContext().getColor(R.color.solar_event_shadow));
            canvas.drawCircle(moonX, moonY, moonRadius, paint);
            canvas.restoreToCount(saved);
            return;
        }
        // The new Moon is as bright as the sky in front of it, so only its edge shows outside the Sun.
        paint.setColor(mix(sky, dark, .12f));
        canvas.drawCircle(moonX, moonY, moonRadius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setColor(outline & 0xffffff | 0x8c000000);
        canvas.drawCircle(moonX, moonY, moonRadius, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** The planet, only visible in front of the Sun; it is a tiny dot, so a ring points it out. */
    private void planet(Canvas canvas, float x, float y, float radius, float planetX, float planetY, float planetRadius) {
        int saved = canvas.save();
        Path disk = new Path();
        disk.addCircle(x, y, radius, Path.Direction.CW);
        canvas.clipPath(disk);
        // To scale in the scene. In an icon they would not show: both are larger, Mercury still the smaller one.
        float least = small ? radius * (frame.radius() < .015 ? .06f : .11f) : 0;
        paint.setColor(0xff2b2f3a);
        canvas.drawCircle(planetX, planetY, Math.max(planetRadius, least), paint);
        canvas.restoreToCount(saved);
        if (small) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * density);
        paint.setColor(0xb3465a80);
        canvas.drawCircle(planetX, planetY, planetRadius + 6 * density, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void moon(Canvas canvas, float x, float y, float radius) {
        if (!small) canvas.drawColor(night);
        if (!small) glow(canvas, x, y, radius * 1.8f, .5f, Math.round(90 * (1 - (float) frame.covered() / 100)) << 24 | 0xe6ecf8);
        bodies.draw(canvas, "Moon", x, y, radius);
        float shadowX = x + (float) frame.x() * radius;
        float shadowY = y - (float) frame.y() * radius;
        float umbra = (float) frame.radius() * radius;
        float penumbra = (float) frame.penumbra() * radius;
        int saved = canvas.save();
        Path disc = new Path();
        disc.addCircle(x, y, radius, Path.Direction.CW);
        canvas.clipPath(disc);
        // Beside the bright part the shadow looks gray; once it covers the Moon, its copper colour shows.
        float red = (float) Math.pow(Math.max(0, Math.min(1, frame.covered() / 100)), 2);
        int shadow = mix(0xd92a3046, 0xb89a4326, red);
        float edge = umbra / penumbra;
        paint.setColor(0xff000000);
        paint.setShader(new RadialGradient(shadowX, shadowY, penumbra,
                new int[]{mix(shadow, 0xd95a2a20, .35f * red), shadow, 0x8c303850, 0x26303850, 0x00303850},
                new float[]{0, edge * .95f, edge * 1.03f, edge + (1 - edge) * .55f, 1}, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
        canvas.restoreToCount(saved);
        if (small) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setPathEffect(new DashPathEffect(new float[]{4 * density, 4 * density}, 0));
        paint.setColor(0x99ffffff);
        canvas.drawCircle(shadowX, shadowY, umbra, paint);
        paint.setColor(0x59ffffff);
        canvas.drawCircle(shadowX, shadowY, penumbra, paint);
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.FILL);
    }

    /** Light that is full up to {@code solid} of its radius and then fades. */
    private void glow(Canvas canvas, float x, float y, float radius, float solid, int color) {
        paint.setColor(0xff000000);
        int middle = Math.round((color >>> 24) * .3f) << 24 | color & 0xffffff;
        paint.setShader(new RadialGradient(x, y, radius, new int[]{color, color, middle, color & 0xffffff},
                new float[]{0, solid, solid + (1 - solid) * .4f, 1}, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, radius, paint);
        paint.setShader(null);
    }

    private static int mix(int from, int to, float amount) {
        int color = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int first = from >>> shift & 0xff;
            int second = to >>> shift & 0xff;
            color |= Math.round(first + (second - first) * amount) << shift;
        }
        return color;
    }
}
