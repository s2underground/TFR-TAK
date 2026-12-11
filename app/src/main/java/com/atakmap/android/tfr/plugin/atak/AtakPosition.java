package com.atakmap.android.tfr.plugin.atak;

import com.atakmap.android.maps.MapView;
import com.atakmap.android.maps.Marker;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.port.PositionSource;
import com.atakmap.coremap.maps.coords.GeoPoint;

/** Your position: ATAK's self marker, when it has a real fix (not 0,0). */
public final class AtakPosition implements PositionSource {

    private final MapView mapView;

    public AtakPosition(MapView mapView) {
        this.mapView = mapView;
    }

    @Override
    public LatLon self() {
        if (mapView == null)
            return null;
        Marker m = mapView.getSelfMarker();
        if (m == null)
            return null;
        GeoPoint p = m.getPoint();
        if (p == null || !p.isValid()
                || (p.getLatitude() == 0 && p.getLongitude() == 0))
            return null;
        return new LatLon(p.getLatitude(), p.getLongitude());
    }
}
