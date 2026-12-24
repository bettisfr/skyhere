package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;
import it.skynow.app.R;

/** A drawing in units of dp, centered when the card is wider than it needs, with a note in the corner. */
public abstract class Diagram extends View {
    private static final float MAX_WIDTH = 400;

    protected final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final String note;

    protected Diagram(Context context, String note) {
        super(context);
        this.note = note;
        density = getResources().getDisplayMetrics().density;
    }

    /** Height that suits the drawing, in dp. */
    public abstract int height();

    protected abstract void drawContent(Canvas canvas, float width);

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int saved = canvas.save();
        canvas.scale(density, density);
        float width = getWidth() / density, drawn = Math.min(width, MAX_WIDTH);
        canvas.translate((width - drawn) / 2, 0);
        drawContent(canvas, drawn);
        text(canvas, note, drawn - 12, height() - 9, Paint.Align.RIGHT, 10, R.color.sky_muted, false);
        canvas.restoreToCount(saved);
    }

    protected int color(int id) {
        return getContext().getColor(id);
    }

    protected void fill(int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
    }

    protected void stroke(float weight, int color) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(weight);
        paint.setColor(color);
    }

    /** Fills with a gradient until the paint's shader is removed. */
    protected void gradient(float fromX, float fromY, float toX, float toY, int... colors) {
        fill(0xff000000);
        paint.setShader(new LinearGradient(fromX, fromY, toX, toY, colors, null, Shader.TileMode.CLAMP));
    }

    /** The colours of an array resource. */
    protected int[] colors(int id) {
        android.content.res.TypedArray array = getResources().obtainTypedArray(id);
        int[] colors = new int[array.length()];
        for (int i = 0; i < colors.length; i++) colors[i] = array.getColor(i, 0);
        array.recycle();
        return colors;
    }

    protected float measure(String text, float size, boolean bold) {
        paint.setTextSize(size);
        paint.setFakeBoldText(bold);
        float width = paint.measureText(text);
        paint.setFakeBoldText(false);
        return width;
    }

    protected void line(Canvas canvas, float fromX, float fromY, float toX, float toY, float weight, int color) {
        stroke(weight, color);
        canvas.drawLine(fromX, fromY, toX, toY, paint);
    }

    protected void dashed(Canvas canvas, float fromX, float fromY, float toX, float toY, float weight, int color) {
        paint.setPathEffect(new DashPathEffect(new float[]{4, 3}, 0));
        line(canvas, fromX, fromY, toX, toY, weight, color);
        paint.setPathEffect(null);
    }

    /** A line with an arrowhead at its end. */
    protected void arrow(Canvas canvas, float fromX, float fromY, float toX, float toY, float weight, int color) {
        double angle = Math.atan2(toY - fromY, toX - fromX);
        float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle), size = 5 + weight;
        line(canvas, fromX, fromY, toX - size * cos, toY - size * sin, weight, color);
        Path head = new Path();
        head.moveTo(toX, toY);
        head.lineTo(toX - size * cos + size * .55f * sin, toY - size * sin - size * .55f * cos);
        head.lineTo(toX - size * cos - size * .55f * sin, toY - size * sin + size * .55f * cos);
        head.close();
        fill(color);
        canvas.drawPath(head, paint);
    }

    /** The red dot of the user's place. */
    protected void dot(Canvas canvas, float x, float y, float radius) {
        fill(0xffffffff);
        canvas.drawCircle(x, y, radius * 1.35f, paint);
        fill(0xffe0474c);
        canvas.drawCircle(x, y, radius, paint);
    }

    protected void text(Canvas canvas, String text, float x, float y, Paint.Align align, float size, int color, boolean bold) {
        fill(color(color));
        paint.setTextSize(size);
        paint.setTextAlign(align);
        paint.setFakeBoldText(bold);
        canvas.drawText(text, x, y, paint);
        paint.setFakeBoldText(false);
    }

    /** Text with an outline of the card's colour, to be read over a drawing. */
    protected void outlined(Canvas canvas, String text, float x, float y, Paint.Align align, float size, int color, boolean bold) {
        stroke(4, color(R.color.sky_subtle));
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setTextSize(size);
        paint.setTextAlign(align);
        paint.setFakeBoldText(bold);
        canvas.drawText(text, x, y, paint);
        text(canvas, text, x, y, align, size, color, bold);
    }
}
