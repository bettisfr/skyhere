package it.skynow.app.seismic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import it.skynow.app.R;
import it.skynow.app.astronomy.Diagram;

/** An earthquake: a cut through the ground from it to the user's place, and its energy next to other magnitudes. */
public final class QuakeDiagram extends Diagram {
    public enum Kind { SECTION, ENERGY }

    private static final int FIRST = 0xff3f7de0, SECOND = 0xffe0762f;

    private final Kind kind;
    private final double distance, depth;
    private final String[] labels;

    /**
     * @param labels for the section the place, the depth, the distance and the two kinds of waves; for the energy the
     *               magnitudes one below, this one and one above
     */
    public QuakeDiagram(Context context, Kind kind, double distanceKm, double depthKm, String note, String... labels) {
        super(context, note);
        this.kind = kind;
        distance = distanceKm;
        depth = Math.max(0, depthKm);
        this.labels = labels;
    }

    @Override public int height() {
        return kind == Kind.SECTION ? 206 : 176;
    }

    @Override protected void drawContent(Canvas canvas, float width) {
        if (kind == Kind.SECTION) drawSection(canvas, width);
        else drawEnergy(canvas, width);
    }

    private void drawSection(Canvas canvas, float width) {
        float ground = 56, left = 62, right = width - 50, deepest = 104;
        // The same scale both ways, so that the slope is the true one.
        float scale = (float) Math.min((right - left) / Math.max(distance, 1), deepest / Math.max(depth, 1));
        float across = (float) distance * scale, down = (float) depth * scale;
        float epicentre = left + (right - left - across) / 2, here = epicentre + across, source = ground + down;

        fill(color(R.color.quake_ground));
        canvas.drawRect(-width, ground, 2 * width, ground + deepest + 22, paint);
        int saved = canvas.save();
        canvas.clipRect(-width, ground, 2 * width, ground + deepest + 22);
        double reach = Math.hypot(across, down);
        for (int i = 1; i <= 5; i++) {
            stroke(1.3f, color(R.color.sky_muted) & 0xffffff | (0x70 - i * 0x10) << 24);
            canvas.drawCircle(epicentre, source, (float) (reach * i / 5), paint);
        }
        canvas.restoreToCount(saved);
        line(canvas, -width, ground, 2 * width, ground, 2, color(R.color.quake_surface));

        if (down > 6) dashed(canvas, epicentre, ground, epicentre, source, 1.2f, color(R.color.sky_muted));
        if (reach > 24) {
            float x = (here - epicentre) / (float) reach, y = (ground - source) / (float) reach;
            // The second waves are behind, by the ratio of the speeds.
            line(canvas, epicentre + x * 9, source + y * 9, here - x * 9, ground - y * 9, 1.4f, SECOND & 0xffffff | 0x80000000);
            wave(canvas, epicentre, source, x * (float) reach, y * (float) reach, .8f, FIRST);
            wave(canvas, epicentre, source, x * (float) reach, y * (float) reach, .8f * 3.5f / 6, SECOND);
        }
        star(canvas, epicentre, source, 9);
        dot(canvas, here, ground, 4.6f);

        outlined(canvas, labels[0], Math.min(here, width - 14), ground - 12,
                here > width * .62f ? Paint.Align.RIGHT : Paint.Align.CENTER, 12, R.color.sky_text, true);
        text(canvas, labels[2], 14, 20, Paint.Align.LEFT, 12, R.color.sky_muted, false);
        text(canvas, labels[1], epicentre - 14, Math.max(source + 4, ground + 17), Paint.Align.RIGHT, 12, R.color.sky_text, true);
        float y = height() - 12.5f;
        fill(FIRST);
        canvas.drawCircle(18, y, 3.6f, paint);
        text(canvas, labels[3], 26, height() - 9, Paint.Align.LEFT, 10, R.color.sky_muted, false);
        float next = 26 + paint.measureText(labels[3]) + 14;
        fill(SECOND);
        canvas.drawCircle(next, y, 3.6f, paint);
        text(canvas, labels[4], next + 8, height() - 9, Paint.Align.LEFT, 10, R.color.sky_muted, false);
    }

    /** A piece of a wave front, {@code part} of the way along. */
    private void wave(Canvas canvas, float x, float y, float across, float up, float part, int color) {
        float radius = (float) Math.hypot(across, up) * part;
        float angle = (float) Math.toDegrees(Math.atan2(up, across)), sweep = Math.min(50, 1900 / Math.max(radius, 1));
        stroke(3, color);
        paint.setStrokeCap(Paint.Cap.ROUND);
        int saved = canvas.save();
        canvas.clipRect(-1000, 56, 2000, 182);
        canvas.drawArc(x - radius, y - radius, x + radius, y + radius, angle - sweep / 2, sweep, false, paint);
        canvas.restoreToCount(saved);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    private void star(Canvas canvas, float x, float y, float radius) {
        Path path = new Path();
        for (int i = 0; i < 16; i++) {
            double angle = Math.PI * i / 8;
            float size = i % 2 == 0 ? radius : radius * .5f;
            float px = x + size * (float) Math.cos(angle), py = y + size * (float) Math.sin(angle);
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
        fill(0xffffffff);
        canvas.drawCircle(x, y, radius * 1.05f, paint);
        fill(0xffe0474c);
        canvas.drawPath(path, paint);
    }

    private void drawEnergy(Canvas canvas, float width) {
        // Areas in the ratio of the energies: 10 to the power of 1.5 for each magnitude.
        float large = 58, step = (float) Math.pow(10, .75), base = 134;
        float[] radii = {large / step / step, large / step, large}, centers = {width * .14f, width * .38f, width * .74f};
        int[] colors = {color(R.color.sky_muted), 0xffe0474c, color(R.color.sky_muted) & 0xffffff | 0x60000000};
        for (int i = 0; i < 3; i++) {
            fill(colors[i]);
            canvas.drawCircle(centers[i], base - radii[i], radii[i], paint);
            text(canvas, labels[i], centers[i], base + 16, Paint.Align.CENTER, 12, i == 1 ? R.color.sky_text : R.color.sky_muted, i == 1);
        }
        text(canvas, "× 32", (centers[0] + centers[1]) / 2, base - 26, Paint.Align.CENTER, 12, R.color.sky_muted, false);
        text(canvas, "× 32", (centers[1] + radii[1] + centers[2] - radii[2]) / 2, base - 36, Paint.Align.CENTER, 12, R.color.sky_muted, false);
    }
}
