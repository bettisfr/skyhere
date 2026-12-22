package it.skynow.app.astronomy;

import it.skynow.app.R;
import it.skynow.app.ui.SkyReticle;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public final class SkyTrack extends View {
    public static final int START_COLOR_RES = R.color.signal_green;
    public static final int MAX_COLOR_RES = R.color.signal_orange;
    public static final int END_COLOR_RES = R.color.signal_deep_red;
    public static final int BRIGHTEST_COLOR_RES = R.color.signal_purple;
    public static final int NOW_COLOR_RES = R.color.signal_blue;
    public static final int COMPANION_COLOR_RES = R.color.signal_purple;
    /** The space station, as what moves along a path. */
    public static final String ISS = DiagramBodies.ISS;
    private static final float MAX_ZOOM = 4;
    private static final float EVENT_MARKER_RADIUS = 4.5f;
    private static final float BODY_RADIUS = 8;
    /** Radius of a body with its ring, in dp. */
    private static final float BODY_REACH = BODY_RADIUS + 4;
    private final int pathColor, companionPathColor, card, ink;
    private final SkyDome dome;
    private final DiagramBodies bodies;
    /** What moves along the path. */
    private final String body;
    private String companionBody;
    private final List<? extends SkyTrajectory.Point> points;
    private final SkyTrajectory.Point start, peak, end, brightest;
    private SkyTrajectory.Point now;
    private SkyTrajectory.Point companion;
    private List<SkyTrajectory.Point> companionPoints = List.of();
    private final String[] compass;
    private final Paint paint = it.skynow.app.ui.SkyFonts.paint(getContext());
    private final Path path = new Path();
    private final float density;
    private final ScaleGestureDetector scaling;
    private final GestureDetector taps;
    private float centerX, centerY, radius;
    private float zoom = 1;
    private float offsetX, offsetY;
    private float touchX, touchY;
    private double aimAzimuth = Double.NaN;
    private double aimElevation = Double.NaN;

    public SkyTrack(Context context, List<? extends SkyTrajectory.Point> points,
                    SkyTrajectory.Point start, SkyTrajectory.Point peak, SkyTrajectory.Point end,
                    SkyTrajectory.Point now, SkyTrajectory.Point brightest, String[] compass, String body) {
        super(context);
        this.body = body;
        dome = new SkyDome(context);
        pathColor = context.getColor("Sun".equals(body) ? R.color.sky_path_sun : R.color.sky_accent);
        companionPathColor = context.getColor(COMPANION_COLOR_RES) & 0xffffff | 0x99000000;
        card = context.getColor(R.color.sky_card);
        ink = context.getColor(R.color.sky_text);
        bodies = new DiagramBodies(context);
        this.points = points;
        this.start = start;
        this.peak = peak;
        this.end = end;
        this.now = now;
        this.brightest = brightest;
        this.compass = compass;
        density = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        scaling = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            private float lastFocusX, lastFocusY;

            @Override public boolean onScaleBegin(ScaleGestureDetector detector) {
                lastFocusX = detector.getFocusX();
                lastFocusY = detector.getFocusY();
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }

            @Override public boolean onScale(ScaleGestureDetector detector) {
                float nextZoom = Math.max(1, Math.min(MAX_ZOOM, zoom * detector.getScaleFactor()));
                float ratio = nextZoom / zoom;
                zoom = nextZoom;
                offsetX = detector.getFocusX() - (lastFocusX - offsetX) * ratio;
                offsetY = detector.getFocusY() - (lastFocusY - offsetY) * ratio;
                lastFocusX = detector.getFocusX();
                lastFocusY = detector.getFocusY();
                updateViewport();
                return true;
            }
        });
        scaling.setQuickScaleEnabled(false);
        taps = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }

            @Override public boolean onDoubleTap(MotionEvent event) {
                zoom = 1;
                updateViewport();
                return true;
            }
        });
        taps.setIsLongpressEnabled(false);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touchX = event.getX();
            touchY = event.getY();
            getParent().requestDisallowInterceptTouchEvent(zoom > 1);
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        scaling.onTouchEvent(event);
        taps.onTouchEvent(event);
        if (action == MotionEvent.ACTION_MOVE && event.getPointerCount() == 1 && zoom > 1) {
            offsetX += event.getX() - touchX;
            offsetY += event.getY() - touchY;
            touchX = event.getX();
            touchY = event.getY();
            updateViewport();
        } else if (action == MotionEvent.ACTION_POINTER_UP && event.getPointerCount() == 2) {
            int remaining = event.getActionIndex() == 0 ? 1 : 0;
            touchX = event.getX(remaining);
            touchY = event.getY(remaining);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            getParent().requestDisallowInterceptTouchEvent(false);
        }
        return true;
    }

    private void updateViewport() {
        offsetX = Math.max(getWidth() * (1 - zoom), Math.min(0, offsetX));
        offsetY = Math.max(getHeight() * (1 - zoom), Math.min(0, offsetY));
        postInvalidateOnAnimation();
    }

    public void setAim(double azimuth, double elevation) {
        if (Double.compare(aimAzimuth, azimuth) == 0 && Double.compare(aimElevation, elevation) == 0) return;
        aimAzimuth = azimuth;
        aimElevation = elevation;
        postInvalidateOnAnimation();
    }

    /** Draws the path of the other body of a conjunction, marked where it is at the best moment. */
    public void setCompanion(List<SkyTrajectory.Point> path, SkyTrajectory.Point position, String body) {
        companionBody = body;
        companionPoints = path;
        companion = position;
        postInvalidateOnAnimation();
    }

    public void setCurrentPosition(SkyTrajectory.Point position) {
        if (now == position || (now != null && position != null && now.time == position.time)) return;
        now = position;
        postInvalidateOnAnimation();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        centerX = getWidth() / 2f;
        centerY = getHeight() / 2f;
        radius = Math.min(centerX, centerY) - 27 * density;
        if (radius <= 0) return;
        canvas.save();
        canvas.clipRect(0, 0, getWidth(), getHeight());
        canvas.translate(offsetX, offsetY);
        canvas.scale(zoom, zoom);
        dome.draw(canvas, centerX, centerY, radius, compass);
        drawPath(canvas, companionPoints, companionPathColor, 2);
        drawPath(canvas, points, pathColor & 0xffffff | 0x26000000, 8);
        drawPath(canvas, points, pathColor, 2.5f);
        drawDirection(canvas);
        paint.setStyle(Paint.Style.FILL);
        marker(canvas, brightest, getContext().getColor(BRIGHTEST_COLOR_RES), 8.5f);
        // Two bodies closer than their drawings stay plain points, so that both can be seen.
        boolean apart = companion == null || companion.elevation < 0 || separation(peak, companion) > 2 * BODY_REACH;
        if (companionBody == null || !apart) marker(canvas, companion, getContext().getColor(COMPANION_COLOR_RES), EVENT_MARKER_RADIUS);
        else drawBody(canvas, companion, companionBody, COMPANION_COLOR_RES);
        marker(canvas, start, getContext().getColor(START_COLOR_RES), EVENT_MARKER_RADIUS);
        marker(canvas, end, getContext().getColor(END_COLOR_RES), EVENT_MARKER_RADIUS);
        // The body itself is drawn where it is now, otherwise at the best moment.
        boolean bodyAtPeak = now == null && apart;
        if (bodyAtPeak) drawBody(canvas, peak, body, MAX_COLOR_RES);
        else marker(canvas, peak, getContext().getColor(MAX_COLOR_RES), EVENT_MARKER_RADIUS);
        if (peak != null && !bodyAtPeak) {
            // Keep both event colors visible when maximum occurs at a boundary.
            if (end != null && peak.time == end.time) halfMarker(canvas, peak, getContext().getColor(END_COLOR_RES));
            else if (start != null && peak.time == start.time) halfMarker(canvas, peak, getContext().getColor(START_COLOR_RES));
        }
        paint.setStyle(Paint.Style.FILL);
        drawBody(canvas, now, body, NOW_COLOR_RES);
        drawAim(canvas);
        canvas.restore();
    }

    /** Index of a point of the path away from every mark, or -1. */
    private int clearPoint() {
        for (int eighths : new int[]{2, 4, 6, 3, 5, 1, 7}) {
            int index = points.size() * eighths / 8;
            if (index < 1) continue;
            boolean clear = true;
            for (SkyTrajectory.Point mark : new SkyTrajectory.Point[]{start, peak, end, now, brightest, companion}) {
                clear &= separation(points.get(index), mark) > BODY_REACH + 5;
            }
            if (clear) return index;
        }
        return -1;
    }

    private void drawPath(Canvas canvas, List<? extends SkyTrajectory.Point> samples, int color, float width) {
        path.rewind();
        boolean first = true;
        for (SkyTrajectory.Point sample : samples) {
            if (!sample.plotted) {
                first = true;
                continue;
            }
            if (first) path.moveTo(x(sample), y(sample));
            else path.lineTo(x(sample), y(sample));
            first = false;
        }
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(width * density);
        canvas.drawPath(path, paint);
    }

    private void drawAim(Canvas canvas) {
        if (!Double.isFinite(aimAzimuth) || !Double.isFinite(aimElevation)) return;
        if (aimElevation < 0) {
            drawAimBelowHorizon(canvas);
            return;
        }
        double angle = Math.toRadians(aimAzimuth);
        float distance = radius * (float) Math.max(0, 1 - aimElevation / 90);
        SkyReticle.draw(canvas, paint, centerX + distance * (float) Math.sin(angle),
                centerY - distance * (float) Math.cos(angle), density, card, ink);
    }

    /** While the phone points below the horizon, an arrow at the rim shows which way it faces. */
    private void drawAimBelowHorizon(Canvas canvas) {
        canvas.save();
        canvas.rotate((float) aimAzimuth, centerX, centerY);
        canvas.translate(centerX, centerY - radius);
        path.rewind();
        path.moveTo(0, 2 * density);
        path.lineTo(-8 * density, 18 * density);
        path.lineTo(0, 14 * density);
        path.lineTo(8 * density, 18 * density);
        path.close();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4 * density);
        paint.setColor(card);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ink);
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    /** An arrow on the way the body moves: ahead of it when it is in sight, otherwise along its path. */
    private void drawDirection(Canvas canvas) {
        boolean onPath = now == null;
        if (points.size() < 2) return;
        int next = onPath ? clearPoint() : 1;
        if (next < 1) return;
        if (!onPath) {
            while (next < points.size() - 1 && points.get(next).time < now.time) next++;
        }
        if (!points.get(next).plotted || !points.get(next - 1).plotted) return;
        SkyTrajectory.Point before = points.get(next - 1);
        SkyTrajectory.Point after = points.get(next);
        float dx = x(after) - x(before);
        float dy = y(after) - y(before);
        if (Math.hypot(dx, dy) < 0.01) return;

        canvas.save();
        float anchorX = onPath ? (x(before) + x(after)) / 2 : x(now);
        float anchorY = onPath ? (y(before) + y(after)) / 2 : y(now);
        canvas.translate(anchorX, anchorY);
        canvas.rotate((float) Math.toDegrees(Math.atan2(dy, dx)));
        canvas.translate((onPath ? -2.5f : BODY_RADIUS + 7) * density, 0);
        path.rewind();
        path.moveTo(0, -4 * density);
        path.lineTo(5 * density, 0);
        path.lineTo(0, 4 * density);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(card);
        paint.setStrokeWidth(4.5f * density);
        canvas.drawPath(path, paint);
        paint.setColor(pathColor);
        paint.setStrokeWidth(2.3f * density);
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    private float x(SkyTrajectory.Point sample) {
        return centerX + distance(sample) * (float) Math.sin(Math.toRadians(sample.azimuth));
    }

    private float y(SkyTrajectory.Point sample) {
        return centerY - distance(sample) * (float) Math.cos(Math.toRadians(sample.azimuth));
    }

    private float distance(SkyTrajectory.Point sample) {
        return radius * (float) Math.max(0, 1 - sample.elevation / 90);
    }

    private void marker(Canvas canvas, SkyTrajectory.Point sample, int color, float size) {
        if (sample == null || sample.elevation < 0) return;
        paint.setColor(card);
        canvas.drawCircle(x(sample), y(sample), (size + 1.3f) * density, paint);
        paint.setColor(color);
        canvas.drawCircle(x(sample), y(sample), size * density, paint);
    }

    /** Draws the body in a ring of the colour its line has in the legend, shared with the event points it covers. */
    private void drawBody(Canvas canvas, SkyTrajectory.Point sample, String name, int colorRes) {
        if (sample == null || sample.elevation < 0) return;
        marker(canvas, sample, getContext().getColor(colorRes), BODY_REACH - 1.3f);
        if (colorRes != COMPANION_COLOR_RES) {
            List<Integer> covered = new ArrayList<>();
            if (separation(sample, start) < BODY_REACH) covered.add(START_COLOR_RES);
            if (separation(sample, peak) < BODY_REACH) covered.add(MAX_COLOR_RES);
            if (separation(sample, end) < BODY_REACH) covered.add(END_COLOR_RES);
            if (separation(sample, brightest) < BODY_REACH) covered.add(BRIGHTEST_COLOR_RES);
            if (!covered.contains(colorRes)) covered.add(colorRes);
            float size = (BODY_REACH - 1.3f) * density;
            float sweep = 360f / covered.size();
            for (int i = 0; i < covered.size(); i++) {
                paint.setColor(getContext().getColor(covered.get(i)));
                canvas.drawArc(x(sample) - size, y(sample) - size, x(sample) + size, y(sample) + size,
                        90 + i * sweep, sweep, true, paint);
            }
        }
        paint.setColor(card);
        canvas.drawCircle(x(sample), y(sample), BODY_RADIUS * density, paint);
        canvas.save();
        canvas.translate(x(sample), y(sample));
        canvas.scale(density, density);
        // Saturn's and Uranus's rings are wider than their discs.
        boolean rings = name.equalsIgnoreCase("Saturn") || name.equalsIgnoreCase("Uranus");
        bodies.drawPlain(canvas, name, rings ? BODY_RADIUS * .6f : BODY_RADIUS - 1);
        canvas.restore();
    }

    /** Distance on the chart between two points, in dp; infinite without one of them. */
    private double separation(SkyTrajectory.Point first, SkyTrajectory.Point second) {
        if (first == null || second == null) return Double.POSITIVE_INFINITY;
        return Math.hypot(x(first) - x(second), y(first) - y(second)) / density;
    }

    private void halfMarker(Canvas canvas, SkyTrajectory.Point sample, int color) {
        float px = x(sample), py = y(sample);
        float size = EVENT_MARKER_RADIUS * density;
        paint.setColor(color);
        canvas.drawArc(px - size, py - size, px + size, py + size, 0, 180, true, paint);
    }
}
