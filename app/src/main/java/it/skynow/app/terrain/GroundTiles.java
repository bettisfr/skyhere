package it.skynow.app.terrain;

import java.util.ArrayList;
import java.util.List;

/**
 * Heights of the ground around a place from map tiles, finer near it and coarser far away, where a detail
 * would be too small to see. Each tile has 256 by 256 heights.
 */
final class GroundTiles implements Horizon.Ground {
    record Tile(int zoom, int x, int y) {}

    private static final int SIZE = 256;

    /** The square of tiles of one zoom level. */
    private static final class Level {
        final int zoom, left, top, columns, rows;
        final double reach;
        final float[][] tiles;

        /** Used for distances below {@code reach}; its tiles cover {@code extent} metres around the place. */
        Level(double latitude, double longitude, int zoom, double reach, double extent) {
            this.zoom = zoom;
            this.reach = reach;
            double north = extent / 111_200;
            double east = Horizon.degreesEast(latitude, north);
            left = (int) Math.floor(column(longitude - east, zoom) / SIZE);
            columns = (int) Math.floor(column(longitude + east, zoom) / SIZE) - left + 1;
            int last = (1 << zoom) - 1;
            top = Math.max(0, (int) Math.floor(row(latitude + north, zoom) / SIZE));
            rows = Math.min(last, (int) Math.floor(row(latitude - north, zoom) / SIZE)) - top + 1;
            tiles = new float[columns * rows][];
        }

        double height(double latitude, double longitude) {
            double x = column(longitude, zoom) - .5 - left * (double) SIZE, y = row(latitude, zoom) - .5 - top * (double) SIZE;
            int column = (int) Math.floor(x), row = (int) Math.floor(y);
            double u = x - column, v = y - row;
            return (pixel(column, row) * (1 - u) + pixel(column + 1, row) * u) * (1 - v)
                    + (pixel(column, row + 1) * (1 - u) + pixel(column + 1, row + 1) * u) * v;
        }

        private float pixel(int column, int row) {
            int x = Math.max(0, Math.min(columns * SIZE - 1, column)), y = Math.max(0, Math.min(rows * SIZE - 1, row));
            return tiles[y / SIZE * columns + x / SIZE][y % SIZE * SIZE + x % SIZE];
        }
    }

    private final Level[] levels;

    GroundTiles(double latitude, double longitude) {
        // The longitude of a place on a far level can cross 180 degrees: tiles are then named from the other side.
        levels = new Level[]{new Level(latitude, longitude, 12, 9500, 10_000), new Level(latitude, longitude, 10, 41_000, 42_000),
                new Level(latitude, longitude, 9, Double.MAX_VALUE, Horizon.RADIUS + 1000)};
    }

    List<Tile> needed() {
        List<Tile> tiles = new ArrayList<>();
        for (Level level : levels) {
            for (int i = 0; i < level.tiles.length; i++) {
                tiles.add(new Tile(level.zoom, Math.floorMod(level.left + i % level.columns, 1 << level.zoom), level.top + i / level.columns));
            }
        }
        return tiles;
    }

    /** Sets the heights of the tile at {@code index} in {@link #needed}. */
    void set(int index, float[] heights) {
        for (Level level : levels) {
            if (index < level.tiles.length) {
                level.tiles[index] = heights;
                return;
            }
            index -= level.tiles.length;
        }
        throw new IndexOutOfBoundsException();
    }

    @Override public double at(double latitude, double longitude, double distance) {
        int level = 0;
        while (distance >= levels[level].reach) level++;
        return levels[level].height(latitude, longitude);
    }

    private static double column(double longitude, int zoom) {
        return (longitude + 180) / 360 * SIZE * (1 << zoom);
    }

    private static double row(double latitude, int zoom) {
        double sin = Math.sin(Math.toRadians(Math.max(-85, Math.min(85, latitude))));
        return (.5 - Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI)) * SIZE * (1 << zoom);
    }
}
