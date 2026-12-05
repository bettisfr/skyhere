package it.skynow.app.weather.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.View;
import it.skynow.app.R;

public final class FreezingLevelGauge extends View {
    private final Drawable mountain;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final double metres;

    public FreezingLevelGauge(Context context, double metres) {
        super(context);
        this.metres = metres;
        mountain = context.getDrawable(R.drawable.ic_weather_freezing_level);
        mountain.setBounds(0, 0, 32, 32);
        line.setColor(context.getColor(R.color.sky_freezing_level_line));
        line.setStrokeWidth(1.8f);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setPathEffect(new DashPathEffect(new float[]{3.5f, 2.7f}, 0));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float side = Math.min(Math.min(getWidth(), getHeight()), 30 * getResources().getDisplayMetrics().density);
        if (side <= 0) return;
        canvas.save();
        canvas.translate((getWidth() - side) / 2, (getHeight() - side) / 2);
        canvas.scale(side / 32, side / 32);
        mountain.draw(canvas);
        if (Double.isFinite(metres)) {
            // On the icon, sea level is at y=27 and the 4,000 m summit at y=11.
            float y = 27 - (float) Math.max(0, Math.min(6000, metres)) / 250;
            canvas.drawLine(1.5f, y, 30.5f, y, line);
        }
        canvas.restore();
    }
}
