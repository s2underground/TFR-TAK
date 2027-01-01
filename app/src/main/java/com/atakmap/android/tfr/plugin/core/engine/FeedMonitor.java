package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Keeps notices up to date that come as whole files: the NGA's daily
 * memorandums, the UK's NOTAM list, the weather warnings and the GPS test
 * schedule. A {@link Reader} knows the files of each source. One file that
 * fails keeps its last good copy and is named in the error; the others go
 * on. Files are saved as they came, and read again at the next start.
 */
public final class FeedMonitor implements NoticeEngine {

    public interface Source {
        /** One file, by its place in {@link Reader#parts}. */
        byte[] part(int part) throws IOException;
    }

    /** How to read one source's files. */
    public interface Reader {
        Feed feed();

        /** What to call each file in an error: {"SIGMETs worldwide", ...}. */
        String[] parts();

        /** Largest file accepted. */
        int maxBytes();

        /** @throws IOException if the file is not what it should be */
        List<Notice> read(int part, byte[] file, long now) throws IOException;

        /** When the publisher made this file; 0 if it doesn't say. */
        long madeMs(int part, byte[] file, long now) throws IOException;
    }

    /** After a failure. */
    public static final long RETRY_MS = 5 * 60_000L;
    /** Between two files of a source. */
    static final long GAP_MS = 250;

    private static final class Part {
        List<Notice> notices;
        /** What was in it when it was first read. */
        final Set<String> first = new HashSet<>();
        long okMs, madeMs;
        String error;
    }

    private final Reader reader;
    private final Scheduler sched;
    private final Source src;
    private final File dir;
    private volatile Listener listener;
    private volatile boolean stopped;

    // engine thread only
    private final Part[] parts;
    private boolean fromCache;
    /** Only the newest poll chain runs (a manual refresh starts a new one). */
    private int gen;
    private long lastPollMs = -1;

    /** @param cacheDir offline copy, or null for none */
    public FeedMonitor(Reader reader, Scheduler sched, Source src, File cacheDir) {
        this.reader = reader;
        this.sched = sched;
        this.src = src;
        this.dir = cacheDir;
        parts = new Part[reader.parts().length];
        for (int i = 0; i < parts.length; i++)
            parts[i] = new Part();
    }

    @Override
    public Feed feed() {
        return reader.feed();
    }

    @Override
    public void setListener(Listener l) {
        listener = l;
    }

    @Override
    public void start() {
        stopped = false;
        sched.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    load();
                } finally {
                    poll(++gen);
                }
            }
        });
    }

    @Override
    public void refreshNow() {
        sched.execute(new Runnable() {
            @Override
            public void run() {
                if (lastPollMs >= 0 && Tuning.within(sched.now(), lastPollMs, 30_000L))
                    return;
                poll(++gen);
            }
        });
    }

    @Override
    public void stop() {
        stopped = true;
    }

    /** One look at every file; reschedules itself. */
    void poll(final int g) {
        if (stopped || g != gen)
            return;
        lastPollMs = sched.now();
        boolean ok = false;
        try {
            ok = look();
        } finally { // whatever happened: it must not be the last look
            if (!stopped)
                sched.schedule(new Runnable() {
                    @Override
                    public void run() {
                        poll(g);
                    }
                }, ok ? reader.feed().pollMs : RETRY_MS);
        }
    }

    /** Reads every file and tells the listener; false if any failed. */
    private boolean look() {
        boolean ok = true, any = false;
        for (int i = 0; i < parts.length; i++) {
            if (i > 0)
                sched.pause(GAP_MS);
            if (stopped)
                return ok;
            Part p = parts[i];
            try {
                byte[] file = src.part(i);
                long now = sched.now();
                List<Notice> n = reader.read(i, file, now);
                if (p.okMs <= 0)
                    for (Notice x : n)
                        p.first.add(x.id);
                p.notices = n;
                p.madeMs = reader.madeMs(i, file, now);
                p.okMs = now;
                p.error = null;
                any = true;
                save(i, file, now);
            } catch (IOException | RuntimeException | OutOfMemoryError | StackOverflowError e) {
                p.error = describe(e);
                ok = false;
            }
        }
        if (any)
            fromCache = false;
        publish();
        return ok;
    }

    private void publish() {
        Listener l = listener;
        if (l == null || stopped)
            return;
        List<NoticeSnapshot.Item> items = new ArrayList<>();
        long okMs = Long.MAX_VALUE, madeMs = Long.MAX_VALUE;
        List<String> failed = new ArrayList<>();
        String why = "";
        for (int i = 0; i < parts.length; i++) {
            Part p = parts[i];
            okMs = Math.min(okMs, p.okMs);
            if (p.madeMs > 0)
                madeMs = Math.min(madeMs, p.madeMs);
            if (p.error != null) {
                failed.add(reader.parts()[i]);
                why = p.error;
            }
            for (Notice n : p.notices == null ? Collections.<Notice>emptyList() : p.notices)
                items.add(new NoticeSnapshot.Item(n, null, false, p.first.contains(n.id)));
        }
        String error = null;
        if (!failed.isEmpty()) {
            StringBuilder b = new StringBuilder(reader.feed().publisher);
            if (failed.size() < parts.length)
                for (int i = 0; i < failed.size(); i++)
                    b.append(i == 0 ? " " : ", ").append(failed.get(i));
            error = b.append(": ").append(why).toString();
        }
        l.onNotices(new NoticeSnapshot(reader.feed(), sched.now(), items, okMs,
                madeMs == Long.MAX_VALUE ? 0 : madeMs, error, fromCache));
    }

    // ---- offline copy (engine thread): 8 bytes of time, then the file ----

    private File file(int part) {
        return new File(dir, reader.feed().name().toLowerCase(java.util.Locale.US) + "-" + part
                + ".dat");
    }

    private void save(int part, byte[] file, long now) {
        if (dir == null)
            return;
        try {
            ByteBuffer b = ByteBuffer.allocate(8 + file.length);
            b.putLong(now).put(file);
            AtomicFiles.write(file(part), b.array());
        } catch (IOException | RuntimeException e) {
            // A full or read-only disk only loses the offline copy.
        }
    }

    private void load() {
        if (dir == null)
            return;
        boolean any = false;
        for (int i = 0; i < parts.length; i++) {
            File f = file(i);
            try {
                byte[] b = AtomicFiles.read(f, reader.maxBytes() + 8);
                if (b == null || b.length < 8)
                    continue;
                long at = ByteBuffer.wrap(b).getLong();
                // Saved "in the future": the clock was wrong then or is now.
                if (at <= 0 || at > sched.now() + 3600_000L)
                    continue;
                byte[] file = java.util.Arrays.copyOfRange(b, 8, b.length);
                // dates without a year are read as of when the file came
                parts[i].notices = reader.read(i, file, at);
                parts[i].madeMs = reader.madeMs(i, file, at);
                parts[i].okMs = at;
                any = true;
            } catch (IOException | RuntimeException | OutOfMemoryError | StackOverflowError e) {
                AtomicFiles.quarantine(f, sched.now());
            }
        }
        if (any) {
            fromCache = true;
            publish();
        }
    }

    private static String describe(Throwable e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() || m.length() > 100 ? e.getClass().getSimpleName() : m;
    }
}
