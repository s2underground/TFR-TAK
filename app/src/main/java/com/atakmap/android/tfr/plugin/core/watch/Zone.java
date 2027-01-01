package com.atakmap.android.tfr.plugin.core.watch;

import com.atakmap.android.tfr.plugin.core.LatLon;

/** An alert zone: a circle the user put somewhere, watched as their own surroundings are. */
public final class Zone {

    /** Stays the same when it is renamed, moved or resized: "z3". */
    public final String id;
    public final String name;
    public final LatLon at;
    /** Radius, nautical miles. */
    public final int nm;
    /** Whether new notices in it are alerted to. */
    public final boolean alerts;

    public Zone(String id, String name, LatLon at, int nm, boolean alerts) {
        this.id = id;
        this.name = name;
        this.at = at;
        this.nm = nm;
        this.alerts = alerts;
    }

    public Zone named(String n) {
        return new Zone(id, n, at, nm, alerts);
    }

    public Zone at(LatLon p) {
        return new Zone(id, name, p, nm, alerts);
    }

    public Zone sized(int radiusNm) {
        return new Zone(id, name, at, radiusNm, alerts);
    }

    public Zone alerting(boolean on) {
        return new Zone(id, name, at, nm, on);
    }

    /** Changes when anything about it does. */
    @Override
    public String toString() {
        return id + " '" + name + "' " + at.lat + "," + at.lon + " " + nm + " NM"
                + (alerts ? "" : " (no alerts)");
    }
}
