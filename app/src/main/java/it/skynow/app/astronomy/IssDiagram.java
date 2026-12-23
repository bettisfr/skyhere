package it.skynow.app.astronomy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import it.skynow.app.R;

/** The space station: over the map, around Earth at its true height, or by itself with its parts. */
public final class IssDiagram extends Diagram {
    public enum Kind { MAP, ORBIT, SIZE }

    private static final float EARTH = 76;
    private static final int SUNLIGHT = 0xfff2a93b;

    private final DiagramBodies drawings;
    private final Kind kind;
    private IssNow iss;
    private final double latitude, longitude;
    private String[] labels;
    private WorldMap map;

    /**
     * @param latitude  of the user's place, for the map
     * @param labels    the place on the map; the height on the orbit; or the length, the width, and the names of the
     *                  modules, the radiators and the solar panels, in two lines
     */
    public IssDiagram(Context context, Kind kind, IssNow iss, double latitude, double longitude, String note,
                      String... labels) {
        super(context, note);
        this.kind = kind;
        this.iss = iss;
        this.latitude = latitude;
        this.longitude = longitude;
        this.labels = labels;
        drawings = new DiagramBodies(context);
        if (kind == Kind.MAP) map = new WorldMap(context);
    }

    /** Moves the station of a map or an orbit; {@code labels} as in the constructor. */
    public void setPosition(IssNow iss, String... labels) {
        this.iss = iss;
        if (labels.length > 0) this.labels = labels;
        invalidate();
    }

    @Override public int height() {
        return switch (kind) {
            case MAP -> 196;
            case ORBIT -> 222;
            case SIZE -> 214;
        };
    }

    @Override protected void drawContent(Canvas canvas, float width) {
        switch (kind) {
            case MAP -> drawMap(canvas, width);
            case ORBIT -> drawOrbit(canvas, width);
            case SIZE -> drawSize(canvas, width);
        }
    }

    private void drawMap(Canvas canvas, float width) {
        float mapWidth = Math.min(width - 20, 324), scale = mapWidth / 360;
        int saved = canvas.save();
        map.begin(canvas, (width - mapWidth) / 2, 10, scale, WorldMap.WORLD, iss.time);
        int accent = getContext().getColor(R.color.sky_accent);
        int now = iss.track.length / 2;
        stroke(1.5f / scale, accent & 0xffffff | 0x70000000);
        paint.setPathEffect(new DashPathEffect(new float[]{3 / scale, 3 / scale}, 0));
        canvas.drawPath(track(0, now), paint);
        paint.setPathEffect(null);
        stroke(2.2f / scale, accent);
        canvas.drawPath(track(now, iss.track.length - 1), paint);

        // Within this circle the station is above the horizon.
        Path sight = sight();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(accent & 0xffffff | 0x30000000);
        for (int turn = -360; turn <= 360; turn += 360) {
            canvas.save();
            canvas.translate(turn, 0);
            canvas.drawPath(sight, paint);
            canvas.restore();
        }
        dot(canvas, (float) longitude, (float) -latitude, 3.4f / scale);
        float x = (float) iss.longitude, y = (float) -iss.latitude;
        drawings.glow(canvas, x, y, 15 / scale, 0xb0ffffff);
        drawings.draw(canvas, DiagramBodies.ISS, x, y, 10 / scale);
        canvas.restoreToCount(saved);

        float legend = height() - 9;
        dot(canvas, 18, legend - 3.5f, 3.4f);
        text(canvas, labels[0], 26, legend, Paint.Align.LEFT, 10, R.color.sky_muted, false);
    }

    private Path track(int from, int to) {
        Path path = new Path();
        for (int i = from; i <= to; i++) {
            float x = (float) iss.track[i][1], y = (float) -iss.track[i][0];
            if (i == from) {
                path.moveTo(x, y);
                continue;
            }
            float before = (float) iss.track[i - 1][1];
            if (Math.abs(x - before) > 180) {
                // Over the date line: leave by one side and come in by the other.
                float turn = x < before ? 360 : -360;
                path.lineTo(x + turn, y);
                path.moveTo(before - turn, (float) -iss.track[i - 1][0]);
            }
            path.lineTo(x, y);
        }
        return path;
    }

    private Path sight() {
        double radius = Math.acos(1 / iss.radiusRatio), a = Math.toRadians(iss.latitude);
        Path path = new Path();
        for (int angle = 0; angle < 360; angle += 5) {
            double bearing = Math.toRadians(angle);
            double b = Math.asin(Math.sin(a) * Math.cos(radius) + Math.cos(a) * Math.sin(radius) * Math.cos(bearing));
            double turn = Math.atan2(Math.sin(bearing) * Math.sin(radius) * Math.cos(a), Math.cos(radius) - Math.sin(a) * Math.sin(b));
            float x = (float) (iss.longitude + Math.toDegrees(turn)), y = (float) -Math.toDegrees(b);
            if (angle == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        return path;
    }

    /** Seen from the side of the orbit around which it goes counterclockwise, with the Sun on the left. */
    private void drawOrbit(Canvas canvas, float width) {
        float x = width * .52f, y = 104, orbit = (float) (EARTH * iss.radiusRatio);
        int accent = getContext().getColor(R.color.sky_accent);
        for (int i = -2; i <= 2; i++) {
            float at = y + i * 26, end = x - (float) Math.sqrt(orbit * orbit - Math.pow(i * 26, 2)) - 16;
            stroke(1.3f, SUNLIGHT & 0xffffff | 0x99000000);
            canvas.drawLine(14, at, end, at, paint);
            canvas.drawLine(end, at, end - 5, at - 4, paint);
            canvas.drawLine(end, at, end - 5, at + 4, paint);
        }
        drawings.draw(canvas, "Earth", x, y, EARTH);
        drawings.night(canvas, "Earth", x, y, EARTH, x - 1000, y);

        RectF circle = new RectF(x - orbit, y - orbit, x + orbit, y + orbit);
        float half = (float) iss.shadowHalfArc;
        stroke(2.4f, SUNLIGHT);
        canvas.drawArc(circle, half, 360 - 2 * half, false, paint);
        stroke(2.4f, getContext().getColor(R.color.sky_muted));
        if (half > 0) canvas.drawArc(circle, -half, 2 * half, false, paint);

        double angle = Math.toRadians(iss.orbitAngle);
        float stationX = x - orbit * (float) Math.cos(angle), stationY = y + orbit * (float) Math.sin(angle);
        drawings.glow(canvas, stationX, stationY, 17, 0xd0ffffff);
        drawings.draw(canvas, DiagramBodies.ISS, stationX, stationY, 11);
        boolean right = stationX >= x;
        float textX = stationX + (right ? 17 : -17), textY = stationY + 5;
        Paint.Align align = right ? Paint.Align.LEFT : Paint.Align.RIGHT;
        outlined(canvas, labels[0], textX, textY, align, 14, R.color.sky_accent, true);
    }

    /** In metres: 109 along the truss and 73 across the panels. */
    private void drawSize(Canvas canvas, float width) {
        float scale = Math.min((width - 116) / 109, 2.1f), middle = 94;
        int saved = canvas.save();
        canvas.translate(width / 2, middle);
        canvas.scale(scale, scale);
        for (int side = -1; side <= 1; side += 2) {
            for (float along : new float[]{32, 48.5f}) {
                for (int half = -1; half <= 1; half += 2) panel(canvas, side * along, half);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xfff4f6fa);
        for (int side = -1; side <= 1; side += 2) {
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRect(side * 14 - 5, 3, side * 14 + 5, 25, paint);
            stroke(.4f, 0xffa9b5c9);
            for (int i = 0; i <= 4; i++) canvas.drawLine(side * 14 - 5 + i * 2.5f, 3, side * 14 - 5 + i * 2.5f, 25, paint);
            canvas.drawRect(side * 14 - 5, 3, side * 14 + 5, 25, paint);
            paint.setColor(0xfff4f6fa);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff8291ab);
        canvas.drawRect(-54.5f, -1.8f, 54.5f, 1.8f, paint);
        paint.setColor(0xffa9b5c9);
        canvas.drawRoundRect(-2.3f, -24, 2.3f, 27, 2.2f, 2.2f, paint);
        canvas.drawRoundRect(-11, -18, 11, -13.6f, 2, 2, paint);
        canvas.drawRoundRect(-6, 12, 6, 15, 1.4f, 1.4f, paint);
        stroke(.4f, 0xff6f7e98);
        for (float at : new float[]{-12.5f, -5, 5, 11, 18}) canvas.drawLine(-2.3f, at, 2.3f, at, paint);
        canvas.restoreToCount(saved);

        int accent = getContext().getColor(R.color.sky_accent);
        float left = width / 2 - 54.5f * scale, right = width / 2 + 54.5f * scale;
        float top = middle - 36.5f * scale, bottom = middle + 36.5f * scale;
        stroke(1.3f, accent);
        measure(canvas, left, bottom + 10, right, bottom + 10);
        measure(canvas, left - 9, top, left - 9, bottom);
        text(canvas, labels[0], width / 2, bottom + 26, Paint.Align.CENTER, 13, R.color.sky_accent, true);
        text(canvas, labels[1], left - 14, middle + 5, Paint.Align.RIGHT, 13, R.color.sky_accent, true);
        text(canvas, labels[2], width / 2, middle - 28 * scale, Paint.Align.CENTER, 11, R.color.sky_text, false);
        text(canvas, labels[3], width / 2, middle + 34 * scale, Paint.Align.CENTER, 11, R.color.sky_text, false);
        text(canvas, labels[4], right + 5, middle - 20 * scale, Paint.Align.LEFT, 11, R.color.sky_text, false);
        text(canvas, labels[5], right + 5, middle - 20 * scale + 13, Paint.Align.LEFT, 11, R.color.sky_text, false);
    }

    /** A line with a tick at each end. */
    private void measure(Canvas canvas, float fromX, float fromY, float toX, float toY) {
        float x = fromX == toX ? 3 : 0, y = 3 - x;
        canvas.drawLine(fromX, fromY, toX, toY, paint);
        canvas.drawLine(fromX - x, fromY - y, fromX + x, fromY + y, paint);
        canvas.drawLine(toX - x, toY - y, toX + x, toY + y, paint);
    }

    private void panel(Canvas canvas, float x, int half) {
        float top = half < 0 ? -36.5f : 2.5f, bottom = half < 0 ? -2.5f : 36.5f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffe9b04a);
        canvas.drawRect(x - 5.8f, top, x + 5.8f, bottom, paint);
        stroke(.35f, 0xffb98228);
        canvas.drawLine(x, top, x, bottom, paint);
        for (int i = 1; i < 6; i++) {
            float at = top + (bottom - top) * i / 6;
            canvas.drawLine(x - 5.8f, at, x + 5.8f, at, paint);
        }
    }
}
