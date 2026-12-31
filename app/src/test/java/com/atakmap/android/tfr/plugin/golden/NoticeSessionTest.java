package com.atakmap.android.tfr.plugin.golden;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.Boundary;
import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.app.Prefs;
import com.atakmap.android.tfr.plugin.core.app.TfrSession;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceStore;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NasMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngines;
import com.atakmap.android.tfr.plugin.core.engine.Scheduler;
import com.atakmap.android.tfr.plugin.core.engine.TfrEngine;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.notice.NoticeFixtures;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayLabel;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.ArrayList;
import java.util.List;

/**
 * S2's report of Dec 29, 2026, end to end: the FAA closed part of Cuban
 * airspace (KICZ A0062/26, around Guantanamo) and the plugin showed nothing.
 * The whole session runs on the FAA's page and files as they were.
 */
public class NoticeSessionTest {

    private static final long MIN = 60_000L;
    private static final String CUBA_UID = "tfrtak-ntc-OVERSEAS:A0062/26~1";

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private VirtualScheduler v;
    private SessionGoldenTest.Host h;
    private NoticeFixtures.All site;
    private TfrSession s;

    @Before
    public void start() throws Exception {
        v = new VirtualScheduler(Fixtures.utc("2026-12-30T02:35"));
        h = new SessionGoldenTest.Host(v);
        site = new NoticeFixtures.All();
        s = session(site);
        s.start();
        v.advance(MIN);
    }

    private TfrSession session(NoticeFixtures.All from) throws Exception {
        SessionGoldenTest.Sources src = new SessionGoldenTest.Sources(v);
        return new TfrSession(new TfrSession.Engines(
                new TfrEngine(SessionGoldenTest.own(v), src.faa, tmp.newFolder()),
                new NasMonitor(SessionGoldenTest.own(v), src.nas, tmp.newFolder()),
                new AirspaceStore(SessionGoldenTest.own(v), src.air, tmp.newFolder()),
                new GpsMonitor(SessionGoldenTest.own(v), src.gps, tmp.newFolder()),
                NoticeEngines.all(from, new NoticeEngines.Schedulers() {
                    @Override
                    public Scheduler next() {
                        return SessionGoldenTest.own(v);
                    }
                }, NoticeFixtures.atlas(), tmp.newFolder())),
                new TfrSession.Ports(h, h, h, h, h, h, h, h, h));
    }

    /** The areas on the map from one source. */
    private List<OverlayShape> notices(Feed f) {
        List<OverlayShape> out = new ArrayList<>();
        for (OverlayShape o : h.lastNotices.shapes)
            if (Notice.feedOf(Overlays.tapOwner(o.id)) == f)
                out.add(o);
        return out;
    }

    private OverlayShape cuba() {
        for (OverlayShape o : h.lastNotices.shapes)
            if (o.id.equals(CUBA_UID))
                return o;
        return null;
    }

    private static List<LatLon> ring(OverlayShape o) {
        List<LatLon> ring = new ArrayList<>();
        for (int i = 0; i < o.pointCount(); i++)
            ring.add(new LatLon(o.lat(i), o.lon(i)));
        return ring;
    }

    private boolean covered(Feed f, double lat, double lon) {
        for (OverlayShape o : notices(f))
            if (Boundary.contains(ring(o), new LatLon(lat, lon)))
                return true;
        return false;
    }

    /** Looks at a part of the map, and lets the session draw it. */
    private void look(double south, double west, double north, double east, double mpp) {
        h.view = new double[] { south, west, north, east };
        h.mpp = mpp;
        s.mapMoved();
        v.advance(1000);
    }

    private void lookAtTheWorld() {
        look(-85, -180, 85, 180, 20_000);
    }

    @Test
    public void theCubaClosureIsOnTheMap() {
        look(15, -85, 25, -70, 1000);
        OverlayShape c = cuba();
        assertTrue("not drawn", c != null);
        assertTrue(Boundary.contains(ring(c), PaneStates.GUANTANAMO));
        assertFalse(Boundary.contains(ring(c), new LatLon(23.13, -82.36))); // Havana

        String label = null;
        for (OverlayLabel l : h.lastNotices.labels)
            if (l.shapeIds.contains(CUBA_UID))
                label = l.text;
        assertTrue("no label", label != null);
        assertTrue(label, label.contains("Prohibition \u00b7 Cuba"));
        assertTrue(label, label.contains("ACTIVE"));
    }

    /** S2, Dec 30: "All of these other notices need to be plotted too". */
    @Test
    public void everySourceIsOnTheMap() {
        lookAtTheWorld();
        // FAA bans, by the outlines of the regions they name
        assertTrue("Kyiv", covered(Feed.OVERSEAS, 50.45, 30.52));
        assertTrue("Tehran", covered(Feed.OVERSEAS, 35.69, 51.39));
        assertTrue("Pyongyang", covered(Feed.OVERSEAS, 39.03, 125.75));
        assertFalse("Paris", covered(Feed.OVERSEAS, 48.86, 2.35));
        // EASA
        assertTrue("Khartoum", covered(Feed.EUROPE, 15.5, 32.56));
        assertTrue("Beirut", covered(Feed.EUROPE, 33.89, 35.5));
        assertFalse("Rome", covered(Feed.EUROPE, 41.9, 12.5));
        // launches off California, GPS tests, weather
        assertFalse(notices(Feed.RANGES).isEmpty());
        assertFalse(notices(Feed.GPS_TESTS).isEmpty());
        assertFalse(notices(Feed.WEATHER).isEmpty());
        // the UK's are small: they come up closer in
        look(49, -9, 61, 3, 1500);
        assertTrue("London", covered(Feed.UK, 51.5, -0.16));
    }

    @Test
    public void aTapOpensItsText() {
        s.mapTapped(CUBA_UID);
        v.advance(MIN);
        assertTrue(h.lines.toString(), h.lines.contains(
                "pane notice detail OVERSEAS:A0062/26"));
    }

    @Test
    public void eachSwitchTakesOnlyItsSourceOffAndIsKept() throws Exception {
        look(-85, -180, 85, 180, 3_000);
        int tfrs = h.lastTfrs.shapes.size(), all = h.lastNotices.shapes.size();
        int before = 0;
        for (Feed f : Feed.values()) {
            assertTrue(f + " is on at first", s.feedOn(f));
            before += notices(f).size();
        }
        assertEquals(all, before);
        for (Feed f : Feed.values()) {
            int own = notices(f).size();
            assertTrue(f.name(), own > 0);
            s.setFeedOn(f, false);
            assertEquals(f.name(), 0, notices(f).size());
            assertEquals(f.name(), all - own, h.lastNotices.shapes.size());
            assertEquals(Boolean.FALSE, h.saved.get(Prefs.notices(f)));
            s.setFeedOn(f, true);
            assertEquals(f.name(), all, h.lastNotices.shapes.size());
        }
        assertEquals(tfrs, h.lastTfrs.shapes.size());

        // off after a restart too, and only that one
        s.setFeedOn(Feed.WEATHER, false);
        s.stop();
        s = session(site);
        s.start();
        v.advance(MIN);
        assertFalse(s.feedOn(Feed.WEATHER));
        assertEquals(0, notices(Feed.WEATHER).size());
        assertTrue(s.feedOn(Feed.OVERSEAS));
        assertFalse(notices(Feed.OVERSEAS).isEmpty());

        // TFRs off, or "security only", leaves the notices alone
        int n = h.lastNotices.shapes.size();
        s.setMapVisible(false);
        s.setSecurityOnly(true);
        assertEquals(0, h.lastTfrs.shapes.size());
        assertEquals(n, h.lastNotices.shapes.size());
        s.stop();
    }

    /** 1.2's test build saved one switch for the overseas notices: it still counts. */
    @Test
    public void theOverseasSwitchKeepsItsOldName() {
        assertEquals("tfrtak.noticesVisible", Prefs.notices(Feed.OVERSEAS));
    }

    @Test
    public void itLeavesTheMapWhenItEnds() {
        look(15, -85, 25, -70, 1000);
        v.advance(Fixtures.utc("2026-12-30T18:58") - v.now);
        assertTrue(cuba() != null);
        v.advance(3 * MIN);
        assertTrue("still drawn after its end", cuba() == null);
    }

    /** One source that hangs or fails holds up no other. */
    @Test
    public void aFailingSourceLeavesTheOthersAlone() throws Exception {
        s.stop();
        site.down.add(Feed.OVERSEAS);
        site.down.add(Feed.RANGES);
        s = session(site);
        s.start();
        v.advance(MIN);
        lookAtTheWorld();
        assertTrue(notices(Feed.OVERSEAS).isEmpty());
        assertFalse(notices(Feed.EUROPE).isEmpty());
        assertFalse(notices(Feed.WEATHER).isEmpty());
        // back within minutes of answering again
        site.down.clear();
        v.advance(6 * MIN);
        assertFalse(notices(Feed.OVERSEAS).isEmpty());
        assertFalse(notices(Feed.RANGES).isEmpty());
    }
}
