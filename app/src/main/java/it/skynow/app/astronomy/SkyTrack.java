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

import java.util.List;

public final class SkyTrack extends View {
    public static final int START_COLOR_RES = R.color.signal_green;
    public static final int MAX_COLOR_RES = R.color.signal_orange;
    public static final int END_COLOR_RES = R.color.signal_deep_red;
    public static final int BRIGHTEST_COLOR_RES = R.color.signal_purple;
    public static final int NOW_COLOR_RES = R.color.signal_blue;
    public static final int COMPANION_COLOR_RES = R.color.signal_purple;
    private static final float MAX_ZOOM = 4;
    private static final float EVENT_MARKER_RADIUS = 4.5f;
    private static final float NOW_MARKER_RADIUS = 6.5f;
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
                    SkyTrajectory.Point now, SkyTrajectory.Point brightest, String[] compass) {
        super(context);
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
    public void setCompanion(List<SkyTrajectory.Point> path, SkyTrajectory.Point position) {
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
        int accent = getContext().getColor(R.color.sky_accent);
        int muted = getContext().getColor(R.color.sky_muted);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(R.color.sky_subtle));
        canvas.drawCircle(centerX, centerY, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setColor((muted & 0x00ffffff) | 0x55000000);
        for (int i = 1; i <= 3; i++) canvas.drawCircle(centerX, centerY, radius * i / 3, paint);
        canvas.drawLine(centerX - radius, centerY, centerX + radius, centerY, paint);
        canvas.drawLine(centerX, centerY - radius, centerX, centerY + radius, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(muted);
        paint.setTextSize(12 * density);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < compass.length; i++) {
            double angle = Math.PI / 2 * i;
            float x = centerX + (radius + 14 * density) * (float) Math.sin(angle);
            float y = centerY - (radius + 14 * density) * (float) Math.cos(angle);
            canvas.drawText(compass[i], x, y - (paint.ascent() + paint.descent()) / 2, paint);
        }
        paint.setTextSize(10 * density);
        canvas.drawText("90°", centerX + 12 * density, centerY - 4 * density, paint);
        canvas.drawText("60°", centerX + 12 * density, centerY - radius / 3 - 4 * density, paint);
        canvas.drawText("30°", centerX + 12 * density, centerY - radius * 2 / 3 - 4 * density, paint);

        drawPath(canvas, companionPoints, getContext().getColor(COMPANION_COLOR_RES), 2);
        drawPath(canvas, points, accent, 3);
        paint.setStyle(Paint.Style.FILL);
        marker(canvas, brightest, getContext().getColor(BRIGHTEST_COLOR_RES), 8.5f);
        marker(canvas, companion, getContext().getColor(COMPANION_COLOR_RES), EVENT_MARKER_RADIUS);
        marker(canvas, start, getContext().getColor(START_COLOR_RES), EVENT_MARKER_RADIUS);
        marker(canvas, end, getContext().getColor(END_COLOR_RES), EVENT_MARKER_RADIUS);
        marker(canvas, peak, getContext().getColor(MAX_COLOR_RES), EVENT_MARKER_RADIUS);
        if (peak != null) {
            // Keep both event colors visible when maximum occurs at a boundary.
            if (end != null && peak.time == end.time) halfMarker(canvas, peak, getContext().getColor(END_COLOR_RES));
            else if (start != null && peak.time == start.time) halfMarker(canvas, peak, getContext().getColor(START_COLOR_RES));
        }
        drawDirection(canvas, accent);
        paint.setStyle(Paint.Style.FILL);
        if (brightest != null) marker(canvas, now, getContext().getColor(R.color.sky_card), NOW_MARKER_RADIUS + 1.5f);
        marker(canvas, now, getContext().getColor(NOW_COLOR_RES), NOW_MARKER_RADIUS);
        drawAim(canvas);
        canvas.restore();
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
        if (!Double.isFinite(aimAzimuth) || !Double.isFinite(aimElevation) || aimElevation < 0) return;
        double angle = Math.toRadians(aimAzimuth);
        float distance = radius * (float) Math.max(0, 1 - aimElevation / 90);
        SkyReticle.draw(canvas, paint, centerX + distance * (float) Math.sin(angle),
                centerY - distance * (float) Math.cos(angle), density, getContext().getColor(R.color.sky_card),
                getContext().getColor(R.color.sky_text));
    }

    private void drawDirection(Canvas canvas, int accent) {
        boolean issPass = brightest != null;
        if (points.size() < 2 || (!issPass && now == null)) return;
        int next = issPass ? points.size() / 2 : 1;
        if (!issPass) {
            while (next < points.size() - 1 && points.get(next).time < now.time) next++;
        }
        SkyTrajectory.Point before = points.get(next - 1);
        SkyTrajectory.Point after = points.get(next);
        float dx = x(after) - x(before);
        float dy = y(after) - y(before);
        if (Math.hypot(dx, dy) < 0.01) return;

        canvas.save();
        float anchorX = issPass ? (x(before) + x(after)) / 2 : x(now);
        float anchorY = issPass ? (y(before) + y(after)) / 2 : y(now);
        canvas.translate(anchorX, anchorY);
        canvas.rotate((float) Math.toDegrees(Math.atan2(dy, dx)));
        canvas.translate((issPass ? -2.5f : 8) * density, 0);
        path.rewind();
        path.moveTo(0, -4 * density);
        path.lineTo(5 * density, 0);
        path.lineTo(0, 4 * density);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(getContext().getColor(R.color.sky_subtle));
        paint.setStrokeWidth(4.5f * density);
        canvas.drawPath(path, paint);
        paint.setColor(issPass ? accent : getContext().getColor(NOW_COLOR_RES));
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
        paint.setColor(color);
        canvas.drawCircle(x(sample), y(sample), size * density, paint);
    }

    private void halfMarker(Canvas canvas, SkyTrajectory.Point sample, int color) {
        float px = x(sample), py = y(sample);
        float size = EVENT_MARKER_RADIUS * density;
        paint.setColor(color);
        canvas.drawArc(px - size, py - size, px + size, py + size, 0, 180, true, paint);
    }
}
