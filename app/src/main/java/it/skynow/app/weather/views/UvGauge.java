package it.skynow.app.weather.views;

import it.skynow.app.R;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

public final class UvGauge extends View {
    private static final int[] COLOR_RES = {R.color.signal_green, R.color.signal_yellow, R.color.signal_orange,
            R.color.signal_red, R.color.signal_purple};
    private static final int[] LEVELS = {0, 3, 6, 8, 11};
    private final Paint paint = it.skynow.app.ui.SkyFonts.paint(getContext());
    private final double index;

    public UvGauge(Context context, double index) {
        super(context);
        this.index = index;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float center = getWidth() / 2f;
        float bottom = getHeight() - 16 * density;
        float unit = (bottom - 15 * density) / 12;
        for (int i = 0; i < LEVELS.length; i++) {
            int end = i + 1 < LEVELS.length ? LEVELS[i + 1] : 12;
            paint.setColor(getContext().getColor(COLOR_RES[i]));
            canvas.drawRoundRect(center - 7 * density, bottom - end * unit,
                    center + 7 * density, bottom - LEVELS[i] * unit - density,
                    2 * density, 2 * density, paint);
            if (Double.isFinite(index) && Math.max(0, index) >= LEVELS[i]
                    && (i == LEVELS.length - 1 || index < end)) {
                float y = bottom - ((LEVELS[i] + end) * unit + density) / 2;
                paint.setColor(getContext().getColor(R.color.sky_uv_marker));
                canvas.drawCircle(center - 11 * density, y, 2.2f * density, paint);
            }
        }
        paint.setColor(getContext().getColor(R.color.sky_gauge_label));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(11.5f * density);
        canvas.drawText("11+", center, 12 * density, paint);
        canvas.drawText("0", center, getHeight() - 2 * density, paint);
    }
}
