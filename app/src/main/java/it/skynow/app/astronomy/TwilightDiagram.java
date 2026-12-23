package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.view.View;
import it.skynow.app.R;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.Locale;

/** Day, the three twilights and night: how deep the Sun goes this evening, or through the hours of every day of the year. */
public final class TwilightDiagram extends View {
    private static final int[] COLORS = {R.color.twilight_day, R.color.twilight_civil, R.color.twilight_nautical,
            R.color.twilight_astronomical, R.color.twilight_night};
    private static final float MAX_WIDTH = 420, BAND = 37;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DiagramBodies drawings;
    private final float density;
    private final boolean year;
    private final double latitude, longitude;
    private final ZonedDateTime now;
    private final Locale locale;
    private final String[] names, remarks, times;
    /** For each step of the year, the hours at which the light changes, with what follows each. */
    private float[][] columns;

    /**
     * @param names   day, the three twilights and night
     * @param remarks what each is like; unused for the year
     * @param times   this morning's and this evening's at each of {@link Twilights#LIMITS}; unused for the year
     */
    public TwilightDiagram(Context context, boolean year, double latitude, double longitude, ZonedDateTime now, Locale locale,
                           String[] names, String[] remarks, String[] times) {
        super(context);
        this.year = year;
        this.latitude = latitude;
        this.longitude = longitude;
        this.now = now;
        this.locale = locale;
        this.names = names;
        this.remarks = remarks;
        this.times = times;
        drawings = new DiagramBodies(context);
        density = getResources().getDisplayMetrics().density;
        if (year) columns = columns();
    }

    /** Height that suits the drawing, in dp. */
    public int height() {
        return year ? 256 : (int) (5 * BAND);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int saved = canvas.save();
        canvas.scale(density, density);
        float width = getWidth() / density;
        if (year) {
            float drawn = Math.min(width, MAX_WIDTH);
            canvas.translate((width - drawn) / 2, 0);
            drawYear(canvas, drawn);
        } else drawEvening(canvas, width);
        canvas.restoreToCount(saved);
    }

    private void drawEvening(Canvas canvas, float width) {
        for (int i = 0; i < 5; i++) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(getContext().getColor(COLORS[i]));
            canvas.drawRect(0, i * BAND, width, (i + 1) * BAND + 1, paint);
        }
        // The Sun goes down across the bands, one every six degrees; the horizon is where the first one starts.
        float left = 26, right = 84;
        stroke(1.6f, 0xfff2a93b);
        paint.setPathEffect(new DashPathEffect(new float[]{4, 3}, 0));
        canvas.drawLine(left - 8, 4, right + 8, 5 * BAND - 4, paint);
        paint.setPathEffect(null);
        stroke(2, getContext().getColor(R.color.twilight_ink));
        canvas.drawLine(0, BAND, width, BAND, paint);
        for (int i = 0; i < 5; i++) {
            float y = (i + .5f) * BAND, x = left + (right - left) * i / 4;
            if (i == 0) drawings.draw(canvas, "Sun", x, y, 9);
            else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xfff2a93b);
                paint.setAlpha(230 - i * 30);
                canvas.drawCircle(x, y, 6, paint);
            }
            boolean light = i < 2;
            int ink = getContext().getColor(light ? R.color.twilight_ink : R.color.twilight_ink_inverse);
            text(canvas, names[i], 106, y - 2, Paint.Align.LEFT, 13, ink, true);
            text(canvas, remarks[i], 106, y + 12, Paint.Align.LEFT, 11, ink, false);
        }
        for (int i = 0; i < 4; i++) {
            float y = (i + 1) * BAND;
            String label = times[i];
            paint.setTextSize(11);
            paint.setFakeBoldText(true);
            float half = paint.measureText(label) / 2 + 7;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(getContext().getColor(R.color.sky_card));
            canvas.drawRoundRect(width - 12 - 2 * half, y - 9, width - 12, y + 9, 9, 9, paint);
            text(canvas, label, width - 12 - half, y + 4, Paint.Align.CENTER, 11, getContext().getColor(R.color.sky_text), true);
        }
    }

    private float[][] columns() {
        ZoneId zone = now.getZone();
        LocalDate first = now.toLocalDate().withDayOfYear(1);
        int days = first.lengthOfYear(), step = 2;
        float[][] result = new float[(days + step - 1) / step][];
        for (int i = 0; i < result.length; i++) {
            LocalDate date = first.plusDays(i * (long) step);
            long start = date.atStartOfDay(zone).toEpochSecond(), end = date.plusDays(1).atStartOfDay(zone).toEpochSecond();
            java.util.ArrayList<Float> changes = new java.util.ArrayList<>();
            double before = elevation(start);
            changes.add(0f);
            changes.add((float) level(before));
            for (long at = start; at < end; at += 1200) {
                double after = elevation(at + 1200);
                boolean down = after < before;
                for (int k = 0; k < 4; k++) {
                    int limit = down ? k : 3 - k;
                    double edge = Twilights.LIMITS[limit];
                    if (before >= edge == after >= edge) continue;
                    long crossing = at + Math.round(1200 * (edge - before) / (after - before));
                    ZonedDateTime local = Instant.ofEpochSecond(crossing).atZone(zone);
                    if (!local.toLocalDate().equals(date)) continue;
                    changes.add(local.toLocalTime().toSecondOfDay() / 3600f);
                    changes.add((float) (down ? limit + 1 : limit));
                }
                before = after;
            }
            result[i] = new float[changes.size()];
            for (int k = 0; k < result[i].length; k++) result[i][k] = changes.get(k);
        }
        return result;
    }

    private double elevation(long second) {
        return Twilights.elevation(second, latitude, longitude);
    }

    private static int level(double elevation) {
        int level = 0;
        while (level < 4 && elevation < Twilights.LIMITS[level]) level++;
        return level;
    }

    private void drawYear(Canvas canvas, float width) {
        float left = 38, right = width - 12, top = 12, bottom = 196, hour = (bottom - top) / 24;
        float step = (right - left) / columns.length;
        paint.setStyle(Paint.Style.FILL);
        paint.setAntiAlias(false);
        for (int i = 0; i < columns.length; i++) {
            float[] changes = columns[i];
            for (int k = 0; k < changes.length; k += 2) {
                float end = k + 2 < changes.length ? changes[k + 2] : 24;
                paint.setColor(getContext().getColor(COLORS[(int) changes[k + 1]]));
                canvas.drawRect(left + i * step, bottom - end * hour, left + (i + 1) * step + .3f, bottom - changes[k] * hour, paint);
            }
        }
        paint.setAntiAlias(true);
        int muted = getContext().getColor(R.color.sky_muted);
        for (int h = 0; h <= 24; h += 6) {
            float y = bottom - h * hour;
            stroke(.6f, 0x40ffffff);
            if (h % 24 != 0) canvas.drawLine(left, y, right, y, paint);
            text(canvas, String.format(Locale.ROOT, "%02d:00", h), left - 5, y + 4, Paint.Align.RIGHT, 10, muted, false);
        }
        int days = now.toLocalDate().lengthOfYear();
        for (int month = 1; month <= 12; month++) {
            LocalDate date = LocalDate.of(now.getYear(), month, 1);
            float x = left + (right - left) * (date.getDayOfYear() - 1) / days;
            stroke(.6f, 0x30ffffff);
            if (month > 1) canvas.drawLine(x, top, x, bottom, paint);
            String name = date.getMonth().getDisplayName(TextStyle.NARROW_STANDALONE, locale);
            text(canvas, name, x + (right - left) / 24, bottom + 14, Paint.Align.CENTER, 10, muted, false);
        }

        float x = left + (right - left) * (now.getDayOfYear() - .5f) / days;
        stroke(1.6f, 0xffe0474c);
        canvas.drawLine(x, top, x, bottom, paint);
        float y = bottom - now.toLocalTime().toSecondOfDay() / 3600f * hour;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffffffff);
        canvas.drawCircle(x, y, 5.5f, paint);
        paint.setColor(0xffe0474c);
        canvas.drawCircle(x, y, 4, paint);

        // Legend, in two rows.
        float[] at = {left - 26, left + (right - left) * .37f, left + (right - left) * .69f};
        for (int i = 0; i < 5; i++) {
            float legendX = at[i % 3], legendY = bottom + 32 + i / 3 * 16;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(getContext().getColor(COLORS[i]));
            canvas.drawRoundRect(legendX, legendY - 9, legendX + 11, legendY + 1, 3, 3, paint);
            text(canvas, names[i], legendX + 16, legendY, Paint.Align.LEFT, 11, muted, false);
        }
    }

    private void stroke(float weight, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(weight);
        paint.setColor(color);
    }

    private void text(Canvas canvas, String text, float x, float y, Paint.Align align, float size, int color, boolean bold) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTextAlign(align);
        paint.setFakeBoldText(bold);
        canvas.drawText(text, x, y, paint);
        paint.setFakeBoldText(false);
    }
}
