package com.s2underground.tfrtak.takx;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.port.PositionSource;

import gov.tak.api.location.ILocationProviderManager;
import gov.tak.api.maps.coords.GeoPoint;
import gov.tak.api.maps.coords.GeoPointMetaData;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Your position from TAK-X (a GPS receiver, or a location set in TAK-X);
 * none when TAK-X has none, as ATAK without a fix.
 */
final class TakxPosition implements PositionSource {

    private static final Logger LOG = LoggerFactory.getLogger(TakxPosition.class);

    private final ILocationProviderManager locations;

    TakxPosition(ILocationProviderManager locations) {
        this.locations = locations;
    }

    @Override
    public LatLon self() {
        if (locations == null)
            return null;
        try {
            GeoPointMetaData m = locations.getCurrentLocation();
            GeoPoint p = m == null ? null : m.get();
            // 0, 0 is what TAK-X reports before it has any position
            if (p == null || !p.isValid() || p.getLatitude() == 0 && p.getLongitude() == 0)
                return null;
            LatLon l = new LatLon(p.getLatitude(), p.getLongitude());
            return l.isValid() ? l : null;
        } catch (RuntimeException | LinkageError e) {
            LOG.debug("no position from TAK-X", e);
            return null;
        }
    }
}
