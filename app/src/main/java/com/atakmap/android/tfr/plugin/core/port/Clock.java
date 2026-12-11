package com.atakmap.android.tfr.plugin.core.port;

import java.util.TimeZone;

/**
 * The host's clock and time zone. The core never reads either itself: the
 * host passes one in (ATAK and desktop: {@code jvm.SystemClock}), tests pass
 * a fixed one. Engines keep their own time through their Scheduler.
 */
public interface Clock {

    /** Current time, epoch ms. */
    long now();

    /** The zone times are shown in (the device's). */
    TimeZone zone();
}
