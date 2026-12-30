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
import com.atakmap.android.tfr.plugin.core.engine.NoticeMonitor;
import com.atakmap.android.tfr.plugin.core.engine.TfrEngine;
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
    private static final String CUBA_UID = "tfrtak-kicz-A0062_26-1";

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private VirtualScheduler v;
    private SessionGoldenTest.Host h;
    private NoticeFixtures.Site site;
    private TfrSession s;

    @Before
    public void start() throws Exception {
        v = new VirtualScheduler(Fixtures.utc("2026-12-30T02:35"));
        h = new SessionGoldenTest.Host(v);
        site = new NoticeFixtures.Site();
        s = session(site);
        s.start();
        v.advance(MIN);
    }

    private TfrSession session(NoticeFixtures.Site from) throws Exception {
        SessionGoldenTest.Sources src = new SessionGoldenTest.Sources(v);
        return new TfrSession(new TfrSession.Engines(
                new TfrEngine(SessionGoldenTest.own(v), src.faa, tmp.newFolder()),
                new NasMonitor(SessionGoldenTest.own(v), src.nas, tmp.newFolder()),
                new AirspaceStore(SessionGoldenTest.own(v), src.air, tmp.newFolder()),
                new GpsMonitor(SessionGoldenTest.own(v), src.gps, tmp.newFolder()),
                new NoticeMonitor(SessionGoldenTest.own(v), from, tmp.newFolder())),
                new TfrSession.Ports(h, h, h, h, h, h, h, h, h));
    }

    private List<OverlayShape> notices() {
        List<OverlayShape> out = new ArrayList<>();
        for (OverlayShape o : h.lastTfrs.shapes)
            if (Overlays.tapKind(o.id) == Overlays.Tap.NOTICE)
                out.add(o);
        return out;
    }

    private OverlayShape cuba() {
        for (OverlayShape o : notices())
            if (o.id.equals(CUBA_UID))
                return o;
        return null;
    }

    @Test
    public void theCubaClosureIsOnTheMap() {
        OverlayShape c = cuba();
        assertTrue("not drawn", c != null);
        List<LatLon> ring = new ArrayList<>();
        for (int i = 0; i < c.pointCount(); i++)
            ring.add(new LatLon(c.lat(i), c.lon(i)));
        assertTrue(Boundary.contains(ring, PaneStates.GUANTANAMO));
        assertFalse(Boundary.contains(ring, new LatLon(23.13, -82.36))); // Havana
        // and the Pacific area of the same page, the other one with corners
        assertEquals(2, notices().size());

        String label = null;
        for (OverlayLabel l : h.lastTfrs.labels)
            if (l.toString().contains("Cuba") || l.text.contains("Cuba"))
                label = l.text;
        assertTrue("no label", label != null);
        assertTrue(label, label.contains("ACTIVE"));
    }

    @Test
    public void aTapOpensItsText() {
        s.mapTapped(CUBA_UID);
        v.advance(MIN);
        assertTrue(h.lines.toString(), h.lines.contains("pane notice detail A0062/26"));
    }

    @Test
    public void theSwitchTakesOnlyTheNoticesOffAndIsKept() throws Exception {
        int all = h.lastTfrs.shapes.size();
        s.setNoticesOnMap(false);
        assertEquals(0, notices().size());
        assertEquals(all - 2, h.lastTfrs.shapes.size());
        assertEquals(Boolean.FALSE, h.saved.get(Prefs.NOTICES_VISIBLE));
        // off after a restart too
        s.stop();
        TfrSession again = session(site);
        again.start();
        v.advance(MIN);
        assertEquals(0, notices().size());
        assertFalse(again.noticesOnMap());

        // TFRs off leaves the notices alone
        again.setNoticesOnMap(true);
        again.setMapVisible(false);
        assertEquals(2, h.lastTfrs.shapes.size());
        again.setMapVisible(true);
        // and "security only" doesn't drop them
        again.setSecurityOnly(true);
        assertEquals(2, notices().size());
        again.stop();
    }

    @Test
    public void itLeavesTheMapWhenItEnds() {
        v.advance(Fixtures.utc("2026-12-30T18:59") - v.now);
        assertTrue(cuba() != null);
        v.advance(2 * MIN);
        assertTrue("still drawn after its end", cuba() == null);
        assertEquals(1, notices().size());
    }
}
