package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.json.JSONArray;
import com.atakmap.android.tfr.plugin.core.json.JSONException;
import com.atakmap.android.tfr.plugin.core.json.JSONObject;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.notice.NoticeList;
import com.atakmap.android.tfr.plugin.core.notice.PdfText;
import com.atakmap.android.tfr.plugin.core.region.AreaReader;
import com.atakmap.android.tfr.plugin.core.region.Atlas;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps notices up to date that are published as a list with one PDF each: the
 * FAA's overseas security notices (KICZ NOTAMs: "U.S. operators may not fly in
 * Cuban airspace...", which tfr.faa.gov never lists) and EASA's conflict zone
 * bulletins. A {@link Desk} knows how to read each.
 *
 * <p>The list is read every {@link Feed#pollMs}. A notice's PDF is read when it
 * is new or its entry changed, and again now and then in case it was replaced
 * under the same name. A notice that has left the list for two looks is
 * dropped. What was read is saved, and shown as a saved copy at the next
 * start until the source answers.
 */
public final class NoticeMonitor implements NoticeEngine {

    public interface Source {
        /** The list. */
        byte[] page() throws IOException;

        /** A notice's PDF, by the path in its list entry. */
        byte[] pdf(String path) throws IOException;
    }

    /** How to read one publisher's notices. */
    public interface Desk {
        Feed feed();

        /** Name of the saved copy. */
        String file();

        /** Whether this can be one of its ids. */
        boolean isId(String id);

        /** Sorts newer notices after older ones. */
        String order(String id);

        List<NoticeList.Link> list(byte[] page) throws IOException;

        /** An entry as saved on the device; its path is checked again. */
        NoticeList.Link saved(String id, String country, String title, String path,
                String stamp);

        Notice unread(NoticeList.Link l);

        Notice parse(NoticeList.Link l, String text, AreaReader regions) throws IOException;
    }

    /** After a failure. */
    public static final long RETRY_MS = 5 * 60_000L;
    /** Between two PDF requests. */
    static final long GAP_MS = 250;
    /** A notice in force for up to {@link #SHORT_MS} is read again this often... */
    static final long REREAD_SHORT_MS = 6 * 3600_000L;
    static final long SHORT_MS = 30 * 24 * 3600_000L;
    /** ...and the others this often. */
    static final long REREAD_LONG_MS = 7 * 24 * 3600_000L;
    /** A PDF that failed this many times running is tried less often. */
    static final int FAST_TRIES = 3;
    static final int MISSING_POLLS_TO_REMOVE = 2;
    static final int MAX_FILE = 4 * 1024 * 1024;

    private static final class Entry {
        NoticeList.Link link;
        Notice notice;
        /** The text the notice was read from; null if never read. */
        String text;
        long readMs;
        String error;
        /** Listed when the list was first read. */
        boolean first;
        int fails;
        long failMs;
        int missing;
    }

    private final Desk desk;
    private final Atlas atlas;
    private final Scheduler sched;
    private final Source src;
    private final File dir;
    private volatile Listener listener;
    private volatile boolean stopped;

    // engine thread only
    private Map<String, Entry> entries = new LinkedHashMap<>();
    private long okMs;
    private String error;
    private boolean fromCache;
    /** Only the newest poll chain runs (a manual refresh starts a new one). */
    private int gen;
    private long lastPollMs = -1;

    /** @param cacheDir offline copy, or null for none */
    public NoticeMonitor(Desk desk, Atlas atlas, Scheduler sched, Source src, File cacheDir) {
        this.desk = desk;
        this.atlas = atlas;
        this.sched = sched;
        this.src = src;
        this.dir = cacheDir;
    }

    @Override
    public Feed feed() {
        return desk.feed();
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

    /** One look; reschedules itself. */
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
                }, ok ? desk.feed().pollMs : RETRY_MS);
        }
    }

    /** Reads the list and the PDFs that are due; false if any should be retried soon. */
    private boolean look() {
        boolean ok = true;
        try {
            List<NoticeList.Link> links = desk.list(src.page());
            if (stopped)
                return true;
            merge(links);
            okMs = sched.now();
            error = null;
            fromCache = false;
            publish();
        } catch (IOException | RuntimeException | OutOfMemoryError | StackOverflowError e) {
            error = desk.feed().publisher + " list: " + describe(e);
            ok = false;
        }
        if (stopped)
            return ok;
        if (ok)
            ok = readDue();
        if (stopped)
            return ok;
        if (okMs == lastPollMs || !entries.isEmpty())
            save();
        publish();
        return ok;
    }

    /** Takes over the page's list: its order, new notices, and the ones that left. */
    private void merge(List<NoticeList.Link> links) {
        Map<String, Entry> now = new LinkedHashMap<>();
        for (NoticeList.Link l : links) {
            Entry e = entries.get(l.id);
            if (e == null) {
                e = new Entry();
                e.notice = desk.unread(l);
                e.first = okMs <= 0;
            } else if (!same(e.link, l)) {
                e.readMs = 0;
                e.fails = 0;
            }
            e.link = l;
            e.missing = 0;
            now.put(l.id, e);
        }
        for (Map.Entry<String, Entry> old : entries.entrySet())
            if (!now.containsKey(old.getKey())
                    && ++old.getValue().missing < MISSING_POLLS_TO_REMOVE)
                now.put(old.getKey(), old.getValue());
        entries = now;
    }

    private static boolean same(NoticeList.Link a, NoticeList.Link b) {
        return a.title.equals(b.title) && a.country.equals(b.country)
                && a.stamp.equals(b.stamp)
                && (a.path == null ? b.path == null : a.path.equals(b.path));
    }

    /** Reads the PDFs that are due, newest notices first; false if any should be retried soon. */
    private boolean readDue() {
        List<Entry> due = new ArrayList<>();
        for (Entry e : entries.values())
            if (e.missing == 0 && isDue(e, sched.now()))
                due.add(e);
        Collections.sort(due, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                return desk.order(b.link.id).compareTo(desk.order(a.link.id));
            }
        });
        boolean ok = true;
        boolean first = true;
        for (Entry e : due) {
            if (!first)
                sched.pause(GAP_MS);
            first = false;
            if (stopped)
                return ok;
            try {
                if (e.link.path == null)
                    throw new IOException("the list has no PDF for it");
                String text = PdfText.extract(src.pdf(e.link.path));
                e.notice = desk.parse(e.link, text, atlas.reader());
                e.text = text;
                e.readMs = sched.now();
                e.error = null;
                e.fails = 0;
            } catch (IOException | RuntimeException | OutOfMemoryError | StackOverflowError x) {
                e.error = (e.text == null ? "Could not be read: "
                        : "Could not be read again (showing the earlier copy): ") + describe(x);
                e.failMs = sched.now();
                if (++e.fails < FAST_TRIES)
                    ok = false;
            }
            if (stopped)
                return ok;
            publish();
        }
        return ok;
    }

    static boolean isDue(Entry e, long now) {
        if (e.fails >= FAST_TRIES)
            return now - e.failMs >= REREAD_SHORT_MS || now < e.failMs;
        if (e.fails > 0 || e.readMs <= 0 || e.text == null || now < e.readMs)
            return true;
        Notice n = e.notice;
        boolean brief = n.fromMs <= 0 || n.toMs <= 0
                || n.toMs != Schedule.FOREVER && n.toMs - n.fromMs <= SHORT_MS;
        return now - e.readMs >= (brief ? REREAD_SHORT_MS : REREAD_LONG_MS);
    }

    private void publish() {
        Listener l = listener;
        if (l == null || stopped)
            return;
        List<NoticeSnapshot.Item> items = new ArrayList<>();
        for (Entry e : entries.values())
            items.add(new NoticeSnapshot.Item(e.notice, e.error, e.missing > 0, e.first));
        String problem = error == null && atlas.failed()
                ? "The built-in region outlines could not be read: areas given in words are "
                        + "not drawn." : error;
        l.onNotices(new NoticeSnapshot(desk.feed(), sched.now(), items, okMs, 0, problem,
                fromCache));
    }

    // ---- offline copy (engine thread) ----

    private void save() {
        if (dir == null || okMs <= 0)
            return;
        try {
            JSONArray a = new JSONArray();
            for (Entry e : entries.values()) {
                JSONObject o = new JSONObject();
                o.put("id", e.link.id);
                o.put("country", e.link.country);
                o.put("title", e.link.title);
                if (e.link.path != null)
                    o.put("path", e.link.path);
                if (!e.link.stamp.isEmpty())
                    o.put("stamp", e.link.stamp);
                if (e.text != null) {
                    o.put("text", e.text);
                    o.put("readMs", e.readMs);
                }
                a.put(o);
            }
            JSONObject all = new JSONObject();
            all.put("okMs", okMs);
            all.put("notices", a);
            AtomicFiles.write(new File(dir, desk.file()), all.toString().getBytes(
                    StandardCharsets.UTF_8));
        } catch (IOException | JSONException | RuntimeException e) {
            // A full or read-only disk only loses the offline copy.
        }
    }

    /** The saved copy, if there is a good one; anything odd in it is skipped. */
    private void load() {
        if (dir == null)
            return;
        File f = new File(dir, desk.file());
        try {
            byte[] b = AtomicFiles.read(f, MAX_FILE);
            if (b == null)
                return;
            JSONObject all = new JSONObject(new String(b, StandardCharsets.UTF_8));
            long at = all.optLong("okMs", 0);
            JSONArray a = all.optJSONArray("notices");
            // Saved "in the future": the clock was wrong then or is now.
            if (at <= 0 || at > sched.now() + 3600_000L || a == null)
                return;
            Map<String, Entry> m = new LinkedHashMap<>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                String id = o == null ? null : o.optString("id");
                if (!desk.isId(id))
                    continue;
                String path = o.optString("path", null);
                Entry e = new Entry();
                e.link = desk.saved(id, o.optString("country"), o.optString("title"), path,
                        o.optString("stamp"));
                e.notice = desk.unread(e.link);
                String text = o.optString("text", null);
                if (text != null) {
                    try {
                        e.notice = desk.parse(e.link, text, atlas.reader());
                        e.text = text;
                        e.readMs = o.optLong("readMs", 0);
                    } catch (IOException | RuntimeException x) {
                        // read it again from its publisher
                    }
                }
                m.put(id, e);
            }
            if (m.isEmpty())
                return;
            entries = m;
            okMs = at;
            fromCache = true;
            publish();
        } catch (IOException | JSONException | RuntimeException | OutOfMemoryError
                | StackOverflowError e) {
            AtomicFiles.quarantine(f, sched.now());
        }
    }

    private static String describe(Throwable e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() || m.length() > 100 ? e.getClass().getSimpleName() : m;
    }
}
