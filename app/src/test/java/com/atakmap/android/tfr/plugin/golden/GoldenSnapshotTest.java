package com.atakmap.android.tfr.plugin.golden;

import static org.junit.Assert.assertEquals;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.NotamId;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.TfrArea;
import com.atakmap.android.tfr.plugin.core.TfrListParser;
import com.atakmap.android.tfr.plugin.core.TfrXmlParser;
import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.app.Alerts;
import com.atakmap.android.tfr.plugin.core.app.Prefs;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceStore;
import com.atakmap.android.tfr.plugin.core.engine.FaaClient;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.engine.TfrEngine;
import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;
import com.atakmap.android.tfr.plugin.core.nas.Advisory;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.nas.National;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayLabel;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.port.Notifier;
import com.atakmap.android.tfr.plugin.core.port.PositionSource;
import com.atakmap.android.tfr.plugin.core.port.Settings;
import com.atakmap.android.tfr.plugin.core.present.Format;
import com.atakmap.android.tfr.plugin.core.present.GpsRows;
import com.atakmap.android.tfr.plugin.core.present.MapPlan;
import com.atakmap.android.tfr.plugin.core.present.NasRows;
import com.atakmap.android.tfr.plugin.core.present.OverlayPlan;
import com.atakmap.android.tfr.plugin.core.present.Rows;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Refactor step 1: golden snapshots of everything TFR-TAK 1.2 works out
 * without ATAK: parsing, the engines' sessions, the pane's text and what
 * goes on the map (through {@link MapSpec}). Taken before any code moves,
 * so steps 2 to 6 can prove they change nothing. Inputs are the real FAA
 * captures in fixtures/ (Nov 2-3 TFRs, Nov 13 national airspace status),
 * the real Nov 12 GPS file, and SYNTHETIC airspace pages (the real ones
 * were lost; see AirFeatureTest).
 *
 * <p>Regenerate only after an intended change:
 * {@code gradle -PatakVersion=5.5.0 :app:testCivDebugUnitTest
 * -Ptfrtak.golden.update=true}, then review the diff of
 * src/test/resources/golden before committing.
 */
public class GoldenSnapshotTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    static final LatLon DC = new LatLon(38.8977, -77.0365);
    static final LatLon LA = new LatLon(34.05, -118.24);
    static final LatLon[] SELVES = { null, DC, LA };
    static final String[] SELF_NAMES = { "no position", "DC", "LA" };
    static final String[] SETS = { "2026-11-02", "2026-11-03" };
    static final String[] SET_TIMES = { "2026-11-02T12:30", "2026-11-03T14:00" };
    static final String[] ZONES = { "UTC", "America/New_York" };
    static final Rows.Filter[] FILTERS = { new Rows.Filter(false, false),
            new Rows.Filter(true, false), new Rows.Filter(false, true) };
    static final String[] FILTER_NAMES = { "all", "security only", "with ended" };
    static final double[] MIN_PIXELS = { 160, 320, 480 };
    static final long SEC = 1000L, MIN = 60_000L, HOUR = 3_600_000L, DAY = 24 * HOUR;
    static final String NAS = "/fixtures/nas/2026-11-13/";
    static final int NAS_DATE = 20261113;
    static final String[] NAMES = { "tfr-parse.txt", "tfr-present.txt", "nas.txt",
            "nas-session.txt", "airspace.txt", "gps.txt", "sessions.txt", "alerts.txt" };

    // ------------------------------------------------------------------ tests

    @Test
    public void tfrParse() throws Exception {
        Golden.check(NAMES[0], tfrParseText());
    }

    @Test
    public void tfrPresent() throws Exception {
        Golden.check(NAMES[1], tfrPresentText());
    }

    @Test
    public void nas() throws Exception {
        Golden.check(NAMES[2], nasText());
    }

    @Test
    public void nasSession() throws Exception {
        Golden.check(NAMES[3], nasSessionText());
    }

    @Test
    public void airspace() throws Exception {
        Golden.check(NAMES[4], airspaceText());
    }

    @Test
    public void gps() throws Exception {
        Golden.check(NAMES[5], gpsText());
    }

    @Test
    public void sessions() throws Exception {
        Golden.check(NAMES[6], sessionsText());
    }

    @Test
    public void alerts() throws Exception {
        Golden.check(NAMES[7], alertsText());
    }

    /**
     * Nothing may follow the device's language or zone: a German phone in
     * Tokyo must produce exactly the same text and map.
     */
    @Test
    public void sameUnderAnotherLocaleAndZone() throws Exception {
        String[] base = all();
        Locale l = Locale.getDefault();
        TimeZone z = TimeZone.getDefault();
        String[] other;
        try {
            Locale.setDefault(Locale.GERMANY);
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
            other = all();
        } finally {
            Locale.setDefault(l);
            TimeZone.setDefault(z);
        }
        for (int i = 0; i < NAMES.length; i++)
            Golden.same(NAMES[i] + " under de-DE and Asia/Tokyo", base[i], other[i]);
    }

    private String[] all() throws Exception {
        return new String[] { tfrParseText(), tfrPresentText(), nasText(), nasSessionText(),
                airspaceText(), gpsText(), sessionsText(), alertsText() };
    }

    // ------------------------------------------------------------ TFR parsing

    String tfrParseText() throws Exception {
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK 1.2 golden: FAA TFR list and detail XML parsing\n");
        b.append("# inputs: fixtures/2026-11-02 and fixtures/2026-11-03 (real FAA captures)\n");
        for (String set : SETS) {
            String base = "/fixtures/" + set + "/";
            b.append("\n=== list ").append(set).append('\n');
            TfrListParser.Result r = TfrListParser.parse(Fixtures.read(base + "list.json"));
            b.append(Dump.of(r)).append('\n');
            File dir = new File(Golden.resources(), "fixtures/" + set + "/xml");
            String[] files = dir.list();
            Arrays.sort(files);
            for (String f : files) {
                String id = idOfFile(f);
                b.append("\n=== detail ").append(set).append(' ').append(f).append(" (")
                        .append(id).append(")\n");
                try {
                    b.append(Dump.of(TfrXmlParser.parse(Fixtures.read(base + "xml/" + f), id)))
                            .append('\n');
                } catch (TfrXmlParser.ParseException ex) {
                    b.append("parse error: ").append(ex.getMessage()).append('\n');
                }
            }
        }
        b.append("\n=== damaged input\n");
        String[][] bad = { { "not xml", "1/1" }, { "<XNOTAM-Update/>", "1/1" },
                { "", "1/1" } };
        for (String[] x : bad) {
            try {
                TfrXmlParser.parse(x[0].getBytes(StandardCharsets.UTF_8), x[1]);
                b.append(Dump.of(x[0])).append(": parsed\n");
            } catch (TfrXmlParser.ParseException ex) {
                b.append(Dump.of(x[0])).append(": ").append(ex.getMessage()).append('\n');
            }
        }
        String[] badLists = { "", "{}", "[]", "[{\"notam_id\":\"x\"}]", "not json" };
        for (String x : badLists) {
            try {
                TfrListParser.Result r = TfrListParser.parse(x.getBytes(StandardCharsets.UTF_8));
                b.append("list ").append(Dump.of(x)).append(": ")
                        .append(r.entries.size()).append(" entries, ").append(r.rejected)
                        .append(" rejected\n");
            } catch (TfrListParser.FeedException ex) {
                b.append("list ").append(Dump.of(x)).append(": ").append(ex.getMessage())
                        .append('\n');
            }
        }
        return b.toString();
    }

    /** "detail_6_3366.xml" to "6/3366". */
    static String idOfFile(String f) {
        return f.substring("detail_".length(), f.length() - ".xml".length()).replace('_', '/');
    }

    // ------------------------------------------------------- TFR presentation

    /** Serves one fixture set; logs every request. */
    static final class SetFaa implements FaaClient {
        String set;
        boolean down;
        final VirtualScheduler sched;
        final long t0;
        final List<String> log = new ArrayList<>();

        SetFaa(String set, VirtualScheduler sched) {
            this.set = set;
            this.sched = sched;
            this.t0 = sched.now;
        }

        @Override
        public byte[] fetchList() throws IOException {
            log.add(at() + " list " + set + (down ? " (down)" : ""));
            if (down)
                throw new java.net.UnknownHostException("tfr.faa.gov");
            return Fixtures.read("/fixtures/" + set + "/list.json");
        }

        @Override
        public byte[] fetchDetail(String id) throws IOException {
            log.add(at() + " detail " + id + (down ? " (down)" : ""));
            if (down)
                throw new java.net.SocketTimeoutException();
            try {
                return Fixtures.read("/fixtures/" + set + "/xml/detail_" + NotamId.fileKey(id)
                        + ".xml");
            } catch (IllegalStateException e) {
                throw new FaaClient.HttpStatusException(404);
            }
        }

        String at() {
            return "+" + (sched.now - t0) / SEC + "s";
        }
    }

    static final class Snaps implements TfrEngine.Listener {
        final List<Snapshot> all = new ArrayList<>();
        String lastItems, lastStatus;

        @Override
        public void onSnapshot(Snapshot s) {
            all.add(s);
        }

        Snapshot last() {
            return all.get(all.size() - 1);
        }
    }

    Snapshot firstLoad(int set) throws IOException {
        VirtualScheduler s = new VirtualScheduler(Fixtures.utc(SET_TIMES[set]));
        TfrEngine e = new TfrEngine(s, new SetFaa(SETS[set], s), tmp.newFolder());
        Snaps snaps = new Snaps();
        e.setListener(snaps);
        e.start();
        s.advance(60 * SEC);
        e.stop();
        return snaps.last();
    }

    static Snapshot at(Snapshot s, long offset) {
        return new Snapshot(s.items, s.nowMs + offset, s.lastListOkMs, s.lastAttemptMs,
                s.problem, false, Collections.<String>emptyList());
    }

    String tfrPresentText() throws Exception {
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK 1.2 golden: TFR list, detail text and map plan\n");
        b.append("# engine first load of each fixture set, then the same items shown later\n");
        long[] offsets = { 0, 3 * HOUR, 26 * HOUR };
        for (int set = 0; set < SETS.length; set++) {
            Snapshot first = firstLoad(set);
            Snapshot base = null;
            b.append("\n##### set ").append(SETS[set]).append(", first load at ")
                    .append(SET_TIMES[set]).append("Z\n");
            snapshot(b, first);
            for (long off : offsets) {
                Snapshot s = at(first, off);
                b.append("\n=== ").append(SETS[set]).append(" at +").append(off / HOUR)
                        .append(" h (").append(Golden.iso(s.nowMs)).append(")\n");
                Format utc = new Format(TimeZone.getTimeZone("UTC"));
                b.append("statusLine: ").append(Rows.statusLine(s, utc)).append('\n');
                b.append("statusIsWarning: ").append(Rows.statusIsWarning(s)).append('\n');
                b.append("warningLine: ").append(Rows.warningLine(s)).append('\n');
                b.append("-- state and next change\n");
                for (Snapshot.Item it : s.items) {
                    if (it.tfr == null)
                        continue;
                    b.append(it.id()).append(": ").append(it.tfr.stateAt(s.nowMs)).append(", next ")
                            .append(Golden.iso(it.tfr.nextChange(s.nowMs))).append('\n');
                }
                rows(b, s);
                details(b, s, set, off, base);
                mapPlan(b, s, off == 0 ? null : base);
                if (off == 0)
                    base = s;
            }
        }
        format(b);
        return b.toString();
    }

    /**
     * Full rows for every position (UTC, ended shown) and for New York from
     * DC; for every other zone, position and filter, the order of the ids.
     */
    static void rows(StringBuilder b, Snapshot s) {
        for (String zone : ZONES) {
            Format f = new Format(TimeZone.getTimeZone(zone));
            for (int p = 0; p < SELVES.length; p++) {
                for (int fi = 0; fi < FILTERS.length; fi++) {
                    List<Rows.Row> rows = Rows.build(s, FILTERS[fi], SELVES[p], f);
                    boolean full = fi == 2 && (zone.equals("UTC") || SELVES[p] == DC);
                    b.append("-- rows ").append(zone).append(", ").append(SELF_NAMES[p])
                            .append(", ").append(FILTER_NAMES[fi]).append(": ")
                            .append(rows.size());
                    if (!full) {
                        b.append(':');
                        for (Rows.Row r : rows)
                            b.append(' ').append(r.id);
                        b.append('\n');
                        continue;
                    }
                    b.append('\n');
                    for (Rows.Row r : rows)
                        row(b, r);
                    for (Rows.Section sec : Rows.sections(rows)) {
                        b.append("section ").append(sec.box).append(" \"")
                                .append(sec.box.title).append("\" collapsed=")
                                .append(sec.box.collapsedByDefault).append(":");
                        for (Rows.Row r : sec.rows)
                            b.append(' ').append(r.id);
                        b.append('\n');
                    }
                }
            }
        }
    }

    /**
     * Detail pages: all of them at first load (UTC; New York too for the
     * first set), later only those whose text changed since first load.
     */
    static void details(StringBuilder b, Snapshot s, int set, long off, Snapshot base) {
        for (String zone : ZONES) {
            if (zone.equals("America/New_York") && (off != 0 || set != 0))
                continue;
            Format f = new Format(TimeZone.getTimeZone(zone));
            // New York differs from UTC only in local clock times: a sample is enough.
            boolean sample = zone.equals("America/New_York");
            b.append("-- details ").append(zone).append(off == 0 ? "" : ", changed since +0 h")
                    .append(sample ? ", first 8" : "").append('\n');
            for (Snapshot.Item it : sample ? s.items.subList(0, 8) : s.items) {
                String d = Rows.detail(it, s.nowMs, f);
                if (base != null && d.equals(Rows.detail(base.find(it.id()), base.nowMs, f)))
                    continue;
                b.append("[").append(it.id()).append("]\n").append(d).append("\n[end]\n");
            }
        }
    }

    static void snapshot(StringBuilder b, Snapshot s) {
        b.append(snapshotHead(s)).append(items(s));
    }

    static String snapshotHead(Snapshot s) {
        return "snapshot now=" + Golden.iso(s.nowMs) + " listOk=" + Golden.iso(s.lastListOkMs)
                + " attempt=" + Golden.iso(s.lastAttemptMs) + " stale=" + s.isStale()
                + " refreshing=" + s.refreshing + " problem=" + Dump.of(s.problem) + " new="
                + s.newIds + " items=" + s.items.size() + "\n";
    }

    static String items(Snapshot s) {
        StringBuilder b = new StringBuilder();
        for (Snapshot.Item it : s.items)
            b.append("  ").append(it.id()).append(" detail=").append(it.tfr != null)
                    .append(" error=").append(Dump.of(it.detailError)).append(" cancelled?=")
                    .append(it.possiblyCancelled).append(" firstSeen=")
                    .append(Golden.iso(it.firstSeenMs)).append('\n');
        return b.toString();
    }

    static void row(StringBuilder b, Rows.Row r) {
        b.append(r.id).append(" | ").append(r.category).append(" | ").append(r.title)
                .append(" | ").append(r.subtitle).append(" | ").append(r.status).append(" | ")
                .append(MapSpec.hex(r.statusColor)).append(" | ").append(r.distance).append(" (")
                .append(Golden.num(r.distanceM, 1)).append(" m) | outline=")
                .append(r.hasOutline).append(" | next=").append(Golden.iso(r.nextMsForTest()))
                .append(" | notes=").append(Dump.of(r.notes)).append('\n');
    }

    /**
     * What goes on the map: in full at first load, later only the shapes
     * that changed. The security-only plan is the same shapes filtered, so
     * only its ids are listed.
     */
    static void mapPlan(StringBuilder b, Snapshot s, Snapshot base) {
        Overlays.TfrMap map = Overlays.tfrs(s, false);
        Overlays.TfrMap sec = Overlays.tfrs(s, true);
        b.append("-- map plan: ").append(map.shapes.size()).append(" shapes; security only ")
                .append(sec.shapes.size()).append(':');
        for (OverlayShape sh : sec.shapes)
            b.append(' ').append(sh.id);
        b.append('\n');
        Map<String, String> before = base == null ? new HashMap<String, String>()
                : shapeTexts(base);
        int same = 0;
        for (Map.Entry<String, String> e : shapeTexts(s).entrySet()) {
            String text = e.getValue();
            if (text.equals(before.remove(e.getKey()))) {
                same++;
                continue;
            }
            b.append(text);
        }
        if (base != null) {
            List<String> gone = new ArrayList<>(before.keySet());
            Collections.sort(gone);
            b.append("unchanged since +0 h: ").append(same).append("; gone: ").append(gone)
                    .append('\n');
        }
        Map<String, String> labels = labelTexts(s);
        Map<String, String> labelsBefore = base == null ? new HashMap<String, String>()
                : labelTexts(base);
        b.append("-- labels: ").append(labels.size()).append('\n');
        int sameLabels = 0;
        for (Map.Entry<String, String> e : labels.entrySet()) {
            String text = e.getValue();
            if (text.equals(labelsBefore.remove(e.getKey()))) {
                sameLabels++;
                continue;
            }
            b.append(text);
        }
        if (base != null) {
            List<String> gone = new ArrayList<>(labelsBefore.keySet());
            Collections.sort(gone);
            b.append("unchanged since +0 h: ").append(sameLabels).append("; gone: ")
                    .append(gone).append('\n');
        }
    }

    /**
     * Each TFR shape as the ATAK layer draws it from the overlay model, plus
     * the planner's own facts about it (area name, center, box, extent).
     */
    static Map<String, String> shapeTexts(Snapshot s) {
        List<MapPlan.Shape> plan = MapPlan.build(s, false);
        List<OverlayShape> shapes = Overlays.tfrs(s, false).shapes;
        assertEquals(plan.size(), shapes.size());
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < plan.size(); i++) {
            MapPlan.Shape sh = plan.get(i);
            OverlayShape o = shapes.get(i);
            assertEquals(sh.uid, o.id);
            out.put(o.id, MapSpec.tfrShape(o, true, Overlays.LABEL_MIN_DP) + "  area \""
                    + sh.areaName + "\" center " + Dump.of(sh.center) + " box "
                    + Dump.of(sh.sw) + ' ' + Dump.of(sh.ne) + " extent "
                    + Golden.num(sh.extentM, 1) + " m label \""
                    + sh.label.replace("\n", "\\n") + "\"\n");
        }
        return out;
    }

    /** Each TFR label as drawn from the model, plus its tile levels (planner). */
    static Map<String, String> labelTexts(Snapshot s) {
        List<MapPlan.Label> plan = MapPlan.labels(MapPlan.build(s, false));
        List<OverlayLabel> labels = Overlays.tfrs(s, false).labels;
        assertEquals(plan.size(), labels.size());
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < plan.size(); i++) {
            MapPlan.Label l = plan.get(i);
            OverlayLabel o = labels.get(i);
            assertEquals(l.uid, o.id);
            StringBuilder b = new StringBuilder(MapSpec.label(o));
            b.append("  extent ").append(Golden.num(l.extentM, 1)).append(" m levels");
            for (double mp : MIN_PIXELS)
                b.append(' ').append(Golden.num(mp, 0)).append("px=").append(l.level(mp));
            out.put(o.id, b.append('\n').toString());
        }
        return out;
    }

    static void format(StringBuilder b) {
        b.append("\n=== Format\n");
        long[] times = { Fixtures.utc("2026-11-02T14:15"), Fixtures.utc("2026-03-08T06:59"),
                Fixtures.utc("2026-03-08T07:00"), Fixtures.utc("2026-11-01T05:30"),
                Fixtures.utc("2026-11-01T06:30"), Fixtures.utc("2026-12-31T23:59"), 0L };
        for (String zone : new String[] { "UTC", "America/New_York", "America/Los_Angeles",
                "Asia/Kolkata", "Pacific/Chatham" }) {
            Format f = new Format(TimeZone.getTimeZone(zone));
            for (long t : times)
                b.append(zone).append(' ').append(t).append(": zulu ").append(f.zulu(t))
                        .append(" | ").append(f.zuluWithDate(t)).append(" | local ")
                        .append(f.local(t)).append(" | when ").append(f.when(t)).append('\n');
            b.append(zone).append(" forever: ").append(f.when(Schedule.FOREVER)).append('\n');
        }
        long[] durations = { -5, 0, 1, 59_999, 60_000, 60_001, 59 * MIN, 60 * MIN,
                61 * MIN, 47 * HOUR + 59 * MIN, 48 * HOUR, 49 * HOUR + 30 * MIN, 30 * DAY };
        for (long d : durations)
            b.append("duration ").append(d).append(": ").append(Format.duration(d)).append('\n');
        double[] meters = { Double.NaN, -1, 0, 1, 740.8, 1852, 18519, 18520, 18521,
                2_296_480, 1e9 };
        for (double m : meters)
            b.append("distance ").append(Golden.num(m, 3)).append(": \"")
                    .append(Format.distance(m)).append("\"\n");
        long now = Fixtures.utc("2026-11-02T12:00");
        long[] thens = { 0, now, now - 59_999, now - 60_000, now - 61 * MIN, now - 3 * DAY,
                now + 5 * MIN };
        for (long t : thens)
            b.append("ago ").append(now - t).append(": ").append(Format.ago(now, t)).append('\n');
    }

    // -------------------------------------------------- national airspace

    static List<Advisory> list(String f) {
        return Advisory.parseList(Fixtures.read(NAS + f), NAS_DATE);
    }

    /** The texts the fixture set has, keyed by advisory number. */
    static National.Texts texts() {
        final Map<Integer, Advisory.Text> m = new HashMap<>();
        File dir = new File(Golden.resources(), "fixtures/nas/2026-11-13/adv");
        String[] files = dir.list();
        Arrays.sort(files);
        for (String f : files) {
            int n = Integer.parseInt(f.substring(4, f.length() - 5));
            m.put(n, Advisory.parseText(Fixtures.read(NAS + "adv/" + f), NAS_DATE));
        }
        return new National.Texts() {
            @Override
            public Advisory.Text get(Advisory a) {
                return m.get(a.number);
            }
        };
    }

    String nasText() throws Exception {
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK 1.2 golden: FAA national airspace status (Nov 13, 2026 captures)\n");
        List<AirportEvent> airports = null;
        for (String f : new String[] { "airport-events.json", "airport-events_2249Z.json" }) {
            b.append("\n=== airport events ").append(f).append('\n');
            List<AirportEvent> l = AirportEvent.parse(Fixtures.read(NAS + f));
            if (airports == null)
                airports = l;
            b.append(Dump.of(l)).append('\n');
            for (AirportEvent e : l)
                b.append("key ").append(e.key()).append(" reason \"")
                        .append(NasRows.reason(e)).append("\"\n");
        }
        for (String bad : new String[] { "", "{}", "[]", "not json", "{\"x\":[1,2]}" }) {
            try {
                b.append("airports ").append(Dump.of(bad)).append(": ")
                        .append(AirportEvent.parse(bad.getBytes(StandardCharsets.UTF_8)).size())
                        .append(" events\n");
            } catch (AirportEvent.ParseException ex) {
                b.append("airports ").append(Dump.of(bad)).append(": ")
                        .append(ex.getMessage()).append('\n');
            }
        }
        List<Advisory> list = null;
        for (String f : new String[] { "adv_list.html", "adv_list_2300Z.html",
                "adv_list_empty_answer.html", "no_advisory.html" }) {
            b.append("\n=== advisory list ").append(f).append('\n');
            List<Advisory> l = list(f);
            if (list == null)
                list = l;
            b.append(Dump.of(l)).append('\n');
            if (l != null)
                for (Advisory a : l)
                    b.append("advzy ").append(a.number).append(" key ").append(a.key())
                            .append(" cancel=").append(a.isCancellation()).append(" national=")
                            .append(a.nationalKind()).append('\n');
        }
        b.append("\n=== advisory texts\n");
        File dir = new File(Golden.resources(), "fixtures/nas/2026-11-13/adv");
        String[] files = dir.list();
        Arrays.sort(files);
        for (String f : files)
            b.append(f).append(": ").append(Dump.of(Advisory.parseText(
                    Fixtures.read(NAS + "adv/" + f), NAS_DATE))).append('\n');
        b.append("no_advisory.html: ").append(Dump.of(Advisory.parseText(
                Fixtures.read(NAS + "no_advisory.html"), NAS_DATE))).append('\n');
        for (String t : new String[] { "2026-11-13T00:00", "2026-11-13T23:59",
                "2026-11-14T00:00", "2026-12-31T23:59" })
            b.append("dateOf ").append(t).append(": ")
                    .append(Advisory.dateOf(Fixtures.utc(t))).append('\n');

        National.Texts tx = texts();
        National.Texts none = new National.Texts() {
            @Override
            public Advisory.Text get(Advisory a) {
                return null;
            }
        };
        String[] when = { "2026-11-13T20:00", "2026-11-13T21:30", "2026-11-13T23:00",
                "2026-11-14T02:00", "2026-11-14T05:31", "2026-11-14T12:00",
                "2026-11-15T06:00" };
        List<Advisory> late = list("adv_list_2300Z.html");
        for (String w : when) {
            long now = Fixtures.utc(w);
            List<Advisory> src = now >= Fixtures.utc("2026-11-13T23:00") ? late : list;
            for (int k = 0; k < 2; k++) {
                List<National.Event> ev = National.active(src, k == 0 ? tx : none, now);
                b.append("\n=== national at ").append(w).append("Z, ")
                        .append(k == 0 ? "with texts" : "no texts").append(": ")
                        .append(ev.size()).append(" events\n");
                b.append(Dump.of(ev)).append('\n');
                for (National.Event e : ev)
                    for (String zone : ZONES) {
                        Format f = new Format(TimeZone.getTimeZone(zone));
                        b.append("[").append(zone).append("] title \"")
                                .append(NasRows.title(e)).append("\" state \"")
                                .append(NasRows.state(e, f)).append("\" window \"")
                                .append(NasRows.window(e, f)).append("\" source \"")
                                .append(NasRows.source(e, f)).append("\"\n");
                        if (zone.equals("UTC"))
                            b.append("body ").append(Dump.of(NasRows.body(e))).append('\n');
                    }
            }
        }

        long now = Fixtures.utc("2026-11-13T21:30");
        List<National.Event> nat = National.active(list, tx, now);
        NasSnapshot[] snaps = {
                new NasSnapshot(now, airports, now - MIN, null, nat, now - MIN, null,
                        Collections.<National.Event>emptyList()),
                new NasSnapshot(now + 2 * HOUR, airports, now - MIN, "HTTP 503", nat,
                        now - MIN, "timeout", Collections.<National.Event>emptyList()),
                new NasSnapshot(now, airports, now - MIN, null, nat, now - MIN, null,
                        Collections.<National.Event>emptyList(), true),
                new NasSnapshot(now, Collections.<AirportEvent>emptyList(), 0, "HTTP 503",
                        Collections.<National.Event>emptyList(), 0, "no answer",
                        Collections.<National.Event>emptyList()),
                new NasSnapshot(now, airports, now - MIN, null,
                        Collections.<National.Event>emptyList(), 0, null,
                        Collections.<National.Event>emptyList()) };
        String[] what = { "fresh", "2 h later, both failing", "saved copy", "never loaded",
                "advisories not read yet" };
        for (int i = 0; i < snaps.length; i++)
            for (String zone : ZONES)
                b.append("\nstatus ").append(what[i]).append(" [").append(zone).append("]: ")
                        .append(NasRows.status(snaps[i], new Format(TimeZone.getTimeZone(zone))))
                        .append(" | severeNational=").append(snaps[i].severeNational());
        b.append('\n');
        for (int p = 0; p < SELVES.length; p++) {
            List<NasRows.AirportRow> rows = NasRows.airports(snaps[0], SELVES[p]);
            b.append("\n=== airports from ").append(SELF_NAMES[p]).append(": ")
                    .append(rows.size()).append('\n');
            for (NasRows.AirportRow r : rows) {
                b.append(r.event.key()).append(" at ").append(Golden.num(r.distanceM, 1))
                        .append(" m \"").append(NasRows.distance(r.distanceM)).append("\"\n");
                for (String zone : ZONES)
                    b.append("[").append(zone).append("] ").append(Dump.of(NasRows.detail(
                            r.event, r.distanceM, new Format(TimeZone.getTimeZone(zone)))))
                            .append('\n');
            }
        }
        for (double m : new double[] { Double.NaN, 0, 1852, 92_600, 92_601, 1e7 })
            b.append("distance ").append(Golden.num(m, 3)).append(": \"")
                    .append(NasRows.distance(m)).append("\"\n");
        return b.toString();
    }

    // ------------------------------------------------------- NAS session

    /** Deterministic NAS source: the first list answer of each poll is empty. */
    static final class NasSrc implements NasMonitor.Source {
        final VirtualScheduler sched;
        final long t0;
        final List<String> log = new ArrayList<>();
        String airports = "airport-events.json";
        String list = "adv_list.html";
        boolean down;
        int listCalls, textCalls;

        NasSrc(VirtualScheduler sched) {
            this.sched = sched;
            this.t0 = sched.now;
        }

        String at() {
            return "+" + (sched.now - t0) / SEC + "s";
        }

        @Override
        public byte[] airportEvents() throws IOException {
            log.add(at() + " airports" + (down ? " (down)" : ""));
            if (down)
                throw new IOException("HTTP 503");
            return Fixtures.read(NAS + airports);
        }

        @Override
        public byte[] advisoryList(int date) throws IOException {
            listCalls++;
            boolean empty = date != NAS_DATE || listCalls % 2 == 1;
            log.add(at() + " list " + date + (down ? " (down)" : empty ? " (empty answer)" : ""));
            if (down)
                throw new IOException("HTTP 503");
            return Fixtures.read(NAS + (empty ? "adv_list_empty_answer.html" : list));
        }

        @Override
        public byte[] advisoryText(int date, int number) throws IOException {
            textCalls++;
            boolean empty = textCalls % 3 == 1;
            String f = "adv/adv_" + number + ".html";
            boolean have = Golden.class.getResource(NAS + f) != null;
            log.add(at() + " text " + date + " " + number + (down ? " (down)"
                    : empty || !have ? " (no advisory)" : ""));
            if (down)
                throw new IOException("HTTP 503");
            return Fixtures.read(NAS + (empty || !have ? "no_advisory.html" : f));
        }
    }

    static final class NasSnaps implements NasMonitor.Listener {
        final List<NasSnapshot> all = new ArrayList<>();

        @Override
        public void onNas(NasSnapshot s) {
            all.add(s);
        }
    }

    static void nasSnap(StringBuilder b, String label, NasSnapshot s) {
        Format f = new Format(TimeZone.getTimeZone("UTC"));
        b.append(label).append(" now=").append(Golden.iso(s.nowMs)).append(" airports=")
                .append(s.airports.size()).append(" ok=").append(Golden.iso(s.airportsOkMs))
                .append(" err=").append(Dump.of(s.airportsError)).append(" national=")
                .append(s.national.size()).append(" ok=").append(Golden.iso(s.advisoriesOkMs))
                .append(" err=").append(Dump.of(s.advisoriesError)).append(" fromCache=")
                .append(s.fromCache).append(" severe=").append(s.severeNational())
                .append('\n');
        b.append("  status: ").append(NasRows.status(s, f)).append('\n');
        for (National.Event e : s.national)
            b.append("  national ").append(NasRows.title(e)).append(" | ")
                    .append(NasRows.state(e, f)).append(" | text=").append(e.text != null)
                    .append('\n');
        for (National.Event e : s.newNational)
            b.append("  NEW ").append(NasRows.title(e)).append('\n');
        StringBuilder keys = new StringBuilder();
        for (AirportEvent e : s.airports)
            keys.append(' ').append(e.key());
        b.append("  airport keys:").append(keys).append('\n');
    }

    static String files(File dir) {
        List<String> out = new ArrayList<>();
        listFiles(dir, "", out);
        Collections.sort(out);
        return out.toString();
    }

    private static void listFiles(File dir, String prefix, List<String> out) {
        File[] fs = dir.listFiles();
        if (fs == null)
            return;
        for (File f : fs) {
            if (f.isDirectory())
                listFiles(f, prefix + f.getName() + "/", out);
            else
                out.add(prefix + f.getName());
        }
    }

    String nasSessionText() throws Exception {
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK 1.2 golden: national airspace monitor session (virtual time)\n");
        nasSession(b);
        return b.toString();
    }

    /** Writes the NAS session to b; returns its snapshots, one list per start. */
    private List<List<NasSnapshot>> nasSession(StringBuilder b) throws Exception {
        File dir = tmp.newFolder();
        VirtualScheduler s = new VirtualScheduler(Fixtures.utc("2026-11-13T21:30"));
        NasSrc src = new NasSrc(s);
        NasSnaps out = new NasSnaps();
        NasMonitor m = new NasMonitor(s, src, dir);
        m.setListener(out);
        m.start();
        int seen = 0;
        long[] steps = { SEC, NasMonitor.POLL_MS, NasMonitor.POLL_MS, 10 * SEC };
        String[] what = { "start", "first poll", "second poll", "manual refresh (too soon)" };
        for (int i = 0; i < steps.length; i++) {
            if (i == 3)
                m.refreshNow();
            s.advance(steps[i]);
            seen = nasStep(b, what[i], src, out, seen, dir);
        }
        // 23:00Z: new list with more advisories and a new airport file.
        s.advance(Fixtures.utc("2026-11-13T23:00") - s.now);
        src.list = "adv_list_2300Z.html";
        src.airports = "airport-events_2249Z.json";
        s.advance(NasMonitor.POLL_MS);
        seen = nasStep(b, "23:00Z new list", src, out, seen, dir);
        src.down = true;
        s.advance(NasMonitor.POLL_MS + NasMonitor.RETRY_MS);
        seen = nasStep(b, "FAA down", src, out, seen, dir);
        // Past midnight UTC: the date rolls over.
        src.down = false;
        s.advance(Fixtures.utc("2026-11-14T00:10") - s.now);
        seen = nasStep(b, "after midnight UTC", src, out, seen, dir);
        m.stop();
        s.advance(HOUR);
        nasStep(b, "stopped (nothing more)", src, out, seen, dir);

        // Next start, offline: the saved copy is shown and never alerts.
        VirtualScheduler s2 = new VirtualScheduler(s.now + 10 * MIN);
        NasSrc down = new NasSrc(s2);
        down.down = true;
        NasSnaps out2 = new NasSnaps();
        NasMonitor m2 = new NasMonitor(s2, down, dir);
        m2.setListener(out2);
        m2.start();
        s2.advance(SEC);
        nasStep(b, "restart offline", down, out2, 0, dir);
        m2.stop();
        return Arrays.asList(out.all, out2.all);
    }

    private static int nasStep(StringBuilder b, String what, NasSrc src, NasSnaps out,
            int seen, File dir) {
        b.append("\n=== ").append(what).append('\n');
        for (String l : src.log)
            b.append("request ").append(l).append('\n');
        src.log.clear();
        for (int i = seen; i < out.all.size(); i++)
            nasSnap(b, "snapshot " + i, out.all.get(i));
        b.append("cache ").append(files(dir)).append('\n');
        return out.all.size();
    }

    // --------------------------------------------------------- airspace

    /** Closed GeoJSON square ring, [lon, lat] order. */
    static String square(double lat, double lon, double size) {
        return String.format(Locale.ROOT, "[[%s,%s],[%s,%s],[%s,%s],[%s,%s],[%s,%s]]",
                lon, lat, lon + size, lat, lon + size, lat + size, lon, lat + size, lon, lat);
    }

    static String polygon(String props, double lat, double lon, double size) {
        return "{\"type\":\"Feature\",\"properties\":" + props
                + ",\"geometry\":{\"type\":\"Polygon\",\"coordinates\":["
                + square(lat, lon, size) + "]}}";
    }

    static String multi(String props, double lat, double lon, double size) {
        return "{\"type\":\"Feature\",\"properties\":" + props
                + ",\"geometry\":{\"type\":\"MultiPolygon\",\"coordinates\":[["
                + square(lat, lon, size) + "],[" + square(lat + 2 * size, lon, size / 2)
                + "]]}}";
    }

    static String point(String props, double lat, double lon) {
        return "{\"type\":\"Feature\",\"properties\":" + props
                + ",\"geometry\":{\"type\":\"Point\",\"coordinates\":["
                + String.format(Locale.ROOT, "%s,%s", lon, lat) + "]}}";
    }

    static byte[] page(boolean more, String... features) {
        StringBuilder b = new StringBuilder("{\"type\":\"FeatureCollection\",");
        if (more)
            b.append("\"exceededTransferLimit\":true,");
        b.append("\"features\":[");
        for (int i = 0; i < features.length; i++)
            b.append(i == 0 ? "" : ",").append(features[i]);
        return b.append("]}").toString().getBytes(StandardCharsets.UTF_8);
    }

    /** SYNTHETIC pages with the FAA ADDS field names, one per layer source. */
    public static Map<String, byte[]> airPages() {
        Map<String, byte[]> m = new java.util.LinkedHashMap<>();
        m.put("PROHIBITED-0-0", page(false,
                polygon("{\"NAME\":\"P-56A\",\"TYPE_CODE\":\"P\",\"LOWER_VAL\":\"0\","
                        + "\"LOWER_UOM\":\"FT\",\"LOWER_CODE\":\"SFC\",\"UPPER_VAL\":\"18000\","
                        + "\"UPPER_UOM\":\"FT\",\"UPPER_CODE\":\"MSL\",\"UPPER_DESC\":\"TNI\","
                        + "\"CITY\":\"WASHINGTON\",\"STATE\":\"DC\","
                        + "\"TIMESOFUSE\":\"CONTINUOUS\",\"CONT_AGENT\":\"POTOMAC TRACON\"}",
                        38.88, -77.05, 0.02),
                polygon("{\"NAME\":\"P-56B\",\"TYPE_CODE\":\"P\",\"LOWER_VAL\":\"0\","
                        + "\"LOWER_UOM\":\"FT\",\"UPPER_VAL\":\"1500\",\"UPPER_UOM\":\"FT\","
                        + "\"REMARKS\":\"  NAVAL\\n OBSERVATORY  \"}", 38.92, -77.07, 0.005)));
        m.put("SPECIAL_RULES-0-0", page(false,
                multi("{\"NAME\":\"WASHINGTON DC SFRA\",\"LOCAL_TYPE\":\"SFRA\","
                        + "\"LOWER_VAL\":\"0\",\"LOWER_UOM\":\"FT\",\"UPPER_VAL\":\"180\","
                        + "\"UPPER_UOM\":\"FL\",\"UPPER_DESC\":\"TNI\"}", 38.6, -77.4, 0.6),
                polygon("{\"NAME\":\"GRAND CANYON SFAR\",\"LOCAL_TYPE\":\"SPEC_AT_RULES\","
                        + "\"WKHR_RMK\":\"BY NOTAM\"}", 36.0, -112.4, 0.5)));
        m.put("DEFENSE-0-0", page(false,
                polygon("{\"NAME\":\"NDA TFR 1\",\"TYPE_CODE\":\"NDA\",\"LOCAL_TYPE\":\"NDA_TFR\","
                        + "\"WKHR_RMK\":\"BY NOTAM\",\"CITY\":\"FORT MEADE\",\"STATE\":\"MD\"}",
                        39.1, -76.75, 0.03)));
        m.put("DEFENSE-1-0", page(false,
                polygon("{\"NAME\":\"NAT SEC AREA 1\",\"LOCAL_TYPE\":\"NAT_SEC_AREA\","
                        + "\"UPPER_VAL\":\"1500\",\"UPPER_UOM\":\"FT\",\"UPPER_CODE\":\"AGL\"}",
                        38.95, -77.15, 0.01)));
        m.put("RESTRICTED-0-0", page(false,
                polygon("{\"NAME\":\"R-4001A\",\"TYPE_CODE\":\"R\",\"LOWER_VAL\":\"180\","
                        + "\"LOWER_UOM\":\"FL\",\"UPPER_VAL\":\"-9998\",\"UPPER_UOM\":\"FT\","
                        + "\"TIMESOFUSE\":\"0700-2400 LOCAL MON-FRI\"}", 39.4, -76.3, 0.2),
                polygon("{\"NAME\":\"D-1\",\"TYPE_CODE\":\"D\"}", 38.2, -76.4, 0.1)));
        m.put("MOA_W_A-0-0", page(true,
                polygon("{\"NAME\":\"CHOCOLATE MOA\",\"TYPE_CODE\":\"MOA\",\"LOWER_VAL\":\"500\","
                        + "\"LOWER_UOM\":\"FT\",\"LOWER_CODE\":\"AGL\",\"UPPER_VAL\":\"18000\","
                        + "\"UPPER_UOM\":\"FT\",\"UPPER_DESC\":\"TNI\"}", 37.5, -77.5, 0.4),
                polygon("{\"NAME\":\"W-386\",\"TYPE_CODE\":\"W\"}", 37.0, -75.5, 1.0),
                polygon("{\"NAME\":\"A-220\",\"TYPE_CODE\":\"A\"}", 37.2, -76.6, 0.1)));
        m.put("UAS_GRID-grid", page(true,
                polygon("{\"CEILING\":0,\"APT1_NAME\":\"RONALD REAGAN\",\"APT1_FAAID\":\"DCA\","
                        + "\"APT1_LAANC\":0}", 38.85, -77.05, 0.0083),
                polygon("{\"CEILING\":50,\"APT1_NAME\":\"COLLEGE PARK\",\"APT1_LAANC\":1}",
                        38.98, -76.93, 0.0083),
                polygon("{\"CEILING\":200,\"APT1_LAANC\":1}", 38.87, -77.0, 0.0083),
                polygon("{\"CEILING\":400}", 38.9, -76.95, 0.0083),
                polygon("{\"APT1_NAME\":\"UNKNOWN\"}", 38.91, -76.94, 0.0083)));
        m.put("UAS_NATSEC-0-0", page(false,
                polygon("{\"Facility\":\"NAVAL RESEARCH LAB\",\"Base\":\"NRL\","
                        + "\"Floor\":\"SFC\",\"Ceiling\":\"400 ft AGL\","
                        + "\"Reason\":\"National security\",\"State\":\"DC\","
                        + "\"ALERTYPE\":\"Part time\",\"ADVISENOTE\":\"Check NOTAMs\"}",
                        38.82, -77.03, 0.01),
                polygon("{\"Base\":\"JOINT BASE\"}", 38.8, -76.87, 0.02),
                polygon("{}", 38.7, -77.1, 0.01)));
        m.put("STADIUMS-0-0", page(false,
                point("{\"NAME\":\"NATIONALS PARK\",\"CITY\":\"WASHINGTON\",\"STATE\":\"DC\","
                        + "\"STATUS_CODE\":\"OPERATIONAL\"}", 38.873, -77.0074),
                point("{\"NAME\":\"FEDEX FIELD\"}", 38.9078, -76.8645)));
        m.put("CLASS_BCD-0-0", page(false,
                polygon("{\"NAME\":\"WASHINGTON CLASS B\",\"IDENT\":\"DCA\",\"CLASS\":\"B\","
                        + "\"LOCAL_TYPE\":\"CLASS_B\",\"UPPER_VAL\":\"10000\","
                        + "\"UPPER_UOM\":\"FT\",\"UPPER_CODE\":\"MSL\",\"LOWER_DESC\":\"SFC\","
                        + "\"LOWER_VAL\":\"0\",\"LOWER_UOM\":\"FT\"}", 38.7, -77.2, 0.4),
                polygon("{\"IDENT\":\"RIC\",\"CLASS\":\"C\",\"LOCAL_TYPE\":\"CLASS_C\"}",
                        37.45, -77.4, 0.2),
                polygon("{\"NAME\":\"MANASSAS CLASS D\",\"CLASS\":\"D\","
                        + "\"LOCAL_TYPE\":\"CLASS_D\",\"WKHR_RMK\":\"1100-0300Z\"}",
                        38.68, -77.58, 0.06),
                polygon("{\"LOCAL_TYPE\":\"CLASS_D\"}", 38.5, -77.3, 0.05)));
        m.put("ARTCC-0-0", page(false,
                polygon("{\"NAME\":\"WASHINGTON ARTCC\",\"IDENT\":\"ZDC\","
                        + "\"LOWER_VAL\":\"0\",\"UPPER_VAL\":\"180\",\"UPPER_UOM\":\"FL\"}",
                        36.0, -80.0, 4.0)));
        return m;
    }

    String airspaceText() throws Exception {
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK 1.2 golden: FAA airspace layers (SYNTHETIC pages) and their map shapes\n");
        b.append("\n=== layers\n").append(Dump.of(AirLayer.values())).append('\n');
        for (AirLayer l : AirLayer.values())
            b.append(l).append(" tiled=").append(l.tiled()).append('\n');
        Map<AirLayer, List<AirFeature>> layers = new EnumMap<>(AirLayer.class);
        for (Map.Entry<String, byte[]> e : airPages().entrySet()) {
            String base = e.getKey();
            AirLayer l = AirLayer.valueOf(base.substring(0, base.indexOf('-')));
            AirFeature.Page p = AirFeature.parse(e.getValue(), l, base);
            b.append("\n=== page ").append(base).append('\n').append(Dump.of(p)).append('\n');
            if (!layers.containsKey(l))
                layers.put(l, new ArrayList<AirFeature>());
            layers.get(l).addAll(p.features);
        }
        b.append("\n=== damaged pages\n");
        String[] bad = { "", "not json", "{}", "{\"features\":{}}",
                "{\"features\":[{\"geometry\":{\"type\":\"Polygon\",\"coordinates\":"
                        + "[[[0,0],[1,1],[0,0]]]}}]}",
                "{\"features\":[{\"properties\":{\"NAME\":\"X\"},\"geometry\":"
                        + "{\"type\":\"Polygon\",\"coordinates\":[[[0,0],[1,0],[1,\"x\"],[0,0]]]}}]}",
                "{\"features\":[{\"properties\":{\"NAME\":\"P\"},\"geometry\":"
                        + "{\"type\":\"Point\",\"coordinates\":[-77,38.9]}}]}",
                "{\"error\":{\"code\":400,\"message\":\"Invalid query\"}}" };
        for (String x : bad) {
            try {
                AirFeature.Page p = AirFeature.parse(x.getBytes(StandardCharsets.UTF_8),
                        AirLayer.PROHIBITED, "bad");
                b.append(Dump.of(x)).append(": ").append(p.features.size())
                        .append(" features, more=").append(p.more).append('\n');
            } catch (AirFeature.ParseException ex) {
                b.append(Dump.of(x)).append(": ").append(ex.getMessage()).append('\n');
            }
        }
        double[][] boxes = { { 38.89, -77.04, 38.95, -77.0 }, { 39.0, -77.04, 39.1, -77.0 },
                { 38.0, -78.0, 40.0, -76.0 } };
        b.append("\n=== intersects\n");
        for (List<AirFeature> l : layers.values())
            for (AirFeature f : l) {
                b.append(f.uid);
                for (double[] x : boxes)
                    b.append(' ').append(f.intersects(x[0], x[1], x[2], x[3]));
                b.append('\n');
            }
        double[][] views = { { 38.85, -77.1, 38.95, -76.95, 5 },
                { 38.5, -77.6, 39.3, -76.5, 50 }, { 35, -80, 42, -74, 2000 },
                { 35, -80, 42, -74, 20000 }, { 10, 10, 11, 11, 10 } };
        for (double[] v : views) {
            List<OverlayShape> d = Overlays.airspace(layers, v[0], v[1], v[2], v[3], v[4]);
            b.append("\n=== airspace view ").append(Golden.num(v[0], 2)).append(',')
                    .append(Golden.num(v[1], 2)).append(' ').append(Golden.num(v[2], 2))
                    .append(',').append(Golden.num(v[3], 2)).append(" at ")
                    .append(Golden.num(v[4], 0)).append(" m/px: ").append(d.size())
                    .append(" shapes\n");
            for (OverlayShape x : d) {
                b.append(MapSpec.draw(Overlays.GROUP_AIRSPACE, x));
                b.append("  airOwner ").append(OverlayPlan.airOwner(x.id)).append('\n');
            }
        }
        b.append("\n=== airOwner of other uids\n");
        for (String u : new String[] { "tfrtak-air-PROHIBITED-0-0-0",
                "tfrtak-air-PROHIBITED-0-0-0-r1", "tfrtak-gps-1-2", "tfrtak-6/3366-0", "" })
            b.append(Dump.of(u)).append(" -> ").append(Dump.of(OverlayPlan.airOwner(u)))
                    .append('\n');
        b.append('\n').append(MapSpec.groups());
        return b.toString();
    }

    // ---------------------------------------------------------------- GPS

    static final byte[] GPS_REAL = Fixtures.read("/fixtures/gps/2026-11-12.json.gz");

    String gpsText() throws Exception {
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK 1.2 golden: daily GPS quality file (real Nov 12, 2026 file)\n");
        DailyGrid g = DailyGrid.parse(GPS_REAL);
        b.append("date ").append(g.date).append(" cell ").append(Golden.num(g.cell, 4))
                .append(" squares ").append(g.size()).append(" flagged ")
                .append(g.flagged.size()).append(" attribution ")
                .append(Dump.of(g.attribution)).append('\n');
        b.append("day: ").append(GpsRows.day(g)).append('\n');
        b.append("\n=== flagged squares (i j aircraft bad hours percent level)\n");
        for (DailyGrid.Square q : g.flagged)
            b.append(q.i).append(' ').append(q.j).append(' ').append(q.aircraft).append(' ')
                    .append(q.bad).append(' ').append(DailyGrid.hours(q.hours)).append(' ')
                    .append(Golden.num(q.percent, 4)).append(' ').append(q.level).append('\n');
        b.append("\n=== levels\n");
        for (double p : new double[] { Double.NaN, -1, 0, 1.99, 2, 9.99, 10, 49.99, 50, 100 })
            b.append("level ").append(Golden.num(p, 2)).append(": ")
                    .append(DailyGrid.level(p)).append('\n');
        int[][] pb = { { 0, 0 }, { 10, 0 }, { 10, 1 }, { 3, 3 }, { 7, 9 }, { 100000, 1 } };
        for (int[] x : pb)
            b.append("percentBad ").append(x[0]).append('/').append(x[1]).append(": ")
                    .append(Golden.num(DailyGrid.percentBad(x[0], x[1]), 6)).append('\n');
        for (int mask : new int[] { 0, 1, 0x800000, 0xFFFFFF, 0x0F0F0F, 0x000F00 })
            b.append("hours ").append(Integer.toHexString(mask)).append(": ")
                    .append(DailyGrid.hours(mask)).append('\n');

        long now = Fixtures.utc("2026-11-13T15:00");
        GpsSnapshot snap = new GpsSnapshot(now, g, now - 30 * MIN, null);
        GpsSnapshot[] states = { snap, new GpsSnapshot(now + 3 * DAY, g, now, "HTTP 503"),
                new GpsSnapshot(now, null, 0, "HTTP 404"), new GpsSnapshot(now, null, 0, null) };
        b.append("\n=== status\n");
        for (GpsSnapshot s : states)
            b.append("old=").append(s.old()).append(" status: ").append(GpsRows.status(s))
                    .append('\n');

        DailyGrid.Square top = g.flagged.get(0);
        LatLon topCenter = new LatLon((top.i + 0.5) * g.cell, (top.j + 0.5) * g.cell);
        LatLon[] places = { DC, LA, new LatLon(54.71, 20.51), new LatLon(32.08, 34.78),
                new LatLon(59.44, 24.75), new LatLon(54.35, 18.65), new LatLon(24.71, 46.68),
                new LatLon(40.0, -40.0), new LatLon(61.22, -149.9), new LatLon(35.17, 33.36),
                topCenter, new LatLon(topCenter.lat + 0.5, topCenter.lon + 0.5) };
        String[] names = { "Washington DC", "Los Angeles", "Kaliningrad", "Tel Aviv", "Tallinn",
                "Gdansk", "Riyadh", "mid-Atlantic", "Anchorage", "Nicosia",
                "first flagged square", "next to it" };
        for (int i = 0; i < places.length; i++) {
            LatLon p = places[i];
            b.append("\n=== ").append(names[i]).append(' ').append(Dump.of(p)).append('\n');
            b.append("at: ").append(Dump.of(g.at(p))).append('\n');
            DailyGrid.Area a = GpsRows.area(snap, p);
            b.append("area: ").append(Dump.of(a)).append('\n');
            b.append("level: ").append(GpsRows.level(a)).append('\n');
            b.append("headline: ").append(GpsRows.headline(a)).append('\n');
            b.append("sentence: ").append(GpsRows.sentence(a)).append('\n');
            b.append("hours:");
            for (boolean on : GpsRows.hours(a))
                b.append(on ? " 1" : " 0");
            b.append('\n');
            for (DailyGrid.Near n : a.flagged)
                b.append("row: ").append(GpsRows.row(n, p)).append('\n');
            List<DailyGrid.Near> near = g.near(p, 50);
            b.append("near 50 NM: ").append(near.size()).append('\n');
            for (DailyGrid.Near n : near)
                b.append("  ").append(n.square.i).append(',').append(n.square.j).append(' ')
                        .append(Golden.num(n.distanceM, 1)).append(" m\n");
        }
        double[][] views = { { 53, 12, 60, 30, 2000 }, { 30, 28, 38, 38, 2000 },
                { 33, 31, 34, 32, 200 }, { -60, -180, 75, 180, 2000 },
                { -60, -180, 75, 180, 20000 }, { 38, -78, 40, -76, 500 } };
        for (double[] v : views) {
            List<OverlayShape> d = Overlays.gps(g, v[0], v[1], v[2], v[3], v[4]);
            b.append("\n=== gps view ").append(Golden.num(v[0], 0)).append(',')
                    .append(Golden.num(v[1], 0)).append(' ').append(Golden.num(v[2], 0))
                    .append(',').append(Golden.num(v[3], 0)).append(" at ")
                    .append(Golden.num(v[4], 0)).append(" m/px: ").append(d.size())
                    .append(" shapes\n");
            for (int k = 0; k < d.size(); k++) {
                OverlayShape x = d.get(k);
                if (k < 40)
                    b.append(MapSpec.draw(Overlays.GROUP_GPS, x));
                else
                    b.append(x.id).append(' ').append(x.owner).append(' ')
                            .append(MapSpec.hex(x.style.strokeArgb)).append(' ')
                            .append(MapSpec.hex(x.style.fillArgb)).append(' ')
                            .append(Golden.num(x.style.width, 2)).append(' ')
                            .append(x.style.line).append(" \"").append(x.title).append("\" ")
                            .append(MapSpec.points(x)).append('\n');
            }
        }
        b.append("\ngps with no file: ").append(Overlays.gps(null, 0, 0, 1, 1, 10).size())
                .append('\n');
        for (DailyGrid.Level l : DailyGrid.Level.values())
            b.append("color ").append(l).append(' ').append(MapSpec.hex(OverlayPlan.gpsColor(l)))
                    .append(" word ").append(Dump.of(l.word)).append('\n');

        b.append("\n=== damaged files\n");
        String[] bad = { "", "not json", "{}",
                "{\"format\":\"other/1\",\"date\":\"2026-11-12\",\"cell_deg\":0.5,\"squares\":[]}",
                "{\"format\":\"s2-gps-quality/1\",\"date\":\"2026-11-12\",\"cell_deg\":0,\"squares\":[]}",
                "{\"format\":\"s2-gps-quality/1\",\"date\":\"2026-11-12\",\"cell_deg\":\"NaN\",\"squares\":[]}",
                "{\"format\":\"s2-gps-quality/1\",\"date\":\"2026-11-12\",\"cell_deg\":0.5,\"squares\":[[1,2,3]]}",
                "{\"format\":\"s2-gps-quality/1\",\"date\":\"2026-11-12\",\"cell_deg\":0.5,\"squares\":[[1,2,10,11,1]]}",
                "{\"format\":\"s2-gps-quality/1\",\"date\":\"2026-11-12\",\"cell_deg\":0.5,\"squares\":[[80,-201,10,5,1],[80,-201,10,5,1]]}",
                "{\"format\":\"s2-gps-quality/1\",\"date\":\"bad\",\"cell_deg\":0.5,\"squares\":[]}" };
        for (String x : bad) {
            try {
                DailyGrid d = DailyGrid.parse(x.getBytes(StandardCharsets.UTF_8));
                b.append(Dump.of(x)).append(": date ").append(d.date).append(" squares ")
                        .append(d.size()).append(" flagged ").append(d.flagged.size()).append('\n');
            } catch (DailyGrid.ParseException ex) {
                b.append(Dump.of(x)).append(": ").append(ex.getMessage()).append('\n');
            }
        }
        return b.toString();
    }

    // ----------------------------------------------------------- sessions

    String sessionsText() throws Exception {
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK 1.2 golden: engine sessions in virtual time\n");
        tfrSession(b);
        airSession(b);
        gpsSession(b);
        return b.toString();
    }

    /** Writes the TFR engine session to b; returns its snapshots, one list per start. */
    private List<List<Snapshot>> tfrSession(StringBuilder b) throws Exception {
        b.append("\n##### TFR engine\n");
        File dir = tmp.newFolder();
        VirtualScheduler s = new VirtualScheduler(Fixtures.utc("2026-11-02T12:30"));
        SetFaa faa = new SetFaa(SETS[0], s);
        Snaps snaps = new Snaps();
        TfrEngine e = new TfrEngine(s, faa, dir);
        e.setListener(snaps);
        e.start();
        int seen = 0;
        s.advance(60 * SEC);
        seen = tfrStep(b, "first load", faa, snaps, seen, dir);
        s.advance(10 * MIN);
        seen = tfrStep(b, "next poll, nothing changed", faa, snaps, seen, dir);
        faa.set = SETS[1];
        s.advance(10 * MIN);
        seen = tfrStep(b, "list changes to the Nov 3 set", faa, snaps, seen, dir);
        s.advance(30 * MIN);
        seen = tfrStep(b, "30 min later", faa, snaps, seen, dir);
        e.refreshNow();
        s.advance(SEC);
        seen = tfrStep(b, "manual refresh", faa, snaps, seen, dir);
        faa.down = true;
        s.advance(30 * MIN);
        seen = tfrStep(b, "FAA down 30 min", faa, snaps, seen, dir);
        s.advance(3 * HOUR);
        seen = tfrStep(b, "FAA down 3.5 h", faa, snaps, seen, dir);
        e.stop();
        s.advance(HOUR);
        tfrStep(b, "stopped", faa, snaps, seen, dir);

        VirtualScheduler s2 = new VirtualScheduler(s.now + 10 * MIN);
        SetFaa down = new SetFaa(SETS[1], s2);
        down.down = true;
        Snaps snaps2 = new Snaps();
        TfrEngine e2 = new TfrEngine(s2, down, dir);
        e2.setListener(snaps2);
        e2.start();
        s2.advance(60 * SEC);
        tfrStep(b, "restart offline from the saved copy", down, snaps2, 0, dir);
        e2.stop();
        return Arrays.asList(snaps.all, snaps2.all);
    }

    private static int tfrStep(StringBuilder b, String what, SetFaa faa, Snaps snaps, int seen,
            File dir) {
        b.append("\n=== ").append(what).append('\n');
        b.append("requests ").append(faa.log.size()).append(':');
        for (String l : faa.log)
            b.append("\n  ").append(l);
        b.append('\n');
        faa.log.clear();
        Format f = new Format(TimeZone.getTimeZone("UTC"));
        for (int i = seen; i < snaps.all.size(); i++) {
            Snapshot s = snaps.all.get(i);
            // The engine republishes every minute; items print when they change.
            String items = items(s);
            b.append(i).append(": ").append(snapshotHead(s));
            if (!items.equals(snaps.lastItems))
                b.append(items);
            snaps.lastItems = items;
            String status = "  statusLine: " + Rows.statusLine(s, f) + " | warning: "
                    + Rows.warningLine(s) + "\n";
            if (!status.equals(snaps.lastStatus))
                b.append(status);
            snaps.lastStatus = status;
        }
        b.append("cache ").append(files(dir)).append('\n');
        return snaps.all.size();
    }

    // ---------------------------------------------------------------- alerts

    /**
     * 1.2's notifications (core/app/Alerts since refactor step 5) on the TFR
     * and NAS sessions above, fed the way TfrPlugin feeds them: TFR snapshots
     * with new ids, NAS snapshots not read from the saved copy, one Alerts
     * per plugin start. Every question to the host is logged, so the order
     * 1.2 asked for the position and the alert distance stays pinned.
     */
    String alertsText() throws Exception {
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK 1.2 golden: notifications (new TFRs, national events, airports)\n");
        b.append("# inputs: the TFR session of sessions.txt and nas-session.txt\n");
        List<List<Snapshot>> tfr = tfrSession(new StringBuilder());
        List<List<NasSnapshot>> nas = nasSession(new StringBuilder());
        LatLon onTfr = onNewTfr(tfr);
        LatLon atAirport = atNewAirport(nas);
        // 0.3 degrees north: 18 NM away.
        LatLon nearAirport = new LatLon(atAirport.lat + 0.3, atAirport.lon);
        b.append("on a new TFR = ").append(onTfr).append('\n');
        b.append("at a new airport event = ").append(atAirport).append('\n');
        b.append("near it = ").append(nearAirport).append('\n');
        Object[][] who = {
                { "no position", null, null, false },
                { "DC", DC, null, false },
                { "LA, alert distance 500 NM", LA, 500, false },
                { "on a new TFR", onTfr, null, false },
                { "on a new TFR, security TFRs only", onTfr, null, true },
                { "on a new TFR, alerts off (0 NM)", onTfr, 0, false },
                { "at a new airport event", atAirport, null, false },
                { "18 NM from a new airport event", nearAirport, null, false },
                { "18 NM from a new airport event, alert distance 5 NM", nearAirport, 5,
                        false } };
        Format f = new Format(TimeZone.getTimeZone("UTC"));
        for (Object[] w : who) {
            b.append("\n=== ").append(w[0]).append(w[2] == null ? " (alert distance unset)" : "")
                    .append('\n');
            HostLog host = new HostLog(b, (LatLon) w[1]);
            if (w[2] != null)
                host.ints.put(Prefs.ALERT_NM, (Integer) w[2]);
            for (int run = 0; run < 2; run++) {
                b.append("-- ").append(run == 0 ? "start" : "restart offline").append('\n');
                Alerts a = new Alerts(host, host, host);
                for (Snapshot s : tfr.get(run))
                    if (!s.newIds.isEmpty()) {
                        b.append("tfr ").append(Golden.iso(s.nowMs)).append(" new=")
                                .append(s.newIds).append('\n');
                        a.newTfrs(s, (Boolean) w[3], f);
                    }
                for (NasSnapshot s : nas.get(run))
                    if (!s.fromCache) {
                        b.append("nas ").append(Golden.iso(s.nowMs)).append(" airportsOk=")
                                .append(Golden.iso(s.airportsOkMs)).append(" newNational=")
                                .append(s.newNational.size()).append('\n');
                        a.nas(s, f);
                    }
            }
        }
        return b.toString();
    }

    /** First outline point of the first live TFR among the session's new ids. */
    private static LatLon onNewTfr(List<List<Snapshot>> runs) {
        for (List<Snapshot> run : runs)
            for (Snapshot s : run)
                for (String id : s.newIds) {
                    Snapshot.Item it = s.find(id);
                    if (it == null || it.tfr == null
                            || it.tfr.stateAt(s.nowMs) == Schedule.State.EXPIRED)
                        continue;
                    for (TfrArea a : it.tfr.areas)
                        if (a.hasOutline())
                            return a.outline.get(0);
                }
        return null;
    }

    /** First ground stop or closure that appears after the first airport load. */
    private static LatLon atNewAirport(List<List<NasSnapshot>> runs) {
        Set<String> before = null;
        for (NasSnapshot s : runs.get(0)) {
            if (s.airportsOkMs <= 0)
                continue;
            Set<String> now = new HashSet<>();
            for (AirportEvent e : s.airports) {
                if (e.type != AirportEvent.Type.GROUND_STOP
                        && !(e.type == AirportEvent.Type.CLOSED && !e.partial))
                    continue;
                now.add(e.key());
                if (before != null && !before.contains(e.key()) && !Double.isNaN(e.lat))
                    return new LatLon(e.lat, e.lon);
            }
            before = now;
        }
        return null;
    }

    /** The host's side of Alerts: logs every question and notification. */
    static final class HostLog implements PositionSource, Settings, Notifier {
        final StringBuilder b;
        final LatLon self;
        final Map<String, Integer> ints = new HashMap<>();

        HostLog(StringBuilder b, LatLon self) {
            this.b = b;
            this.self = self;
        }

        @Override
        public LatLon self() {
            b.append("  ask position\n");
            return self;
        }

        @Override
        public int getInt(String key, int def) {
            b.append("  ask ").append(key).append('\n');
            Integer v = ints.get(key);
            return v == null ? def : v;
        }

        @Override
        public void post(int id, boolean red, String title, String message) {
            b.append("  notify base+").append(id - Alerts.NOTIFY_BASE)
                    .append(red ? " red " : " yellow ").append(Dump.of(title)).append(" | ")
                    .append(Dump.of(message)).append('\n');
        }

        @Override
        public String getString(String key, String def) {
            throw new AssertionError("Alerts reads only the alert distance");
        }

        @Override
        public void putString(String key, String value) {
            throw new AssertionError("Alerts saves nothing");
        }

        @Override
        public boolean getBoolean(String key, boolean def) {
            throw new AssertionError("Alerts reads only the alert distance");
        }

        @Override
        public void putBoolean(String key, boolean value) {
            throw new AssertionError("Alerts saves nothing");
        }
    }

    /** Deterministic airspace source: n features per page, logs requests. */
    static final class AirSrc implements AirspaceStore.Source {
        final VirtualScheduler sched;
        final long t0;
        final List<String> log = new ArrayList<>();
        int pages = 2, perPage = 2;
        boolean down, boxMore;

        AirSrc(VirtualScheduler sched) {
            this.sched = sched;
            this.t0 = sched.now;
        }

        String at() {
            return "+" + (sched.now - t0) / SEC + "s";
        }

        @Override
        public byte[] page(AirLayer.Source s, int offset) throws IOException {
            log.add(at() + " page " + s.service + " offset " + offset + (down ? " (down)" : ""));
            if (down)
                throw new IOException("HTTP 503");
            int p = offset / perPage;
            String[] fs = new String[perPage];
            for (int i = 0; i < perPage; i++)
                fs[i] = polygon("{\"NAME\":\"" + s.service + " " + p + "." + i + "\","
                        + "\"TYPE_CODE\":\"R\",\"LOCAL_TYPE\":\"NAT_SEC_AREA\"}",
                        38.8 + p * 0.05, -77.1 + i * 0.03, 0.02);
            return GoldenSnapshotTest.page(p < pages - 1, fs);
        }

        @Override
        public byte[] box(AirLayer.Source s, double south, double west, double north,
                double east, int offset) throws IOException {
            log.add(at() + " box " + s.service + String.format(Locale.ROOT,
                    " %.4f,%.4f %.4f,%.4f", south, west, north, east) + " offset " + offset
                    + (down ? " (down)" : ""));
            if (down)
                throw new IOException("HTTP 503");
            // Grid squares over most of the tile, so they fall in the view.
            return GoldenSnapshotTest.page(boxMore && offset == 0,
                    polygon("{\"CEILING\":" + (100 + offset) + ",\"APT1_LAANC\":1}",
                            south + 0.05, west + 0.05, 0.15),
                    polygon("{\"CEILING\":0}", south + 0.1, west + 0.1, 0.05));
        }
    }

    static final class AirSnaps implements AirspaceStore.Listener {
        final List<AirspaceSnapshot> all = new ArrayList<>();
        String last;

        @Override
        public void onAirspace(AirspaceSnapshot s) {
            all.add(s);
        }
    }

    private void airSession(StringBuilder b) throws Exception {
        b.append("\n##### airspace store\n");
        File dir = tmp.newFolder();
        VirtualScheduler s = new VirtualScheduler(Fixtures.utc("2026-11-02T12:30"));
        AirSrc src = new AirSrc(s);
        AirSnaps out = new AirSnaps();
        AirspaceStore st = new AirspaceStore(s, src, dir);
        st.setListener(out);
        int seen = 0;
        st.setEnabled(EnumSet.of(AirLayer.PROHIBITED, AirLayer.DEFENSE));
        s.advance(SEC);
        seen = airStep(b, "enable prohibited and defense", src, out, seen, dir);
        st.setEnabled(EnumSet.of(AirLayer.PROHIBITED, AirLayer.DEFENSE, AirLayer.UAS_GRID));
        st.setView(38.85, -77.1, 38.95, -76.95);
        s.advance(SEC);
        seen = airStep(b, "drone grid on, zoomed in on DC", src, out, seen, dir);
        st.setView(38.0, -78.0, 40.0, -76.0);
        s.advance(SEC);
        seen = airStep(b, "zoomed out too far for the grid", src, out, seen, dir);
        src.boxMore = true;
        st.setView(39.25, -76.7, 39.32, -76.6);
        s.advance(SEC);
        seen = airStep(b, "zoomed in on Baltimore, grid tile with a second page", src, out,
                seen, dir);
        src.boxMore = false;
        s.advance(AirspaceStore.REFRESH_MS + HOUR);
        st.setView(38.86, -77.06, 38.9, -77.0);
        s.advance(SEC);
        seen = airStep(b, "a week later", src, out, seen, dir);
        src.down = true;
        st.refreshNow();
        s.advance(SEC);
        seen = airStep(b, "manual refresh while the FAA is down", src, out, seen, dir);
        s.advance(AirspaceStore.RETRY_MS + MIN);
        seen = airStep(b, "after the retry wait", src, out, seen, dir);
        st.setEnabled(EnumSet.of(AirLayer.PROHIBITED));
        s.advance(SEC);
        seen = airStep(b, "defense and grid off", src, out, seen, dir);
        st.stop();
        s.advance(HOUR);
        airStep(b, "stopped", src, out, seen, dir);

        VirtualScheduler s2 = new VirtualScheduler(s.now + HOUR);
        AirSrc down = new AirSrc(s2);
        down.down = true;
        AirSnaps out2 = new AirSnaps();
        AirspaceStore st2 = new AirspaceStore(s2, down, dir);
        st2.setListener(out2);
        st2.setEnabled(EnumSet.of(AirLayer.PROHIBITED, AirLayer.DEFENSE, AirLayer.UAS_GRID));
        st2.setView(38.86, -77.06, 38.9, -77.0);
        s2.advance(SEC);
        airStep(b, "restart offline", down, out2, 0, dir);
        st2.stop();
    }

    private static int airStep(StringBuilder b, String what, AirSrc src, AirSnaps out,
            int seen, File dir) {
        b.append("\n=== ").append(what).append('\n');
        for (String l : src.log)
            b.append("request ").append(l).append('\n');
        src.log.clear();
        for (int i = seen; i < out.all.size(); i++) {
            AirspaceSnapshot a = out.all.get(i);
            b.append("snapshot ").append(i).append(" now=").append(Golden.iso(a.nowMs));
            // The store republishes on a timer: the body prints when it changes.
            String body = airBody(a);
            b.append(body.equals(out.last) ? " (no change)\n" : "\n" + body);
            out.last = body;
        }
        b.append("cache ").append(files(dir)).append('\n');
        return out.all.size();
    }

    private static String airBody(AirspaceSnapshot a) {
        StringBuilder b = new StringBuilder();
        {
            for (Map.Entry<AirLayer, AirspaceSnapshot.Status> e : sorted(a.status).entrySet()) {
                AirspaceSnapshot.Status st = e.getValue();
                if (!st.on && st.count == 0 && st.error == null && st.note == null)
                    continue;
                b.append("  ").append(e.getKey()).append(" on=").append(st.on).append(" count=")
                        .append(st.count).append(" ok=").append(Golden.iso(st.okMs))
                        .append(" error=").append(Dump.of(st.error)).append(" note=")
                        .append(Dump.of(st.note)).append('\n');
            }
            for (Map.Entry<AirLayer, List<AirFeature>> e : sorted(a.features).entrySet()) {
                b.append("  features ").append(e.getKey()).append(':');
                for (AirFeature f : e.getValue())
                    b.append(' ').append(f.uid);
                b.append('\n');
            }
        }
        return b.toString();
    }

    private static <V> Map<AirLayer, V> sorted(Map<AirLayer, V> m) {
        Map<AirLayer, V> out = new EnumMap<>(AirLayer.class);
        out.putAll(m);
        return out;
    }

    static final class GpsSrc implements GpsMonitor.Source {
        final VirtualScheduler sched;
        final long t0;
        final List<String> log = new ArrayList<>();
        byte[] file = GPS_REAL;
        boolean down;

        GpsSrc(VirtualScheduler sched) {
            this.sched = sched;
            this.t0 = sched.now;
        }

        long lastCallMs;

        @Override
        public byte[] latest() throws IOException {
            lastCallMs = sched.now;
            log.add("+" + (sched.now - t0) / SEC + "s latest" + (down ? " (down)" : ""));
            if (down)
                throw new IOException("HTTP 503");
            return file;
        }
    }

    static final class GpsSnaps implements GpsMonitor.Listener {
        final List<GpsSnapshot> all = new ArrayList<>();

        @Override
        public void onGps(GpsSnapshot s) {
            all.add(s);
        }
    }

    private void gpsSession(StringBuilder b) throws Exception {
        b.append("\n##### GPS monitor\n");
        File dir = tmp.newFolder();
        VirtualScheduler s = new VirtualScheduler(Fixtures.utc("2026-11-13T07:00"));
        GpsSrc src = new GpsSrc(s);
        GpsSnaps out = new GpsSnaps();
        GpsMonitor m = new GpsMonitor(s, src, dir);
        m.setListener(out);
        m.start();
        int seen = 0;
        s.advance(SEC);
        seen = gpsStep(b, "start", src, out, seen, dir);
        s.advance(GpsMonitor.CHECK_MS);
        seen = gpsStep(b, "an hour later (file still current)", src, out, seen, dir);
        byte[] nov13 = ("{\"format\":\"s2-gps-quality/1\",\"date\":\"2026-11-13\","
                + "\"cell_deg\":0.5,\"squares\":[[77,-155,40,30,7],[77,-154,40,1,1]]}")
                .getBytes(StandardCharsets.UTF_8);
        src.file = nov13;
        s.advance(Fixtures.utc("2026-11-14T07:30") - s.now);
        seen = gpsStep(b, "next morning: yesterday's file is due", src, out, seen, dir);
        long savedAt = src.lastCallMs;
        src.file = GPS_REAL;
        m.refreshNow();
        s.advance(SEC);
        seen = gpsStep(b, "a mirror serves the older file (kept the newer one)", src, out,
                seen, dir);
        src.file = "garbage".getBytes(StandardCharsets.UTF_8);
        m.refreshNow();
        s.advance(SEC);
        seen = gpsStep(b, "manual refresh again within a minute (ignored)", src, out, seen,
                dir);
        s.advance(2 * MIN);
        m.refreshNow();
        s.advance(SEC);
        seen = gpsStep(b, "damaged download (manual refresh)", src, out, seen, dir);
        src.down = true;
        s.advance(Fixtures.utc("2026-11-15T02:00") - s.now);
        seen = gpsStep(b, "server down after midnight UTC", src, out, seen, dir);
        m.stop();
        s.advance(3 * GpsMonitor.CHECK_MS);
        gpsStep(b, "stopped", src, out, seen, dir);

        // 1.2 dated the saved copy by its file time; since core refactor step
        // 5 ok.txt beside it holds the time. Set the file times to the virtual
        // save time as well, as a real device clock would have, so the
        // snapshot reads the same either way.
        for (File f : dir.listFiles())
            f.setLastModified(savedAt);
        VirtualScheduler s2 = new VirtualScheduler(s.now + 3 * DAY);
        GpsSrc down = new GpsSrc(s2);
        down.down = true;
        GpsSnaps out2 = new GpsSnaps();
        GpsMonitor m2 = new GpsMonitor(s2, down, dir);
        m2.setListener(out2);
        m2.start();
        s2.advance(SEC);
        gpsStep(b, "restart offline 3 days later", down, out2, 0, dir);
        m2.stop();
    }

    private static int gpsStep(StringBuilder b, String what, GpsSrc src, GpsSnaps out,
            int seen, File dir) {
        b.append("\n=== ").append(what).append('\n');
        for (String l : src.log)
            b.append("request ").append(l).append('\n');
        src.log.clear();
        for (int i = seen; i < out.all.size(); i++) {
            GpsSnapshot g = out.all.get(i);
            b.append("snapshot ").append(i).append(" now=").append(Golden.iso(g.nowMs))
                    .append(" grid=").append(g.grid == null ? "none"
                            : g.grid.date + " (" + g.grid.size() + " squares)")
                    .append(" ok=").append(Golden.iso(g.okMs)).append(" error=")
                    .append(Dump.of(g.error)).append(" old=").append(g.old()).append('\n');
            b.append("  status: ").append(GpsRows.status(g)).append('\n');
            DailyGrid.Area a = GpsRows.area(g, DC);
            // The pane shows the area only once there is one.
            b.append("  DC: ").append(a == null ? "no area" : GpsRows.headline(a) + " | "
                    + GpsRows.sentence(a)).append('\n');
        }
        b.append("cache ").append(files(dir)).append('\n');
        return out.all.size();
    }
}
