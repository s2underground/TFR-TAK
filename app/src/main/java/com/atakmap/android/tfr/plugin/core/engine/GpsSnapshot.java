package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;

/** What the GPS page and map layer show: the daily grid held, and how it was fetched. */
public final class GpsSnapshot {

    public final long nowMs;
    /** The newest daily file held, or null before the first one. */
    public final DailyGrid grid;
    /** When it was downloaded (or saved, for a copy from the device). */
    public final long okMs;
    /** The last failure, or null. */
    public final String error;

    public GpsSnapshot(long nowMs, DailyGrid grid, long okMs, String error) {
        this.nowMs = nowMs;
        this.grid = grid;
        this.okMs = okMs;
        this.error = error;
    }

    /** True when the file is for a day more than three days ago (UTC). */
    public boolean old() {
        return grid != null
                && grid.date.compareTo(GpsMonitor.utcDate(nowMs - 3 * GpsMonitor.DAY_MS)) < 0;
    }
}
