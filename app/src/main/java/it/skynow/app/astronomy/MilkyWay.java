package it.skynow.app.astronomy;

import android.graphics.Bitmap;
import io.github.cosinekitty.astronomy.Astronomy;
import io.github.cosinekitty.astronomy.RotationMatrix;

/** The band of the Milky Way where it really is; its light is a soft model, not a photograph. */
final class MilkyWay {
    private static final int SIZE = 240;

    private MilkyWay() {}

    /** From directions seen from a place (north, west, up) to galactic ones. */
    static RotationMatrix galaxy(long second, double latitude, double longitude) {
        return BrightStar.sky(second, latitude, longitude).inverse().combine(Astronomy.rotationEqjGal());
    }

    /** A square around the round chart of the sky, to be tinted when drawn. */
    static Bitmap draw(long second, double latitude, double longitude) {
        RotationMatrix galaxy = galaxy(second, latitude, longitude);
        byte[] alpha = new byte[SIZE * SIZE];
        for (int row = 0; row < SIZE; row++) for (int column = 0; column < SIZE; column++) {
            double east = (column + .5) / SIZE * 2 - 1, north = 1 - (row + .5) / SIZE * 2, out = Math.hypot(east, north);
            if (out >= 1) continue;
            double level = Math.sin(Math.PI / 2 * out) / Math.max(out, 1e-9);
            double[] seen = BrightStar.rotate(galaxy, north * level, -east * level, Math.cos(Math.PI / 2 * out));
            double light = light(Math.toDegrees(Math.atan2(seen[1], seen[0])),
                    Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, seen[2])))));
            // It fades out towards the horizon.
            alpha[row * SIZE + column] = (byte) Math.round(255 * light * Math.min(1, (1 - out) * 14));
        }
        Bitmap band = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ALPHA_8);
        int stride = band.getRowBytes();
        byte[] rows = new byte[stride * SIZE];
        for (int row = 0; row < SIZE; row++) System.arraycopy(alpha, row * SIZE, rows, row * stride, SIZE);
        band.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(rows));
        return band;
    }

    /**
     * Brightness from 0 to 1 at a galactic longitude (from -180 to 180) and latitude: wider and brighter towards
     * the centre in Sagittarius, a little brighter in Cygnus, split by the dark rift between the two.
     */
    static double light(double longitude, double latitude) {
        double centre = Math.exp(-longitude * longitude / 3200);
        double cygnus = Math.exp(-(longitude - 78) * (longitude - 78) / 500);
        double width = 6.5 + 5 * centre + 1.2 * wave(longitude * 7) + .8 * wave(longitude * 17 + 40);
        double light = Math.exp(-latitude * latitude / (width * width)) * (.5 + .5 * centre + .22 * cygnus)
                * (1 + .12 * wave(longitude * 13 + latitude * 9));
        if (longitude > -15 && longitude < 85) {
            double rift = latitude - 1.5 - 1.5 * wave(longitude * 6);
            light *= 1 - .6 * Math.exp(-rift * rift / 5) * Math.min(1, Math.min(longitude + 15, 85 - longitude) / 15);
        }
        return Math.min(1, light);
    }

    private static double wave(double degrees) {
        return Math.sin(Math.toRadians(degrees));
    }
}
