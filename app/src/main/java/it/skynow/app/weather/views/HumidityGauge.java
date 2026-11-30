package it.skynow.app.weather.views;

import it.skynow.app.R;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

public final class HumidityGauge extends View {
    private final Paint paint = it.skynow.app.ui.SkyFonts.paint(getContext());
    private final Path clip = new Path();
    private final RectF track = new RectF();
    private final double humidity;

    public HumidityGauge(Context context, double humidity) {
        super(context);
        this.humidity = humidity;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float center = getWidth() / 2f;
        float radius = 9 * density;
        track.set(center - radius, 15 * density, center + radius, getHeight() - 15 * density);
        paint.setColor(getContext().getColor(R.color.sky_humidity_track));
        canvas.drawRoundRect(track, radius, radius, paint);
        if (Double.isFinite(humidity)) {
            float level = track.bottom - track.height() * (float) Math.max(0, Math.min(100, humidity)) / 100;
            clip.reset();
            clip.addRoundRect(track, radius, radius, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            paint.setColor(0xffcf8129);
            canvas.drawRect(track.left, level, track.right, track.bottom, paint);
            canvas.restore();
            paint.setColor(getContext().getColor(R.color.sky_humidity_marker));
            canvas.drawLine(track.left - 5 * density, level, track.left + 3 * density, level, paint);
        }
        paint.setColor(getContext().getColor(R.color.sky_gauge_label));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(11.5f * density);
        canvas.drawText("100", center, 12 * density, paint);
        canvas.drawText("0", center, getHeight() - 2 * density, paint);
    }
}
