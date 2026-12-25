package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;
import it.skynow.app.R;

/** What a line of the night's page is about, over the colour of its path on the chart. */
public final class SkyObjectIcon extends View {
    public static final String STAR = "star", GALAXY = "galaxy", MILKY_WAY = "milky way", ISS = DiagramBodies.ISS;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DiagramBodies drawings;
    private final String object;

    public SkyObjectIcon(Context context, String object) {
        super(context);
        this.object = object;
        drawings = new DiagramBodies(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.save();
        canvas.scale(getWidth() / 34f, getHeight() / 34f);
        switch (object) {
            case STAR -> drawings.star(canvas, 17, 17, 11, getContext().getColor(R.color.solar_event_disk));
            case GALAXY -> galaxy(canvas, paint, 17, 17, 14);
            case MILKY_WAY -> {
                int color = getContext().getColor(R.color.milky_way);
                paint.setColor(0xff000000);
                paint.setShader(new LinearGradient(8, 8, 26, 26, new int[]{color & 0xffffff, color, color & 0xffffff},
                        null, Shader.TileMode.CLAMP));
                canvas.drawCircle(17, 17, 13, paint);
                paint.setShader(null);
            }
            default -> {
                drawings.draw(canvas, object, 17, 15, object.equals("Saturn") ? 8 : 11);
                paint.setColor(NightSky.color(getContext(), object));
                canvas.drawRoundRect(6, 30, 28, 33, 1.5f, 1.5f, paint);
            }
        }
        canvas.restore();
    }

    static void galaxy(Canvas canvas, Paint paint, float x, float y, float size) {
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(-35);
        canvas.scale(size, size);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x809a7fd1);
        canvas.drawOval(-1, -.42f, 1, .42f, paint);
        paint.setColor(0xffa98fdc);
        canvas.drawOval(-.72f, -.28f, .72f, .28f, paint);
        paint.setColor(0xfffff0c8);
        canvas.drawOval(-.32f, -.2f, .32f, .2f, paint);
        canvas.restore();
    }
}
