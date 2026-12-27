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

    private static final int FIRST = 0xff3f7de0, SECOND = 0xffe0762f, RED = 0xffe0474c;

    private final Kind kind;
    private final double distance, depth;
    private final String[] labels;

    /**
     * @param labels for the section the place, the depth, the distance, the same in words and the two kinds of waves; for the energy the
     *               magnitudes one below, this one and one above, then their energies
     */
    public QuakeDiagram(Context context, Kind kind, double distanceKm, double depthKm, String note, String... labels) {
        super(context, note);
        this.kind = kind;
        distance = distanceKm;
        depth = Math.max(0, depthKm);
        this.labels = labels;
    }

    @Override public int height() {
        return kind == Kind.SECTION ? 232 : 188;
    }

    @Override protected void drawContent(Canvas canvas, float width) {
        if (kind == Kind.SECTION) drawSection(canvas, width);
        else drawEnergy(canvas, width);
    }

    private void drawSection(Canvas canvas, float width) {
        float ground = 74, bottom = 200, left = 66, right = width - 46, deepest = 100;
        // The same scale both ways, so that the slope is the true one.
        float scale = (float) Math.min((right - left) / Math.max(distance, 1), deepest / Math.max(depth, 1));
        float across = (float) distance * scale, down = (float) depth * scale, reach = (float) Math.hypot(across, down);
        float epicentre = left + (right - left - across) / 2, here = epicentre + across, source = ground + down;
        int soil = color(R.color.quake_ground), muted = color(R.color.sky_muted);

        gradient(0, ground, 0, bottom, soil, color(R.color.quake_ground_deep));
        canvas.drawRect(-width, ground, 2 * width, bottom, paint);
        paint.setShader(null);
        int saved = canvas.save();
        canvas.clipRect(-width, ground, 2 * width, bottom);
        // When the first waves are most of the way, the second are behind by the ratio of the speeds.
        float first = reach * .8f, second = first * 3.5f / 6;
        fill(FIRST & 0xffffff | 0x1c000000);
        canvas.drawCircle(epicentre, source, first, paint);
        fill(SECOND & 0xffffff | 0x2a000000);
        canvas.drawCircle(epicentre, source, second, paint);
        front(canvas, epicentre, source, first, FIRST);
        front(canvas, epicentre, source, second, SECOND);
        canvas.restoreToCount(saved);
        if (reach > 24) {
            float x = across / reach, y = -down / reach;
            dashed(canvas, epicentre + x * 10, source + y * 10, here - x * 4, ground - y * 4, 1.2f,
                    color(R.color.sky_text) & 0xffffff | 0x90000000);
        }
        line(canvas, -width, ground, 2 * width, ground, 2.4f, color(R.color.quake_surface));

        float middle = ground + down / 2;
        if (down > 28) {
            arrow(canvas, epicentre, middle, epicentre, source - 11, 1.1f, muted);
            arrow(canvas, epicentre, middle, epicentre, ground + 2, 1.1f, muted);
        }
        float baseline = Math.max(middle + 4, ground + 17);
        fill(soil & 0xffffff | 0xe0000000);
        canvas.drawRoundRect(epicentre - 17 - measure(labels[1], 12, true), baseline - 12, epicentre - 9, baseline + 4, 5, 5, paint);
        text(canvas, labels[1], epicentre - 13, baseline, Paint.Align.RIGHT, 12, R.color.sky_text, true);
        star(canvas, epicentre, source, 9);

        float room = measure(labels[2], 12, true) / 2 + 7;
        if (across > 2 * room + 24) {
            float y = 22, center = (epicentre + here) / 2;
            line(canvas, epicentre, y + 5, epicentre, ground - 3, .8f, muted & 0xffffff | 0x70000000);
            line(canvas, here, y + 5, here, ground - 26, .8f, muted & 0xffffff | 0x70000000);
            arrow(canvas, center - room, y, epicentre, y, 1.1f, muted);
            arrow(canvas, center + room, y, here, y, 1.1f, muted);
            text(canvas, labels[2], center, y + 4, Paint.Align.CENTER, 12, R.color.sky_text, true);
        } else {
            text(canvas, labels[3], 14, 26, Paint.Align.LEFT, 12, R.color.sky_text, true);
        }
        house(canvas, here, ground);
        boolean before = here > width * .6f;
        outlined(canvas, labels[0], before ? here - 15 : here + 15, ground - 8,
                before ? Paint.Align.RIGHT : Paint.Align.LEFT, 12, R.color.sky_text, true);

        float x = 18, y = height() - 12.5f;
        for (int i = 0; i < 2; i++) {
            fill(i == 0 ? FIRST : SECOND);
            canvas.drawCircle(x, y, 3.6f, paint);
            text(canvas, labels[4 + i], x + 8, y + 3.5f, Paint.Align.LEFT, 10.5f, R.color.sky_text, false);
            x += 8 + measure(labels[4 + i], 10.5f, false) + 16;
        }
    }

    /** The front of the waves, with fainter ones following. */
    private void front(Canvas canvas, float x, float y, float radius, int color) {
        for (int i = 1; i <= 3 && radius > 5 * i; i++) {
            stroke(1.1f, color & 0xffffff | (0x68 - i * 0x19) << 24);
            canvas.drawCircle(x, y, radius - 5 * i, paint);
        }
        stroke(2.6f, color);
        canvas.drawCircle(x, y, radius, paint);
    }

    /** The user's place, on the ground at {@code y}. */
    private void house(Canvas canvas, float x, float y) {
        fill(color(R.color.sky_card));
        canvas.drawRect(x - 8, y - 12, x + 8, y - 1, paint);
        stroke(1.2f, RED);
        canvas.drawRect(x - 8, y - 12, x + 8, y - 1, paint);
        Path roof = new Path();
        roof.moveTo(x - 11, y - 11);
        roof.lineTo(x, y - 21);
        roof.lineTo(x + 11, y - 11);
        roof.close();
        fill(RED);
        canvas.drawPath(roof, paint);
        canvas.drawRect(x - 2.2f, y - 8, x + 2.2f, y - 1, paint);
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
        fill(RED);
        canvas.drawPath(path, paint);
    }

    private void drawEnergy(Canvas canvas, float width) {
        // Areas in the ratio of the energies, 10 to the power of 1.5 for each magnitude, at equal steps along the scale.
        float large = 50, step = (float) Math.pow(10, .75), base = 132, middle = width * .44f, apart = width * .305f;
        line(canvas, 14, base, width - 14, base, 1, color(R.color.sky_grid));
        for (int i = 0; i < 3; i++) {
            float x = middle + (i - 1) * apart, radius = large * (float) Math.pow(step, i - 2);
            boolean here = i == 1;
            fill(here ? RED : color(R.color.sky_muted) & 0xffffff | 0x70000000);
            canvas.drawCircle(x, base - radius, radius, paint);
            text(canvas, labels[i + 3], x, base - 2 * radius - 7, Paint.Align.CENTER, 11, R.color.sky_muted, false);
            text(canvas, labels[i], x, base + 19, Paint.Align.CENTER, 12, here ? R.color.sky_text : R.color.sky_muted, here);
            if (i == 2) break;
            float from = x + measure(labels[i], 12, here) / 2 + 6, to = x + apart - measure(labels[i + 1], 12, !here) / 2 - 6;
            arrow(canvas, from, base + 15, to, base + 15, 1.2f, color(R.color.sky_accent));
            text(canvas, "× 32", (from + to) / 2, base + 31, Paint.Align.CENTER, 11, R.color.sky_accent, true);
        }
    }
}
