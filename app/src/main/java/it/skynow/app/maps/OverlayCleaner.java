package it.skynow.app.maps;

/**
 * Removes the map drawn into NOAA's infrared mosaic: magenta coastlines and borders and a cyan latitude and
 * longitude grid. The imagery itself is grey, so pixels of those colours are filled from the grey ones beside
 * them, across the narrower side of the line.
 */
final class OverlayCleaner {
    private OverlayCleaner() {}

    static boolean isOverlay(int argb) {
        int red = argb >> 16 & 0xff;
        int green = argb >> 8 & 0xff;
        int blue = argb & 0xff;
        boolean magenta = red > 150 && blue > 150 && green < 110;
        boolean cyan = green > 150 && blue > 150 && red < 110;
        return magenta || cyan;
    }

    /** Replaces the overlay pixels of {@code pixels}, a row-major ARGB image, in place. */
    static void clean(int[] pixels, int width, int height) {
        boolean[] overlay = new boolean[pixels.length];
        for (int i = 0; i < pixels.length; i++) overlay[i] = isOverlay(pixels[i]);
        int[] cleaned = pixels.clone();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                if (!overlay[index]) continue;
                int left = x;
                while (left >= 0 && overlay[y * width + left]) left--;
                int right = x;
                while (right < width && overlay[y * width + right]) right++;
                int up = y;
                while (up >= 0 && overlay[up * width + x]) up--;
                int down = y;
                while (down < height && overlay[down * width + x]) down++;
                // A meridian is filled from its sides, a parallel from above and below.
                boolean across = right - left <= down - up;
                int before = across ? (left >= 0 ? pixels[y * width + left] : -1) : (up >= 0 ? pixels[up * width + x] : -1);
                int after = across ? (right < width ? pixels[y * width + right] : -1) : (down < height ? pixels[down * width + x] : -1);
                double position = across ? (x - left) / (double) (right - left) : (y - up) / (double) (down - up);
                cleaned[index] = blend(before, after, position, pixels[index]);
            }
        }
        System.arraycopy(cleaned, 0, pixels, 0, pixels.length);
    }

    /** The grey between two pixels, or the one that exists; -1 marks a missing one. */
    private static int blend(int before, int after, double position, int fallback) {
        if (before == -1 && after == -1) return fallback;
        int start = grey(before == -1 ? after : before);
        int end = grey(after == -1 ? before : after);
        int value = (int) Math.round(start + (end - start) * position);
        return 0xff000000 | value << 16 | value << 8 | value;
    }

    private static int grey(int argb) {
        return ((argb >> 16 & 0xff) + (argb >> 8 & 0xff) + (argb & 0xff)) / 3;
    }
}
