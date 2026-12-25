package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.widget.SeekBar;
import it.skynow.app.R;

/** The slider of the eclipse simulation, in seconds from its start, with a dot at each moment. */
public final class EclipseTimeline extends SeekBar {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private EclipseSimulation simulation;

    public EclipseTimeline(Context context, AttributeSet attributes) {
        super(context, attributes);
        paint.setColor(context.getColor(R.color.sky_accent));
    }

    public void setSimulation(EclipseSimulation simulation) {
        this.simulation = simulation;
        setMax((int) (simulation.end - simulation.start));
        setKeyProgressIncrement(60);
    }

    @Override protected synchronized void onDraw(Canvas canvas) {
        if (simulation != null) {
            float width = getWidth() - getPaddingLeft() - getPaddingRight();
            float radius = 3 * getResources().getDisplayMetrics().density;
            for (EclipseSimulation.Moment moment : simulation.moments) {
                float along = (moment.time() - simulation.start) / (float) Math.max(1, getMax());
                if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) along = 1 - along;
                canvas.drawCircle(getPaddingLeft() + width * along, getHeight() / 2f, radius, paint);
            }
        }
        super.onDraw(canvas);
    }
}
