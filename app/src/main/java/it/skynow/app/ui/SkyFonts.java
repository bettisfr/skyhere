package it.skynow.app.ui;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import it.skynow.app.R;

/** The bundled Roboto for text drawn on a canvas, which does not follow the theme's font. */
public final class SkyFonts {
    private static Typeface regular;

    private SkyFonts() {}

    public static synchronized Typeface regular(Context context) {
        if (regular == null) regular = context.getResources().getFont(R.font.roboto_regular);
        return regular;
    }

    /** An anti-aliased paint with the app's font, for gauges and charts. */
    public static Paint paint(Context context) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(regular(context));
        return paint;
    }
}
