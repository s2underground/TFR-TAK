package com.atakmap.android.tfr.plugin.atak;

import com.atakmap.android.tfr.plugin.core.port.Log;

/** ATAK's log behind the core's Log port. */
public final class AtakLog implements Log {

    private final String tag;

    public AtakLog(String tag) {
        this.tag = tag;
    }

    @Override
    public void e(String message, Throwable t) {
        com.atakmap.coremap.log.Log.e(tag, message, t);
    }
}
