package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Keeps yesterday's worldwide GPS-quality file (1.2). Checks hourly, and
 * downloads only when the file held is older than yesterday (UTC), so a
 * device fetches one shared ~90 KB file a day and sends nothing about the
 * user. The last good file is kept on the device for offline use.
 */
public final class GpsMonitor {

    /** Where the file comes from (real: raw.githubusercontent.com). */
    public interface Source {
        byte[] latest() throws IOException;
    }

    public interface Listener {
        void onGps(GpsSnapshot s);
    }

    public static final long CHECK_MS = 60 * 60_000L;
    static final long DAY_MS = 24 * 60 * 60_000L;
    /** Radius of the area stoplight on the GPS page. */
    public static final int RADIUS_NM = 150;
    static final String FILE = "latest.json.gz";
    /** When {@link #FILE} was downloaded, in ms (decimal text). */
    static final String OK_FILE = "ok.txt";

    private final Scheduler sched;
    private final Source src;
    private final File dir;
    private volatile Listener listener;
    private volatile boolean stopped;

    // Engine thread only.
    private DailyGrid grid;
    private long okMs;
    private String error;
    private int gen;
    private long lastTryMs = -1;

    public GpsMonitor(Scheduler sched, Source src, File dir) {
        this.sched = sched;
        this.src = src;
        this.dir = dir;
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void start() {
        stopped = false;
        sched.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    load();
                    publish();
                } finally {
                    check(++gen, false);
                }
            }
        });
    }

    /** Download now, even if the file held is current (at most once a minute). */
    public void refreshNow() {
        sched.execute(new Runnable() {
            @Override
            public void run() {
                if (stopped) {
                    return;
                }
                if (lastTryMs >= 0 && Tuning.within(sched.now(), lastTryMs, Tuning.TICK_MS)) {
                    return;
                }
                check(++gen, true);
            }
        });
    }

    public void stop() {
        stopped = true;
    }

    static String utcDate(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }

    /** True if there is no file, or it is for a day before yesterday (UTC). */
    static boolean due(DailyGrid g, long now) {
        return g == null || g.date.compareTo(utcDate(now - DAY_MS)) < 0;
    }

    void check(final int g, boolean force) {
        if (stopped || g != gen) {
            return;
        }
        try {
            look(force);
        } finally { // whatever happened: it must not be the last look
            if (!stopped) {
                sched.schedule(new Runnable() {
                    @Override
                    public void run() {
                        check(g, false);
                    }
                }, CHECK_MS);
            }
        }
    }

    private void look(boolean force) {
        long now = sched.now();
        if (force || due(grid, now)) {
            lastTryMs = now;
            try {
                byte[] b = src.latest();
                DailyGrid d = DailyGrid.parse(b);
                if (stopped) {
                    return;
                }
                error = null;
                // Never replace a newer file with an older one (a stale mirror).
                if (grid == null || d.date.compareTo(grid.date) >= 0) {
                    grid = d;
                    okMs = sched.now();
                    save(b);
                }
            } catch (DailyGrid.ParseException | IOException | RuntimeException e) {
                error = "GPS file: " + describe(e)
                        + (grid != null ? "; using the copy on this device" : "");
            }
            publish();
        }
    }

    private void load() {
        if (dir == null) {
            return;
        }
        File f = new File(dir, FILE);
        try {
            byte[] b = AtomicFiles.read(f, DailyGrid.MAX_GZ);
            if (b == null) {
                return;
            }
            grid = DailyGrid.parse(b);
            okMs = savedAt(f);
        } catch (DailyGrid.ParseException | IOException | RuntimeException e) {
            AtomicFiles.quarantine(f, sched.now());
        }
    }

    /**
     * When the file held was downloaded: {@code ok.txt} (written with it since
     * core refactor step 5), else the file's own date, which is all a copy
     * saved by 1.2 has. The date is a fallback only, as a copy or restore of
     * the folder changes it.
     */
    private long savedAt(File f) {
        try {
            byte[] b = AtomicFiles.read(new File(dir, OK_FILE), 64);
            if (b != null) {
                long t = Long.parseLong(new String(b, StandardCharsets.US_ASCII).trim());
                if (t > 0) {
                    return t;
                }
            }
        } catch (IOException | NumberFormatException e) {
            // fall through to the file's date
        }
        return f.lastModified();
    }

    private void save(byte[] b) {
        if (dir == null) {
            return;
        }
        try {
            AtomicFiles.write(new File(dir, FILE), b);
            AtomicFiles.write(new File(dir, OK_FILE),
                    Long.toString(okMs).getBytes(StandardCharsets.US_ASCII));
        } catch (IOException e) {
            error = "Could not save the GPS file for offline use.";
        }
    }

    private void publish() {
        Listener l = listener;
        if (l != null && !stopped) {
            l.onGps(new GpsSnapshot(sched.now(), grid, okMs, error));
        }
    }

    private static String describe(Throwable e) {
        String m = e.getMessage();
        return e.getClass().getSimpleName() + (m == null || m.length() > 80 ? "" : ": " + m);
    }
}
