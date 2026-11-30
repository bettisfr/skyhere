package it.skynow.app.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import it.skynow.app.R;

/** A conditions tile inflated from {@code sky_gauge_tile.xml}: title, reading, detail line and a gauge. */
public final class GaugeTile {
    public final LinearLayout root;
    /** The title row; actions such as a map button can be added after the title. */
    public final LinearLayout heading;
    /** The reading, detail and gauge, without the title. */
    public final LinearLayout content;
    public final TextView reading;
    public final TextView detail;

    public GaugeTile(Context context, String title) {
        root = (LinearLayout) LayoutInflater.from(context).inflate(R.layout.sky_gauge_tile, null, false);
        heading = root.findViewById(R.id.tile_heading);
        content = root.findViewById(R.id.tile_content);
        reading = root.findViewById(R.id.tile_reading);
        detail = root.findViewById(R.id.tile_detail);
        ((TextView) root.findViewById(R.id.tile_title)).setText(title);
    }

    public GaugeTile reading(CharSequence value) {
        reading.setText(value);
        return this;
    }

    /** Shows {@code text} under the reading, or hides the line when it is null. */
    public GaugeTile detail(CharSequence text) {
        detail.setText(text);
        detail.setVisibility(text == null ? View.GONE : View.VISIBLE);
        return this;
    }

    /** Adds the gauge at the end of the reading row, {@code width} by {@code height} pixels. */
    public GaugeTile gauge(View gauge, int width, int height) {
        content.addView(gauge, new LinearLayout.LayoutParams(width, height));
        return this;
    }
}
