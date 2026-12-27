package it.skynow.app.terrain;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** A named mountain top; {@code height} in metres is NaN when the map does not give it. */
record Peak(String name, double latitude, double longitude, double height) {
    /**
     * Reads lines of latitude, longitude, height, name and, if there are, the Italian and the English name,
     * separated by tabs, as Overpass writes them.
     */
    static List<Peak> parse(String table, boolean italian) throws IOException {
        if (table.startsWith("<") || table.startsWith("{")) throw new IOException("Peaks are not a table");
        List<Peak> peaks = new ArrayList<>();
        for (String line : table.split("\n")) {
            String[] cells = line.split("\t");
            if (cells.length < 4 || cells[3].isBlank()) continue;
            try {
                peaks.add(new Peak(name(cells, italian), Double.parseDouble(cells[0]), Double.parseDouble(cells[1]), height(cells[2])));
            } catch (NumberFormatException notAPlace) {
                // One bad line does not spoil the others.
            }
        }
        return peaks;
    }

    /** The name on the signs, unless there is an Italian one for Italians or it is in letters few can read here. */
    private static String name(String[] cells, boolean italian) {
        String local = cells[3].trim();
        String inItalian = cells.length > 4 ? cells[4].trim() : "", english = cells.length > 5 ? cells[5].trim() : "";
        if (italian && !inItalian.isEmpty()) return inItalian;
        boolean latin = local.codePoints().filter(Character::isLetter)
                .allMatch(letter -> Character.UnicodeScript.of(letter) == Character.UnicodeScript.LATIN);
        return latin || english.isEmpty() ? local : english;
    }

    /** Whether the area in {@code box}, south, west, north and east separated by tabs, holds the one asked for. */
    static boolean covers(String box, double south, double west, double north, double east) {
        String[] sides = box.split("\t");
        return south >= Double.parseDouble(sides[0]) && west >= Double.parseDouble(sides[1])
                && north <= Double.parseDouble(sides[2]) && east <= Double.parseDouble(sides[3]);
    }

    private static double height(String text) {
        try {
            return Double.parseDouble(text.trim().split("\\s|m", 2)[0].replace(',', '.'));
        } catch (NumberFormatException unknown) {
            return Double.NaN;
        }
    }
}
