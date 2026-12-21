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
    private final int level;

    public CompassView(Context context, AttributeSet attributes) {
        super(context, attributes);
        ink = context.getColor(R.color.sky_text);
        muted = context.getColor(R.color.sky_muted);
        accent = context.getColor(R.color.sky_accent);
        north = 0xffd84b53;
        sun = 0xfff2b01e;
        moon = 0xff9aa6bd;
        level = context.getColor(R.color.signal_blue);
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
        int size = Math.min(width, Math.round(312 * getResources().getDisplayMetrics().density));
        setMeasuredDimension(width, size);
    }

    @Override protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float centerX = getWidth() / 2f;
        float centerY = getHeight() / 2f;
        float radius = Math.min(centerX, centerY) - 30 * density;
        float rotation = Double.isNaN(heading) ? 0 : (float) -heading;
        drawElevationGrid(canvas, centerX, centerY, radius, density);

        dial.setColor(muted);
        dial.setStrokeWidth(1.5f * density);
        canvas.drawCircle(centerX, centerY, radius, dial);

        canvas.save();
        canvas.rotate(rotation, centerX, centerY);
        dial.setAlpha(115);
        dial.setStrokeWidth(density);
        canvas.drawLine(centerX - radius, centerY, centerX + radius, centerY, dial);
        canvas.drawLine(centerX, centerY - radius, centerX, centerY + radius, dial);
        dial.setAlpha(255);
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
        letters.setTextSize(12 * density);
        letters.setColor(muted);
        float azimuthLabelRadius = radius + 13 * density;
        for (int degrees = 30; degrees < 360; degrees += 30) {
            if (degrees % 90 == 0) continue; // The cardinal letters mark these four ticks.
            double angle = Math.toRadians(degrees);
            float x = centerX + (float) (azimuthLabelRadius * Math.sin(angle));
            float y = centerY - (float) (azimuthLabelRadius * Math.cos(angle));
            canvas.save();
            canvas.rotate(-rotation, x, y);
            canvas.drawText(degrees + "°", x, y - (letters.descent() + letters.ascent()) / 2, letters);
            canvas.restore();
        }
        letters.setTextSize(20 * density);
        float letterRadius = radius + 16 * density;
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
        pointer.moveTo(centerX, centerY - radius + density);
        pointer.lineTo(centerX - 8 * density, centerY - radius + 13 * density);
        pointer.lineTo(centerX + 8 * density, centerY - radius + 13 * density);
        pointer.close();
        marker.setStyle(Paint.Style.FILL);
        marker.setColor(accent);
        canvas.drawPath(pointer, marker);
        drawLevel(canvas, centerX, centerY, radius, density);
    }

    /** The concentric inclination scale is fixed to the phone while the compass dial turns. */
    private void drawElevationGrid(Canvas canvas, float centerX, float centerY, float radius, float density) {
        letters.setTextSize(10 * density);
        letters.setColor(muted);
        dial.setColor(muted);
        for (int angle = 15; angle <= 90; angle += 15) {
            float ring = radius * angle / 90f;
            if (angle < 90) {
                dial.setAlpha(angle % 30 == 0 ? 115 : 55);
                dial.setStrokeWidth(density);
                canvas.drawCircle(centerX, centerY, ring, dial);
            }
            if (angle % 30 == 0) {
                // Keep the labels away from the cardinal letters and the compass ticks.
                float labelRadius = ring - 8 * density;
                float diagonal = (float) (labelRadius / Math.sqrt(2));
                canvas.drawText(angle + "°", centerX + diagonal,
                        centerY - diagonal - (letters.descent() + letters.ascent()) / 2, letters);
            }
        }
        dial.setAlpha(255);
    }

    /** The bubble follows the projected upward direction and reaches the dial at a 90° inclination. */
    private void drawLevel(Canvas canvas, float centerX, float centerY, float reach, float density) {
        if (Double.isNaN(tiltRight) || Double.isNaN(tiltUp)) return;
        double right = Math.sin(Math.toRadians(tiltRight));
        double up = Math.sin(Math.toRadians(tiltUp));
        double projection = Math.hypot(right, up);
        double inclination = Math.toDegrees(Math.asin(Math.min(1, projection)));
        float displacement = (float) (reach * inclination / 90);
        float x = projection == 0 ? 0 : (float) (displacement * right / projection);
        float y = projection == 0 ? 0 : (float) (-displacement * up / projection);
        SkyReticle.draw(canvas, marker, centerX + x, centerY + y, density,
                getContext().getColor(R.color.sky_card), level);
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
    }
}
