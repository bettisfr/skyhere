package it.skynow.app.terrain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A town named under the outline, to recognise directions; {@code distance} in metres, {@code azimuth} in degrees. */
record Town(String name, double distance, double azimuth, double score) {
    static final double FARTHEST = 60_000;
    private static final double NEAREST = 1200;

    /**
     * Reads latitude, longitude, importance, name and Italian name, and keeps the towns around a place: first
     * those that help most, important or close.
     */
    static List<Town> around(double latitude, double longitude, Iterable<String> lines, boolean italian) {
        List<Town> towns = new ArrayList<>();
        for (String line : lines) {
            double townLatitude = Double.parseDouble(line.substring(0, line.indexOf('\t')));
            if (Math.abs(townLatitude - latitude) > .8) continue;
            String[] cells = line.split("\t");
            double townLongitude = Double.parseDouble(cells[1]);
            double distance = Horizon.distance(latitude, longitude, townLatitude, townLongitude);
            if (distance < NEAREST || distance > FARTHEST) continue;
            towns.add(new Town(italian && cells.length > 4 ? cells[4] : cells[3], distance,
                    Horizon.azimuth(latitude, longitude, townLatitude, townLongitude),
                    Double.parseDouble(cells[2]) - 1.8 * Math.log10(distance / 1000)));
        }
        towns.sort(Comparator.comparingDouble(Town::score).reversed());
        return towns;
    }
}
