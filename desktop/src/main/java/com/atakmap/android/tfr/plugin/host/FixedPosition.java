package com.atakmap.android.tfr.plugin.host;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.port.PositionSource;

/**
 * Own position for a host with no GPS: one the user sets (or none). Any
 * thread.
 */
public final class FixedPosition implements PositionSource {

    private volatile LatLon at;

    public FixedPosition(LatLon at) {
        this.at = at;
    }

    @Override
    public LatLon self() {
        return at;
    }

    /** null: position unknown. */
    public void set(LatLon at) {
        this.at = at;
    }
}
