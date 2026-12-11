package com.atakmap.android.tfr.plugin.core.port;

import com.atakmap.android.tfr.plugin.core.LatLon;

import java.util.List;

/** Host service: the host's map view, and moving it. */
public interface MapControl {

    /**
     * The view as {south, west, north, east} in degrees, west greater than
     * east when it crosses 180°; null if the host can't tell.
     */
    double[] bounds();

    /** Metres per screen pixel at the view's centre. */
    double resolution();

    /** The view's centre, or null if the host can't tell. */
    LatLon center();

    /** Pans the view to a point, keeping the zoom. */
    void panTo(double lat, double lon);

    /** Zooms the view to fit the points; false if it couldn't. */
    boolean fit(List<LatLon> points);
}
