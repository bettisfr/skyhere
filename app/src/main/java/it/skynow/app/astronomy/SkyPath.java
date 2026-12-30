package it.skynow.app.astronomy;

import it.skynow.app.R;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SkyPath extends View {
    private static final int SAMPLES = 96;
    private static final int[] HOURS = {0, 6, 12, 18, 24};
    private static final float CIVIL_TWILIGHT = -6f;
    private static final float SUNRISE_ELEVATION = (float) SkyPosition.RISE_SET;
    private final Paint paint = it.skynow.app.ui.SkyFonts.paint(getContext());
    private final Paint extremumGuide = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path curve = new Path();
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
    /** When the body rises and sets within the day, as fractions of it, and the labels; null when it does not. */
    private Float riseFraction, setFraction;
    private String riseTime, setTime;
    /** Where the labels cannot go: the body and the labels already drawn. */
    private final List<RectF> taken = new ArrayList<>();
    private final RectF bodySpace = new RectF();
    private float nowFraction;
    private float nowElevation;
    private static final float BODY_RADIUS = 6;
    /** How strongly the Moon is drawn while the Sun is up, against 1 in the night. */
    private static final float DAYLIGHT_STRENGTH = .3f;
    private static final PorterDuffXfermode KEEP_MASKED = new PorterDuffXfermode(PorterDuff.Mode.DST_IN);
    private final boolean moon;
    /** For the Moon, black with the opacity of its path at each sample: full at night, faint in daylight. */
    private final int[] nightMask;
    private final DiagramBodies bodies;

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
        nightMask = moon ? nightMask(latitude, longitude) : null;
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
        bodies = new DiagramBodies(context);
        extremumGuide.setStrokeWidth(density);
        extremumGuide.setStyle(Paint.Style.STROKE);
        extremumGuide.setPathEffect(new DashPathEffect(new float[]{3 * density, 3 * density}, 0));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private int[] nightMask(double latitude, double longitude) {
        int[] mask = new int[SAMPLES + 1];
        for (int i = 0; i <= SAMPLES; i++) {
            float sun = elevation(Instant.ofEpochSecond(start + span * i / SAMPLES), latitude, longitude, false);
            // Fades through civil twilight.
            float night = Math.max(0, Math.min(1, (SUNRISE_ELEVATION - sun) / (SUNRISE_ELEVATION - CIVIL_TWILIGHT)));
            mask[i] = faded(0, DAYLIGHT_STRENGTH + (1 - DAYLIGHT_STRENGTH) * night);
        }
        return mask;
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

    /** Marks on the horizon the forecast's own times, as on the card; null, or outside the day, for none. */
    public void setHorizonTimes(Instant rise, Instant set, DateTimeFormatter format) {
        riseFraction = fractionOfDay(rise);
        setFraction = fractionOfDay(set);
        riseTime = riseFraction == null ? null : format.format(rise);
        setTime = setFraction == null ? null : format.format(set);
        invalidate();
    }

    private Float fractionOfDay(Instant time) {
        if (time == null) return null;
        float fraction = (time.getEpochSecond() - start) / (float) span;
        return fraction < 0 || fraction > 1 ? null : fraction;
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
        float width = getWidth() - left - 8 * density;
        float top = Math.max(textHeight / 2, 5 * density);
        float bottom = getHeight() - textHeight - 7 * density;
        if (width <= 0 || bottom <= top) return;
        float scale = (bottom - top) / 180;
        float horizon = (top + bottom) / 2;
        if (!moon) drawTwilightBands(canvas, left, width, horizon, bottom);
        drawAxes(canvas, left, width, top, bottom, density);
        float nowX = left + width * nowFraction;
        float nowY = horizon - nowElevation * scale;
        int above = getContext().getColor(moon ? R.color.sky_path_moon : R.color.sky_path_sun);
        int below = getContext().getColor(R.color.sky_path_below);
        curve.reset();
        curve.moveTo(left, horizon - elevations[0] * scale);
        for (int i = 1; i <= SAMPLES; i++) curve.lineTo(left + width * i / SAMPLES, horizon - elevations[i] * scale);
        float elapsed = Math.max(left, Math.min(left + width, nowX));
        if (moon) {
            // Strong where it shines in a dark sky, faint where the Sun is up too; the part below the horizon is even.
            int layer = canvas.saveLayer(left, top, left + width, horizon, null);
            drawArea(canvas, left, width, left, left + width, top, horizon, bottom, above, below, 1);
            maskDaylight(canvas, left, width, top, horizon);
            canvas.restoreToCount(layer);
            canvas.save();
            canvas.clipRect(left, horizon, left + width, bottom);
            drawArea(canvas, left, width, left, left + width, top, horizon, bottom, above, below, .5f);
            canvas.restore();
        } else {
            drawArea(canvas, left, width, left, elapsed, top, horizon, bottom, above, below, 1);
            drawArea(canvas, left, width, elapsed, left + width, top, horizon, bottom, above, below, .35f);
        }
        if (minimumSample != maximumSample) {
            drawExtremumGuide(canvas, left + width * minimumFraction, horizon,
                    horizon - elevations[minimumSample] * scale, R.color.sky_solar_minimum);
            drawExtremumGuide(canvas, left + width * maximumFraction, horizon,
                    horizon - elevations[maximumSample] * scale, R.color.sky_solar_maximum);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setColor(getContext().getColor(R.color.sky_path_outline));
        canvas.drawLine(left, horizon, left + width, horizon, paint);
        if (moon) {
            int layer = canvas.saveLayer(left, top, left + width, horizon, null);
            drawCurve(canvas, left, left + width, top, horizon, bottom, above, below, 255);
            maskDaylight(canvas, left, width, top, horizon);
            canvas.restoreToCount(layer);
            canvas.save();
            canvas.clipRect(left, horizon, left + width, bottom);
            drawCurve(canvas, left, left + width, top, horizon, bottom, above, below, 150);
            canvas.restore();
        } else {
            drawCurve(canvas, left, elapsed, top, horizon, bottom, above, below, 255);
            drawCurve(canvas, elapsed, left + width, top, horizon, bottom, above, below, 130);
        }
        taken.clear();
        if (nowFraction >= 0 && nowFraction < 1) {
            float reach = (BODY_RADIUS + 2) * density;
            bodySpace.set(nowX - reach, nowY - reach, nowX + reach, nowY + reach);
            taken.add(bodySpace);
        }
        if (minimumSample != maximumSample) {
            taken.add(drawExtremumTime(canvas, minimumTime, left + width * minimumFraction,
                    horizon - elevations[minimumSample] * scale, false, left, left + width,
                    top, bottom, density, R.color.sky_solar_minimum));
            taken.add(drawExtremumTime(canvas, maximumTime, left + width * maximumFraction,
                    horizon - elevations[maximumSample] * scale, true, left, left + width,
                    top, bottom, density, R.color.sky_solar_maximum));
        }
        if (riseTime != null) drawHorizonTime(canvas, riseTime, left + width * riseFraction, true, left, left + width, horizon, density);
        if (setTime != null) drawHorizonTime(canvas, setTime, left + width * setFraction, false, left, left + width, horizon, density);
        if (nowFraction >= 0 && nowFraction < 1) drawBody(canvas, nowX, nowY, density);
    }

    /** Fills between the curve and the horizon from {@code from} to {@code to}, stronger away from the horizon. */
    private void drawArea(Canvas canvas, float left, float width, float from, float to, float top, float horizon,
                          float bottom, int above, int below, float strength) {
        if (to <= from) return;
        path.set(curve);
        path.lineTo(left + width, horizon);
        path.lineTo(left, horizon);
        path.close();
        canvas.save();
        canvas.clipRect(from, top, to, bottom);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff000000);
        paint.setShader(new LinearGradient(0, top, 0, bottom, new int[]{faded(above, .85f * strength),
                faded(above, .3f * strength), faded(below, .1f * strength), faded(below, .5f * strength)},
                new float[]{0, .5f, .5f, 1}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
        canvas.restore();
    }

    private void maskDaylight(Canvas canvas, float left, float width, float top, float bottom) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff000000);
        paint.setShader(new LinearGradient(left, 0, left + width, 0, nightMask, null, Shader.TileMode.CLAMP));
        paint.setXfermode(KEEP_MASKED);
        canvas.drawRect(left, top, left + width, bottom, paint);
        paint.setXfermode(null);
        paint.setShader(null);
    }

    private static int faded(int color, float opacity) {
        return Math.round(255 * opacity) << 24 | color & 0xffffff;
    }

    private void drawCurve(Canvas canvas, float from, float to, float top, float horizon, float bottom,
                           int above, int below, int alpha) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * getResources().getDisplayMetrics().density);
        for (boolean up : new boolean[]{true, false}) {
            canvas.save();
            canvas.clipRect(from, up ? top : horizon, to, up ? horizon : bottom);
            paint.setColor(up ? above : below);
            paint.setAlpha(alpha);
            canvas.drawPath(curve, paint);
            canvas.restore();
        }
    }

    /** The Sun or the Moon where it is now, greyed while it is under the horizon. */
    private void drawBody(Canvas canvas, float x, float y, float density) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(density, density);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(R.color.sky_card));
        canvas.drawCircle(0, 0, BODY_RADIUS + 2, paint);
        if (nowElevation > 0) {
            bodies.drawPlain(canvas, moon ? "Moon" : "Sun", BODY_RADIUS);
        } else {
            paint.setColor(getContext().getColor(R.color.sky_path_below));
            canvas.drawCircle(0, 0, BODY_RADIUS - 1, paint);
        }
        canvas.restore();
    }

    /** Marks civil twilight below the horizon, where the Sun is then, fading downwards. */
    private void drawTwilightBands(Canvas canvas, float left, float width, float horizon, float bottom) {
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
            if (to > from) path.addRect(left + sampleWidth * (i + from), horizon,
                    left + sampleWidth * (i + to), bottom, Path.Direction.CW);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff000000);
        int color = getContext().getColor(R.color.sky_path_twilight);
        paint.setShader(new LinearGradient(0, horizon, 0, horizon + (bottom - horizon) * .6f,
                color, faded(color, 0), Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
    }

    /** Returns the space the label takes. */
    private RectF drawExtremumTime(Canvas canvas, String label, float guideX, float pointY, boolean abovePoint,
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
        RectF box = new RectF(x - density, baseline + metrics.ascent, x + textWidth + density, baseline + metrics.descent);
        drawTime(canvas, label, box, density, color);
        return box;
    }

    private void drawTime(Canvas canvas, String label, RectF box, float density, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(R.color.sky_card));
        canvas.drawRoundRect(box, 2 * density, 2 * density, paint);
        paint.setColor(getContext().getColor(color));
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(label, box.left + density, box.bottom - paint.getFontMetrics().descent, paint);
    }

    /**
     * A dot where the body crosses the horizon and the time beside it, where the curve is not: above the horizon
     * on the side where the body is down, or below it on the other side.
     */
    private void drawHorizonTime(Canvas canvas, String label, float x, boolean rising, float left, float right,
                                 float horizon, float density) {
        Paint.FontMetrics metrics = paint.getFontMetrics();
        float height = metrics.descent - metrics.ascent;
        float width = paint.measureText(label) + 2 * density;
        RectF chosen = null;
        // Next to the crossing, or right beside the body when it is there now.
        for (boolean besideBody : new boolean[]{false, true}) {
            for (boolean above : new boolean[]{true, false}) {
                boolean before = above == rising;
                float gap = !besideBody ? 3 * density : before ? x - bodySpace.left : bodySpace.right - x;
                float from = before ? x - gap - width : x + gap;
                float top = above ? horizon - 2 * density - height : horizon + 2 * density;
                RectF box = new RectF(from, top, from + width, top + height);
                if (box.left < left || box.right > right) continue;
                boolean free = true;
                for (RectF other : taken) free &= !RectF.intersects(other, box);
                if (free) {
                    chosen = box;
                    break;
                }
            }
            if (chosen != null) break;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(R.color.sky_text));
        canvas.drawCircle(x, horizon, 2 * density, paint);
        // The card has the time too, so where there is no room the dot is enough.
        if (chosen == null) return;
        drawTime(canvas, label, chosen, density, R.color.sky_text);
        taken.add(chosen);
    }

    private void drawExtremumGuide(Canvas canvas, float x, float from, float to, int color) {
        extremumGuide.setColor(getContext().getColor(color));
        extremumGuide.setAlpha(175);
        path.reset();
        path.moveTo(x, from);
        path.lineTo(x, to);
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
        paint.setTextAlign(Paint.Align.RIGHT);
        int step = (bottom - top) / 6 >= textHeight ? 30 : 90;
        for (int degrees = -90; degrees <= 90; degrees += step) {
            float y = bottom - (degrees + 90) * (bottom - top) / 180;
            paint.setColor(getContext().getColor(R.color.sky_grid));
            paint.setAlpha(150);
            canvas.drawLine(left, y, left + width, y, paint);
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
