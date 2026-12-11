package com.atakmap.android.tfr.plugin.core.overlay;

import java.util.Collections;
import java.util.List;

/**
 * One map label drawn by the host on its own (not as a shape's label), so
 * it can stay readable inside an extruded TFR box in a tilted 3D view. It
 * is shown while any of its shapes is shown and its box spans at least
 * {@link #minSpanDp} on screen (the box's diagonal, projected, so it is
 * right in tilted views too).
 */
public final class OverlayLabel {

    public final String id;
    public final String text;
    /** Where the label sits, on the ground. */
    public final double lat, lon;
    /** The box whose on-screen size decides whether it is shown. */
    public final double south, west, north, east;
    /** The shapes it names. */
    public final List<String> shapeIds;
    /** Minimum on-screen span of the box, in density-independent pixels. */
    public final double minSpanDp;

    public OverlayLabel(String id, String text, double lat, double lon,
            double south, double west, double north, double east,
            List<String> shapeIds, double minSpanDp) {
        this.id = id;
        this.text = text;
        this.lat = lat;
        this.lon = lon;
        this.south = south;
        this.west = west;
        this.north = north;
        this.east = east;
        this.shapeIds = Collections.unmodifiableList(shapeIds);
        this.minSpanDp = minSpanDp;
    }

    /** Changes when anything a host draws or decides by changes. */
    public String signature() {
        return text + "|" + lat + "|" + lon + "|" + south + "|" + west + "|"
                + north + "|" + east + "|" + shapeIds + "|" + minSpanDp;
    }
}
