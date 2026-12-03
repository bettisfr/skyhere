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
    private static final float CALM_SIZE = 0.62f * 46 / 58;
    private static final float HURRICANE_SIZE = 1.55f;
    // Swatches from the "Modern scale" table at https://en.wikipedia.org/wiki/Beaufort_scale.
    private static final int[] BEAUFORT_COLORS = {
            0xffFFFFFF, 0xffAEF1F9, 0xff96F7DC, 0xff96F7B4, 0xff6FF46F, 0xff73ED12, 0xffA4ED12,
            0xffDAED12, 0xffEDC212, 0xffED8F12, 0xffED6312, 0xffED2912, 0xffD5102D
    };
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path pointer = new Path();
    private final double degrees;
    private final int force;

    public WindIndicator(Context context, double degrees) {
        this(context, degrees, Double.NaN);
    }

    public WindIndicator(Context context, double degrees, double speedKmh) {
        super(context);
        this.degrees = degrees;
        force = Double.isFinite(speedKmh) ? beaufortForce(speedKmh) : -1;
        pointer.moveTo(0, -0.69f);
        pointer.lineTo(0.40f, 0.40f);
        pointer.lineTo(0, 0.22f);
        pointer.lineTo(-0.40f, 0.40f);
        pointer.close();
        setContentDescription(Double.isFinite(degrees) ? context.getString(R.string.wind_from_degrees, Math.round(degrees))
                : context.getString(R.string.wind_direction_unavailable));
    }

    public static int beaufortForce(double speedKmh) {
        double knots = speedKmh / 1.852;
        int force = 0;
        while (force + 1 < BEAUFORT_MIN_KNOTS.length && knots >= BEAUFORT_MIN_KNOTS[force + 1]) {
            force++;
        }
        return force;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = force < 0 ? 1f : CALM_SIZE
                + (HURRICANE_SIZE - CALM_SIZE) * force / (BEAUFORT_MIN_KNOTS.length - 1);
        float radius = Math.min(getWidth(), getHeight()) * 0.46f * size;
        if (radius <= 0) return;
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        canvas.scale(radius, radius);
        if (Double.isFinite(degrees)) {
            canvas.rotate((float) (degrees + 180));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(force < 0 ? getContext().getColor(R.color.sky_accent) : BEAUFORT_COLORS[force]);
            canvas.drawPath(pointer, paint);
            if (force >= 0 && force <= 3) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(getResources().getDisplayMetrics().density / radius);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setColor(getContext().getColor(R.color.sky_gauge_label));
                canvas.drawPath(pointer, paint);
            }
        }
        canvas.restore();
    }
}
