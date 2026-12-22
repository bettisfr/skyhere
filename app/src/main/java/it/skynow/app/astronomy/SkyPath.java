package it.skynow.app.astronomy;

import it.skynow.app.R;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class SkyPath extends View {
    private static final int SAMPLES = 96;
    private static final int[] HOURS = {0, 6, 12, 18, 24};
    private static final float CIVIL_TWILIGHT = -6f;
    private static final float SUNRISE_ELEVATION = -0.833f;
    private final Paint paint = it.skynow.app.ui.SkyFonts.paint(getContext());
    private final Paint extremumGuide = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path outline = new Path();
    private final float[] elevations = new float[SAMPLES + 1];
    private final float[] hourFractions = new float[HOURS.length];
    private final String[] hourLabels = new String[HOURS.length];
    /** Unlabelled ticks between the labelled hours. */
    private static final int[] MINOR_HOURS = {3, 9, 15, 21};
    private final float[] minorFractions = new float[MINOR_HOURS.length];
    private final long start;
    private final long span;
    /** The elevations from one sample before the day to one after it. */
    private final float[] extended = new float[SAMPLES + 3];
    private final int minimumSample;
    private final int maximumSample;
    private final float minimumFraction;
    private final float maximumFraction;
    private final String minimumTime;
    private final String maximumTime;
    private float nowFraction;
    private float nowElevation;
    private final boolean moon;

    public SkyPath(Context context, LocalDate date, ZoneId zone, Instant now,
                   double latitude, double longitude, boolean moon, boolean clock24) {
        super(context);
        this.moon = moon;
        start = date.atStartOfDay(zone).toEpochSecond();
        span = date.plusDays(1).atStartOfDay(zone).toEpochSecond() - start;
        DateTimeFormatter hourFormat = DateTimeFormatter.ofPattern(clock24 ? "HH:mm" : "h a", Locale.US);
        for (int i = 0; i < HOURS.length; i++) {
            int hour = HOURS[i];
            long tick = hour == 24 ? start + span : date.atTime(hour, 0).atZone(zone).toEpochSecond();
            hourFractions[i] = (tick - start) / (float) span;
            hourLabels[i] = clock24 && hour == 24 ? "24:00" : LocalTime.of(hour % 24, 0).format(hourFormat);
        }
        for (int i = 0; i < MINOR_HOURS.length; i++) {
            minorFractions[i] = (date.atTime(MINOR_HOURS[i], 0).atZone(zone).toEpochSecond() - start) / (float) span;
        }
        nowFraction = (now.getEpochSecond() - start) / (float) span;
        nowElevation = elevation(now, latitude, longitude, moon);
        int minimum = 0;
        int maximum = 0;
        // One sample before the day and one after it too, so that a turning point between the first two
        // samples, or the last two, is found.
        for (int i = -1; i <= SAMPLES + 1; i++) {
            Instant time = Instant.ofEpochSecond(start + span * i / SAMPLES);
            extended[i + 1] = elevation(time, latitude, longitude, moon);
            if (i < 0 || i > SAMPLES) continue;
            elevations[i] = extended[i + 1];
            if (elevations[i] < elevations[minimum]) minimum = i;
            if (elevations[i] > elevations[maximum]) maximum = i;
        }
        // A turning point inside the day beats a lower or higher value at its edge: the Sun's lowest point
        // is at solar midnight, a few minutes after 00:00 in Italy, yet near the December solstice it is
        // lower still at 24:00, only because each night is a little deeper than the last.
        float[] lowest = turningPoint(true, minimum);
        float[] highest = turningPoint(false, maximum);
        minimumSample = (int) lowest[0];
        maximumSample = (int) highest[0];
        minimumFraction = lowest[1];
        maximumFraction = highest[1];
        DateTimeFormatter minuteFormat = DateTimeFormatter.ofPattern(clock24 ? "HH:mm" : "h:mm a", Locale.US)
                .withZone(zone);
        minimumTime = extremumTime(minimumFraction, minuteFormat, clock24);
        maximumTime = extremumTime(maximumFraction, minuteFormat, clock24);
        float density = getResources().getDisplayMetrics().density;
        extremumGuide.setStrokeWidth(density);
        extremumGuide.setStyle(Paint.Style.STROKE);
        extremumGuide.setPathEffect(new DashPathEffect(new float[]{3 * density, 3 * density}, 0));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /**
     * The lowest (or highest) turning point within the day, as its nearest sample and its fraction of the day,
     * found from each sample and its neighbors, the samples just outside the day included; {@code edge} when
     * there is none, such as for a Moon still rising at midnight.
     */
    private float[] turningPoint(boolean lowest, int edge) {
        int best = -1;
        float bestFraction = 0;
        for (int i = 0; i <= SAMPLES; i++) {
            float before = extended[i];
            float value = extended[i + 1];
            float after = extended[i + 2];
            boolean turns = lowest ? value <= before && value <= after : value >= before && value >= after;
            if (!turns) continue;
            // Where a parabola through the three samples turns: past midnight, the turn belongs to the next day.
            float curvature = before - 2 * value + after;
            float offset = curvature == 0 ? 0 : Math.max(-0.5f, Math.min(0.5f, (before - after) / (2 * curvature)));
            float fraction = (i + offset) / SAMPLES;
            if (fraction < 0 || fraction > 1) continue;
            if (best < 0 || (lowest ? value < elevations[best] : value > elevations[best])) {
                best = i;
                bestFraction = fraction;
            }
        }
        return best < 0 ? new float[]{edge, edge / (float) SAMPLES} : new float[]{best, bestFraction};
    }

    private String extremumTime(float fraction, DateTimeFormatter format, boolean clock24) {
        if (fraction == 1 && clock24) return "24:00";
        long second = Math.round(span * (double) fraction);
        return format.format(Instant.ofEpochSecond(start + second).plusSeconds(fraction == 1 ? 0 : 30));
    }

    public void updateNow(Instant now, double elevation) {
        nowFraction = (now.getEpochSecond() - start) / (float) span;
        nowElevation = (float) elevation;
        invalidate();
    }

    /** Shares the plotted time when the Sun's daily maximum is near its meridian transit. */
    public String solarNoonLabel(LocalDate date, ZoneId zone, double longitude, DateTimeFormatter format) {
        LocalTime noon = solarNoon(date, longitude, zone);
        long transit = date.atTime(noon).atZone(zone).toEpochSecond();
        long plottedMaximum = start + Math.round(span * (double) maximumFraction);
        return Math.abs(plottedMaximum - transit) <= span / SAMPLES ? maximumTime : noon.format(format);
    }

    private static float elevation(Instant time, double latitude, double longitude, boolean moon) {
        return (float) (90 - SkyPosition.at(time, latitude, longitude, moon).zenith);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        paint.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                10, getResources().getDisplayMetrics()));
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float textHeight = metrics.descent - metrics.ascent;
        float left = Math.max(paint.measureText("−90°"), paint.measureText("+90°")) + 9 * density;
        float width = getWidth() - left - 5 * density;
        float top = Math.max(textHeight / 2, 5 * density);
        float bottom = getHeight() - textHeight - 7 * density;
        if (width <= 0 || bottom <= top) return;
        float scale = (bottom - top) / 180;
        float horizon = (top + bottom) / 2;
        if (!moon) drawTwilightBands(canvas, left, width, top, bottom);
        drawAxes(canvas, left, width, top, bottom, density);
        float nowX = left + width * nowFraction;
        float nowY = horizon - nowElevation * scale;
        int future = getContext().getColor(moon ? R.color.sky_path_moon_future : R.color.sky_path_sun_future);
        int above = getContext().getColor(moon ? R.color.sky_path_moon_elapsed : R.color.sky_path_sun_elapsed);
        int below = getContext().getColor(R.color.sky_path_below);
        outline.reset();
        float x = left;
        float y = horizon - elevations[0] * scale;
        outline.moveTo(x, y);
        for (int i = 1; i <= SAMPLES; i++) {
            float nextX = left + width * i / SAMPLES;
            float nextY = horizon - elevations[i] * scale;
            if (x < nowX && nowX < nextX) {
                fillSegment(canvas, x, y, nowX, nowY, horizon, above, below);
                outline.lineTo(nowX, nowY);
                x = nowX;
                y = nowY;
            }
            boolean past = nextX <= nowX;
            fillSegment(canvas, x, y, nextX, nextY, horizon, past ? above : future,
                    past ? below : android.graphics.Color.TRANSPARENT);
            outline.lineTo(nextX, nextY);
            x = nextX;
            y = nextY;
        }
        if (minimumSample != maximumSample) {
            drawExtremumGuide(canvas, left + width * minimumFraction, top, bottom, R.color.sky_solar_minimum);
            drawExtremumGuide(canvas, left + width * maximumFraction, top, bottom, R.color.sky_solar_maximum);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setColor(getContext().getColor(R.color.sky_path_outline));
        canvas.drawPath(outline, paint);
        canvas.drawLine(left, horizon, left + width, horizon, paint);
        if (minimumSample != maximumSample) {
            drawExtremumTime(canvas, minimumTime, left + width * minimumFraction,
                    horizon - elevations[minimumSample] * scale, false, left, left + width,
                    top, bottom, density, R.color.sky_solar_minimum);
            drawExtremumTime(canvas, maximumTime, left + width * maximumFraction,
                    horizon - elevations[maximumSample] * scale, true, left, left + width,
                    top, bottom, density, R.color.sky_solar_maximum);
        }
        if (nowFraction >= 0 && nowFraction < 1) {
            paint.setStyle(Paint.Style.FILL);
            int dot = getContext().getColor(moon ? R.color.sky_accent : R.color.sky_path_sun_dot);
            paint.setColor(nowElevation > 0 ? dot : below);
            canvas.drawCircle(nowX, nowY, 4.5f * density, paint);
        }
    }

    private void drawTwilightBands(Canvas canvas, float left, float width, float top, float bottom) {
        float sampleWidth = width / SAMPLES;
        path.reset();
        for (int i = 0; i < SAMPLES; i++) {
            float first = elevations[i];
            float next = elevations[i + 1];
            if (Math.max(first, next) < CIVIL_TWILIGHT || Math.min(first, next) > SUNRISE_ELEVATION) continue;
            float from = 0;
            float to = 1;
            if (first != next) {
                float lower = (CIVIL_TWILIGHT - first) / (next - first);
                float upper = (SUNRISE_ELEVATION - first) / (next - first);
                from = Math.max(0, Math.min(lower, upper));
                to = Math.min(1, Math.max(lower, upper));
            }
            if (to > from) path.addRect(left + sampleWidth * (i + from), top,
                    left + sampleWidth * (i + to), bottom, Path.Direction.CW);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(R.color.sky_path_twilight));
        canvas.drawPath(path, paint);
    }

    private void drawExtremumTime(Canvas canvas, String label, float guideX, float pointY, boolean abovePoint,
                                  float left, float right, float top, float bottom, float density, int color) {
        float textWidth = paint.measureText(label);
        float x = Math.max(left, Math.min(right - textWidth, guideX - textWidth / 2));
        float gap = 6 * density;
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float baseline = abovePoint ? pointY - gap - metrics.descent : pointY + gap - metrics.ascent;
        baseline = Math.max(top - metrics.ascent, Math.min(bottom - metrics.descent, baseline));
        boolean coversCurve = abovePoint ? baseline + metrics.descent > pointY - density
                : baseline + metrics.ascent < pointY + density;
        if (coversCurve) {
            // No room between the curve and the edge of the chart: go to the other side, clear of the curve
            // over the whole width of the label.
            float edge = pointY;
            float step = (right - left) / SAMPLES;
            for (int i = 0; i <= SAMPLES; i++) {
                float sampleX = left + step * i;
                if (sampleX < x - step || sampleX > x + textWidth + step) continue;
                float sampleY = (top + bottom) / 2 - elevations[i] * (bottom - top) / 180;
                edge = abovePoint ? Math.max(edge, sampleY) : Math.min(edge, sampleY);
            }
            baseline = abovePoint ? edge + gap - metrics.ascent : edge - gap - metrics.descent;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(R.color.sky_card));
        canvas.drawRoundRect(x - density, baseline + metrics.ascent, x + textWidth + density,
                baseline + metrics.descent, 2 * density, 2 * density, paint);
        paint.setColor(getContext().getColor(color));
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(label, x, baseline, paint);
    }

    private void drawExtremumGuide(Canvas canvas, float x, float top, float bottom, int color) {
        extremumGuide.setColor(getContext().getColor(color));
        extremumGuide.setAlpha(175);
        path.reset();
        path.moveTo(x, top);
        path.lineTo(x, bottom);
        canvas.drawPath(path, extremumGuide);
    }

    private void drawAxes(Canvas canvas, float left, float width, float top, float bottom, float density) {
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float textCenter = (metrics.ascent + metrics.descent) / 2;
        float textHeight = metrics.descent - metrics.ascent;
        int outlineColor = getContext().getColor(R.color.sky_path_outline);
        int textColor = getContext().getColor(R.color.sky_muted);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setColor(outlineColor);
        canvas.drawLine(left, top, left, bottom, paint);
        canvas.drawLine(left, bottom, left + width, bottom, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        int step = (bottom - top) / 6 >= textHeight ? 30 : 90;
        for (int degrees = -90; degrees <= 90; degrees += step) {
            float y = bottom - (degrees + 90) * (bottom - top) / 180;
            paint.setColor(outlineColor);
            canvas.drawLine(left - 3 * density, y, left, y, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(textColor);
            String label = (degrees < 0 ? "−" : degrees > 0 ? "+" : "") + Math.abs(degrees) + "°";
            canvas.drawText(label, left - 5 * density, y - textCenter, paint);
            paint.setStyle(Paint.Style.STROKE);
        }
        float widestHour = 0;
        for (String label : hourLabels) widestHour = Math.max(widestHour, paint.measureText(label));
        int interval = width >= 6 * widestHour ? 1 : width >= 3 * widestHour ? 2 : 4;
        paint.setColor(outlineColor);
        for (float fraction : minorFractions) {
            float x = left + fraction * width;
            canvas.drawLine(x, bottom, x, bottom + 2 * density, paint);
        }
        for (int i = 0; i < HOURS.length; i += interval) {
            float x = left + hourFractions[i] * width;
            paint.setColor(outlineColor);
            canvas.drawLine(x, bottom, x, bottom + 3 * density, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(textColor);
            paint.setTextAlign(i == 0 ? Paint.Align.LEFT : i == HOURS.length - 1 ? Paint.Align.RIGHT : Paint.Align.CENTER);
            canvas.drawText(hourLabels[i], x, bottom + 5 * density - metrics.ascent, paint);
            paint.setStyle(Paint.Style.STROKE);
        }
    }

    private void fillSegment(Canvas canvas, float x, float y, float endX, float endY,
                                 float horizon, int above, int below) {
        boolean startsAbove = y <= horizon;
        boolean endsAbove = endY <= horizon;
        if (startsAbove == endsAbove) {
            fillArea(canvas, x, y, endX, endY, horizon, startsAbove ? above : below);
            return;
        }
        float crossing = x + (endX - x) * (horizon - y) / (endY - y);
        fillArea(canvas, x, y, crossing, horizon, horizon, startsAbove ? above : below);
        fillArea(canvas, crossing, horizon, endX, endY, horizon, endsAbove ? above : below);
    }

    private void fillArea(Canvas canvas, float x, float y, float endX, float endY, float horizon, int color) {
        if (color == android.graphics.Color.TRANSPARENT) return;
        path.reset();
        path.moveTo(x, horizon);
        path.lineTo(x, y);
        path.lineTo(endX, endY);
        path.lineTo(endX, horizon);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawPath(path, paint);
    }

    public static int civilTwilightMinutes(LocalDate date, double latitude) {
        // NOAA general solar position equations, evaluated near local solar noon.
        double yearAngle = yearAngle(date);
        double declination = 0.006918 - 0.399912 * Math.cos(yearAngle) + 0.070257 * Math.sin(yearAngle)
                - 0.006758 * Math.cos(2 * yearAngle) + 0.000907 * Math.sin(2 * yearAngle)
                - 0.002697 * Math.cos(3 * yearAngle) + 0.00148 * Math.sin(3 * yearAngle);
        double lat = Math.toRadians(latitude);
        double offset = Math.sin(lat) * Math.sin(declination);
        double scale = Math.cos(lat) * Math.cos(declination);
        double rise = Math.acos((Math.cos(Math.toRadians(90.833)) - offset) / scale);
        double twilight = Math.acos((Math.cos(Math.toRadians(96)) - offset) / scale);
        double duration = 4 * Math.toDegrees(twilight - rise);
        return Double.isFinite(duration) ? (int) Math.round(duration) : -1;
    }

    public static LocalTime solarNoon(LocalDate date, double longitude, ZoneId zone) {
        double angle = yearAngle(date);
        double equationOfTime = 229.18 * (0.000075 + 0.001868 * Math.cos(angle)
                - 0.032077 * Math.sin(angle) - 0.014615 * Math.cos(2 * angle)
                - 0.040849 * Math.sin(2 * angle));
        double localOffset = date.atTime(LocalTime.NOON).atZone(zone).getOffset().getTotalSeconds() / 60.0;
        long localMinutes = Math.round(720 - 4 * longitude - equationOfTime + localOffset);
        return LocalTime.MIDNIGHT.plusMinutes(localMinutes);
    }

    private static double yearAngle(LocalDate date) {
        return 2 * Math.PI * (date.getDayOfYear() - 1) / date.lengthOfYear();
    }

}
