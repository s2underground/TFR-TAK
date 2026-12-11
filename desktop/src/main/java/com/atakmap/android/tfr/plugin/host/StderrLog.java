package com.atakmap.android.tfr.plugin.host;

import com.atakmap.android.tfr.plugin.core.port.Log;

import java.io.PrintStream;

/** The core's error log on a stream (standard error by default). */
public final class StderrLog implements Log {

    private final String tag;
    private final PrintStream out;

    public StderrLog(String tag) {
        this(tag, System.err);
    }

    public StderrLog(String tag, PrintStream out) {
        this.tag = tag;
        this.out = out;
    }

    @Override
    public void e(String message, Throwable t) {
        synchronized (out) {
            out.println(tag + ": " + message);
            if (t != null)
                t.printStackTrace(out);
        }
    }
}
