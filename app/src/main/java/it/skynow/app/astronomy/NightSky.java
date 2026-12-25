package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Picture;
import android.graphics.RectF;
import android.view.View;
import it.skynow.app.R;
import it.skynow.app.net.Background;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The whole sky at one moment of the night: the Moon and planets with their paths, bright stars, the Milky Way. */
public final class NightSky extends View implements AimedSky {
    private static final float BODY = 11.5f;
    private static final double LOWEST_STAR = 3;
    /** The sky turns by less than three degrees in this time. */
    private static final int MILKY_WAY_AGE = 600;

    private final Paint paint;
    private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final float density;
    private final SkyDome dome;
    private final DiagramBodies drawings;
    private final PhoneAim aim;
    private final String[] compass;
    private final double latitude, longitude;
    private final java.util.function.LongFunction<String> clock;
    private final List<RectF> taken = new ArrayList<>();
    private List<NightObject> objects = List.of();
    private IssPasses.Pass pass;
    private boolean faint, stars;
    private long second;
    private Bitmap milkyWay;
    private long milkyWayAt;
    /** All but the reticle, which moves many times a second. */
    private Picture chart;
    private float centerX, centerY, radius;

    public NightSky(Context context, String[] compass, double latitude, double longitude,
                    java.util.function.LongFunction<String> clock) {
        super(context);
        this.compass = compass;
        this.latitude = latitude;
        this.longitude = longitude;
        this.clock = clock;
        paint = it.skynow.app.ui.SkyFonts.paint(context);
        density = getResources().getDisplayMetrics().density;
        dome = new SkyDome(context);
        drawings = new DiagramBodies(context);
        aim = new PhoneAim(context);
        // The list below the chart says the same in words.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    static int color(Context context, String body) {
        return switch (body) {
            case "Sun" -> context.getColor(R.color.sky_path_sun);
            case "Moon" -> context.getColor(R.color.night_path_moon);
            case "Mercury" -> 0xff8d99a6;
            case "Venus" -> 0xffdcaa3c;
            case "Mars" -> 0xffd2573a;
            case "Jupiter" -> 0xffa8693f;
            case "Saturn" -> 0xff8f8a34;
            case "Uranus" -> 0xff5b9fb0;
            case "Neptune" -> 0xff4f78c4;
            default -> 0xff3f7de0;
        };
    }

    /**
     * @param objects what can be seen at {@code second}
     * @param pass    a pass of the ISS to draw, or null
     * @param faint   whether moonlight or twilight drowns the Milky Way
     * @param stars   whether stars and Milky Way are out; not by day
     */
    public void show(long second, List<NightObject> objects, IssPasses.Pass pass, boolean faint, boolean stars) {
        this.second = second;
        this.objects = objects;
        this.pass = pass;
        this.faint = faint;
        this.stars = stars;
        redraw();
        if (!stars) return;
        if (milkyWayAt != 0 && Math.abs(second - milkyWayAt) < MILKY_WAY_AGE) return;
        milkyWayAt = second;
        CompletableFuture.supplyAsync(() -> MilkyWay.draw(second, latitude, longitude), Background.IO)
                .thenAccept(drawn -> post(() -> {
                    if (milkyWayAt != second) return;
                    milkyWay = drawn;
                    redraw();
                }));
    }

    private void redraw() {
        chart = null;
        invalidate();
    }

    @Override public void setAim(double azimuth, double elevation) {
        if (aim.set(azimuth, elevation)) postInvalidateOnAnimation();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        chart = null;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        centerX = getWidth() / density / 2;
        centerY = getHeight() / density / 2;
        radius = Math.min(centerX, centerY) - 27;
        if (radius <= 0) return;
        if (chart == null) {
            chart = new Picture();
            drawChart(chart.beginRecording(getWidth(), getHeight()));
            chart.endRecording();
        }
        chart.draw(canvas);
        aim.draw(canvas, centerX * density, centerY * density, radius * density);
    }

    private void drawChart(Canvas canvas) {
        dome.draw(canvas, centerX * density, centerY * density, radius * density, compass);
        canvas.scale(density, density);
        if (stars && milkyWay != null) {
            band.setColor(getContext().getColor(R.color.milky_way));
            band.setAlpha(faint ? 54 : 120);
            canvas.drawBitmap(milkyWay, null, new RectF(centerX - radius, centerY - radius, centerX + radius, centerY + radius), band);
        }
        taken.clear();
        take(centerX, centerY - radius - 15, 9);
        take(centerX + radius + 15, centerY, 9);
        take(centerX, centerY + radius + 15, 9);
        take(centerX - radius - 15, centerY, 9);
        for (int ring = 0; ring < 3; ring++) take(centerX + 13, centerY - radius * ring / 3 - 8, 8);

        for (NightObject object : objects) {
            int color = color(getContext(), object.body);
            drawPath(canvas, object.path, color, true);
            drawPath(canvas, object.path, color, false);
            take(x(object.now()), y(object.now()), BODY + .5f);
        }
        if (pass != null) drawPath(canvas, pass.track, color(getContext(), DiagramBodies.ISS), false);

        if (stars) for (BrightStar star : BrightStar.values()) {
            SkyTrajectory.Point at = star.at(second, latitude, longitude);
            if (at.elevation < LOWEST_STAR) continue;
            if (star == BrightStar.ANDROMEDA) SkyObjectIcon.galaxy(canvas, paint, x(at), y(at), 7);
            else drawings.star(canvas, x(at), y(at), (float) (5.8 - .9 * star.magnitude), getContext().getColor(R.color.sky_text));
            take(x(at), y(at), star == BrightStar.ANDROMEDA ? 6 : 4);
        }
        for (NightObject object : objects) {
            float x = x(object.now()), y = y(object.now());
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(getContext().getColor(R.color.sky_card));
            canvas.drawCircle(x, y, BODY, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2);
            paint.setColor(color(getContext(), object.body));
            canvas.drawCircle(x, y, BODY, paint);
            drawings.draw(canvas, object.body, x, y, object.body.equals("Saturn") ? 6 : object.isSun() ? 7 : 8);
        }
        if (pass != null) {
            drawings.draw(canvas, DiagramBodies.ISS, x(pass.peak), y(pass.peak), 9);
            take(x(pass.peak), y(pass.peak), 9);
        }

        // Names last, the most important first: each takes the first free place around its object.
        for (NightObject object : objects) label(canvas, drawings.name(object.body), object.now(), 14, 12.5f, R.color.sky_text, true);
        if (pass != null) label(canvas, DiagramBodies.ISS + " " + clock.apply(pass.peak.time), pass.peak, 11, 11, R.color.sky_text, true);
        if (!stars) return;
        labelStar(canvas, BrightStar.ANDROMEDA);
        for (BrightStar star : BrightStar.values()) if (star != BrightStar.ANDROMEDA) labelStar(canvas, star);
    }

    private void labelStar(Canvas canvas, BrightStar star) {
        SkyTrajectory.Point at = star.at(second, latitude, longitude);
        if (at.elevation < LOWEST_STAR) return;
        boolean galaxy = star == BrightStar.ANDROMEDA;
        label(canvas, getContext().getString(star.name), at, galaxy ? 9 : 6, galaxy ? 11 : 10,
                galaxy ? R.color.sky_text : R.color.sky_muted, false);
    }

    private float x(SkyTrajectory.Point point) {
        return centerX + radius * (float) ((1 - point.elevation / 90) * Math.sin(Math.toRadians(point.azimuth)));
    }

    private float y(SkyTrajectory.Point point) {
        return centerY - radius * (float) ((1 - point.elevation / 90) * Math.cos(Math.toRadians(point.azimuth)));
    }

    private void take(float x, float y, float reach) {
        taken.add(new RectF(x - reach, y - reach, x + reach, y + reach));
    }

    /** The part already travelled is dashed, the part to come solid with an arrow at its end. */
    private void drawPath(Canvas canvas, List<? extends SkyTrajectory.Point> points, int color, boolean past) {
        boolean whole = pass != null && points == pass.track;
        Path line = new Path();
        SkyTrajectory.Point last = null, before = null;
        boolean open = false;
        for (SkyTrajectory.Point point : points) {
            if (point.elevation < 0 || !whole && (past ? point.time > second + 150 : point.time < second - 150)) {
                open = false;
                continue;
            }
            if (open) line.lineTo(x(point), y(point));
            else line.moveTo(x(point), y(point));
            before = open ? last : null;
            open = true;
            last = point;
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(past ? 1.5f : 2.4f);
        paint.setColor(past ? color & 0xffffff | 0x80000000 : color);
        if (past) paint.setPathEffect(new DashPathEffect(new float[]{2, 5}, 0));
        canvas.drawPath(line, paint);
        paint.setPathEffect(null);
        if (past || before == null) return;
        double angle = Math.atan2(y(last) - y(before), x(last) - x(before));
        for (double turn : new double[]{2.5, -2.5}) {
            canvas.drawLine(x(last), y(last), x(last) + 7 * (float) Math.cos(angle + turn),
                    y(last) + 7 * (float) Math.sin(angle + turn), paint);
        }
    }

    /** @param always draws the name where it covers the least rather than leave it out */
    private void label(Canvas canvas, String text, SkyTrajectory.Point point, float away, float size, int color, boolean always) {
        float x = x(point), y = y(point);
        paint.setTextSize(size);
        float width = paint.measureText(text);
        float[][] places = {{x + away, y + size * .35f}, {x - away - width, y + size * .35f},
                {x - width / 2, y + away + size * .8f}, {x - width / 2, y - away - 1},
                {x + away * .7f, y + away + size * .5f}, {x + away * .7f, y - away + size * .1f},
                {x - away * .7f - width, y + away + size * .5f}, {x - away * .7f - width, y - away + size * .1f}};
        RectF box = null, overlap = new RectF();
        float least = Float.MAX_VALUE;
        for (float[] place : places) {
            RectF candidate = box(place, width, size);
            if (candidate.left < 1 || candidate.right > centerX * 2 - 1) continue;
            float covered = 0;
            for (RectF other : taken) if (overlap.setIntersect(other, candidate)) covered += overlap.width() * overlap.height();
            if (covered >= least) continue;
            box = candidate;
            least = covered;
            if (covered == 0) break;
        }
        if (box == null || least > 0 && !always) return;
        taken.add(box);
        float baseline = box.bottom - size * .25f;
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3.5f);
        paint.setColor(getContext().getColor(R.color.sky_card));
        canvas.drawText(text, box.left + 1, baseline, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(color));
        canvas.drawText(text, box.left + 1, baseline, paint);
    }

    private static RectF box(float[] place, float width, float size) {
        return new RectF(place[0] - 1, place[1] - size * .8f, place[0] + width + 1, place[1] + size * .25f);
    }
}
