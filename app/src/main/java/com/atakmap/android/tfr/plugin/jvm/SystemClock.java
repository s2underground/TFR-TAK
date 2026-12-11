package com.atakmap.android.tfr.plugin.jvm;

import com.atakmap.android.tfr.plugin.core.port.Clock;

import java.util.TimeZone;

/** The device's clock and time zone, for any Java host (ATAK, desktop, TAK-X). */
public final class SystemClock implements Clock {

    @Override
    public long now() {
        return System.currentTimeMillis();
    }

    @Override
    public TimeZone zone() {
        return TimeZone.getDefault();
    }
}
