package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Downloads, keeps and serves the permanent airspace layers (1.2).
 *
 * <p>Whole layers are fetched in pages when first switched on, saved under
 * {@code <dir>/<layer>/} (raw pages plus {@code ok.txt} = "time pages..."),
 * and refreshed weekly (checked every 6 hours). A failed refresh keeps the
 * copy held. The FAA publishes these on a 28/56-day cycle, so a week-old copy
 * is current enough, and the layers work offline.
 *
 * <p>The drone facility grid is too big to fetch whole: it is fetched per map
 * view in 0.25° tiles (at most 12 per view, only when zoomed in to about
 * 30 NM across), kept 28 days on the device and the last 48 in memory.
 *
 * <p>All work runs on the engine's scheduler thread; listeners get immutable
 * snapshots.
 */
public final class AirspaceStore {

    /** Where the pages come from (real: {@code ArcGisClient}). */
    public interface Source {
        byte[] page(AirLayer.Source s, int offset) throws IOException;

        byte[] box(AirLayer.Source s, double south, double west, double north,
                double east, int offset) throws IOException;
    }

    public interface Listener {
        void onAirspace(AirspaceSnapshot s);
    }

    public static final long REFRESH_MS = 7 * 24 * 3600_000L;
    public static final long RETRY_MS = 30 * 60_000L;
    static final long TICK_MS = 6 * 3600_000L;
    static final long DAY_MS = 24 * 3600_000L;
    static final int MAX_PAGES = 10;
    static final int MAX_FILE = AirFeature.MAX_BYTES;

    /** Drone grid tiles. */
    public static final double TILE_DEG = 0.25;
    /** The drone grid is shown only when the view is at most this tall. */
    public static final double GRID_MAX_SPAN_DEG = 0.6;
    public static final long TILE_MAX_AGE_MS = 28 * DAY_MS;
    static final int MAX_VIEW_TILES = 12;
    static final int MEM_TILES = 48;
    static final int MAX_TILE_FILES = 400;
    /** Extra pages fetched for one tile (the grid is dense near big airports). */
    static final int MAX_TILE_PAGES = 3;

    private final Scheduler sched;
    private final Source src;
    private final File dir;
    private volatile Listener listener;
    private volatile boolean stopped;

    // Engine thread only.
    private final Set<AirLayer> enabled = EnumSet.noneOf(AirLayer.class);
    private final Map<AirLayer, List<AirFeature>> features = new EnumMap<>(AirLayer.class);
    private final Map<AirLayer, Long> okMs = new EnumMap<>(AirLayer.class);
    private final Map<AirLayer, String> errors = new EnumMap<>(AirLayer.class);
    private final Map<AirLayer, Long> failedMs = new EnumMap<>(AirLayer.class);
    private final Map<String, List<AirFeature>> tiles =
            new LinkedHashMap<String, List<AirFeature>>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, List<AirFeature>> e) {
                    return size() > MEM_TILES;
                }
            };
    private List<AirFeature> gridInView = Collections.emptyList();
    private String gridNote = "";
    private double[] view;
    private boolean ticking;

    // Map view handoff from the UI thread: only the latest view is processed.
    private final Object viewLock = new Object();
    private double[] pendingView;
    private boolean viewQueued;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (stopped)
                return;
            try {
                update(false);
                publish();
            } finally { // whatever happened: it must not be the last look
                if (!stopped)
                    sched.schedule(this, TICK_MS);
            }
        }
    };

    public AirspaceStore(Scheduler sched, Source src, File dir) {
        this.sched = sched;
        this.src = src;
        this.dir = dir;
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void stop() {
        stopped = true;
    }

    /** The layers that are switched on. Layers switched off are dropped from memory. */
    public void setEnabled(Set<AirLayer> on) {
        final EnumSet<AirLayer> copy = on.isEmpty() ? EnumSet.noneOf(AirLayer.class)
                : EnumSet.copyOf(on);
        sched.execute(new Runnable() {
            @Override
            public void run() {
                if (stopped)
                    return;
                enabled.clear();
                enabled.addAll(copy);
                if (!ticking) {
                    ticking = true;
                    sched.schedule(tick, TICK_MS);
                }
                for (AirLayer l : AirLayer.values()) {
                    if (!enabled.contains(l) && !l.tiled())
                        features.remove(l);
                }
                publish();
                update(false);
                if (enabled.contains(AirLayer.UAS_GRID)) {
                    grid();
                } else {
                    gridInView = Collections.emptyList();
                    gridNote = "";
                }
                publish();
            }
        });
    }

    /** Download every layer that is on again now, ignoring retry back-off. */
    public void refreshNow() {
        sched.execute(new Runnable() {
            @Override
            public void run() {
                if (stopped)
                    return;
                failedMs.clear();
                update(true);
                publish();
            }
        });
    }

    /** The map's visible box; drives the drone grid. Safe from any thread. */
    public void setView(double south, double west, double north, double east) {
        synchronized (viewLock) {
            pendingView = new double[] { south, west, north, east };
            if (viewQueued)
                return;
            viewQueued = true;
        }
        sched.execute(new Runnable() {
            @Override
            public void run() {
                synchronized (viewLock) {
                    view = pendingView;
                    viewQueued = false;
                }
                if (stopped || !enabled.contains(AirLayer.UAS_GRID))
                    return;
                grid();
                publish();
            }
        });
    }

    private void update(boolean force) {
        for (AirLayer l : AirLayer.values()) {
            if (stopped)
                return;
            if (!enabled.contains(l) || l.tiled())
                continue;
            if (!features.containsKey(l))
                load(l);
            long now = sched.now();
            Long ok = okMs.get(l);
            Long failed = failedMs.get(l);
            // A copy "from the future" (clock was wrong) is treated as due.
            boolean due = force || ok == null || now - ok > REFRESH_MS || ok > now + DAY_MS;
            if (due && (force || failed == null || !Tuning.within(now, failed, RETRY_MS))) {
                publish();
                download(l);
                publish();
            }
        }
    }

    private File layerDir(AirLayer l) {
        return new File(dir, l.name().toLowerCase(Locale.US));
    }

    private File pageFile(AirLayer l, int source, int page) {
        return new File(layerDir(l), "s" + source + "-p" + page + ".geojson");
    }

    /** Reads the saved copy of a layer, if there is a complete one. */
    private void load(AirLayer l) {
        File d = layerDir(l);
        try {
            byte[] okb = AtomicFiles.read(new File(d, "ok.txt"), 1024);
            if (okb == null)
                return;
            String[] parts = new String(okb, StandardCharsets.US_ASCII).trim().split(" ");
            long t = Long.parseLong(parts[0]);
            if (parts.length != l.sources.size() + 1)
                return;
            List<AirFeature> all = new ArrayList<>();
            for (int si = 0; si < l.sources.size(); si++) {
                int pages = Integer.parseInt(parts[si + 1]);
                for (int pi = 0; pi < pages && pi < MAX_PAGES; pi++) {
                    byte[] b = AtomicFiles.read(pageFile(l, si, pi), MAX_FILE);
                    if (b == null)
                        throw new IOException("missing page");
                    all.addAll(AirFeature.parse(b, l, l.name() + "-" + si + "-" + pi).features);
                }
            }
            features.put(l, Collections.unmodifiableList(all));
            okMs.put(l, t);
        } catch (AirFeature.ParseException | IOException | RuntimeException e) {
            errors.put(l, "Saved copy unreadable; downloading again.");
            AtomicFiles.quarantine(new File(d, "ok.txt"), sched.now());
        }
    }

    /** Fetches every page of every source; replaces the layer only if all succeed. */
    private void download(AirLayer l) {
        List<List<byte[]>> raw = new ArrayList<>();
        List<AirFeature> all = new ArrayList<>();
        for (int si = 0; si < l.sources.size(); si++) {
            try {
                AirLayer.Source s = l.sources.get(si);
                List<byte[]> pages = new ArrayList<>();
                int offset = 0;
                for (int pi = 0; pi < MAX_PAGES; pi++) {
                    if (stopped)
                        return;
                    byte[] b = src.page(s, offset);
                    AirFeature.Page p = AirFeature.parse(b, l, l.name() + "-" + si + "-" + pi);
                    pages.add(b);
                    all.addAll(p.features);
                    if (!p.more || p.features.isEmpty())
                        break;
                    offset += p.features.size();
                }
                raw.add(pages);
            } catch (AirFeature.ParseException | IOException | RuntimeException e) {
                failedMs.put(l, sched.now());
                errors.put(l, (features.containsKey(l)
                        ? "Update failed; using the copy on this device. "
                        : "Download failed. ") + describe(e));
                return;
            }
        }
        long now = sched.now();
        features.put(l, Collections.unmodifiableList(all));
        okMs.put(l, now);
        errors.remove(l);
        failedMs.remove(l);
        try {
            StringBuilder ok = new StringBuilder().append(now);
            for (int si = 0; si < raw.size(); si++) {
                for (int pi = 0; pi < raw.get(si).size(); pi++)
                    AtomicFiles.write(pageFile(l, si, pi), raw.get(si).get(pi));
                ok.append(' ').append(raw.get(si).size());
            }
            // ok.txt last: a copy only counts once every page is on disk.
            AtomicFiles.write(new File(layerDir(l), "ok.txt"),
                    ok.toString().getBytes(StandardCharsets.US_ASCII));
        } catch (IOException e) {
            errors.put(l, "Could not save for offline use.");
        }
    }

    /** Fills the drone grid for the current view. */
    private void grid() {
        AirLayer l = AirLayer.UAS_GRID;
        double[] v = view;
        if (v == null) {
            gridInView = Collections.emptyList();
            gridNote = "Waiting for the map.";
            return;
        }
        if (v[2] - v[0] > GRID_MAX_SPAN_DEG) {
            gridInView = Collections.emptyList();
            gridNote = "Zoom in to about 30 NM across to see drone ceilings.";
            return;
        }
        int s = (int) Math.floor(v[0] / TILE_DEG);
        int n = (int) Math.floor(v[2] / TILE_DEG);
        int w = (int) Math.floor(v[1] / TILE_DEG);
        int e = (int) Math.floor(v[3] / TILE_DEG);
        List<AirFeature> out = new ArrayList<>();
        int count = 0;
        int failed = 0;
        for (int i = s; i <= n; i++) {
            for (int j = w; j <= e && !stopped; j++) {
                if (++count > MAX_VIEW_TILES)
                    break;
                List<AirFeature> t = tile(l, i, j);
                if (t == null) {
                    failed++;
                    continue;
                }
                for (AirFeature f : t) {
                    if (f.intersects(v[0], v[1], v[2], v[3]))
                        out.add(f);
                }
            }
        }
        gridInView = Collections.unmodifiableList(out);
        gridNote = failed > 0 ? "Some of this area could not be downloaded."
                : out.isEmpty() ? "No drone ceilings here (not near an airport)." : "";
        if (failed > 0)
            errors.put(l, "Drone grid: download failed for " + failed + " tile(s).");
        else
            errors.remove(l);
    }

    /**
     * One grid tile: from memory or the device if fresh, else downloaded (up
     * to {@link #MAX_TILE_PAGES} pages). A tile is saved only when it fit in
     * one page. If the download fails, an older copy is used when there is
     * one; null means nothing is available.
     */
    private List<AirFeature> tile(AirLayer l, int i, int j) {
        String key = i + "_" + j;
        long now = sched.now();
        List<AirFeature> mem = tiles.get(key);
        File d = layerDir(l);

        // Newest saved copy: "<key>-<time>.geojson".
        File saved = null;
        long savedAt = 0;
        String[] names = d.list();
        if (names != null) {
            for (String name : names) {
                if (!name.startsWith(key + "-") || !name.endsWith(".geojson"))
                    continue;
                try {
                    long t = Long.parseLong(name.substring(key.length() + 1,
                            name.length() - ".geojson".length()));
                    if (t > savedAt) {
                        savedAt = t;
                        saved = new File(d, name);
                    }
                } catch (NumberFormatException ignored) {
                    // Not one of ours.
                }
            }
        }
        boolean fresh = saved != null && now - savedAt < TILE_MAX_AGE_MS
                && savedAt <= now + DAY_MS;
        if (mem != null && fresh)
            return mem;
        if (fresh) {
            try {
                List<AirFeature> f = AirFeature.parse(AtomicFiles.read(saved, MAX_FILE), l,
                        "grid-" + key).features;
                tiles.put(key, f);
                return f;
            } catch (AirFeature.ParseException | IOException | RuntimeException e) {
                AtomicFiles.delete(saved);
                saved = null;
            }
        }

        List<AirFeature> result = mem;
        double south = i * TILE_DEG;
        double west = j * TILE_DEG;
        try {
            AirLayer.Source s = l.sources.get(0);
            byte[] first = src.box(s, south, west, south + TILE_DEG, west + TILE_DEG, 0);
            AirFeature.Page p = AirFeature.parse(first, l, "grid-" + key);
            boolean complete = !p.more;
            List<AirFeature> all = new ArrayList<>(p.features);
            int offset = p.features.size();
            for (int page = 1; p.more && page < MAX_TILE_PAGES && !stopped; page++) {
                byte[] b = src.box(s, south, west, south + TILE_DEG, west + TILE_DEG, offset);
                p = AirFeature.parse(b, l, "grid-" + key + "-" + page);
                all.addAll(p.features);
                offset += p.features.size();
            }
            result = Collections.unmodifiableList(all);
            tiles.put(key, result);
            if (saved != null)
                AtomicFiles.delete(saved);
            if (complete)
                AtomicFiles.write(new File(d, key + "-" + now + ".geojson"), first);
            pruneTiles(d);
            return result;
        } catch (AirFeature.ParseException | IOException | RuntimeException e) {
            if (result != null)
                return result;
            if (saved == null)
                return null;
            // An old copy is better than nothing.
            try {
                return AirFeature.parse(AtomicFiles.read(saved, MAX_FILE), l,
                        "grid-" + key).features;
            } catch (AirFeature.ParseException | IOException | RuntimeException e2) {
                return null;
            }
        }
    }

    /** Keeps the newest {@link #MAX_TILE_FILES} tile files. */
    private void pruneTiles(File d) {
        String[] names = d.list();
        if (names == null || names.length <= MAX_TILE_FILES)
            return;
        List<File> files = new ArrayList<>();
        for (String n : names)
            files.add(new File(d, n));
        Collections.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(stamp(a), stamp(b));
            }
        });
        for (File f : files.subList(0, files.size() - MAX_TILE_FILES))
            AtomicFiles.delete(f);
    }

    /** The time in "<key>-<time>.geojson", or 0. */
    private static long stamp(File f) {
        String n = f.getName();
        int a = n.lastIndexOf('-');
        int b = n.lastIndexOf('.');
        if (a <= 0 || b <= a)
            return 0;
        try {
            return Long.parseLong(n.substring(a + 1, b));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void publish() {
        Listener li = listener;
        if (li == null || stopped)
            return;
        Map<AirLayer, AirspaceSnapshot.Status> st = new EnumMap<>(AirLayer.class);
        Map<AirLayer, List<AirFeature>> f = new EnumMap<>(AirLayer.class);
        for (AirLayer l : AirLayer.values()) {
            List<AirFeature> fs = l.tiled() ? gridInView : features.get(l);
            if (enabled.contains(l) && fs != null)
                f.put(l, fs);
            Long ok = okMs.get(l);
            st.put(l, new AirspaceSnapshot.Status(enabled.contains(l),
                    fs == null ? -1 : fs.size(), ok == null ? 0 : ok, errors.get(l),
                    l.tiled() ? gridNote : ""));
        }
        li.onAirspace(new AirspaceSnapshot(sched.now(), st, f));
    }

    private static String describe(Throwable e) {
        String m = e.getMessage();
        return e.getClass().getSimpleName() + (m == null || m.length() > 80 ? "" : ": " + m);
    }
}
