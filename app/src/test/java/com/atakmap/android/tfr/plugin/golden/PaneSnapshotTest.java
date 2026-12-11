package com.atakmap.android.tfr.plugin.golden;

import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.PaneFixtures;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.engine.TfrEngine;
import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.nas.National;
import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.android.tfr.plugin.ui.TfrPane;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Refactor step 4: golden of the pane itself. Builds the real pane with
 * Android's own views on the JVM (Robolectric) in about thirty states (every
 * page, the detail pages, empty, failing and stale data, filters, a
 * collapsed section, switches off, another time zone, a display error) and
 * records:
 * <ul>
 * <li>pane.txt: every view with every property the pane sets
 * ({@link ViewDump}), and for each tappable view what tapping it does: the
 * calls the pane makes to the plugin, the page it shows next and a
 * fingerprint of every view after the tap;</li>
 * <li>build/pane-shots/: a screenshot of each state (not compared: fonts
 * can differ between machines).</li>
 * </ul>
 * Taken from 1.2's own pane before the screen model, so the model and its
 * Android renderer can prove they build the same views and taps.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w400dp-h800dp-xhdpi")
public class PaneSnapshotTest {

    static final long MIN = 60_000L, HOUR = 3_600_000L, DAY = 24 * HOUR;
    static final LatLon DC = GoldenSnapshotTest.DC, LA = GoldenSnapshotTest.LA;
    static final LatLon KALININGRAD = new LatLon(54.71, 20.51);
    static final int WIDTH_PX = 800, MAX_SHOT_PX = 8000;
    /** Tap at most this many views of one kind (rows of a list) per state. */
    static final int TAPS_PER_KIND = 4;

    private TimeZone zone0;
    private Locale locale0;

    @Before
    public void setUp() {
        zone0 = TimeZone.getDefault();
        locale0 = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @After
    public void tearDown() {
        TimeZone.setDefault(zone0);
        Locale.setDefault(locale0);
    }

    // ------------------------------------------------------------- inputs

    /** The inputs every state picks from. */
    static final class Inputs {
        Snapshot tfr, tfrStale, tfrNone;
        NasSnapshot nas, nasFailing, nasSaved, nasNever, nasNoAdvisories;
        GpsSnapshot gps, gpsOld, gpsFailing;
        AirspaceSnapshot air;
        String airUid;
    }

    static Inputs inputs(File dir) throws Exception {
        Inputs in = new Inputs();
        VirtualScheduler s = new VirtualScheduler(Fixtures.utc("2026-11-03T14:00"));
        TfrEngine e = new TfrEngine(s, new GoldenSnapshotTest.SetFaa("2026-11-03", s),
                mkdir(new File(dir, "tfr")));
        GoldenSnapshotTest.Snaps snaps = new GoldenSnapshotTest.Snaps();
        e.setListener(snaps);
        e.start();
        s.advance(60_000L);
        e.stop();
        in.tfr = snaps.last();
        in.tfrStale = GoldenSnapshotTest.at(in.tfr, 26 * HOUR);
        in.tfrNone = new Snapshot(Collections.<Snapshot.Item>emptyList(), in.tfr.nowMs,
                in.tfr.nowMs - MIN, in.tfr.nowMs - MIN, null, false,
                Collections.<String>emptyList());

        List<AirportEvent> airports = AirportEvent.parse(
                Fixtures.read(GoldenSnapshotTest.NAS + "airport-events.json"));
        long now = Fixtures.utc("2026-11-13T21:30");
        List<National.Event> nat = National.active(GoldenSnapshotTest.list("adv_list.html"),
                GoldenSnapshotTest.texts(), now);
        List<National.Event> none = Collections.emptyList();
        in.nas = new NasSnapshot(now, airports, now - MIN, null, nat, now - MIN, null, none);
        in.nasFailing = new NasSnapshot(now + 2 * HOUR, airports, now - MIN, "HTTP 503", nat,
                now - MIN, "timeout", none);
        in.nasSaved = new NasSnapshot(now, airports, now - MIN, null, nat, now - MIN, null,
                none, true);
        in.nasNever = new NasSnapshot(now, Collections.<AirportEvent>emptyList(), 0,
                "HTTP 503", none, 0, "no answer", none);
        in.nasNoAdvisories = new NasSnapshot(now, airports, now - MIN, null, none, 0, null,
                none);

        DailyGrid g = DailyGrid.parse(GoldenSnapshotTest.GPS_REAL);
        long gnow = Fixtures.utc("2026-11-13T15:00");
        in.gps = new GpsSnapshot(gnow, g, gnow - 30 * MIN, null);
        in.gpsOld = new GpsSnapshot(gnow + 3 * DAY, g, gnow, "HTTP 503");
        in.gpsFailing = new GpsSnapshot(gnow, null, 0, "HTTP 404");

        Map<AirLayer, List<AirFeature>> features = new EnumMap<>(AirLayer.class);
        for (Map.Entry<String, byte[]> p : GoldenSnapshotTest.airPages().entrySet()) {
            String base = p.getKey();
            AirLayer l = AirLayer.valueOf(base.substring(0, base.indexOf('-')));
            if (l != AirLayer.PROHIBITED && l != AirLayer.SPECIAL_RULES)
                continue;
            if (!features.containsKey(l))
                features.put(l, new ArrayList<AirFeature>());
            features.get(l).addAll(AirFeature.parse(p.getValue(), l, base).features);
        }
        long anow = Fixtures.utc("2026-11-13T16:00");
        Map<AirLayer, AirspaceSnapshot.Status> st = new EnumMap<>(AirLayer.class);
        st.put(AirLayer.PROHIBITED, PaneFixtures.status(true,
                features.get(AirLayer.PROHIBITED).size(), anow - 2 * DAY, null, ""));
        st.put(AirLayer.SPECIAL_RULES, PaneFixtures.status(true, 1, anow - HOUR, null, ""));
        st.put(AirLayer.DEFENSE, PaneFixtures.status(true, 0, 0, "HTTP 500 from the FAA", ""));
        st.put(AirLayer.RESTRICTED, PaneFixtures.status(true, -1, 0, null, ""));
        st.put(AirLayer.MOA_W_A, PaneFixtures.status(false, 0, 0, null, ""));
        st.put(AirLayer.UAS_GRID, PaneFixtures.status(true, 12, anow - DAY, null,
                "zoom in to see"));
        st.put(AirLayer.UAS_NATSEC, PaneFixtures.status(true, -1, 0, null, ""));
        in.air = new AirspaceSnapshot(anow, st, features);
        in.airUid = features.get(AirLayer.PROHIBITED).get(0).uid;
        return in;
    }

    static File mkdir(File f) {
        if (!f.isDirectory() && !f.mkdirs())
            throw new IllegalStateException("cannot create " + f);
        return f;
    }

    // ------------------------------------------------------------- the plugin side

    /** The plugin as the pane sees it: answers questions, logs what it is asked to do. */
    static final class Rec implements TfrPane.Actions {
        final List<String> log = new ArrayList<>();
        final Set<Rows.Box> collapsed = EnumSet.noneOf(Rows.Box.class);
        LatLon self, where;
        boolean failSelf;

        @Override
        public void refresh() {
            log.add("refresh");
        }

        @Override
        public void setSecurityOnly(boolean on) {
            log.add("setSecurityOnly " + on);
        }

        @Override
        public void setShowEnded(boolean on) {
            log.add("setShowEnded " + on);
        }

        @Override
        public void setMapVisible(boolean on) {
            log.add("setMapVisible " + on);
        }

        @Override
        public void setLabelsVisible(boolean on) {
            log.add("setLabelsVisible " + on);
        }

        @Override
        public boolean isCollapsed(Rows.Box box) {
            return collapsed.contains(box);
        }

        @Override
        public void setCollapsed(Rows.Box box, boolean c) {
            log.add("setCollapsed " + box + " " + c);
            if (c)
                collapsed.add(box);
            else
                collapsed.remove(box);
        }

        @Override
        public boolean goTo(String id) {
            log.add("goTo " + id);
            return true;
        }

        @Override
        public void panTo(double lat, double lon) {
            log.add("panTo " + Golden.num(lat, 5) + "," + Golden.num(lon, 5));
        }

        @Override
        public void zoomTo(double s, double w, double n, double e) {
            log.add("zoomTo " + Golden.num(s, 5) + "," + Golden.num(w, 5) + ","
                    + Golden.num(n, 5) + "," + Golden.num(e, 5));
        }

        @Override
        public LatLon self() {
            if (failSelf)
                throw new IllegalStateException("position source failed");
            return self;
        }

        @Override
        public LatLon where() {
            return where;
        }

        @Override
        public void onPage(int page) {
            log.add("onPage " + page);
        }

        @Override
        public void setGpsLayer(boolean on) {
            log.add("setGpsLayer " + on);
        }

        @Override
        public void setAirLayer(AirLayer layer, boolean on) {
            log.add("setAirLayer " + layer + " " + on);
        }

        @Override
        public void refreshAirspace() {
            log.add("refreshAirspace");
        }
    }

    // ------------------------------------------------------------- states

    interface Nav {
        void go(TfrPane p, Rec r);
    }

    /** One pane state: switches, position, data, zone, and how to get there. */
    static final class State {
        final String name;
        boolean onMap = true, labels = true, secOnly, ended, gpsLayer, failSelf;
        LatLon self, where;
        Snapshot tfr;
        NasSnapshot nas;
        GpsSnapshot gps;
        AirspaceSnapshot air;
        String zone = "UTC";
        Set<Rows.Box> collapsed = EnumSet.noneOf(Rows.Box.class);
        Nav nav;

        State(String name) {
            this.name = name;
        }

        State at(LatLon p) {
            self = p;
            where = p;
            return this;
        }

        State data(Snapshot t, NasSnapshot n, GpsSnapshot g, AirspaceSnapshot a) {
            tfr = t;
            nas = n;
            gps = g;
            air = a;
            return this;
        }

        State page(final int page) {
            nav = new Nav() {
                @Override
                public void go(TfrPane p, Rec r) {
                    if (page != TfrPane.PAGE_HOME)
                        p.showPage(page);
                }
            };
            return this;
        }

        State nav(Nav n) {
            nav = n;
            return this;
        }

        /** Builds the pane the way TfrPlugin does, then navigates. */
        TfrPane build(Rec r) {
            TimeZone.setDefault(TimeZone.getTimeZone(zone));
            r.self = self;
            r.where = where;
            r.collapsed.addAll(collapsed);
            TfrPane p = new TfrPane(RuntimeEnvironment.getApplication(), r, onMap, labels,
                    secOnly, ended, gpsLayer);
            if (tfr != null)
                p.update(tfr);
            if (nas != null)
                p.updateNas(nas);
            if (gps != null)
                p.updateGps(gps);
            if (air != null)
                p.updateAirspace(air);
            p.showPage(TfrPane.PAGE_HOME);
            r.failSelf = failSelf;
            if (nav != null)
                nav.go(p, r);
            r.log.clear();
            return p;
        }
    }

    static List<State> states(final Inputs in) {
        List<State> l = new ArrayList<>();
        l.add(new State("starting: nothing loaded yet"));
        l.add(new State("home, all loaded, at DC").at(DC).data(in.tfr, in.nas, in.gps, in.air));
        l.add(new State("home, all loaded, no position").data(in.tfr, in.nas, in.gps, in.air));
        State s = new State("home, at Kaliningrad, TFR shapes off, GPS squares on").at(KALININGRAD)
                .data(in.tfr, in.nas, in.gps, in.air);
        s.onMap = false;
        s.gpsLayer = true;
        l.add(s);
        l.add(new State("home, everything failing or stale").at(DC)
                .data(in.tfrStale, in.nasFailing, in.gpsFailing, null));
        l.add(new State("home, GPS only").at(DC).data(null, null, in.gps, null));
        l.add(new State("airspace, at DC").at(DC).data(in.tfr, in.nas, in.gps, in.air)
                .page(TfrPane.PAGE_AIRSPACE));
        l.add(new State("airspace, no position, saved copy").data(in.tfr, in.nasSaved, null, null)
                .page(TfrPane.PAGE_AIRSPACE));
        l.add(new State("airspace, never loaded").at(DC).data(null, in.nasNever, null, null)
                .page(TfrPane.PAGE_AIRSPACE));
        l.add(new State("airspace, advisories not read yet").at(DC)
                .data(null, in.nasNoAdvisories, null, null).page(TfrPane.PAGE_AIRSPACE));
        l.add(new State("airspace, NAS not started").at(DC).data(in.tfr, null, null, null)
                .page(TfrPane.PAGE_AIRSPACE));
        l.add(new State("airport detail, first airport from DC").at(DC)
                .data(in.tfr, in.nas, null, null).nav(new Nav() {
                    @Override
                    public void go(TfrPane p, Rec r) {
                        p.showPage(TfrPane.PAGE_AIRSPACE);
                        clickRow(p, 0);
                    }
                }));
        l.add(new State("airport detail, an airport with no position").data(in.tfr, in.nas,
                null, null).nav(new Nav() {
                    @Override
                    public void go(TfrPane p, Rec r) {
                        p.showPage(TfrPane.PAGE_AIRSPACE);
                        clickRow(p, rowWithoutPosition(in.nas));
                    }
                }));
        l.add(new State("tfrs, all types, at DC").at(DC).data(in.tfr, in.nas, in.gps, in.air)
                .page(TfrPane.PAGE_TFRS));
        s = new State("tfrs, security only, no position").data(in.tfr, in.nas, null, null)
                .page(TfrPane.PAGE_TFRS);
        s.secOnly = true;
        l.add(s);
        s = new State("tfrs, with ended, at LA, active collapsed").at(LA)
                .data(in.tfr, null, null, null).page(TfrPane.PAGE_TFRS);
        s.ended = true;
        s.collapsed.add(Rows.Box.ACTIVE);
        l.add(s);
        l.add(new State("tfrs, list 26 h old").at(DC).data(in.tfrStale, null, null, null)
                .page(TfrPane.PAGE_TFRS));
        l.add(new State("tfrs, FAA lists none").at(DC).data(in.tfrNone, null, null, null)
                .page(TfrPane.PAGE_TFRS));
        l.add(new State("tfrs, not loaded yet").at(DC).data(null, in.nas, null, null)
                .page(TfrPane.PAGE_TFRS));
        l.add(new State("tfr detail, first TFR from DC").at(DC).data(in.tfr, in.nas, null, null)
                .nav(new Nav() {
                    @Override
                    public void go(TfrPane p, Rec r) {
                        p.showDetail(firstTfr(in.tfr, DC));
                    }
                }));
        s = new State("tfr detail, New York time").at(DC).data(in.tfr, null, null, null)
                .nav(new Nav() {
                    @Override
                    public void go(TfrPane p, Rec r) {
                        p.showDetail(firstTfr(in.tfr, DC));
                    }
                });
        s.zone = "America/New_York";
        l.add(s);
        l.add(new State("tfr detail, no longer listed").at(DC).data(in.tfr, null, null, null)
                .nav(new Nav() {
                    @Override
                    public void go(TfrPane p, Rec r) {
                        p.showDetail("9/9999");
                    }
                }));
        l.add(new State("gps, Kaliningrad").at(KALININGRAD).data(in.tfr, in.nas, in.gps, null)
                .page(TfrPane.PAGE_GPS));
        l.add(new State("gps, DC").at(DC).data(null, null, in.gps, null).page(TfrPane.PAGE_GPS));
        l.add(new State("gps, no position").data(null, null, in.gps, null)
                .page(TfrPane.PAGE_GPS));
        l.add(new State("gps, never downloaded (HTTP 404)").at(DC)
                .data(null, null, in.gpsFailing, null).page(TfrPane.PAGE_GPS));
        l.add(new State("gps, file 3 days old, download failing").at(KALININGRAD)
                .data(null, null, in.gpsOld, null).page(TfrPane.PAGE_GPS));
        l.add(new State("gps, not started").at(DC).data(in.tfr, null, null, null)
                .page(TfrPane.PAGE_GPS));
        l.add(new State("notams").at(DC).data(in.tfr, in.nas, null, null)
                .page(TfrPane.PAGE_NOTAMS));
        l.add(new State("map layers").at(DC).data(in.tfr, in.nas, null, in.air)
                .page(TfrPane.PAGE_LAYERS));
        l.add(new State("map layers, not started").at(DC).data(in.tfr, null, null, null)
                .page(TfrPane.PAGE_LAYERS));
        l.add(new State("airspace area detail").at(DC).data(in.tfr, in.nas, null, in.air)
                .nav(new Nav() {
                    @Override
                    public void go(TfrPane p, Rec r) {
                        p.showAirDetail(in.airUid);
                    }
                }));
        l.add(new State("airspace area detail, no longer loaded").at(DC)
                .data(in.tfr, in.nas, null, in.air).nav(new Nav() {
                    @Override
                    public void go(TfrPane p, Rec r) {
                        p.showAirDetail("gone");
                    }
                }));
        l.add(new State("back from a detail page").at(DC).data(in.tfr, in.nas, null, null)
                .nav(new Nav() {
                    @Override
                    public void go(TfrPane p, Rec r) {
                        p.showDetail(firstTfr(in.tfr, DC));
                        p.back();
                    }
                }));
        s = new State("display error: position source throws").at(DC)
                .data(in.tfr, in.nas, null, null).nav(new Nav() {
                    @Override
                    public void go(TfrPane p, Rec r) {
                        p.showPage(TfrPane.PAGE_TFRS);
                    }
                });
        s.failSelf = true;
        l.add(s);
        return l;
    }

    /** Taps the i-th row of the content (an airport row). */
    static void clickRow(TfrPane p, int i) {
        ViewGroup content = content(p);
        int seen = 0;
        for (int k = 0; k < content.getChildCount(); k++) {
            View v = content.getChildAt(k);
            if (v instanceof ViewGroup && v.hasOnClickListeners()) {
                if (seen++ == i) {
                    v.performClick();
                    return;
                }
            }
        }
        throw new AssertionError("no row " + i);
    }

    /** Index, among the airport rows, of the first airport without a position. */
    static int rowWithoutPosition(NasSnapshot nas) {
        List<com.atakmap.android.tfr.plugin.core.present.NasRows.AirportRow> rows =
                com.atakmap.android.tfr.plugin.core.present.NasRows.airports(nas, null);
        for (int i = 0; i < rows.size() && i < 150; i++)
            if (Double.isNaN(rows.get(i).event.lat))
                return i;
        return 0;
    }

    static String firstTfr(Snapshot s, LatLon self) {
        List<Rows.Row> rows = Rows.build(s, new Rows.Filter(false, false), self,
                new com.atakmap.android.tfr.plugin.core.present.Format(
                        TimeZone.getTimeZone("UTC")));
        return rows.get(0).id;
    }

    static ViewGroup root(TfrPane p) {
        return (ViewGroup) ((ViewGroup) p.getView()).getChildAt(0);
    }

    static ViewGroup content(TfrPane p) {
        return (ViewGroup) root(p).getChildAt(2);
    }

    // ------------------------------------------------------------- the golden

    @Test
    public void pane() throws Exception {
        Inputs in = inputs(Files.createTempDirectory("pane").toFile());
        List<State> states = states(in);
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK 1.2 golden: the pane's views and taps (Robolectric, ")
                .append("400 dp wide at 2 px per dp; sizes in px)\n");
        b.append("# TFRs: Nov 3 list at 14:01Z; NAS: Nov 13 at 21:30Z; GPS: Nov 12 file;")
                .append(" airspace: SYNTHETIC pages\n");
        File shots = new File("build/pane-shots");
        shots.mkdirs();
        int n = 0;
        for (State s : states) {
            n++;
            b.append("\n##### ").append(n).append(". ").append(s.name).append('\n');
            Rec r = new Rec();
            TfrPane p = s.build(r);
            String dump = ViewDump.of(p.getView());
            if (s.tfr == null && s.nas == null)
                dump = maskClock(dump);
            b.append(dump);
            shot(p.getView(), new File(shots, String.format(Locale.US, "%02d-%s.png", n,
                    s.name.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("-$", ""))));
            taps(b, s);
        }
        Golden.check("pane.txt", b.toString());
    }

    /** The same views in another default locale (the pane must not depend on it). */
    @Test
    public void sameUnderGermanLocale() throws Exception {
        Inputs in = inputs(Files.createTempDirectory("pane").toFile());
        for (State s : states(in)) {
            Locale.setDefault(Locale.US);
            String us = ViewDump.of(s.build(new Rec()).getView());
            Locale.setDefault(Locale.GERMANY);
            String de = ViewDump.of(s.build(new Rec()).getView());
            if (s.tfr == null && s.nas == null) {
                us = maskClock(us);
                de = maskClock(de);
            }
            assertEquals(s.name, us, de);
        }
    }

    /** With no TFR or NAS data the header shows the device clock. */
    static String maskClock(String dump) {
        return dump.replaceFirst("T \"\\d{4}Z\"", "T \"<clock>\"");
    }

    /**
     * Taps every tappable view (at most {@link #TAPS_PER_KIND} of one kind),
     * each on a freshly built pane: what the pane asked the plugin to do and
     * where it went.
     */
    static void taps(StringBuilder b, State s) {
        Rec r0 = new Rec();
        List<View> clickables = new ArrayList<>();
        collect(s.build(r0).getView(), clickables);
        Map<String, Integer> kinds = new HashMap<>();
        for (int i = 0; i < clickables.size(); i++) {
            View v0 = clickables.get(i);
            String kind = kind(v0);
            Integer k = kinds.get(kind);
            kinds.put(kind, k == null ? 1 : k + 1);
            if (k != null && k >= TAPS_PER_KIND)
                continue;
            b.append("tap ").append(ViewDump.name(v0));
            if (!v0.isEnabled()) {
                b.append(": disabled\n");
                continue;
            }
            Rec r = new Rec();
            TfrPane p = s.build(r);
            List<View> now = new ArrayList<>();
            collect(p.getView(), now);
            now.get(i).performClick();
            b.append(": ").append(r.log.isEmpty() ? "-" : String.join("; ", r.log))
                    .append(" => ").append(where(p)).append('\n');
        }
    }

    static void collect(View v, List<View> out) {
        if (v.hasOnClickListeners())
            out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++)
                collect(g.getChildAt(i), out);
        }
    }

    /** Rows of one list share a kind: same ancestors and same own shape. */
    static String kind(View v) {
        StringBuilder b = new StringBuilder();
        b.append(v.getClass().getSimpleName()).append(v instanceof ViewGroup
                ? ((ViewGroup) v).getChildCount() : -1);
        for (View p = (View) v.getParent(); p != null && p.getParent() instanceof View;
                p = (View) p.getParent())
            b.append('<').append(p.getClass().getSimpleName());
        return b.toString();
    }

    /** Page title, then the first text of the page, after a tap. */
    static String where(TfrPane p) {
        ViewGroup header = (ViewGroup) root(p).getChildAt(0);
        String title = ((TextView) header.getChildAt(1)).getText().toString();
        String first = content(p).getChildCount() == 0 ? ""
                : ViewDump.firstText(content(p).getChildAt(0));
        if (first != null && first.length() > 70)
            first = first.substring(0, 70) + "…";
        return "page " + p.page() + " " + title + " | " + ViewDump.quote(String.valueOf(first))
                + " | views " + digest(maskClock(ViewDump.of(p.getView())));
    }

    /** Short fingerprint of a whole view dump: any change in what is shown changes it. */
    static String digest(String s) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 4; i++)
                b.append(String.format(Locale.US, "%02x", d[i] & 0xFF));
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Full-height screenshot of the pane, 400 dp wide. */
    static void shot(View v, File f) throws IOException {
        View inner = ((ViewGroup) v).getChildAt(0);
        v.measure(View.MeasureSpec.makeMeasureSpec(WIDTH_PX, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = Math.min(Math.max(inner.getMeasuredHeight(), 100), MAX_SHOT_PX);
        v.measure(View.MeasureSpec.makeMeasureSpec(WIDTH_PX, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, WIDTH_PX, h);
        Bitmap bm = Bitmap.createBitmap(WIDTH_PX, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bm));
        try (FileOutputStream o = new FileOutputStream(f)) {
            bm.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
