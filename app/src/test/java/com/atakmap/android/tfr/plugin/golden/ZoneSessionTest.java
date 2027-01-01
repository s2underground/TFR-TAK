package com.atakmap.android.tfr.plugin.golden;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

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
import com.atakmap.android.tfr.plugin.core.notice.NoticeFixtures;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.watch.Topic;
import com.atakmap.android.tfr.plugin.core.watch.Zone;
import com.atakmap.android.tfr.plugin.core.watch.Zones;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Alert zones and the alerts for new notices, through the whole session: the
 * Guantanamo closure again, this time published while the plugin runs, or
 * while it does not.
 */
public class ZoneSessionTest {

    private static final long MIN = 60_000L;
    private static final String ALERT = "notify base+N red \"New notice: Prohibition, "
            + "in zone Guantanamo\" | \"Cuba \u00b7 KICZ A0062/26 \u00b7 active now\"";

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private VirtualScheduler v;
    private SessionGoldenTest.Host h;
    private NoticeFixtures.All site;
    private File dir;
    private TfrSession s;

    @Before
    public void startBeforeTheClosure() throws Exception {
        v = new VirtualScheduler(Fixtures.utc("2026-12-30T02:35"));
        h = new SessionGoldenTest.Host(v);
        h.self = PaneStates.DC;
        site = new NoticeFixtures.All();
        site.faa.html = new String(NoticeFixtures.page(), StandardCharsets.UTF_8)
                .replace("A0062/26", "A9962/25").replace("A0062_26", "A9962_25");
        dir = tmp.newFolder();
        start();
        assertEquals("what is there at first is not new", none(), alerts());
    }

    private void start() throws Exception {
        SessionGoldenTest.Sources src = new SessionGoldenTest.Sources(v);
        for (String d : new String[] { "tfr", "nas", "air", "gps", "ntc" })
            new File(dir, d).mkdirs();
        s = new TfrSession(new TfrSession.Engines(
                new TfrEngine(SessionGoldenTest.own(v), src.faa, new File(dir, "tfr")),
                new NasMonitor(SessionGoldenTest.own(v), src.nas, new File(dir, "nas")),
                new AirspaceStore(SessionGoldenTest.own(v), src.air, new File(dir, "air")),
                new GpsMonitor(SessionGoldenTest.own(v), src.gps, new File(dir, "gps")),
                NoticeEngines.all(site, new NoticeEngines.Schedulers() {
                    @Override
                    public Scheduler next() {
                        return SessionGoldenTest.own(v);
                    }
                }, NoticeFixtures.atlas(), new File(dir, "ntc"))),
                new TfrSession.Ports(h, h, h, h, h, h, h, h, h));
        s.start();
        v.advance(MIN);
    }

    private static List<String> none() {
        return new ArrayList<>();
    }

    private static List<String> one(String s) {
        List<String> l = none();
        l.add(s);
        return l;
    }

    /** The notifications since the last call. */
    private List<String> alerts() {
        List<String> out = none();
        for (String l : h.lines)
            if (l.contains("notify base+"))
                out.add(l.substring(l.indexOf("notify")).replaceAll("base\\+\\d+", "base+N"));
        h.lines.clear();
        return out;
    }

    /** As in the pane, with the map over it. */
    private Zone add(String name, LatLon at) {
        h.center = at;
        h.typed = name;
        s.newZone();
        return s.zones().get(s.zones().size() - 1);
    }

    @Test
    public void theClosureAlertsInTheZoneWhenItIsPublished() {
        Zone z = add("Guantanamo", PaneStates.GUANTANAMO);
        assertEquals(1, h.lastZones.shapes.size());
        assertTrue(h.lines.toString(), h.lines.contains("pane zone " + z.id));
        v.advance(20 * MIN);
        assertEquals(none(), alerts());
        site.faa.html = null; // the FAA publishes A0062/26
        v.advance(20 * MIN);
        assertEquals(one(ALERT), alerts());
        v.advance(24 * 60 * MIN);
        assertEquals("only once", none(), alerts());
    }

    @Test
    public void publishedWhileThePluginWasClosed() throws Exception {
        add("Guantanamo", PaneStates.GUANTANAMO);
        s.stop();
        site.faa.html = null;
        v.advance(3 * 60 * MIN);
        alerts();
        start();
        assertEquals("Guantanamo", s.zones().get(0).name);
        assertEquals(1, h.lastZones.shapes.size());
        assertEquals(one(ALERT), alerts());
        s.stop();
        v.advance(MIN);
        start();
        assertEquals("and not at every start", none(), alerts());
    }

    @Test
    public void withoutAZoneItIsTooFarAndInRangeItAlerts() {
        h.self = new LatLon(18.2, -75.0); // at sea, south of the closure
        site.faa.html = null;
        v.advance(20 * MIN);
        List<String> a = alerts();
        assertEquals(a.toString(), 1, a.size());
        assertTrue(a.get(0), a.get(0).matches(".*New notice: Prohibition, [0-9.]+ NM from you.*"));
    }

    @Test
    public void eachSwitchStopsIt() {
        Zone z = add("Guantanamo", PaneStates.GUANTANAMO);
        s.setZoneAlerts(z.id, false);
        site.faa.html = null;
        v.advance(20 * MIN);
        assertEquals(none(), alerts());

        // on again: it was there, and is not new any more
        s.setZoneAlerts(z.id, true);
        v.advance(20 * MIN);
        assertEquals(none(), alerts());
        for (Topic t : Topic.values()) {
            assertEquals(t.onAtFirst, s.alertsTo(t));
            s.setAlertsTo(t, !t.onAtFirst);
            assertEquals(!t.onAtFirst, h.saved.get(Prefs.ALERT_TO + t.name()));
        }
    }

    @Test
    public void notAlertedToWhenItsSourceOrTopicIsOff() {
        add("Guantanamo", PaneStates.GUANTANAMO);
        s.setFeedOn(Feed.OVERSEAS, false);
        site.faa.html = null;
        v.advance(20 * MIN);
        assertEquals(none(), alerts());
    }

    /** Everything a zone can be told, and that it is kept. */
    @Test
    public void zonesAreKeptAsChanged() throws Exception {
        h.center = PaneStates.GUANTANAMO;
        h.typed = null;
        s.newZone();
        assertTrue("called off", s.zones().isEmpty());
        h.typed = "  ";
        s.newZone();
        assertEquals("no name typed", "Zone 1", s.zones().get(0).name);
        Zone b = add("Second", new LatLon(10, 20));
        assertEquals("z2", b.id);

        h.typed = null;
        s.renameZone("z1");
        assertEquals("Zone 1", s.zones().get(0).name);
        h.typed = "GTMO";
        s.renameZone("z1");
        h.center = new LatLon(20, -75);
        s.moveZone("z1");
        s.setZoneNm("z1", 200);
        s.setZoneAlerts("z2", false);
        String all = s.zones().toString();
        assertEquals("GTMO", s.zones().get(0).name);
        assertEquals(200, s.zones().get(0).nm);
        assertEquals(20, s.zones().get(0).at.lat, 0);
        assertFalse(s.zones().get(1).alerts);

        // nothing happens to a zone that isn't there
        s.renameZone("z9");
        s.moveZone("z9");
        s.setZoneNm("z9", 10);
        s.setZoneAlerts("z9", true);
        s.deleteZone("z9");
        assertEquals(all, s.zones().toString());

        s.setNearNm(100);
        s.setNearAlerts(false);
        s.setZonesOnMap(false);
        assertTrue(h.lastZones.shapes.isEmpty());
        s.stop();
        start();
        assertEquals(all, s.zones().toString());
        assertEquals(100, s.nearNm());
        assertFalse(s.nearAlerts());
        assertFalse(s.zonesOnMap());
        assertTrue(h.lastZones.shapes.isEmpty());
        s.setZonesOnMap(true);
        assertEquals(2, h.lastZones.shapes.size());
        s.deleteZone("z1");
        assertEquals(1, h.lastZones.shapes.size());
        assertNull(Zones.find(s.zones(), "z1"));

        // as many as there is room for
        for (int i = 0; i < 30; i++)
            s.newZone();
        assertEquals(Zones.MAX, s.zones().size());
        s.stop();
        h.typed = "late";
        s.newZone();
        s.renameZone("z2");
        assertEquals("nothing after it stopped", Zones.MAX, s.zones().size());
        assertEquals("Second", Zones.find(s.zones(), "z2").name);
    }

    /** A tap on a zone's line opens its page. */
    @Test
    public void aTapOnTheMapOpensTheZone() {
        Zone z = add("Guantanamo", PaneStates.GUANTANAMO);
        String line = h.lastZones.shapes.get(0).id;
        h.lines.clear();
        s.mapTapped(line);
        assertTrue(h.lines.toString(), h.lines.contains("pane zone " + z.id));
        assertEquals(Overlays.Tap.ZONE, Overlays.tapKind(line));
    }

    /** 1.2's test versions saved no zones, and 1.1 an alert distance of any number. */
    @Test
    public void whatAnEarlierVersionSavedStillCounts() throws Exception {
        s.stop();
        h.saved.put(Prefs.ALERT_NM, 75);
        h.saved.put(Prefs.ZONES, "{broken");
        start();
        assertEquals(50, s.nearNm());
        assertTrue(s.zones().isEmpty());
    }
}
