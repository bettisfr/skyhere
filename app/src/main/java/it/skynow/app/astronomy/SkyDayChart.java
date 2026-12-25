package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import it.skynow.app.R;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A day from midnight to midnight, light by day and dark at night, with a row each for the clouds, the Sun, the Moon, the planets and the ISS. */
public final class SkyDayChart extends View {
    private static final float ROW = 23, NAMES = 84, AXIS = 18;
    /** Between the times below the chart. */
    private static final int HOURS = 6;
    private static final int[] SKY = {R.color.day_chart_light, R.color.twilight_civil, R.color.twilight_nautical,
            R.color.twilight_astronomical, R.color.twilight_night};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DiagramBodies drawings;
    private final float density;
    private final int daylightClouds;
    private final SkyDay day;
    private final double[] clouds;
    private final ZoneId zone;
    private final DateTimeFormatter clock;
    private final List<Planets.Body> planets = new ArrayList<>();
    private List<IssPasses.Pass> passes = List.of();
    private long now;

    /** @param clouds percent at even steps from the start to the end of the day; null without a forecast */
    public SkyDayChart(Context context, SkyDay day, double[] clouds, ZoneId zone, DateTimeFormatter clock) {
        super(context);
        this.day = day;
        this.clouds = clouds;
        this.zone = zone;
        this.clock = clock;
        for (Planets.Body body : day.planets.keySet()) if (nakedEye(body)) planets.add(body);
        drawings = new DiagramBodies(context);
        daylightClouds = context.getColor(R.color.day_chart_clouds) & 0xffffff;
        density = getResources().getDisplayMetrics().density;
    }

    public static boolean nakedEye(Planets.Body body) {
        return body != Planets.Body.URANUS && body != Planets.Body.NEPTUNE;
    }

    public void setPasses(List<IssPasses.Pass> passes) {
        this.passes = passes;
        requestLayout();
        invalidate();
    }

    public void setNow(Instant now) {
        this.now = now.getEpochSecond();
        invalidate();
    }

    private int rows() {
        return (clouds == null ? 0 : 1) + 2 + planets.size() + (passes.isEmpty() ? 0 : 1);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Math.round((rows() * ROW + AXIS) * density));
    }

    private float x(long second, float width) {
        double part = (second - day.span.start()) / (double) (day.span.end() - day.span.start());
        return NAMES + (width - NAMES) * (float) Math.max(0, Math.min(1, part));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int saved = canvas.save();
        canvas.scale(density, density);
        float width = getWidth() / density, bottom = rows() * ROW;
        drawSky(canvas, width, bottom);

        float y = ROW / 2;
        if (clouds != null) {
            cloud(canvas, 9, y);
            name(canvas, getContext().getString(R.string.tonight_clouds), y);
            drawClouds(canvas, width, y);
            y += ROW;
        }
        y = row(canvas, "Sun", day.sun, 0xfff2b54a, width, y);
        y = row(canvas, "Moon", day.moon, 0xfff6e7b8, width, y);
        for (Map.Entry<Planets.Body, List<Tonight.Span>> planet : day.planets.entrySet()) {
            if (!planets.contains(planet.getKey())) continue;
            String body = planet.getKey().name().charAt(0) + planet.getKey().name().substring(1).toLowerCase(java.util.Locale.ROOT);
            y = row(canvas, body, planet.getValue(), color(planet.getKey()), width, y);
        }
        if (!passes.isEmpty()) {
            drawings.draw(canvas, DiagramBodies.ISS, 9, y, 8);
            name(canvas, DiagramBodies.ISS, y);
            for (IssPasses.Pass pass : passes) {
                float at = x(pass.peak.time, width);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xffffffff);
                canvas.drawCircle(at, y, 4.5f, paint);
                paint.setColor(0xff3f7de0);
                canvas.drawCircle(at, y, 3, paint);
            }
        }
        if (now > day.span.start() && now < day.span.end()) {
            float at = x(now, width);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f);
            paint.setColor(0xffe0474c);
            canvas.drawLine(at, 0, at, bottom, paint);
        }
        canvas.restoreToCount(saved);
    }

    private void drawSky(Canvas canvas, float width, float bottom) {
        int saved = canvas.save();
        Path frame = new Path();
        frame.addRoundRect(NAMES, 0, width, bottom, 8, 8, Path.Direction.CW);
        canvas.clipPath(frame);
        paint.setStyle(Paint.Style.FILL);
        float step = 1.5f;
        for (float x = NAMES; x < width; x += step) {
            long at = day.span.start() + (long) ((x - NAMES) / (width - NAMES) * (day.span.end() - day.span.start()));
            int level = TwilightDiagram.level(Twilights.elevation(at, day.latitude, day.longitude));
            paint.setColor(getContext().getColor(SKY[level]));
            canvas.drawRect(x, 0, x + step + .3f, bottom, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(.6f);
        paint.setColor(0x338fa6cc);
        for (float y = ROW; y < bottom; y += ROW) canvas.drawLine(NAMES, y, width, y, paint);
        canvas.restoreToCount(saved);

        ZonedDateTime hour = Instant.ofEpochSecond(day.span.start()).atZone(zone)
                .truncatedTo(java.time.temporal.ChronoUnit.HOURS).plusHours(1);
        for (; hour.toEpochSecond() < day.span.end(); hour = hour.plusHours(1)) {
            if (hour.getHour() % HOURS != 0) continue;
            float x = x(hour.toEpochSecond(), width);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(.6f);
            paint.setColor(0x408fa6cc);
            canvas.drawLine(x, 0, x, bottom, paint);
            if (x < NAMES + 12 || x > width - 12) continue;
            text(canvas, hour.format(clock), x, bottom + 13, Paint.Align.CENTER, 10, R.color.sky_muted);
        }
    }

    private void drawClouds(Canvas canvas, float width, float y) {
        float step = (width - NAMES) / (clouds.length - 1), half = 6;
        int saved = canvas.save();
        Path frame = new Path();
        frame.addRoundRect(NAMES + 3, y - half, width - 3, y + half, half, half, Path.Direction.CW);
        canvas.clipPath(frame);
        paint.setStyle(Paint.Style.FILL);
        paint.setAntiAlias(false);
        for (float x = NAMES; x < width; x++) {
            float at = (x - NAMES) / step;
            int i = Math.min((int) at, clouds.length - 2);
            double cover = clouds[i] + (clouds[i + 1] - clouds[i]) * (at - i);
            if (Double.isNaN(cover)) continue;
            long time = day.span.start() + (long) ((x - NAMES) / (width - NAMES) * (day.span.end() - day.span.start()));
            // White clouds would not show on the light of the day.
            boolean light = Twilights.elevation(time, day.latitude, day.longitude) >= Twilights.LIMITS[1];
            paint.setColor((light ? daylightClouds : 0xffffff) | (int) Math.round(cover * 2.35) << 24);
            canvas.drawRect(x, y - half, x + 1, y + half, paint);
        }
        paint.setAntiAlias(true);
        canvas.restoreToCount(saved);
    }

    private float row(Canvas canvas, String body, List<Tonight.Span> spans, int color, float width, float y) {
        drawings.draw(canvas, body, 9, y, body.equals("Saturn") ? 5.5f : 7);
        name(canvas, drawings.name(body), y);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        for (Tonight.Span span : spans) {
            float start = x(span.start(), width) + 1, end = x(span.end(), width) - 1;
            canvas.drawRoundRect(start, y - 4.5f, Math.max(end, start + 3), y + 4.5f, 4.5f, 4.5f, paint);
            // The pale bars need an edge on the light of the day.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(.7f);
            paint.setColor(0x59705a2a);
            canvas.drawRoundRect(start, y - 4.5f, Math.max(end, start + 3), y + 4.5f, 4.5f, 4.5f, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
        }
        return y + ROW;
    }

    private static int color(Planets.Body body) {
        return switch (body) {
            case MERCURY -> 0xffc6ccd4;
            case VENUS -> 0xfff8dc93;
            case MARS -> 0xfff08a66;
            case JUPITER -> 0xfff0c79a;
            default -> 0xffe8c06c;
        };
    }

    private void cloud(Canvas canvas, float x, float y) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff9fb0c8);
        canvas.drawCircle(x - 3.5f, y + 1, 3.4f, paint);
        canvas.drawCircle(x + .5f, y - 1.6f, 4.4f, paint);
        canvas.drawCircle(x + 4.4f, y + 1.2f, 3.2f, paint);
        canvas.drawRect(x - 3.5f, y + 1, x + 4.4f, y + 4.4f, paint);
    }

    private void name(Canvas canvas, String text, float y) {
        text(canvas, text, 22, y + 4, Paint.Align.LEFT, 12, R.color.sky_text);
    }

    private void text(Canvas canvas, String text, float x, float y, Paint.Align align, float size, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(color));
        paint.setTextSize(size);
        paint.setTextAlign(align);
        canvas.drawText(text, x, y, paint);
    }
}
