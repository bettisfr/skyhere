package it.skynow.app.terrain;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;
import it.skynow.app.R;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The outline of the mountains in the direction the phone points, with their names. Dragging it sideways
 * corrects the compass, and so does a tap on the name of what the phone points at; two fingers zoom. Under it are the towns in the same directions. Mountains keep their true
 * shape; only where all are low are heights stretched to be read, by the same amount all around.
 */
public final class HorizonView extends View {
    private static final int LEVELS = 3;
    /** Height of the strip of ground under the lowest point of the outline. */
    private static final int GROUND = 22;
    private static final double START_FIELD = 40, MIN_FIELD = 10, MAX_FIELD = 70;
    private static final double MAX_STRETCH = 10;
    /** Height in dp that the highest mountain should reach. */
    private static final int READABLE = 80;
    private static final int TOWN_ROWS = 2;

    /** A name placed on the circle: {@code x} is the peak and {@code center} the text, in pixels from north. */
    private record Label(Horizon.Sight sight, String name, String details, double x, float half, int level) {}

    /** A town under the axis: {@code x} in pixels from north, {@code half} its width. */
    private record TownLabel(String name, String text, double azimuth, double x, float half, int row) {}

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint names = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint details = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axis = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Path pointer = new Path();
    private final ScaleGestureDetector zoom;
    private final float density, levelHeight, axisHeight, townHeight;
    private final int slop, ink, muted, accent, north, sky, nearLand, farLand, nearEdge, farEdge;
    private final List<Label> labels = new ArrayList<>();
    private final String[] points;
    private final Locale locale;
    private final List<TownLabel> townLabels = new ArrayList<>();
    private final Paint shadow = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF place = new RectF();
    private Bitmap relief;
    private Horizon horizon;
    private List<Town> towns = List.of();
    private Runnable changed = () -> {};
    private double heading;
    private double correction;
    private double field = START_FIELD;
    private double stretch = 1;
    private float downX, downY, lastX;
    private boolean dragging;
    /** The directions when the finger went down: the tap itself shakes the phone. */
    private double downAim, downHeading;
    private String aligned;
    private ValueAnimator sliding;

    public HorizonView(Context context, AttributeSet attributes) {
        super(context, attributes);
        density = getResources().getDisplayMetrics().density;
        ink = context.getColor(R.color.sky_text);
        muted = context.getColor(R.color.sky_muted);
        accent = context.getColor(R.color.sky_accent);
        north = 0xffd84b53;
        sky = context.getColor(R.color.horizon_sky);
        nearLand = context.getColor(R.color.horizon_near);
        farLand = context.getColor(R.color.horizon_far);
        nearEdge = context.getColor(R.color.horizon_near_edge);
        farEdge = context.getColor(R.color.horizon_far_edge);
        shadow.setColor(context.getColor(R.color.horizon_shadow));
        points = getResources().getStringArray(R.array.compass_points);
        locale = Locale.forLanguageTag(context.getString(R.string.app_language_tag));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        names.setTypeface(getResources().getFont(R.font.roboto_medium));
        details.setTypeface(getResources().getFont(R.font.roboto_regular));
        axis.setTypeface(getResources().getFont(R.font.roboto_medium));
        names.setTextAlign(Paint.Align.CENTER);
        details.setTextAlign(Paint.Align.CENTER);
        axis.setTextAlign(Paint.Align.CENTER);
        // Large text would leave no room for the mountains, so it grows only up to a point; the list below has it all.
        float text = Math.min(getResources().getConfiguration().fontScale, 1.3f) * density;
        names.setTextSize(12 * text);
        details.setTextSize(11 * text);
        axis.setTextSize(12 * text);
        names.setColor(ink);
        details.setColor(muted);
        levelHeight = 31 * text;
        axisHeight = 24 * text;
        townHeight = 17 * text;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        zoom = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                field = Math.max(MIN_FIELD, Math.min(MAX_FIELD, field / detector.getScaleFactor()));
                placeLabels();
                changed();
                return true;
            }
        });
    }

    void setScene(HorizonData.Scene scene, Runnable changed) {
        horizon = scene.horizon();
        relief = Bitmap.createBitmap(Horizon.RAYS, horizon.relief.rows, Bitmap.Config.ALPHA_8);
        relief.copyPixelsFromBuffer(ByteBuffer.wrap(horizon.relief.shadow));
        towns = scene.towns();
        this.changed = changed;
        placeLabels();
        changed();
    }

    /** The direction the compass gives, in degrees from true north. */
    void setHeading(double degrees) {
        if (Math.abs(Horizon.turn(degrees - heading)) < .05) return;
        heading = degrees;
        changed();
    }

    /** The direction at the centre: the compass and the correction made by dragging. */
    double aim() {
        return Math.floorMod(Math.round((heading + correction) * 100), 36_000L) / 100.0;
    }

    /** How far the outline was dragged from the compass. */
    double correction() {
        return Horizon.turn(correction);
    }

    /** The mountain or town the outline was put on by a tap, or null. */
    String aligned() {
        return aligned;
    }

    void clearCorrection() {
        aligned = null;
        slideTo(0);
    }

    private void slideTo(double target) {
        stopSliding();
        double from = correction, way = Horizon.turn(target - from);
        sliding = ValueAnimator.ofFloat(0, 1).setDuration(350);
        sliding.addUpdateListener(animation -> {
            correction = from + way * (float) animation.getAnimatedValue();
            changed();
        });
        sliding.start();
    }

    private void stopSliding() {
        if (sliding != null) sliding.cancel();
    }

    /** Puts what has its name, line or point under the finger where the phone was pointing. */
    private void align(float x, float y) {
        double scale = perDegree(), azimuth = Double.NaN;
        float closest = 24 * density;
        String name = null;
        for (Label label : labels) {
            float away = Math.abs(x - across(label.sight.azimuth(), scale));
            float top = 6 * density + label.level * levelHeight;
            boolean onName = y >= top && y < top + levelHeight && away < label.half;
            boolean onLine = y >= top + levelHeight && y < bottom() && away < closest;
            if (!onName && !onLine) continue;
            closest = onName ? 0 : away;
            azimuth = label.sight.azimuth();
            name = label.name;
        }
        float towns = bottom() + axisHeight;
        for (TownLabel town : townLabels) {
            if (y < towns + town.row * townHeight || y >= towns + (town.row + 1) * townHeight
                    || Math.abs(x - across(town.azimuth, scale)) > town.half) continue;
            azimuth = town.azimuth;
            name = town.name;
        }
        if (name == null) return;
        aligned = name;
        slideTo(Horizon.turn(azimuth - downHeading));
    }

    private float across(double azimuth, double scale) {
        return (float) (getWidth() / 2.0 + Horizon.turn(azimuth - downAim) * scale);
    }

    /** The peaks in view that stand out most, at most {@code count}, from left to right. */
    List<Horizon.Sight> inView(int count) {
        List<Horizon.Sight> seen = new ArrayList<>();
        if (horizon == null) return seen;
        double aim = aim(), half = shownField() / 2 - .5;
        for (Horizon.Sight sight : horizon.sights) {
            if (seen.size() < count && Math.abs(Horizon.turn(sight.azimuth() - aim)) < half) seen.add(sight);
        }
        seen.sort(Comparator.comparingDouble(sight -> Horizon.turn(sight.azimuth() - aim)));
        return seen;
    }

    private void changed() {
        invalidate();
        changed.run();
    }

    /** Wider screens see more of the horizon at the same size. */
    private double shownField() {
        return Math.min(180, field * Math.max(1, getWidth() / density / 380));
    }

    private double perDegree() {
        return getWidth() / shownField();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        placeLabels();
    }

    /** Places the names once for the whole circle, so they do not jump from row to row while turning. */
    private void placeLabels() {
        labels.clear();
        townLabels.clear();
        if (horizon == null || getWidth() == 0) return;
        double scale = perDegree(), circle = 360 * scale;
        placeTowns(scale, circle);
        stretch = stretch();
        for (Horizon.Sight sight : horizon.sights) {
            double x = sight.azimuth() * scale;
            int suffix = sight.name().indexOf(" - ");
            String name = suffix > 0 ? sight.name().substring(0, suffix) : sight.name();
            String text = metres(sight.height()) + " · " + kilometres(sight.distance());
            float half = Math.max(names.measureText(name), details.measureText(text)) / 2 + 4 * density;
            for (int level = LEVELS - 1; level >= 0; level--) {
                if (!fits(x, half, level, circle)) continue;
                labels.add(new Label(sight, name, text, x, half, level));
                break;
            }
        }
    }

    private void placeTowns(double scale, double circle) {
        for (Town town : towns) {
            double x = town.azimuth() * scale;
            String text = town.name() + " · " + kilometres(town.distance());
            float half = details.measureText(text) / 2 + 5 * density;
            for (int row = 0; row < TOWN_ROWS; row++) {
                if (!townFits(x, half, row, circle)) continue;
                townLabels.add(new TownLabel(town.name(), text, town.azimuth(), x, half, row));
                break;
            }
        }
    }

    private boolean townFits(double x, float half, int row, double circle) {
        for (TownLabel other : townLabels) {
            double apart = Math.abs(x - other.x);
            apart = Math.min(apart, circle - apart);
            if (row == other.row && apart < half + other.half) return false;
            // The line to a name in the second row passes between those of the first.
            if (row < other.row && apart < half || row > other.row && apart < other.half) return false;
        }
        return true;
    }

    private float bottom() {
        return getHeight() - axisHeight - TOWN_ROWS * townHeight;
    }

    private float lowest() {
        float lowest = Float.MAX_VALUE;
        for (float angle : horizon.outline) lowest = Math.min(lowest, angle);
        return lowest;
    }

    /** The highest mountain with a name fits under the labels; a slope right in front may go beyond. */
    private double stretch() {
        double highest = 1;
        for (Horizon.Sight sight : horizon.sights) highest = Math.max(highest, sight.altitude());
        // Without names, whatever is highest.
        if (horizon.sights.isEmpty()) for (float angle : horizon.outline) highest = Math.max(highest, angle);
        double room = bottom() - LEVELS * levelHeight - 14 * density - GROUND * density;
        double perDegree = getWidth() / START_FIELD / Math.max(1, getWidth() / density / 380);
        double tall = (highest - lowest()) * perDegree;
        double wanted = Math.max(1, Math.min(MAX_STRETCH, READABLE * density / tall));
        return Math.max(.2, Math.min(wanted < 1.15 ? 1 : wanted, room / tall));
    }

    private boolean fits(double x, float half, int level, double circle) {
        for (Label other : labels) {
            double apart = Math.abs(x - other.x);
            apart = Math.min(apart, circle - apart);
            if (apart < 13 * density) return false;
            if (level == other.level && apart < half + other.half) return false;
            // A line goes down from each name: it must not cross the names below it.
            if (level < other.level && apart < other.half || level > other.level && apart < half) return false;
        }
        return true;
    }

    String metres(double value) {
        return String.format(locale, "%,.0f m", value);
    }

    String kilometres(double metres) {
        return String.format(locale, metres < 9950 ? "%.1f km" : "%.0f km", metres / 1000);
    }

    @Override protected void onDraw(Canvas canvas) {
        int width = getWidth();
        float bottom = bottom();
        canvas.drawColor(sky);
        if (horizon == null) return;
        double aim = aim(), scale = perDegree(), left = aim - shownField() / 2;
        int first = (int) Math.floor(left * Horizon.PER_DEGREE), count = (int) Math.ceil(shownField() * Horizon.PER_DEGREE) + 2;

        double vertical = scale * stretch, zero = bottom - GROUND * density + lowest() * vertical;

        for (int band = Horizon.BANDS.length - 1; band >= 0; band--) {
            float part = band / (Horizon.BANDS.length - 1f);
            fill.setColor(mix(nearLand, farLand, part));
            shape.rewind();
            for (int i = 0; i < count; i++) {
                float x = (float) (((first + i) / (double) Horizon.PER_DEGREE - left) * scale);
                float y = (float) Math.min(bottom + 2 * density, zero - horizon.bands[band][Math.floorMod(first + i, Horizon.RAYS)] * vertical);
                if (i == 0) shape.moveTo(x, y);
                else shape.lineTo(x, y);
            }
            canvas.save();
            canvas.clipRect(0, 0, width, bottom);
            shape.lineTo(width + 9 * density, bottom + 3 * density);
            shape.lineTo(-9 * density, bottom + 3 * density);
            shape.close();
            canvas.drawPath(shape, fill);
            canvas.restore();
        }
        drawRelief(canvas, left, scale, zero, vertical, bottom);
        drawRidges(canvas, first, count, left, scale, zero, vertical, bottom);
        drawAxis(canvas, left, scale, bottom);
        drawLabels(canvas, aim, scale, zero, vertical);
        drawTowns(canvas, aim, scale, bottom + axisHeight);

        pointer.rewind();
        pointer.moveTo(width / 2f - 6 * density, bottom);
        pointer.lineTo(width / 2f + 6 * density, bottom);
        pointer.lineTo(width / 2f, bottom - 9 * density);
        pointer.close();
        fill.setColor(north);
        canvas.drawPath(pointer, fill);
        details.setTextAlign(Paint.Align.RIGHT);
        if (stretch != 1) canvas.drawText(getContext().getString(R.string.mountains_stretch, String.format(locale, "%.1f", stretch)),
                width - 8 * density, bottom - 7 * density, details);
        details.setTextAlign(Paint.Align.CENTER);
    }

    private void drawRelief(Canvas canvas, double left, double scale, double zero, double vertical, float bottom) {
        float top = (float) (zero - horizon.relief.top * vertical);
        float height = (float) ((double) horizon.relief.rows / Relief.PER_DEGREE * vertical);
        canvas.save();
        canvas.clipRect(0, 0, getWidth(), bottom);
        // A column stands around its ray.
        double start = -left - .5 / Horizon.PER_DEGREE;
        for (double turn = start - 360 * Math.ceil((start + 360) / 360); turn < shownField(); turn += 360) {
            if (turn + 360 < 0) continue;
            place.set((float) (turn * scale), top, (float) ((turn + 360) * scale), top + height);
            canvas.drawBitmap(relief, null, place, shadow);
        }
        canvas.restore();
    }

    /** The nearer a crest and the more it hides, the stronger its line. */
    private void drawRidges(Canvas canvas, int first, int count, double left, double scale, double zero, double vertical, float bottom) {
        canvas.save();
        canvas.clipRect(0, 0, getWidth(), bottom);
        for (Ridge ridge : horizon.ridges) {
            float[] angles = ridge.angles();
            float part = (float) Math.max(0, Math.min(1, Math.log(ridge.distance() / 1000) / Math.log(80)));
            line.setColor(mix(nearEdge, farEdge, part));
            line.setAlpha(Math.round(110 + 145 * ridge.depth()));
            line.setStrokeWidth(density * (.6f + .7f * ridge.depth()));
            // Rays from the left edge to the start of the ridge; one that began before the edge comes again from there.
            int start = Math.floorMod(ridge.first() - first, Horizon.RAYS);
            for (int from = start - Horizon.RAYS; from < count; from += Horizon.RAYS) {
                int begin = Math.max(0, -from), end = Math.min(angles.length, count - from);
                if (end - begin < 2) continue;
                shape.rewind();
                for (int i = begin; i < end; i++) {
                    float x = (float) (((first + from + i) / (double) Horizon.PER_DEGREE - left) * scale), y = (float) (zero - angles[i] * vertical);
                    if (i == begin) shape.moveTo(x, y);
                    else shape.lineTo(x, y);
                }
                canvas.drawPath(shape, line);
            }
        }
        canvas.restore();
    }

    private void drawAxis(Canvas canvas, double left, double scale, float bottom) {
        int step = shownField() > 25 ? 15 : 5;
        fill.setColor(muted);
        for (int degree = (int) Math.ceil(left); degree <= left + shownField(); degree++) {
            if (degree % (step == 15 ? 5 : 1) != 0) continue;
            float x = (float) ((degree - left) * scale);
            boolean named = degree % step == 0;
            canvas.drawRect(x - density / 2, bottom, x + density / 2, bottom + (named ? 6 : 3) * density, fill);
            if (!named) continue;
            int direction = Math.floorMod(degree, 360);
            boolean cardinal = direction % 45 == 0;
            axis.setColor(cardinal ? ink : muted);
            canvas.drawText(cardinal ? points[direction * 2 / 45] : direction + "°", x, bottom + axisHeight - 6 * density, axis);
        }
    }

    private void drawLabels(Canvas canvas, double aim, double scale, double zero, double vertical) {
        for (Label label : labels) {
            float x = (float) (getWidth() / 2.0 + Horizon.turn(label.sight.azimuth() - aim) * scale);
            if (x < -label.half || x > getWidth() + label.half) continue;
            float top = 6 * density + label.level * levelHeight, y = (float) Math.max(top + levelHeight, zero - label.sight.altitude() * vertical);
            line.setColor(muted);
            line.setStrokeWidth(density * .6f);
            canvas.drawLine(x, top + levelHeight - 2 * density, x, y, line);
            fill.setColor(accent);
            canvas.drawCircle(x, y, 2.5f * density, fill);
            canvas.drawText(label.name, x, top + names.getTextSize(), names);
            canvas.drawText(label.details, x, top + names.getTextSize() + details.getTextSize() * 1.15f, details);
        }
    }

    private void drawTowns(Canvas canvas, double aim, double scale, float top) {
        for (TownLabel town : townLabels) {
            float x = (float) (getWidth() / 2.0 + Horizon.turn(town.azimuth - aim) * scale);
            if (x < -town.half || x > getWidth() + town.half) continue;
            float text = top + town.row * townHeight + details.getTextSize();
            line.setColor(accent);
            line.setStrokeWidth(density);
            canvas.drawLine(x, top - 3 * density, x, text - details.getTextSize() * .9f, line);
            canvas.drawText(town.text, x, text, details);
        }
    }

    private static int mix(int from, int to, float part) {
        int color = 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = from >> shift & 255, b = to >> shift & 255;
            color |= Math.round(a + (b - a) * part) << shift;
        }
        return color;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (horizon == null) return false;
        zoom.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = lastX = event.getX();
                downY = event.getY();
                dragging = false;
                downAim = aim();
                downHeading = heading;
            }
            case MotionEvent.ACTION_POINTER_DOWN -> {
                getParent().requestDisallowInterceptTouchEvent(true);
                // Not a tap any more.
                dragging = true;
            }
            // The finger left behind must not make the outline jump.
            case MotionEvent.ACTION_POINTER_UP -> lastX = event.getX(event.getActionIndex() == 0 ? 1 : 0);
            case MotionEvent.ACTION_MOVE -> {
                float x = event.getX();
                if (event.getPointerCount() == 1) {
                    if (!dragging && Math.abs(x - downX) > slop && Math.abs(x - downX) > Math.abs(event.getY() - downY)) {
                        dragging = true;
                        aligned = null;
                        stopSliding();
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (dragging) {
                        correction -= (x - lastX) / perDegree();
                        changed();
                    }
                }
                lastX = x;
            }
            case MotionEvent.ACTION_UP -> {
                if (!dragging && Math.hypot(event.getX() - downX, event.getY() - downY) < 2 * slop) {
                    performClick();
                    align(downX, downY);
                }
            }
            default -> {}
        }
        return true;
    }

    @Override public boolean performClick() {
        return super.performClick();
    }
}
