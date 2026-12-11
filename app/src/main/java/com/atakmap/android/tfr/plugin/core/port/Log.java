package com.atakmap.android.tfr.plugin.core.port;

/** The host's log (ATAK: com.atakmap.coremap.log.Log, tag "TfrPlugin"). */
public interface Log {
    /** Something failed and was skipped; the plugin carries on. */
    void e(String message, Throwable t);
}
