package com.atakmap.android.tfr.plugin.core.port;

/**
 * System notifications (ATAK: the notification tray). The host never throws
 * back: a notification that cannot be shown is logged.
 */
public interface Notifier {

    /**
     * Posts or replaces notification {@code id}: red (urgent) or yellow,
     * a title and one line.
     */
    void post(int id, boolean red, String title, String message);
}
