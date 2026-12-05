package it.skynow.app.weather.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import it.skynow.app.R;
import it.skynow.app.weather.AirQualityBand;

/** Horizontal European AQI scale with one segment per band. */
public final class AqiGauge extends View {
    /** The scale runs to 120 so the extreme band has the same width as the others. */
    private static final double TOP = 120;
    private final Paint paint = it.skynow.app.ui.SkyFonts.paint(getContext());
    private double index;

    public AqiGauge(Context context, double index) {
        super(context);
        this.index = index;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Moves the marker, for an index that arrives after the view is shown. */
    public void setIndex(double index) {
        this.index = index;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float left = 7 * density;
        float right = getWidth() - left;
        if (right <= left) return;
        float centerY = 9 * density;
        float unit = (float) ((right - left) / TOP);
        double lower = 0;
        for (AirQualityBand band : AirQualityBand.values()) {
            double upper = Math.min(band.upper, TOP);
            paint.setColor(getContext().getColor(band.colorRes));
            float start = left + (float) lower * unit;
            float end = left + (float) upper * unit;
            canvas.drawRoundRect(start, centerY - 3 * density, end - (upper < TOP ? density : 0),
                    centerY + 3 * density, 2 * density, 2 * density, paint);
            lower = upper;
        }
        if (Double.isFinite(index)) {
            float x = left + (float) Math.min(TOP, Math.max(0, index)) * unit;
            paint.setColor(getContext().getColor(R.color.sky_uv_marker));
            canvas.drawCircle(x, centerY, 6 * density, paint);
            paint.setColor(android.graphics.Color.WHITE);
            canvas.drawCircle(x, centerY, 3.5f * density, paint);
        }
        paint.setColor(getContext().getColor(R.color.sky_gauge_label));
        paint.setTextSize(11.5f * density);
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("0", left, 28 * density, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText("100+", right, 28 * density, paint);
    }
}
