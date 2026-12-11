package com.atakmap.android.tfr.plugin.host;

import com.atakmap.android.tfr.plugin.core.engine.Scheduler;
import com.atakmap.android.tfr.plugin.core.port.Clock;

import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Time for the recorded test data: the wall clock moved back to when the
 * data was recorded, running on from there, and able to skip ahead (the
 * FAA servers refuse a refresh within 30 s of the last look, and the
 * national status changes at the next poll). One instance for the
 * session's clock and all four engines.
 */
public final class DemoTime {

    private final AtomicLong offsetMs;
    private final TimeZone zone;

    /** Reads {@code startMs} now. */
    public DemoTime(long startMs, TimeZone zone) {
        this.offsetMs = new AtomicLong(startMs - System.currentTimeMillis());
        this.zone = zone;
    }

    public long now() {
        return System.currentTimeMillis() + offsetMs.get();
    }

    /** Moves the time forward by {@code ms}. */
    public void skip(long ms) {
        offsetMs.addAndGet(ms);
    }

    /** The session's clock. */
    public Clock clock() {
        return new Clock() {
            @Override
            public long now() {
                return DemoTime.this.now();
            }

            @Override
            public TimeZone zone() {
                return zone;
            }
        };
    }

    /**
     * An engine scheduler on this time, with no pauses between requests:
     * they only spare the FAA's servers, and the demo asks none.
     */
    Scheduler scheduler(final Scheduler real) {
        return new Scheduler() {
            @Override
            public long now() {
                return real.now() + offsetMs.get();
            }

            @Override
            public void execute(Runnable r) {
                real.execute(r);
            }

            @Override
            public void schedule(Runnable r, long delayMs) {
                real.schedule(r, delayMs);
            }

            @Override
            public void pause(long ms) {
                // nothing to spare
            }

            @Override
            public void shutdown() {
                real.shutdown();
            }
        };
    }
}
