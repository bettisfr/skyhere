package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import it.skynow.app.R;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/** The land, the sea and the night, drawn in degrees: x is the longitude and y the latitude, upside down. */
final class WorldMap {
    static final RectF WORLD = new RectF(-180, -90, 180, 90);

    private final Context context;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path land;

    WorldMap(Context context) {
        this.context = context;
        land = land(context);
    }

    /** One outline per line, in degrees. */
    private static Path land(Context context) {
        Path path = new Path();
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(
                context.getAssets().open("land-outlines.txt"), StandardCharsets.UTF_8))) {
            for (String line; (line = lines.readLine()) != null; ) {
                if (line.startsWith("#")) continue;
                boolean first = true;
                for (String point : line.split(" ")) {
                    int comma = point.indexOf(',');
                    float x = Float.parseFloat(point.substring(0, comma)), y = -Float.parseFloat(point.substring(comma + 1));
                    if (first) path.moveTo(x, y);
                    else path.lineTo(x, y);
                    first = false;
                }
                path.close();
            }
        } catch (IOException error) {
            android.util.Log.w("SkyHere", "Land outlines unavailable", error);
        }
        return path;
    }

    /**
     * Draws the part of the world in {@code view} with its corner at {@code left}, {@code top} and leaves the canvas in
     * degrees, clipped to the map: the caller restores it. {@code scale} is the size of a degree.
     *
     * @param night when to shade the night, or null
     */
    void begin(Canvas canvas, float left, float top, float scale, RectF view, Instant night) {
        canvas.translate(left, top);
        canvas.scale(scale, scale);
        canvas.translate(-view.left, -view.top);
        Path frame = new Path();
        frame.addRoundRect(view, 7 / scale, 7 / scale, Path.Direction.CW);
        canvas.clipPath(frame);
        paint.setColor(context.getColor(R.color.iss_map_sea));
        canvas.drawRect(view, paint);
        paint.setColor(context.getColor(R.color.iss_map_land));
        for (int turn = -360; turn <= 360; turn += 360) {
            if (view.right <= turn - 180 || view.left >= turn + 180) continue;
            canvas.save();
            canvas.translate(turn, 0);
            canvas.drawPath(land, paint);
            canvas.restore();
        }
        if (night == null) return;
        paint.setColor(context.getColor(R.color.iss_map_night));
        canvas.drawPath(night(night), paint);
    }

    private static Path night(Instant time) {
        double[] sun = SkyPosition.subsolarPoint(time);
        double slope = Math.tan(Math.toRadians(Math.abs(sun[0]) < .1 ? .1 : sun[0]));
        Path path = new Path();
        float pole = sun[0] > 0 ? 90 : -90;
        path.moveTo(-180, pole);
        for (int x = -180; x <= 180; x += 2) {
            path.lineTo(x, (float) Math.toDegrees(Math.atan(Math.cos(Math.toRadians(x - sun[1])) / slope)));
        }
        path.lineTo(180, pole);
        path.close();
        return path;
    }
}
