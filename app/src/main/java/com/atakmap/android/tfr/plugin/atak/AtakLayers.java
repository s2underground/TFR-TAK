package com.atakmap.android.tfr.plugin.atak;

import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.port.MapLayers;

import java.util.List;

/** The plugin's five ATAK map groups behind the core's MapLayers port. */
public final class AtakLayers implements MapLayers {

    private final MapLayer tfrs;
    private final MapLayer notices;
    private final MapLayer zones;
    private final ShapeGroup airspace;
    private final ShapeGroup gps;

    public AtakLayers(MapLayer tfrs, MapLayer notices, MapLayer zones, ShapeGroup airspace,
            ShapeGroup gps) {
        this.tfrs = tfrs;
        this.notices = notices;
        this.zones = zones;
        this.airspace = airspace;
        this.gps = gps;
    }

    @Override
    public void tfrs(Overlays.TfrMap map) {
        tfrs.apply(map);
    }

    @Override
    public void notices(Overlays.TfrMap map) {
        notices.apply(map);
    }

    @Override
    public void zones(Overlays.TfrMap map) {
        zones.apply(map);
    }

    @Override
    public void labelsVisible(boolean on) {
        tfrs.setLabelsVisible(on);
        notices.setLabelsVisible(on);
        zones.setLabelsVisible(on);
    }

    @Override
    public void airspace(List<OverlayShape> shapes) {
        airspace.apply(shapes);
    }

    @Override
    public void gps(List<OverlayShape> shapes) {
        gps.apply(shapes);
    }

    /** Removes the groups from the map (the plugin's stop). */
    public void dispose() {
        tfrs.dispose();
        notices.dispose();
        zones.dispose();
        airspace.dispose();
        gps.dispose();
    }
}
