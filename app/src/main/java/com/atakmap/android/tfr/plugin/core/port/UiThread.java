package com.atakmap.android.tfr.plugin.core.port;

/**
 * The host's UI thread (ATAK: the main looper). The engines publish on their
 * own threads; the session hops here before it touches the map or the pane.
 */
public interface UiThread {
    /** Runs r on the UI thread, after what is already queued. */
    void post(Runnable r);

    /** Runs r on the UI thread in delayMs. */
    void postDelayed(Runnable r, long delayMs);
}
