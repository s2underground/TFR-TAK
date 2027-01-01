package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.nas.Advisory;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.nas.National;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Polls the FAA's national airspace status on its own thread: NAS Status
 * airport events and the Command Center advisories (today's and
 * yesterday's, UTC). Publishes immutable {@link NasSnapshot}s.
 *
 * <p>Hardening:
 * <ul>
 * <li>The advisories server answers "no advisories" / "NO Advisory." to
 * most requests at random: lists and texts are retried, an empty answer
 * never replaces a non-empty one, and a day's list only ever grows.</li>
 * <li>A failed or unreadable airport feed keeps the last good one (flagged
 * by its age).</li>
 * <li>{@code stop()} is honoured between requests.</li>
 * <li>Offline cache: every good raw answer is saved in the cache folder
 * (airports.json, list-&lt;date&gt;.html, text-&lt;date&gt;-&lt;n&gt;.html and
 * state.txt with the times they were fetched). At start-up the saved copy is
 * shown at once, marked {@link NasSnapshot#fromCache}, and never raises an
 * alert; the first live answer replaces it.</li>
 * </ul>
 */
public final class NasMonitor {

    public interface Source {
        byte[] airportEvents() throws IOException;

        byte[] advisoryList(int date) throws IOException;

        byte[] advisoryText(int date, int number) throws IOException;
    }

    public interface Listener {
        void onNas(NasSnapshot s);
    }

    public static final long POLL_MS = 5 * 60_000L;
    public static final long RETRY_MS = 2 * 60_000L;
    static final int LIST_TRIES = 8;
    static final int TEXT_TRIES = 6;
    static final long TRY_GAP_MS = 1200;
    static final String STATE = "state.txt";
    static final String AIRPORTS = "airports.json";
    static final int MAX_AIRPORTS_BYTES = 4 * 1024 * 1024;

    private final Scheduler sched;
    private final Source src;
    /** Offline cache folder, or null for none. */
    private final File dir;
    private volatile Listener listener;
    private volatile boolean stopped;

    // engine thread only
    private List<AirportEvent> airports = Collections.emptyList();
    private long airportsOkMs;
    private String airportsError;
    private final Map<Integer, List<Advisory>> lists = new HashMap<>();
    private final Map<String, Advisory.Text> texts = new HashMap<>();
    private final Map<String, Integer> textFails = new HashMap<>();
    private long advOkMs;
    private String advError;
    private final Set<String> seenNational = new HashSet<>();
    private boolean firstDone;
    /** Only the newest poll chain runs (a manual refresh starts a new one). */
    private int gen;
    private long lastPollMs = -1;

    public NasMonitor(Scheduler sched, Source src) {
        this(sched, src, null);
    }

    public NasMonitor(Scheduler sched, Source src, File cacheDir) {
        this.sched = sched;
        this.src = src;
        this.dir = cacheDir;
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
                    loadCache();
                } finally {
                    poll(++gen);
                }
            }
        });
    }

    /** Manual refresh; ignored within 30 s of the last poll. */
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

    public void stop() {
        stopped = true;
    }

    /** One poll; reschedules itself. Engine thread. */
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
                }, ok ? POLL_MS : RETRY_MS);
        }
    }

    /** One look at both sources; false if it should be repeated soon. */
    private boolean look() {
        boolean ok = true;
        try {
            byte[] b = src.airportEvents();
            if (stopped)
                return ok;
            airports = AirportEvent.parse(b);
            airportsOkMs = sched.now();
            airportsError = null;
            save(AIRPORTS, b);
        } catch (IOException | AirportEvent.ParseException
                | RuntimeException e) {
            airportsError = "Airport status: " + describe(e);
            ok = false;
        }
        if (stopped)
            return ok;
        long now = sched.now();
        int today = Advisory.dateOf(now);
        int yesterday = Advisory.dateOf(now - 24 * 3600_000L);
        // Keep only today's and yesterday's advisories.
        lists.keySet().retainAll(java.util.Arrays.asList(today, yesterday));
        for (java.util.Iterator<String> it = texts.keySet().iterator(); it
                .hasNext();) {
            String k = it.next();
            if (!k.startsWith(today + "-") && !k.startsWith(yesterday + "-"))
                it.remove();
        }
        for (java.util.Iterator<String> it = textFails.keySet().iterator(); it
                .hasNext();) {
            String k = it.next();
            if (!k.startsWith(today + "-") && !k.startsWith(yesterday + "-"))
                it.remove();
        }
        prune(today, yesterday);
        boolean gotToday = fetchList(today);
        if (!lists.containsKey(yesterday))
            fetchList(yesterday);
        if (gotToday) {
            advOkMs = sched.now();
            advError = null;
        } else {
            advError = "Command Center advisories: no answer from the FAA "
                    + "server (it often answers empty; retrying)";
            ok = false;
        }
        // Texts of national advisories, newest first, a few per poll.
        List<Advisory> nat = new ArrayList<>();
        for (List<Advisory> l : lists.values())
            for (Advisory a : l)
                if (a.nationalKind() != null && !texts.containsKey(a.key()))
                    nat.add(a);
        int budget = 6;
        for (Advisory a : nat) {
            if (stopped || budget-- <= 0)
                break;
            Integer fails = textFails.get(a.key());
            if (fails != null && fails >= 3)
                continue; // 18 tries over three polls: leave it
            Advisory.Text t = fetchText(a);
            if (t != null)
                texts.put(a.key(), t);
            else
                textFails.put(a.key(), fails == null ? 1 : fails + 1);
        }
        if (stopped)
            return ok;
        saveState();
        publish(false);
        return ok;
    }

    private boolean fetchList(int date) {
        for (int i = 0; i < LIST_TRIES && !stopped; i++) {
            try {
                byte[] raw = src.advisoryList(date);
                List<Advisory> l = Advisory.parseList(raw, date);
                if (l != null) {
                    List<Advisory> old = lists.get(date);
                    // A day's list only grows; a shorter answer is ignored.
                    if (old == null || l.size() >= old.size()) {
                        lists.put(date, l);
                        save("list-" + date + ".html", raw);
                    }
                    return true;
                }
            } catch (IOException | RuntimeException e) {
                // retry
            }
            sched.pause(TRY_GAP_MS);
        }
        return false;
    }

    private Advisory.Text fetchText(Advisory a) {
        for (int i = 0; i < TEXT_TRIES && !stopped; i++) {
            try {
                byte[] raw = src.advisoryText(a.date, a.number);
                Advisory.Text t = Advisory.parseText(raw, a.date);
                if (t != null && (t.header.contains(" " + three(a.number))
                        || t.header.contains(" " + a.number + " "))) {
                    save("text-" + a.date + "-" + a.number + ".html", raw);
                    return t;
                }
            } catch (IOException | RuntimeException e) {
                // retry
            }
            sched.pause(TRY_GAP_MS);
        }
        return null;
    }

    private static String three(int n) {
        return n < 10 ? "00" + n : n < 100 ? "0" + n : String.valueOf(n);
    }

    /**
     * @param fromCache true for the saved copy at start-up: no event in it
     *     counts as seen or new, so the first live poll decides what alerts.
     */
    private void publish(boolean fromCache) {
        long now = sched.now();
        List<Advisory> all = new ArrayList<>();
        for (List<Advisory> l : lists.values())
            all.addAll(l);
        List<National.Event> nat = National.active(all,
                new National.Texts() {
                    @Override
                    public Advisory.Text get(Advisory a) {
                        return texts.get(a.key());
                    }
                }, now);
        List<National.Event> fresh = new ArrayList<>();
        if (!fromCache) {
            for (National.Event e : nat) {
                if (e.cancelled)
                    continue;
                if (seenNational.add(e.advisory.key()) && firstDone)
                    fresh.add(e);
            }
            firstDone = true;
        }
        NasSnapshot s = new NasSnapshot(now, airports, airportsOkMs,
                airportsError, nat, advOkMs, advError, fresh, fromCache);
        Listener l = listener;
        if (l != null && !stopped)
            l.onNas(s);
    }

    // ---- offline cache (engine thread) ----

    private void save(String name, byte[] raw) {
        if (dir == null)
            return;
        try {
            AtomicFiles.write(new File(dir, name), raw);
        } catch (IOException | RuntimeException e) {
            // A full or read-only disk only loses the offline copy.
        }
    }

    private void saveState() {
        if (dir == null || (airportsOkMs <= 0 && advOkMs <= 0))
            return;
        try {
            AtomicFiles.write(new File(dir, STATE),
                    (airportsOkMs + " " + advOkMs)
                            .getBytes(StandardCharsets.US_ASCII));
        } catch (IOException | RuntimeException e) {
            // as above
        }
    }

    /** Deletes saved lists and texts that are not today's or yesterday's. */
    private void prune(int today, int yesterday) {
        String[] names = dir == null ? null : dir.list();
        if (names == null)
            return;
        for (String n : names) {
            if (!n.startsWith("list-") && !n.startsWith("text-"))
                continue;
            if (n.startsWith("list-" + today)
                    || n.startsWith("list-" + yesterday)
                    || n.startsWith("text-" + today + "-")
                    || n.startsWith("text-" + yesterday + "-"))
                continue;
            AtomicFiles.delete(new File(dir, n));
        }
    }

    /**
     * Loads the saved copy, if any, and publishes it marked as from the
     * cache. A damaged or future-dated copy is ignored (the live poll that
     * follows replaces it either way).
     */
    void loadCache() {
        if (dir == null || !dir.isDirectory())
            return;
        boolean any = false;
        try {
            byte[] st = AtomicFiles.read(new File(dir, STATE), 256);
            if (st == null)
                return;
            String[] p = new String(st, StandardCharsets.US_ASCII).trim()
                    .split(" ");
            long aOk = Long.parseLong(p[0]);
            long vOk = Long.parseLong(p[1]);
            long now = sched.now();
            // Saved "in the future": the clock was wrong then or is now.
            if (aOk > now + 3600_000L || vOk > now + 3600_000L)
                return;
            // Read before the time is checked, as 1.2 does: an unreadable
            // file drops the whole saved copy even when its time is 0.
            byte[] ap = AtomicFiles.read(new File(dir, AIRPORTS), MAX_AIRPORTS_BYTES);
            if (ap != null && aOk > 0) {
                airports = AirportEvent.parse(ap);
                airportsOkMs = aOk;
                any = true;
            }
            int today = Advisory.dateOf(now);
            int yesterday = Advisory.dateOf(now - 24 * 3600_000L);
            for (int d : new int[] {today, yesterday}) {
                byte[] lb = AtomicFiles.read(new File(dir, "list-" + d + ".html"),
                        Advisory.MAX_LIST_BYTES);
                List<Advisory> l = lb == null ? null : Advisory.parseList(lb, d);
                if (l == null)
                    continue;
                lists.put(d, l);
                any = true;
                for (Advisory a : l) {
                    if (a.nationalKind() == null)
                        continue;
                    byte[] tb = AtomicFiles.read(new File(dir,
                            "text-" + d + "-" + a.number + ".html"),
                            Advisory.MAX_TEXT_BYTES);
                    Advisory.Text t = tb == null ? null : Advisory.parseText(tb, d);
                    if (t != null)
                        texts.put(a.key(), t);
                }
            }
            if (any && !lists.isEmpty())
                advOkMs = vOk;
        } catch (AirportEvent.ParseException | IOException | RuntimeException e) {
            // Keep whatever loaded before the damaged file.
        }
        if (any && !stopped)
            publish(true);
    }

    private static String describe(Throwable e) {
        String m = e.getMessage();
        return e.getClass().getSimpleName()
                + (m == null || m.length() > 80 ? "" : ": " + m);
    }
}
