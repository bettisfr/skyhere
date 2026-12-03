package it.skynow.app.weather.views;

import it.skynow.app.R;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

public final class WindIndicator extends View {
    // Lower bound in knots for each Beaufort force, from calm through hurricane force.
    private static final int[] BEAUFORT_MIN_KNOTS = {0, 1, 4, 7, 11, 17, 22, 28, 34, 41, 48, 56, 64};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path pointer = new Path();
    private final double degrees;
    private final float size;

    public WindIndicator(Context context, double degrees) {
        this(context, degrees, Double.NaN);
    }

    public WindIndicator(Context context, double degrees, double speedKmh) {
        super(context);
        this.degrees = degrees;
        size = Double.isFinite(speedKmh) ? beaufortSize(speedKmh) : 1f;
        pointer.moveTo(0, -0.69f);
        pointer.lineTo(0.40f, 0.40f);
        pointer.lineTo(0, 0.22f);
        pointer.lineTo(-0.40f, 0.40f);
        pointer.close();
        setContentDescription(Double.isFinite(degrees) ? context.getString(R.string.wind_from_degrees, Math.round(degrees))
                : context.getString(R.string.wind_direction_unavailable));
    }

    private static float beaufortSize(double speedKmh) {
        double knots = speedKmh / 1.852;
        int force = 0;
        while (force + 1 < BEAUFORT_MIN_KNOTS.length && knots >= BEAUFORT_MIN_KNOTS[force + 1]) {
            force++;
        }
        return 0.62f + force * 0.06f;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float radius = Math.min(getWidth(), getHeight()) * 0.46f * size;
        if (radius <= 0) return;
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        canvas.scale(radius, radius);
        if (Double.isFinite(degrees)) {
            canvas.rotate((float) (degrees + 180));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(getContext().getColor(R.color.sky_accent));
            canvas.drawPath(pointer, paint);
        }
        canvas.restore();
    }
}
