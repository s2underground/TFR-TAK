package com.atakmap.android.tfr.plugin.atak;

import com.atakmap.android.maps.MapView;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.port.MapControl;
import com.atakmap.android.util.ATAKUtilities;
import com.atakmap.coremap.maps.coords.GeoBounds;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.atakmap.map.CameraController;

import java.util.List;

/** ATAK's map view behind the core's MapControl port (1.2's calls). */
public final class AtakMap implements MapControl {

    private final MapView mapView;

    public AtakMap(MapView mapView) {
        this.mapView = mapView;
    }

    @Override
    public double[] bounds() {
        try {
            GeoBounds b = mapView.getBounds();
            if (b == null)
                return null;
            return new double[] { b.getSouth(), b.getWest(), b.getNorth(), b.getEast() };
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public double resolution() {
        return mapView.getMapResolution();
    }

    @Override
    public LatLon center() {
        try {
            GeoPoint c = mapView.getCenterPoint().get();
            return c == null ? null : new LatLon(c.getLatitude(), c.getLongitude());
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public void panTo(double lat, double lon) {
        CameraController.Programmatic.panTo(mapView.getRenderer3(), new GeoPoint(lat, lon),
                true);
    }

    @Override
    public boolean fit(List<LatLon> points) {
        GeoPoint[] g = new GeoPoint[points.size()];
        for (int i = 0; i < g.length; i++)
            g[i] = new GeoPoint(points.get(i).lat, points.get(i).lon);
        return ATAKUtilities.scaleToFit(mapView, g, mapView.getWidth(), mapView.getHeight());
    }
}
