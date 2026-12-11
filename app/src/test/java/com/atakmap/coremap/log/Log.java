package com.atakmap.coremap.log;

import java.util.ArrayList;
import java.util.List;

/**
 * Test stand-in for ATAK's logger, which is not on the unit-test classpath:
 * lets the pane goldens run the pane's error path. Keeps what was logged.
 */
public final class Log {

    public static final List<String> LOGGED = new ArrayList<>();

    private Log() {
    }

    public static int e(String tag, String msg, Throwable t) {
        LOGGED.add("E " + tag + ": " + msg + " (" + t + ")");
        return 0;
    }

    public static int e(String tag, String msg) {
        LOGGED.add("E " + tag + ": " + msg);
        return 0;
    }

    public static int w(String tag, String msg, Throwable t) {
        LOGGED.add("W " + tag + ": " + msg + " (" + t + ")");
        return 0;
    }

    public static int w(String tag, String msg) {
        LOGGED.add("W " + tag + ": " + msg);
        return 0;
    }

    public static int d(String tag, String msg) {
        return 0;
    }

    public static int i(String tag, String msg) {
        return 0;
    }
}
