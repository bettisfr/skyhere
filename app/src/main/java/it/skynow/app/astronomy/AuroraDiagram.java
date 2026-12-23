package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import it.skynow.app.R;

/** Auroras: how the Sun makes them, how far from the poles they come, and the height of their colours. */
public final class AuroraDiagram extends Diagram {
    public enum Kind { ORIGIN, REACH, COLORS }

    private static final int GREEN = 0xff3fbf7f, RED = 0xffe0607a, VIOLET = 0xff9a7be0;
    /** Kp and the colour of its line. */
    private static final int[][] LINES = {{3, 0xff2f9e62}, {5, 0xffb59a1e}, {7, 0xffd9772b}, {9, 0xffcf3f4b}};

    private final Kind kind;
    private final MagneticLatitude magnetic;
    private final double latitude, longitude;
    private final String[] labels;
    private final DiagramBodies drawings;
    private WorldMap map;

    /**
     * @param magnetic for the reach; may be null for the others
     * @param labels   the solar wind and the magnetic field; the place; or red, green, violet, each with its remark
     */
    public AuroraDiagram(Context context, Kind kind, MagneticLatitude magnetic, double latitude, double longitude,
                         String note, String... labels) {
        super(context, note);
        this.kind = kind;
        this.magnetic = magnetic;
        this.latitude = latitude;
        this.longitude = longitude;
        this.labels = labels;
        drawings = new DiagramBodies(context);
        if (kind == Kind.REACH) map = new WorldMap(context);
    }

    @Override public int height() {
        return switch (kind) {
            case ORIGIN -> 200;
            case REACH -> 206;
            case COLORS -> 190;
        };
    }

    @Override protected void drawContent(Canvas canvas, float width) {
        switch (kind) {
            case ORIGIN -> drawOrigin(canvas, width);
            case REACH -> drawReach(canvas, width);
            case COLORS -> drawColors(canvas, width);
        }
    }

    private void drawOrigin(Canvas canvas, float width) {
        float y = 92, x = width * .6f, earth = 17;
        int wind = 0xfff0a03c, field = color(R.color.sky_accent);
        for (int i = -2; i <= 2; i++) {
            float at = y + i * 24;
            // The wind goes around the field.
            float end = x - 74 + Math.abs(i) * 9;
            paint.setPathEffect(new android.graphics.DashPathEffect(new float[]{2, 5}, 0));
            line(canvas, i == 0 ? 66 : 50, at, end - 8, at, 2.2f, wind);
            paint.setPathEffect(null);
            arrow(canvas, end - 9, at, end, at, 1.6f, wind);
        }
        drawings.draw(canvas, "Sun", 10, y, 34);

        // Lines of a dipole, squeezed towards the Sun and drawn out behind Earth.
        for (float size : new float[]{2f, 2.9f, 3.9f}) {
            for (int side = -1; side <= 1; side += 2) {
                Path path = new Path();
                double start = Math.acos(Math.sqrt(1 / size));
                for (int i = 0; i <= 40; i++) {
                    double angle = -start + 2 * start * i / 40;
                    double distance = earth * size * Math.pow(Math.cos(angle), 2);
                    float away = (float) (distance * Math.cos(angle)), stretch = side < 0 ? .84f : 1 + (size - 1) * .22f;
                    float px = x + side * away * stretch, py = y - (float) (distance * Math.sin(angle)) * 1.12f;
                    if (i == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                stroke(1.4f, field & 0xffffff | 0xb0000000);
                canvas.drawPath(path, paint);
            }
        }
        for (int pole = -1; pole <= 1; pole += 2) drawings.glow(canvas, x, y + pole * earth, 17, GREEN & 0xffffff | 0xc0000000);
        drawings.draw(canvas, "Earth", x, y, earth);
        stroke(3.4f, GREEN);
        RectF disc = new RectF(x - earth - 1, y - earth - 1, x + earth + 1, y + earth + 1);
        canvas.drawArc(disc, -112, 44, false, paint);
        canvas.drawArc(disc, 68, 44, false, paint);
        text(canvas, labels[0], 58, y - 60, Paint.Align.LEFT, 12, R.color.sky_text, false);
        text(canvas, labels[1], width - 12, y + 72, Paint.Align.RIGHT, 12, R.color.sky_accent, false);
        text(canvas, labels[2], x + 16, y - 46, Paint.Align.LEFT, 12, R.color.sky_text, true);
        line(canvas, x + 14, y - 43, x + 5, y - earth - 5, 1, color(R.color.sky_muted));
    }

    private void drawReach(Canvas canvas, float width) {
        float mapWidth = Math.min(width - 20, 324), scale = mapWidth / 120, tall = 168 / scale;
        // As much towards the pole as fits, with the place in the lower part.
        boolean south = magnetic.at(latitude, longitude) < 0;
        float center = (float) -latitude + (south ? 1 : -1) * (Math.abs(latitude) < 30 ? .42f : .24f) * tall;
        center = Math.max(-88 + tall / 2, Math.min(88 - tall / 2, center));
        RectF view = new RectF((float) longitude - 60, center - tall / 2, (float) longitude + 60, center + tall / 2);
        int saved = canvas.save();
        map.begin(canvas, (width - mapWidth) / 2, 10, scale, view, null);
        float[][] names = new float[LINES.length][];
        for (int i = 0; i < LINES.length; i++) {
            double edge = MagneticLatitude.edge(LINES[i][0]) * (south ? -1 : 1);
            Path path = new Path();
            for (float x = view.left; x <= view.right; x += 2) {
                float y = (float) -latitudeOf(edge, x, south);
                if (x == view.left) path.moveTo(x, y);
                else path.lineTo(x, y);
                if (names[i] == null && x >= view.left + 6 + i * 16) names[i] = new float[]{x, y};
            }
            stroke(2.2f / scale, LINES[i][1]);
            canvas.drawPath(path, paint);
        }
        dot(canvas, (float) longitude, (float) -latitude, 4 / scale);
        canvas.restoreToCount(saved);
        for (int i = 0; i < LINES.length; i++) {
            float x = (width - mapWidth) / 2 + (names[i][0] - view.left) * scale, y = 10 + (names[i][1] - view.top) * scale;
            if (y < 20 || y > 170) continue;
            fill(LINES[i][1]);
            canvas.drawRoundRect(x - 4, y - 7.5f, x + 30, y + 7.5f, 7.5f, 7.5f, paint);
            text(canvas, "Kp " + LINES[i][0], x + 13, y + 4, Paint.Align.CENTER, 10.5f, android.R.color.white, true);
        }
        dot(canvas, 18, height() - 12.5f, 3.4f);
        text(canvas, labels[0], 26, height() - 9, Paint.Align.LEFT, 10, R.color.sky_muted, false);
    }

    /** The latitude with a magnetic latitude, on a meridian. */
    private double latitudeOf(double wanted, double longitude, boolean south) {
        double low = south ? -80 : 0, high = south ? 0 : 80;
        for (int i = 0; i < 20; i++) {
            double middle = (low + high) / 2;
            if (magnetic.at(middle, longitude) < wanted) low = middle;
            else high = middle;
        }
        return low;
    }

    private void drawColors(Canvas canvas, float width) {
        float left = 58, right = left + 112, top = 14, bottom = 166;
        float kilometre = (bottom - top) / 440;
        canvas.save();
        Path frame = new Path();
        frame.addRoundRect(left, top, right, bottom, 9, 9, Path.Direction.CW);
        canvas.clipPath(frame);
        fill(color(R.color.twilight_night));
        canvas.drawRect(left, top, right, bottom, paint);
        // Folds of a curtain, each with the colours of its height.
        paint.setShader(new LinearGradient(0, bottom - 440 * kilometre, 0, bottom - 85 * kilometre,
                new int[]{RED & 0xffffff, RED & 0xffffff | 0xc0000000, GREEN & 0xffffff | 0xd0000000, GREEN, VIOLET, VIOLET & 0xffffff},
                new float[]{0, .28f, .55f, .84f, .93f, 1}, Shader.TileMode.CLAMP));
        for (int i = 0; i < 22; i++) {
            float x = left + 6 + i * 4.8f, sway = 5 * (float) Math.sin(i * .62);
            paint.setAlpha(120 + (int) (110 * Math.abs(Math.sin(i * 1.7))));
            canvas.drawRect(x, top + 6 + sway, x + 4.1f, bottom - 80 * kilometre + sway, paint);
        }
        paint.setShader(null);
        paint.setAlpha(255);
        fill(color(R.color.iss_map_land));
        canvas.drawRect(left, bottom - 5, right, bottom, paint);
        canvas.restore();
        for (int km = 0; km <= 400; km += 100) {
            float y = bottom - km * kilometre;
            line(canvas, left - 4, y, left, y, 1, color(R.color.sky_muted));
            text(canvas, km + " km", left - 7, y + 4, Paint.Align.RIGHT, 10, R.color.sky_muted, false);
        }
        int[] heights = {350, 210, 95}, colors = {RED, GREEN, VIOLET};
        for (int i = 0; i < 3; i++) {
            float y = bottom - heights[i] * kilometre;
            fill(colors[i]);
            canvas.drawCircle(right + 15, y - 4, 5, paint);
            text(canvas, labels[2 * i], right + 26, y, Paint.Align.LEFT, 13, R.color.sky_text, true);
            text(canvas, labels[2 * i + 1], right + 26, y + 14, Paint.Align.LEFT, 11, R.color.sky_muted, false);
        }
    }
}
