package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import it.skynow.app.R;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.TextStyle;
import java.util.Locale;

/** Earth's turning, where the Sun is overhead now, and how that moves north and south through the year. */
public final class EarthDiagram extends Diagram {
    public enum Kind { ROTATION, OVERHEAD, YEAR }

    private final Kind kind;
    private final Instant now;
    private final double latitude, longitude;
    private final Locale locale;
    private final String[] labels;
    private final DiagramBodies drawings;
    private WorldMap map;

    /**
     * @param labels for the rotation the speed at the equator and here, the equator and the place; for the map the
     *               place; for the year the northernmost and southernmost declination and the two tropics
     */
    public EarthDiagram(Context context, Kind kind, Instant now, double latitude, double longitude, Locale locale,
                        String note, String... labels) {
        super(context, note);
        this.kind = kind;
        this.now = now;
        this.latitude = latitude;
        this.longitude = longitude;
        this.locale = locale;
        this.labels = labels;
        drawings = new DiagramBodies(context);
        if (kind == Kind.OVERHEAD) map = new WorldMap(context);
    }

    @Override public int height() {
        return switch (kind) {
            case ROTATION -> 218;
            case OVERHEAD -> 196;
            case YEAR -> 186;
        };
    }

    @Override protected void drawContent(Canvas canvas, float width) {
        switch (kind) {
            case ROTATION -> drawRotation(canvas, width);
            case OVERHEAD -> drawOverhead(canvas, width);
            case YEAR -> drawYear(canvas, width);
        }
    }

    private void drawRotation(Canvas canvas, float width) {
        float radius = 78, x = width * .31f, y = 104;
        int muted = color(R.color.sky_muted), accent = color(R.color.sky_accent);
        line(canvas, x, y - radius - 16, x, y + radius + 16, 1.6f, muted);
        drawings.draw(canvas, "Earth", x, y, radius);
        // Around the axis, eastward: to the right on the side that faces us.
        stroke(1.6f, muted);
        canvas.drawArc(x - 13, y - radius - 15, x + 13, y - radius - 6, 200, -220, false, paint);
        arrow(canvas, x + 12, y - radius - 8, x + 11, y - radius - 15, 1.2f, muted);

        parallel(canvas, x, y, radius, 0, 0x90ffffff, 1.2f);
        parallel(canvas, x, y, radius, latitude, 0xffe0474c, 2.2f);
        boolean apart = Math.abs(latitude) > 14;
        if (apart) speed(canvas, x, y, radius, 0, labels[0], labels[2], muted, false);
        speed(canvas, x, y, radius, latitude, labels[1], labels[3], accent, true);
        double up = Math.toRadians(latitude);
        dot(canvas, x + radius * (float) Math.cos(up), y - radius * (float) Math.sin(up), 3.4f);
    }

    private void parallel(Canvas canvas, float x, float y, float radius, double latitude, int color, float weight) {
        double up = Math.toRadians(latitude);
        float half = radius * (float) Math.cos(up), at = y - radius * (float) Math.sin(up);
        line(canvas, x - half, at, x + half, at, weight, color);
    }

    /** An arrow from the edge of the globe, as long as the ground there is fast. */
    private void speed(Canvas canvas, float x, float y, float radius, double latitude, String speed, String name, int color,
                       boolean main) {
        double up = Math.toRadians(latitude);
        float from = x + radius * (float) Math.cos(up) + 6, at = y - radius * (float) Math.sin(up);
        float to = from + 8 + 48 * (float) Math.cos(up);
        arrow(canvas, from, at, to, at, main ? 2.4f : 1.6f, color);
        text(canvas, speed, to + 6, at + 1, Paint.Align.LEFT, 13, main ? R.color.sky_accent : R.color.sky_muted, true);
        text(canvas, name, to + 6, at + 14, Paint.Align.LEFT, 11, R.color.sky_muted, false);
    }

    private void drawOverhead(Canvas canvas, float width) {
        float mapWidth = Math.min(width - 20, 324), scale = mapWidth / 360;
        double[] sun = SkyPosition.subsolarPoint(now);
        int saved = canvas.save();
        map.begin(canvas, (width - mapWidth) / 2, 10, scale, WorldMap.WORLD, now);
        double tilt = SkyPosition.obliquityDegrees(now);
        paint.setPathEffect(new android.graphics.DashPathEffect(new float[]{4 / scale, 3 / scale}, 0));
        for (double line : new double[]{tilt, 0, -tilt}) {
            line(canvas, -180, (float) -line, 180, (float) -line, 1 / scale, 0xb0f0913a);
        }
        paint.setPathEffect(null);
        dot(canvas, (float) longitude, (float) -latitude, 3.4f / scale);
        drawings.glow(canvas, (float) sun[1], (float) -sun[0], 22 / scale, 0xc0ffe08a);
        canvas.save();
        canvas.translate((float) sun[1], (float) -sun[0]);
        drawings.drawPlain(canvas, "Sun", 8 / scale);
        canvas.restoreToCount(saved);
        dot(canvas, 18, height() - 12.5f, 3.4f);
        text(canvas, labels[0], 26, height() - 9, Paint.Align.LEFT, 10, R.color.sky_muted, false);
    }

    private void drawYear(Canvas canvas, float width) {
        float left = 48, right = width - 14, middle = 80, high = 54;
        double tilt = SkyPosition.obliquityDegrees(now);
        LocalDate first = now.atZone(ZoneOffset.UTC).toLocalDate().withDayOfYear(1);
        int days = first.lengthOfYear(), muted = color(R.color.sky_muted), outline = color(R.color.sky_path_outline);
        Path curve = new Path();
        for (int day = 0; day <= days; day += 3) {
            double value = SkyPosition.solarDeclinationDegrees(first.plusDays(day).atTime(12, 0).toInstant(ZoneOffset.UTC));
            float x = left + (right - left) * day / days, y = middle - high * (float) (value / tilt);
            if (day == 0) curve.moveTo(x, y);
            else curve.lineTo(x, y);
        }
        dashed(canvas, left, middle - high, right, middle - high, 1, outline);
        line(canvas, left, middle, right, middle, 1, outline);
        dashed(canvas, left, middle + high, right, middle + high, 1, outline);
        text(canvas, labels[0], left - 5, middle - high + 4, Paint.Align.RIGHT, 10, R.color.sky_muted, false);
        text(canvas, "0°", left - 5, middle + 4, Paint.Align.RIGHT, 10, R.color.sky_muted, false);
        text(canvas, labels[1], left - 5, middle + high + 4, Paint.Align.RIGHT, 10, R.color.sky_muted, false);
        text(canvas, labels[2], left + 4, middle - high - 6, Paint.Align.LEFT, 10, R.color.sky_muted, false);
        text(canvas, labels[3], right - 4, middle + high + 13, Paint.Align.RIGHT, 10, R.color.sky_muted, false);
        stroke(2.6f, 0xfff2a93b);
        canvas.drawPath(curve, paint);
        for (int month = 1; month <= 12; month++) {
            float x = left + (right - left) * (first.withMonth(month).getDayOfYear() - 1) / days;
            text(canvas, first.withMonth(month).getMonth().getDisplayName(TextStyle.NARROW_STANDALONE, locale),
                    x + (right - left) / 24, middle + high + 30, Paint.Align.CENTER, 10, R.color.sky_muted, false);
        }
        float x = left + (right - left) * (now.atZone(ZoneOffset.UTC).toLocalDate().getDayOfYear() - .5f) / days;
        float y = middle - high * (float) (SkyPosition.solarDeclinationDegrees(now) / tilt);
        dashed(canvas, x, middle, x, y, 1.2f, muted);
        dot(canvas, x, y, 4.2f);
    }
}
