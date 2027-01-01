package com.atakmap.android.tfr.plugin.golden;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.app.Alerts;
import com.atakmap.android.tfr.plugin.core.app.TfrApp;
import com.atakmap.android.tfr.plugin.core.app.TfrSession;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceStore;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Scheduler;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.engine.TfrEngine;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.core.port.Log;
import com.atakmap.android.tfr.plugin.core.port.MapControl;
import com.atakmap.android.tfr.plugin.core.port.MapLayers;
import com.atakmap.android.tfr.plugin.core.port.Notifier;
import com.atakmap.android.tfr.plugin.core.port.PaneHost;
import com.atakmap.android.tfr.plugin.core.port.PositionSource;
import com.atakmap.android.tfr.plugin.core.port.Settings;
import com.atakmap.android.tfr.plugin.core.port.UiThread;
import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.android.tfr.plugin.core.screen.Pages;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;

/**
 * Core refactor step 5b: the plugin's session (core/app/TfrSession) driven
 * through fake ports in virtual time, with the engines serving the golden
 * fixtures: start, pane, map moves and taps, every switch, alerts, refresh,
 * a draw failure, stop. Every call the session makes to its host is logged
 * in order (repeats counted), so a desktop or TAK-X host sees exactly what
 * the ATAK plugin gets. golden/session.txt.
 */
public class SessionGoldenTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    static final long SEC = 1000L, MIN = 60 * SEC;
    /** On the edge of 6/4857 (8NM SW Monticello, GA), first posted in the Nov 3 list. */
    static final LatLon ON_6_4857 = new LatLon(33.225032, -83.791667);
    /** 18 NM north of YUL, which gets a ground stop in the 22:49Z airport file. */
    static final LatLon NEAR_YUL = new LatLon(45.7657, -73.7455);

    @Test
    public void session() throws Exception {
        Golden.check("session.txt", text());
    }

    String text() throws Exception {
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK golden: the plugin's session through fake ports (core refactor 5b)\n");
        b.append("# inputs: the golden fixtures (TFR 2026-11-02 and -03, NAS 2026-11-13, synthetic\n");
        b.append("# airspace pages, GPS 2026-11-12); view = DC area until moved;\n");
        b.append("# (xN) = N identical calls in a row; (these K lines xN) = a block repeated\n");
        tfrDay(b);
        nasEvening(b);
        return b.toString();
    }

    private TfrSession session(VirtualScheduler v, File dir, Sources src, Host h) {
        for (String d : new String[] { "tfr", "nas", "airspace", "gps" })
            new File(dir, d).mkdirs();
        return new TfrSession(new TfrSession.Engines(
                new TfrEngine(own(v), src.faa, new File(dir, "tfr")),
                new NasMonitor(own(v), src.nas, new File(dir, "nas")),
                new AirspaceStore(own(v), src.air, new File(dir, "airspace")),
                new GpsMonitor(own(v), src.gps, new File(dir, "gps"))),
                new TfrSession.Ports(h, h, h, h, h, h, h, h, h));
    }

    /** Nov 2-3: TFRs, airspace, GPS, the pane, map moves and taps, every switch. */
    private void tfrDay(StringBuilder b) throws Exception {
        b.append("\n##### Nov 2-3: TFRs, map, pane\n");
        VirtualScheduler v = new VirtualScheduler(Fixtures.utc("2026-11-02T12:30"));
        Sources src = new Sources(v);
        Host h = new Host(v);
        TfrSession s = session(v, tmp.newFolder(), src, h);

        s.start();
        v.advance(60 * SEC);
        step(b, "start (saved switches: none; no position)", h, src);

        s.showPane();
        v.advance(SEC);
        step(b, "toolbar: open the pane", h, src);

        for (int i = 0; i < 5; i++) {
            s.mapMoved();
            v.advance(50);
        }
        v.advance(SEC);
        step(b, "map moves 5 times in 0.25 s (one look at the view)", h, src);

        h.note("> security TFRs only, then all");
        s.setSecurityOnly(true);
        s.setSecurityOnly(false);
        h.note("> TFRs off the map, then on");
        s.setMapVisible(false);
        s.setMapVisible(true);
        h.note("> labels off, then on");
        s.setLabelsVisible(false);
        s.setLabelsVisible(true);
        h.note("> show ended TFRs");
        s.setShowEnded(true);
        h.note("> collapse Upcoming");
        s.setCollapsed(Rows.Box.UPCOMING, true);
        h.note("collapsed? Upcoming " + s.isCollapsed(Rows.Box.UPCOMING) + ", Ended "
                + s.isCollapsed(Rows.Box.ENDED));
        v.advance(SEC);
        step(b, "pane switches", h, src);

        s.setGpsLayer(true);
        v.advance(SEC);
        step(b, "GPS quality layer on", h, src);

        s.setAirLayer(AirLayer.RESTRICTED, true);
        v.advance(10 * SEC);
        step(b, "restricted areas on", h, src);

        s.setAirLayer(AirLayer.UAS_GRID, true);
        v.advance(10 * SEC);
        step(b, "drone grid on (asks for the view's tiles)", h, src);

        s.setAirLayer(AirLayer.RESTRICTED, false);
        s.refreshAirspace();
        v.advance(10 * SEC);
        step(b, "restricted areas off, airspace refresh", h, src);

        h.view = new double[] { 53.5, 18.0, 56.0, 23.0 };
        s.mapMoved();
        v.advance(10 * SEC);
        step(b, "map moved to the Baltic (degraded GPS squares in view)", h, src);

        String tfr = h.lastTfrs.shapes.get(0).id;
        String air = h.lastAir.get(0).id;
        String gps = h.lastGps.get(0).id;
        for (String uid : new String[] { tfr, air, gps, "some-other-item", null }) {
            h.note("> tap " + uid);
            s.mapTapped(uid);
        }
        v.advance(SEC);
        step(b, "map taps: a TFR, an airspace area, a GPS square, others", h, src);

        String id = Overlays.tapOwner(tfr);
        h.note("go to " + id + ": " + s.goTo(id));
        h.note("go to 9/9999: " + s.goTo("9/9999"));
        s.zoomTo(38.8, -77.1, 38.9, -77.0);
        s.panTo(38.85, -77.05);
        h.note("where (no position) = " + s.where());
        h.self = ON_6_4857;
        h.note("where = " + s.where() + ", self = " + s.self());
        s.onPage(Pages.PAGE_TFRS);
        step(b, "pane: go to, zoom, pan, where (position set on 6/4857)", h, src);

        h.pane.userCloses();
        v.advance(SEC);
        src.faa.set = GoldenSnapshotTest.SETS[1];
        v.advance(10 * MIN);
        step(b, "user closes the pane; Nov 3 list arrives (new TFR at your position)", h, src);

        s.refresh();
        v.advance(30 * SEC);
        step(b, "pane refresh button (pane closed)", h, src);

        s.showPane();
        v.advance(SEC);
        step(b, "toolbar: open the pane again (built once, fed the latest)", h, src);

        h.failResolution = true;
        s.mapMoved();
        v.advance(SEC);
        h.failResolution = false;
        step(b, "the map can't give its resolution (draws skipped, logged)", h, src);

        h.canShow = false;
        h.note("toolbar with no UI service: " + s.showPane());
        h.canShow = true;
        step(b, "no pane possible", h, src);

        s.stop();
        v.advance(SEC);
        step(b, "stop", h, src);
        s.mapMoved();
        s.mapTapped(tfr);
        h.note("toolbar after stop: " + s.showPane());
        v.advance(2 * GpsMonitor.CHECK_MS);
        step(b, "after stop: map move, tap, toolbar, 2 hours (nothing)", h, src);
        b.append("\nsaved settings ").append(h.saved).append('\n');
    }

    /**
     * Nov 13 evening: national events and airport closures as notifications,
     * then a restart offline: the saved copy is shown and never alerts.
     */
    private void nasEvening(StringBuilder b) throws Exception {
        b.append("\n##### Nov 13 evening: national airspace alerts, restart offline\n");
        VirtualScheduler v = new VirtualScheduler(Fixtures.utc("2026-11-13T22:50"));
        File dir = tmp.newFolder();
        Sources src = new Sources(v);
        src.faa.set = GoldenSnapshotTest.SETS[1];
        Host h = new Host(v);
        h.self = NEAR_YUL;
        TfrSession s = session(v, dir, src, h);
        s.start();
        v.advance(60 * SEC);
        step(b, "start, 18 NM from YUL", h, src);

        s.showPane();
        v.advance(SEC);
        step(b, "toolbar: open the pane", h, src);

        src.nas.list = "adv_list_2300Z.html";
        src.nas.airports = "airport-events_2249Z.json";
        v.advance(Fixtures.utc("2026-11-13T23:00") - v.now + NasMonitor.POLL_MS);
        step(b, "23:00Z list (nationwide ground stop) and 22:49Z airport file (YUL ground stop)",
                h, src);

        s.stop();
        step(b, "stop", h, src);

        VirtualScheduler v2 = new VirtualScheduler(v.now + 10 * MIN);
        Sources down = new Sources(v2);
        down.faa.down = true;
        down.nas.down = true;
        down.air.down = true;
        down.gps.down = true;
        Host h2 = new Host(v2);
        h2.saved.putAll(h.saved);
        h2.self = NEAR_YUL;
        TfrSession s2 = session(v2, dir, down, h2);
        s2.start();
        v2.advance(60 * SEC);
        s2.showPane();
        v2.advance(SEC);
        step(b, "restart 10 min later, offline: the saved copies, no alerts", h2, down);
        s2.stop();
    }

    private static void step(StringBuilder b, String what, Host h, Sources src) {
        b.append("\n=== ").append(what).append('\n');
        b.append("requests: ").append(src.take()).append('\n');
        for (String l : compress(h.lines))
            b.append(l).append('\n');
        h.lines.clear();
    }

    /**
     * Runs of the same line, or of the same few lines (the engines republish
     * every minute), written once with a count.
     */
    static List<String> compress(List<String> in) {
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < in.size()) {
            int bestK = 1, bestN = 1;
            for (int k = 1; k <= 4 && i + k <= in.size(); k++) {
                int n = 1;
                while (i + (n + 1) * k <= in.size()
                        && in.subList(i + n * k, i + (n + 1) * k).equals(in.subList(i, i + k)))
                    n++;
                if (n > 1 && n * k > bestN * bestK) {
                    bestK = k;
                    bestN = n;
                }
            }
            if (bestN == 1)
                out.add(in.get(i));
            else if (bestK == 1)
                out.add(in.get(i) + "  (x" + bestN + ")");
            else {
                out.addAll(in.subList(i, i + bestK));
                out.add("  (these " + bestK + " lines x" + bestN + ")");
            }
            i += bestK * bestN;
        }
        return out;
    }

    /**
     * One engine's own scheduler on the shared virtual clock: shutting it
     * down (TfrEngine.stop does) drops its queued tasks, as an executor's
     * would, and leaves the others running.
     */
    static Scheduler own(final VirtualScheduler v) {
        return new Scheduler() {
            boolean shut;

            @Override
            public long now() {
                return v.now();
            }

            @Override
            public void execute(Runnable r) {
                schedule(r, 0);
            }

            @Override
            public void schedule(final Runnable r, long delayMs) {
                if (shut)
                    return;
                v.schedule(new Runnable() {
                    @Override
                    public void run() {
                        if (!shut)
                            r.run();
                    }
                }, delayMs);
            }

            @Override
            public void pause(long ms) {
                v.pause(ms);
            }

            @Override
            public void shutdown() {
                shut = true;
            }
        };
    }

    /** The engines' fixture sources (from GoldenSnapshotTest); requests counted per step. */
    static final class Sources {
        final GoldenSnapshotTest.SetFaa faa;
        final GoldenSnapshotTest.NasSrc nas;
        final GoldenSnapshotTest.AirSrc air;
        final GoldenSnapshotTest.GpsSrc gps;

        Sources(VirtualScheduler v) {
            faa = new GoldenSnapshotTest.SetFaa(GoldenSnapshotTest.SETS[0], v);
            nas = new GoldenSnapshotTest.NasSrc(v);
            air = new GoldenSnapshotTest.AirSrc(v);
            gps = new GoldenSnapshotTest.GpsSrc(v);
        }

        /** "tfr list 1, tfr detail 54, ..." since the last call; "none" if nothing. */
        String take() {
            Map<String, Integer> n = new TreeMap<>();
            count(n, "tfr", faa.log);
            count(n, "nas", nas.log);
            count(n, "air", air.log);
            count(n, "gps", gps.log);
            if (n.isEmpty())
                return "none";
            StringBuilder b = new StringBuilder();
            for (Map.Entry<String, Integer> e : n.entrySet())
                b.append(b.length() == 0 ? "" : ", ").append(e.getKey()).append(' ')
                        .append(e.getValue());
            return b.toString();
        }

        /** "+12s detail 6/4199 (down)" counts as "tfr detail (down)". */
        private static void count(Map<String, Integer> n, String who, List<String> log) {
            for (String l : log) {
                String[] w = l.split(" ");
                String k = who + " " + w[1] + (l.endsWith("(down)") ? " (down)" : "");
                Integer c = n.get(k);
                n.put(k, c == null ? 1 : c + 1);
            }
            log.clear();
        }
    }

    /** Every port, logging each call. */
    static final class Host implements Settings, PositionSource, Notifier, Clock, UiThread,
            MapControl, MapLayers, PaneHost, Log {
        final VirtualScheduler v;
        final List<String> lines = new ArrayList<>();
        final Map<String, Object> saved = new TreeMap<>();
        LatLon self;
        boolean canShow = true, failResolution;
        double[] view = { 38.85, -77.1, 38.95, -76.95 };
        double mpp = 60;
        FakePane pane;
        Overlays.TfrMap lastTfrs, lastNotices, lastZones;
        /** What the user types when asked; null: they call it off. */
        String typed;
        LatLon center = new LatLon(38.9, -77.05);
        List<OverlayShape> lastAir, lastGps;

        Host(VirtualScheduler v) {
            this.v = v;
        }

        void log(String l) {
            lines.add(l);
        }

        void note(String l) {
            log(l);
        }

        // Settings

        @Override
        public boolean getBoolean(String key, boolean def) {
            Object o = saved.get(key);
            boolean r = o == null ? def : (Boolean) o;
            log("setting " + key + " -> " + r);
            return r;
        }

        @Override
        public void putBoolean(String key, boolean value) {
            saved.put(key, value);
            log("save " + key + " = " + value);
        }

        @Override
        public int getInt(String key, int def) {
            Object o = saved.get(key);
            int r = o == null ? def : (Integer) o;
            log("setting " + key + " -> " + r);
            return r;
        }

        @Override
        public void putInt(String key, int value) {
            saved.put(key, value);
            log("save " + key + " = " + value);
        }

        @Override
        public String getString(String key, String def) {
            Object o = saved.get(key);
            String r = o == null ? def : (String) o;
            log("setting " + key + " -> '" + r + "'");
            return r;
        }

        @Override
        public void putString(String key, String value) {
            saved.put(key, value);
            log("save " + key + " = " + value);
        }

        // PositionSource (asked often; not logged)

        @Override
        public LatLon self() {
            return self;
        }

        // Notifier

        @Override
        public void post(int id, boolean red, String title, String message) {
            log("notify base+" + (id - Alerts.NOTIFY_BASE) + (red ? " red " : " yellow ")
                    + Dump.of(title) + " | " + Dump.of(message));
        }

        // Clock

        @Override
        public long now() {
            return v.now;
        }

        @Override
        public TimeZone zone() {
            return TimeZone.getTimeZone("UTC");
        }

        // UiThread: the same virtual thread as the engines (not logged)

        @Override
        public void post(Runnable r) {
            v.execute(r);
        }

        @Override
        public void postDelayed(Runnable r, long delayMs) {
            v.schedule(r, delayMs);
        }

        // MapControl: a view over the DC area, unless a step moves it

        @Override
        public double[] bounds() {
            log("map view?");
            return view.clone();
        }

        @Override
        public double resolution() {
            if (failResolution)
                throw new IllegalStateException("no resolution");
            return mpp;
        }

        @Override
        public LatLon center() {
            return center;
        }

        @Override
        public void panTo(double lat, double lon) {
            log(String.format(Locale.ROOT, "map pan to %.4f,%.4f", lat, lon));
        }

        @Override
        public boolean fit(List<LatLon> points) {
            log("map fit " + points.size() + " points, first " + points.get(0));
            return true;
        }

        // MapLayers

        @Override
        public void tfrs(Overlays.TfrMap map) {
            lastTfrs = map;
            log("draw TFRs: " + map.shapes.size() + " shapes, " + map.labels.size() + " labels");
        }

        @Override
        public void notices(Overlays.TfrMap map) {
            lastNotices = map;
            if (!map.shapes.isEmpty())
                log("map notices: " + map.shapes.size() + " shapes, " + map.labels.size()
                        + " labels");
        }

        @Override
        public void zones(Overlays.TfrMap map) {
            lastZones = map;
            log("draw zones: " + map.shapes.size() + " shapes, " + map.labels.size()
                    + " labels");
        }

        @Override
        public void labelsVisible(boolean on) {
            log("TFR labels " + (on ? "on" : "off"));
        }

        @Override
        public void airspace(List<OverlayShape> shapes) {
            if (!shapes.isEmpty())
                lastAir = shapes;
            log("draw airspace: " + shapes.size() + " shapes");
        }

        @Override
        public void gps(List<OverlayShape> shapes) {
            if (!shapes.isEmpty())
                lastGps = shapes;
            log("draw GPS: " + shapes.size() + " shapes");
        }

        // PaneHost

        @Override
        public boolean canShow() {
            return canShow;
        }

        @Override
        public Pane create(TfrApp.Host host, boolean onMap, boolean labels,
                boolean securityOnly, boolean showEnded, boolean gpsLayer) {
            log("pane built: onMap=" + onMap + " labels=" + labels + " securityOnly="
                    + securityOnly + " showEnded=" + showEnded + " gpsLayer=" + gpsLayer);
            pane = new FakePane(this);
            return pane;
        }

        @Override
        public void ask(String question, String text, Answer a) {
            log("ask '" + question + "' [" + text + "]: " + typed);
            a.text(typed);
        }

        // Log

        @Override
        public void e(String message, Throwable t) {
            log("log: " + message + " (" + t + ")");
        }
    }

    /** The pane, as the ATAK side pane behaves: visible from show() until closed. */
    static final class FakePane implements PaneHost.Pane {
        final Host h;
        boolean visible;
        PaneHost.Visibility v;

        FakePane(Host h) {
            this.h = h;
        }

        /** The user closes it (ATAK reports it on the UI thread). */
        void userCloses() {
            visible = false;
            v.changed(false);
        }

        @Override
        public void update(Snapshot s) {
            h.log("pane <- TFRs: " + s.items.size() + " items, new " + s.newIds);
        }

        @Override
        public void updateNas(NasSnapshot s) {
            h.log("pane <- NAS: " + s.airports.size() + " airport events, " + s.national.size()
                    + " national");
        }

        @Override
        public void updateGps(GpsSnapshot s) {
            h.log("pane <- GPS: " + (s.grid == null ? "no file" : s.grid.date));
        }

        @Override
        public void updateAirspace(AirspaceSnapshot s) {
            int n = 0;
            for (List<?> l : s.features.values())
                n += l.size();
            h.log("pane <- airspace: " + s.features.size() + " layers, " + n + " features");
        }

        @Override
        public void updateNotices(NoticeSnapshot s) {
            h.log("pane <- " + s.feed + ": " + s.items.size());
        }

        @Override
        public void showPage(int page) {
            h.log("pane page " + Pages.title(page));
        }

        @Override
        public void showDetail(String tfrId) {
            h.log("pane TFR detail " + tfrId);
        }

        @Override
        public void showAirDetail(String featureUid) {
            h.log("pane airspace detail " + featureUid);
        }

        @Override
        public void showNotice(String id) {
            h.log("pane notice detail " + id);
        }

        @Override
        public void showZone(String id) {
            h.log("pane zone " + id);
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        @Override
        public void show(PaneHost.Visibility v) {
            this.v = v;
            visible = true;
            h.log("pane shown");
        }

        @Override
        public void close() {
            visible = false;
            h.log("pane closed");
        }
    }
}
