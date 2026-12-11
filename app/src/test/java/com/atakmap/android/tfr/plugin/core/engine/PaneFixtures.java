package com.atakmap.android.tfr.plugin.core.engine;

/** Test access to snapshot parts the engines normally make. */
public final class PaneFixtures {

    private PaneFixtures() {
    }

    public static AirspaceSnapshot.Status status(boolean on, int count, long okMs,
            String error, String note) {
        return new AirspaceSnapshot.Status(on, count, okMs, error, note);
    }
}
