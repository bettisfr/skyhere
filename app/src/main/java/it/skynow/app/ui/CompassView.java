package it.skynow.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import it.skynow.app.R;

/**
 * A compass dial that turns with the phone, so north on the dial points to north. The Sun and the Moon are
 * drawn at their azimuths: filled above the horizon, hollow below it.
 */
public final class CompassView extends View {
    private final Paint dial = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ticks = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint letters = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path pointer = new Path();
    private final int ink;
    private final int muted;
    private final int accent;
    private final int north;
    private final int sun;
    private final int moon;
    private String[] cardinals = {"N", "E", "S", "W"};
    private double heading = Double.NaN;
    private double sunAzimuth = Double.NaN;
    private boolean sunUp;
    private double moonAzimuth = Double.NaN;
    private boolean moonUp;
    // The bubble level: how far the right edge and the top edge of the phone are raised, in degrees.
    private double tiltRight = Double.NaN;
    private double tiltUp = Double.NaN;
    private static final double LEVEL_RANGE = 30;
    private final int level;

    public CompassView(Context context, AttributeSet attributes) {
        super(context, attributes);
        ink = context.getColor(R.color.sky_text);
        muted = context.getColor(R.color.sky_muted);
        accent = context.getColor(R.color.sky_accent);
        north = 0xffd84b53;
        sun = 0xfff2b01e;
        moon = 0xff9aa6bd;
        level = 0xff3fa66a;
        dial.setStyle(Paint.Style.STROKE);
        ticks.setStrokeCap(Paint.Cap.ROUND);
        letters.setTextAlign(Paint.Align.CENTER);
        letters.setTypeface(Typeface.create(context.getResources().getFont(R.font.roboto_medium), Typeface.NORMAL));
    }

    /** North, east, south and west in the app's language. */
    public void setCardinals(String[] names) {
        cardinals = names;
        invalidate();
    }

    /** The phone's true heading in degrees, or NaN while unknown. */
    public void setHeading(double degrees) {
        if (Double.isNaN(degrees) && Double.isNaN(heading)) return;
        if (!Double.isNaN(degrees) && !Double.isNaN(heading) && Math.abs(degrees - heading) < 0.3) return;
        heading = degrees;
        invalidate();
    }

    /** The phone's tilt for the bubble level: right edge and top edge raised, in degrees; NaN hides it. */
    public void setLevel(double right, double up) {
        if (!Double.isNaN(tiltRight) && Math.abs(right - tiltRight) < 0.3 && Math.abs(up - tiltUp) < 0.3) return;
        tiltRight = right;
        tiltUp = up;
        invalidate();
    }

    public void setBodies(double sunAzimuth, boolean sunUp, double moonAzimuth, boolean moonUp) {
        this.sunAzimuth = sunAzimuth;
        this.sunUp = sunUp;
        this.moonAzimuth = moonAzimuth;
        this.moonUp = moonUp;
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int size = Math.min(width, Math.round(280 * getResources().getDisplayMetrics().density));
        setMeasuredDimension(width, size);
    }

    @Override protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float centerX = getWidth() / 2f;
        float centerY = getHeight() / 2f;
        float radius = Math.min(centerX, centerY) - 14 * density;
        float rotation = Double.isNaN(heading) ? 0 : (float) -heading;

        dial.setColor(muted);
        dial.setStrokeWidth(1.5f * density);
        canvas.drawCircle(centerX, centerY, radius, dial);

        canvas.save();
        canvas.rotate(rotation, centerX, centerY);
        for (int degrees = 0; degrees < 360; degrees += 5) {
            boolean major = degrees % 30 == 0;
            boolean cardinal = degrees % 90 == 0;
            float length = (cardinal ? 14 : major ? 10 : 5) * density;
            ticks.setColor(degrees == 0 ? north : major ? ink : muted);
            ticks.setStrokeWidth((major ? 2 : 1) * density);
            canvas.save();
            canvas.rotate(degrees, centerX, centerY);
            canvas.drawLine(centerX, centerY - radius, centerX, centerY - radius + length, ticks);
            canvas.restore();
        }
        letters.setTextSize(20 * density);
        float letterRadius = radius - 32 * density;
        for (int i = 0; i < 4; i++) {
            double angle = Math.toRadians(i * 90);
            float x = centerX + (float) (letterRadius * Math.sin(angle));
            float y = centerY - (float) (letterRadius * Math.cos(angle));
            letters.setColor(i == 0 ? north : ink);
            canvas.save();
            // Letters stay upright while the dial turns.
            canvas.rotate(-rotation, x, y);
            canvas.drawText(cardinals[i], x, y - (letters.descent() + letters.ascent()) / 2, letters);
            canvas.restore();
        }
        drawBody(canvas, centerX, centerY, radius, moonAzimuth, moonUp, moon, density);
        drawBody(canvas, centerX, centerY, radius, sunAzimuth, sunUp, sun, density);
        canvas.restore();

        // The direction the top of the phone points to.
        pointer.reset();
        pointer.moveTo(centerX, centerY - radius + 3 * density);
        pointer.lineTo(centerX - 8 * density, centerY - radius - 12 * density);
        pointer.lineTo(centerX + 8 * density, centerY - radius - 12 * density);
        pointer.close();
        marker.setStyle(Paint.Style.FILL);
        marker.setColor(accent);
        canvas.drawPath(pointer, marker);
        float reticle = reticleRadius(radius);
        ticks.setColor(accent);
        ticks.setStrokeWidth(2 * density);
        canvas.drawLine(centerX, centerY - radius * 0.55f, centerX, centerY - reticle, ticks);
        drawLevel(canvas, centerX, centerY, reticle, density);
    }

    private static float reticleRadius(float radius) {
        return radius * 0.26f;
    }

    /**
     * A sight in the middle of the dial with a bubble that floats to the raised side, like a spirit level:
     * centred when the phone lies flat, on the edge from 30° of tilt.
     */
    private void drawLevel(Canvas canvas, float centerX, float centerY, float reticle, float density) {
        dial.setColor(muted);
        dial.setStrokeWidth(1 * density);
        canvas.drawCircle(centerX, centerY, reticle, dial);
        canvas.drawCircle(centerX, centerY, reticle / 3, dial);
        canvas.drawLine(centerX - reticle, centerY, centerX + reticle, centerY, dial);
        canvas.drawLine(centerX, centerY - reticle, centerX, centerY + reticle, dial);
        if (Double.isNaN(tiltRight) || Double.isNaN(tiltUp)) return;
        float bubble = 9 * density;
        float reach = reticle - bubble;
        float x = (float) (tiltRight / LEVEL_RANGE) * reach;
        float y = (float) (-tiltUp / LEVEL_RANGE) * reach;
        float length = (float) Math.hypot(x, y);
        if (length > reach) {
            x *= reach / length;
            y *= reach / length;
        }
        boolean flat = Math.hypot(tiltRight, tiltUp) < 2;
        marker.setStyle(Paint.Style.FILL);
        marker.setColor(flat ? level : accent);
        marker.setAlpha(170);
        canvas.drawCircle(centerX + x, centerY + y, bubble, marker);
        marker.setAlpha(255);
        marker.setStyle(Paint.Style.STROKE);
        marker.setStrokeWidth(1.5f * density);
        canvas.drawCircle(centerX + x, centerY + y, bubble, marker);
    }

    private void drawBody(Canvas canvas, float centerX, float centerY, float radius, double azimuth, boolean up,
            int color, float density) {
        if (Double.isNaN(azimuth)) return;
        double angle = Math.toRadians(azimuth);
        float distance = radius - 56 * density;
        float x = centerX + (float) (distance * Math.sin(angle));
        float y = centerY - (float) (distance * Math.cos(angle));
        marker.setColor(color);
        marker.setStyle(up ? Paint.Style.FILL : Paint.Style.STROKE);
        marker.setStrokeWidth(2 * density);
        canvas.drawCircle(x, y, 9 * density, marker);
        ticks.setColor(color);
        ticks.setStrokeWidth(1.5f * density);
        ticks.setAlpha(up ? 200 : 90);
        float inner = reticleRadius(radius) + 4 * density;
        canvas.drawLine(centerX + (float) (inner * Math.sin(angle)), centerY - (float) (inner * Math.cos(angle)),
                x - (float) (9 * density * Math.sin(angle)), y + (float) (9 * density * Math.cos(angle)), ticks);
        ticks.setAlpha(255);
    }
}
