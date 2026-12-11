package com.atakmap.android.tfr.plugin.core.port;

import com.atakmap.android.tfr.plugin.core.LatLon;

/** Where the user is (ATAK: the self marker). */
public interface PositionSource {

    /** Current own position, or null if unknown. */
    LatLon self();
}
