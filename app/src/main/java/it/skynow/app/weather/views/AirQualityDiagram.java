package it.skynow.app.weather.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import it.skynow.app.R;
import it.skynow.app.astronomy.Diagram;
import it.skynow.app.weather.AirQualityBand;

/** The drawings on the page of the air quality. */
public final class AirQualityDiagram extends Diagram {
    private static final float ROW = 27, TOP = 10;
    /** Widths in micrometres, and how many dp each micrometre takes. */
    private static final float HAIR = 70, COARSE = 10, FINE = 2.5f, SCALE = 1.6f;

    private final String[] names;
    private final double[] indexes;

    private AirQualityDiagram(Context context, String[] names, double[] indexes) {
        super(context, "");
        this.names = names;
        this.indexes = indexes;
    }

    /** The pollutants on the scale of the index, the worst highlighted; NaN for one without a reading. */
    public static AirQualityDiagram pollutants(Context context, String[] names, double[] indexes) {
        return new AirQualityDiagram(context, names, indexes);
    }

    /** How small the particles are beside a hair. */
    public static AirQualityDiagram particles(Context context) {
        return new AirQualityDiagram(context, null, null);
    }

    /** The place of the highest index; -1 without any. */
    public static int worst(double[] indexes) {
        int worst = -1;
        for (int i = 0; i < indexes.length; i++) {
            if (Double.isFinite(indexes[i]) && (worst < 0 || indexes[i] > indexes[worst])) worst = i;
        }
        return worst;
    }

    @Override public int height() {
        return indexes == null ? 158 : Math.round(2 * TOP + ROW * names.length + 14);
    }

    @Override protected void drawContent(Canvas canvas, float width) {
        if (indexes == null) drawParticles(canvas, width);
        else drawPollutants(canvas, width);
    }

    private void drawPollutants(Canvas canvas, float width) {
        AirQualityBand[] bands = AirQualityBand.values();
        float from = 66, step = (width - 54 - from) / bands.length;
        int worst = worst(indexes);
        for (int i = 0; i < names.length; i++) {
            float y = TOP + ROW * (i + .5f);
            if (i == worst) {
                fill(color(R.color.sky_selected));
                canvas.drawRoundRect(8, y - 12.5f, width - 8, y + 12.5f, 8, 8, paint);
            }
            text(canvas, names[i], 18, y + 4.5f, Paint.Align.LEFT, 13, R.color.sky_text, i == worst);
            for (int band = 0; band < bands.length; band++) {
                fill(color(bands[band].colorRes));
                canvas.drawRoundRect(from + band * step + 1, y - 3.5f, from + (band + 1) * step - 1, y + 3.5f, 2.5f, 2.5f, paint);
            }
            boolean known = Double.isFinite(indexes[i]);
            if (known) dot(canvas, from + step * (float) Math.min(bands.length - .5, indexes[i] / 20), y, i == worst ? 5.5f : 4);
            text(canvas, known ? String.valueOf(Math.round(indexes[i])) : "—", width - 18, y + 4.5f, Paint.Align.RIGHT, 13, R.color.sky_text, i == worst);
        }
        for (int i = 0; i < bands.length; i++) {
            text(canvas, String.valueOf(i * 20), from + i * step, TOP + ROW * names.length + 14, Paint.Align.CENTER, 10, R.color.sky_muted, false);
        }
    }

    private void drawParticles(Canvas canvas, float width) {
        float y = 70, hair = width * .25f, coarse = width * .59f, fine = width * .84f;
        fill(color(R.color.weather_wood));
        canvas.drawCircle(hair, y, HAIR / 2 * SCALE, paint);
        fill(color(R.color.weather_wall));
        canvas.drawCircle(hair, y, HAIR / 2 * SCALE - 7, paint);
        fill(color(R.color.weather_wood));
        canvas.drawCircle(hair, y, 9, paint);
        fill(color(R.color.weather_low));
        canvas.drawCircle(coarse, y, COARSE / 2 * SCALE, paint);
        canvas.drawCircle(fine, y, FINE / 2 * SCALE, paint);
        text(canvas, getContext().getString(R.string.air_hair), hair, 146, Paint.Align.CENTER, 11, R.color.sky_text, false);
        text(canvas, "PM10", coarse, y - 20, Paint.Align.CENTER, 13, R.color.sky_text, true);
        text(canvas, getContext().getString(R.string.air_pm10_size), coarse, y + 28, Paint.Align.CENTER, 11, R.color.sky_muted, false);
        text(canvas, getContext().getString(R.string.air_quality_pm25), fine, y - 20, Paint.Align.CENTER, 13, R.color.sky_text, true);
        text(canvas, getContext().getString(R.string.air_pm25_size), fine, y + 28, Paint.Align.CENTER, 11, R.color.sky_muted, false);
    }
}
