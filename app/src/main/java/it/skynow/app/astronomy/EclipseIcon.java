package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import it.skynow.app.R;

public final class EclipseIcon extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path disk = new Path();
    private final EclipseCatalog.Event event;

    public EclipseIcon(Context context, EclipseCatalog.Event event) {
        super(context);
        this.event = event;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float centerX = getWidth() / 2f;
        float centerY = getHeight() / 2f;
        // The disk fills the icon, without a halo, like the transit icons.
        float radius = Math.min(centerX, centerY) * .9f;
        if (radius <= 0) return;
        paint.setColor(event.lunar ? getContext().getColor(R.color.lunar_eclipse_disk) : getContext().getColor(R.color.solar_event_disk));
        canvas.drawCircle(centerX, centerY, radius, paint);

        disk.reset();
        disk.addCircle(centerX, centerY, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(disk);
        paint.setColor(event.lunar ? event.penumbral ? getContext().getColor(R.color.lunar_eclipse_penumbra) : getContext().getColor(R.color.lunar_eclipse_umbra) : getContext().getColor(R.color.solar_event_shadow));
        if (Double.isFinite(event.shadowX) && Double.isFinite(event.shadowY) && Double.isFinite(event.shadowRadius)) {
            float xSign = event.lunar ? 1f : -1f;
            canvas.drawCircle(centerX + xSign * (float) event.shadowX * radius,
                    centerY - (float) event.shadowY * radius,
                    (float) event.shadowRadius * radius, paint);
        }
        canvas.restore();
    }
}
