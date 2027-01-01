package com.atakmap.android.tfr.plugin.core.port;

import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;

import java.util.List;

/**
 * The plugin's map groups (ATAK: three atak/MapLayers and two atak/ShapeGroups).
 * Each call replaces what the group shows; the host touches only shapes
 * that changed.
 */
public interface MapLayers {

    /** The TFR group: shapes and their labels. */
    void tfrs(Overlays.TfrMap map);

    /** The airspace notices group: shapes and their labels, for the area on screen. */
    void notices(Overlays.TfrMap map);

    /** The alert zones group: circles and their names. */
    void zones(Overlays.TfrMap map);

    /** Whether the TFRs', notices' and zones' labels are drawn. */
    void labelsVisible(boolean on);

    /** The FAA airspace group. */
    void airspace(List<OverlayShape> shapes);

    /** The GPS quality group. */
    void gps(List<OverlayShape> shapes);
}
