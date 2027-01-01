package com.atakmap.android.tfr.plugin.core.overlay;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.TfrListParser;
import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;
import com.atakmap.android.tfr.plugin.core.present.MapPlan;
import com.atakmap.android.tfr.plugin.core.present.OverlayPlan;
import com.atakmap.android.tfr.plugin.core.watch.Zone;
import com.atakmap.android.tfr.plugin.golden.GoldenSnapshotTest;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** The overlay model says exactly what the planners planned, in host-neutral terms. */
public class OverlaysTest {

    static Snapshot snapshot(String at) throws Exception {
        List<Snapshot.Item> items = new ArrayList<>();
        for (TfrListParser.Entry e : TfrListParser.parse(Fixtures.list()).entries)
            items.add(new Snapshot.Item(e, Fixtures.tfr(e.id), null, false, 0));
        long now = Fixtures.utc(at);
        return new Snapshot(items, now, now - 5 * 60000, now - 5 * 60000, null, false,
                new ArrayList<String>());
    }

    static void samePoints(List<LatLon> want, OverlayShape got) {
        assertEquals(want.size(), got.pointCount());
        for (int i = 0; i < want.size(); i++) {
            assertEquals(want.get(i).lat, got.lat(i), 0);
            assertEquals(want.get(i).lon, got.lon(i), 0);
        }
    }

    @Test
    public void tfrShapesAndLabelsAreThePlan() throws Exception {
        for (boolean securityOnly : new boolean[] { false, true }) {
            Snapshot s = snapshot("2026-11-02T15:00");
            List<MapPlan.Shape> plan = MapPlan.build(s, securityOnly);
            Overlays.TfrMap map = Overlays.tfrs(s, securityOnly);
            assertTrue(plan.size() > 5);
            assertEquals(plan.size(), map.shapes.size());
            for (int i = 0; i < plan.size(); i++) {
                MapPlan.Shape p = plan.get(i);
                OverlayShape o = map.shapes.get(i);
                assertEquals(p.uid, o.id);
                assertEquals(p.tfrId, o.owner);
                assertEquals(OverlayShape.Kind.POLYGON, o.kind);
                assertTrue(o.isClosed());
                samePoints(p.outline, o);
                assertEquals(p.stroke, o.style.strokeArgb);
                assertEquals(p.fill, o.style.fillArgb);
                assertEquals(Overlays.TFR_WIDTH, o.style.width, 0);
                assertEquals(p.line.name(), o.style.line.name());
                assertEquals(p.heightM, o.heightM, 0);
                assertEquals(!Double.isNaN(p.heightM), o.extruded());
                assertEquals(p.label, o.label);
                assertEquals(p.extentM, o.extentM, 0);
                assertEquals(p.title, o.title);
                assertTrue(Double.isNaN(o.radiusM));
            }
            List<MapPlan.Label> labels = MapPlan.labels(plan);
            assertEquals(labels.size(), map.labels.size());
            for (int i = 0; i < labels.size(); i++) {
                MapPlan.Label p = labels.get(i);
                OverlayLabel o = map.labels.get(i);
                assertEquals(p.uid, o.id);
                assertEquals(p.text, o.text);
                assertEquals(p.anchor.lat, o.lat, 0);
                assertEquals(p.anchor.lon, o.lon, 0);
                assertEquals(p.sw.lat, o.south, 0);
                assertEquals(p.sw.lon, o.west, 0);
                assertEquals(p.ne.lat, o.north, 0);
                assertEquals(p.ne.lon, o.east, 0);
                assertEquals(p.shapeUids, o.shapeIds);
                assertEquals(MapPlan.LABEL_MIN_DP, o.minSpanDp, 0);
            }
        }
    }

    @Test
    public void noSnapshotDrawsNothing() {
        Overlays.TfrMap map = Overlays.tfrs(null, false);
        assertTrue(map.shapes.isEmpty());
        assertTrue(map.labels.isEmpty());
        assertTrue(Overlays.gps(null, 0, 0, 1, 1, 10).isEmpty());
    }

    @Test
    public void airspaceAndGpsAreThePlan() throws Exception {
        Map<AirLayer, List<AirFeature>> layers = new EnumMap<>(AirLayer.class);
        for (Map.Entry<String, byte[]> e : GoldenSnapshotTest.airPages().entrySet()) {
            String base = e.getKey();
            AirLayer l = AirLayer.valueOf(base.substring(0, base.indexOf('-')));
            if (!layers.containsKey(l))
                layers.put(l, new ArrayList<AirFeature>());
            layers.get(l).addAll(AirFeature.parse(e.getValue(), l, base).features);
        }
        DailyGrid g = DailyGrid.parse(Fixtures.read("/fixtures/gps/2026-11-12.json.gz"));
        double[][] views = { { 38.5, -77.6, 39.3, -76.5, 50 }, { 35, -80, 42, -74, 2000 },
                { 53, 12, 60, 30, 2000 }, { 30, 28, 38, 38, 2000 } };
        int air = 0, gps = 0;
        for (double[] v : views) {
            List<OverlayPlan.Draw> a = OverlayPlan.airspace(layers, v[0], v[1], v[2], v[3], v[4]);
            List<OverlayPlan.Draw> q = OverlayPlan.gps(g, v[0], v[1], v[2], v[3], v[4]);
            sameDraws(a, Overlays.airspace(layers, v[0], v[1], v[2], v[3], v[4]));
            sameDraws(q, Overlays.gps(g, v[0], v[1], v[2], v[3], v[4]));
            air += a.size();
            gps += q.size();
        }
        assertTrue(air > 0);
        assertTrue(gps > 0);
    }

    static void sameDraws(List<OverlayPlan.Draw> want, List<OverlayShape> got) {
        assertEquals(want.size(), got.size());
        for (int i = 0; i < want.size(); i++) {
            OverlayPlan.Draw d = want.get(i);
            OverlayShape o = got.get(i);
            assertEquals(d.uid, o.id);
            assertEquals(d.owner, o.owner);
            assertTrue(o.isClosed());
            samePoints(d.points, o);
            assertEquals(d.stroke, o.style.strokeArgb);
            assertEquals(d.fill, o.style.fillArgb);
            assertEquals(d.weight, o.style.width, 0);
            assertEquals(d.line.name(), o.style.line.name());
            assertEquals(d.title, o.title);
            assertFalse(o.extruded());
            assertNull(o.label);
        }
    }

    @Test
    public void tapsOpenWhatTheyShow() throws Exception {
        MapPlan.Shape tfr = MapPlan.build(snapshot("2026-11-02T15:00"), false).get(0);
        assertEquals(Overlays.Tap.TFR, Overlays.tapKind(tfr.uid));
        assertEquals(tfr.tfrId, Overlays.tapOwner(tfr.uid));
        String air = "tfrtak-air-PROHIBITED-0-0-0";
        assertEquals(Overlays.Tap.AIRSPACE, Overlays.tapKind(air + "~1"));
        assertEquals(air, Overlays.tapOwner(air + "~1"));
        assertEquals(Overlays.Tap.GPS, Overlays.tapKind("tfrtak-gps-12-34"));
        assertNull(Overlays.tapOwner("tfrtak-gps-12-34"));
        for (String other : Arrays.asList(null, "", "tfrtak-", "tfrtak-nonsense",
                tfr.uid + "-label", "some-marker")) {
            assertEquals(String.valueOf(other), Overlays.Tap.NONE, Overlays.tapKind(other));
            assertNull(Overlays.tapOwner(other));
        }
    }

    @Test
    public void shapesOwnTheirPointsAndSignAllTheyDraw() {
        double[][] pts = { { 1, 2 }, { 3, 4 }, { 5, 6 } };
        Style st = new Style(0xFF112233, 0x40112233, 2.5, Style.Line.DASHED);
        OverlayShape a = OverlayShape.area("id", "own", pts, true, "t", st, 100, "lbl", 5000);
        pts[1][0] = 9;
        assertEquals(3, a.lat(1), 0);
        String sig = a.signature();
        assertEquals(sig, OverlayShape.area("id", "own", new double[][] { { 1, 2 }, { 3, 4 },
                { 5, 6 } }, true, "t", st, 100, "lbl", 5000).signature());
        List<OverlayShape> changed = Arrays.asList(
                OverlayShape.area("id", "own", new double[][] { { 1, 2 }, { 3, 4.000001 },
                        { 5, 6 } }, true, "t", st, 100, "lbl", 5000),
                OverlayShape.area("id", "own", pts, false, "t", st, 100, "lbl", 5000),
                OverlayShape.area("id", "other", new double[][] { { 1, 2 }, { 3, 4 },
                        { 5, 6 } }, true, "t", st, 100, "lbl", 5000),
                OverlayShape.area("id", "own", new double[][] { { 1, 2 }, { 3, 4 },
                        { 5, 6 } }, true, "t2", st, 100, "lbl", 5000),
                OverlayShape.area("id", "own", new double[][] { { 1, 2 }, { 3, 4 },
                        { 5, 6 } }, true, "t", st, 101, "lbl", 5000),
                OverlayShape.area("id", "own", new double[][] { { 1, 2 }, { 3, 4 },
                        { 5, 6 } }, true, "t", st, 100, "lbl2", 5000),
                OverlayShape.area("id", "own", new double[][] { { 1, 2 }, { 3, 4 },
                        { 5, 6 } }, true, "t", new Style(0xFF112234, 0x40112233, 2.5,
                                Style.Line.DASHED), 100, "lbl", 5000),
                OverlayShape.area("id", "own", new double[][] { { 1, 2 }, { 3, 4 },
                        { 5, 6 } }, true, "t", new Style(0xFF112233, 0x40112234, 2.5,
                                Style.Line.DASHED), 100, "lbl", 5000),
                OverlayShape.area("id", "own", new double[][] { { 1, 2 }, { 3, 4 },
                        { 5, 6 } }, true, "t", new Style(0xFF112233, 0x40112233, 3,
                                Style.Line.DASHED), 100, "lbl", 5000),
                OverlayShape.area("id", "own", new double[][] { { 1, 2 }, { 3, 4 },
                        { 5, 6 } }, true, "t", new Style(0xFF112233, 0x40112233, 2.5,
                                Style.Line.DOTTED), 100, "lbl", 5000));
        for (OverlayShape c : changed)
            assertNotEquals(sig, c.signature());
        OverlayShape circle = OverlayShape.circle("c", 250, "ring", st);
        assertEquals(OverlayShape.Kind.CIRCLE, circle.kind);
        assertEquals(0, circle.pointCount());
        assertEquals(250, circle.radiusM, 0);
        assertFalse(OverlayShape.outline("o", pts, false, "t", st).isClosed());
    }

    private static Zone zone(String id, double lat, double lon, int nm) {
        return new Zone(id, "Zone " + id, new LatLon(lat, lon), nm, true);
    }

    @Test
    public void aZoneIsALineAroundIt() {
        Zone z = zone("z3", 19.9065, -75.2071, 50);
        Overlays.TfrMap map = Overlays.zones(Arrays.asList(z, zone("z4", 0, 0, 10)
                .alerting(false)));
        assertEquals(2, map.shapes.size());
        assertEquals(2, map.labels.size());
        OverlayShape s = map.shapes.get(0);
        assertEquals("tfrtak-zone-z3~1", s.id);
        assertEquals(Overlays.Tap.ZONE, Overlays.tapKind(s.id));
        assertEquals("z3", Overlays.tapOwner(s.id));
        assertTrue("hides nothing, and taps go through it", s.style.noFill());
        assertTrue(s.isClosed() && !s.extruded());
        for (int i = 0; i < s.pointCount(); i++)
            assertEquals(50 * 1852, com.atakmap.android.tfr.plugin.core.Geo.distance(z.at,
                    new LatLon(s.lat(i), s.lon(i))), 200);
        assertNotEquals("grey when it does not alert", s.style.strokeArgb,
                map.shapes.get(1).style.strokeArgb);
        OverlayLabel l = map.labels.get(0);
        assertEquals("Zone z3", l.text);
        assertEquals(19.9065 + 50 / 60.0, l.lat, 0.01);
        assertEquals(Arrays.asList(s.id), l.shapeIds);
        double[] b = Overlays.zoneBox(z);
        assertTrue(b[0] <= l.south + 0.01 && b[1] <= l.west + 0.01 && b[2] >= l.north - 0.01
                && b[3] >= l.east - 0.01);
        assertTrue(Overlays.zones(new ArrayList<Zone>()).shapes.isEmpty());
    }

    /** In two parts across 180 degrees, and whole near a pole. */
    @Test
    public void zonesAtTheEdgesOfTheMap() {
        Zone z = zone("z1", 52, 179.5, 100);
        Overlays.TfrMap map = Overlays.zones(Arrays.asList(z));
        assertEquals(2, map.shapes.size());
        assertEquals(1, map.labels.size());
        assertEquals(2, map.labels.get(0).shapeIds.size());
        assertTrue("named on its larger part", map.labels.get(0).lon > 0);
        for (OverlayShape s : map.shapes) {
            assertEquals("z1", Overlays.tapOwner(s.id));
            double w = 180, e = -180;
            for (int i = 0; i < s.pointCount(); i++) {
                w = Math.min(w, s.lon(i));
                e = Math.max(e, s.lon(i));
            }
            assertTrue("no line across the whole map: " + w + " to " + e, e - w < 6);
        }
        double[] b = Overlays.zoneBox(z);
        assertTrue("west " + b[1] + ", east " + b[3], b[1] > 170 && b[3] < -170);

        for (double lat : new double[] { 90, 89.5, -90, 85, -88 })
            for (double lon : new double[] { -180, 0, 90, 180 })
                for (int nm : new int[] { 10, 200 }) {
                    map = Overlays.zones(Arrays.asList(zone("z2", lat, lon, nm)));
                    for (OverlayShape s : map.shapes)
                        for (int i = 0; i < s.pointCount(); i++)
                            assertTrue(lat + "," + lon + " " + nm + ": " + s.lat(i) + ","
                                    + s.lon(i), new LatLon(s.lat(i), s.lon(i)).isValid());
                    for (double v : Overlays.zoneBox(zone("z2", lat, lon, nm)))
                        assertTrue(v >= -180 && v <= 180);
                }
    }

    @Test
    public void stylesAndLabels() {
        assertTrue(new Style(0xFF000000, 0x00FFFFFF, 1, null).noFill());
        assertFalse(new Style(0xFF000000, 0x01000000, 1, null).noFill());
        assertEquals(Style.Line.DEFAULT, new Style(0, 0, 1, null).line);
        List<String> ids = new ArrayList<>(Arrays.asList("a", "b"));
        OverlayLabel l = new OverlayLabel("l", "text", 1, 2, 0, 1, 2, 3, ids, 160);
        String sig = l.signature();
        ids.add("c");
        try {
            l.shapeIds.add("d");
            fail("label shape ids can be changed");
        } catch (UnsupportedOperationException expected) {
            // as wanted
        }
        assertNotEquals(sig, new OverlayLabel("l", "text", 1, 2, 0, 1, 2, 3.5,
                Arrays.asList("a", "b"), 160).signature());
        assertNotEquals(sig, new OverlayLabel("l", "text", 1, 2, 0, 1, 2, 3,
                Arrays.asList("a", "b"), 100).signature());
        assertEquals(new OverlayLabel("l", "text", 1, 2, 0, 1, 2, 3,
                Arrays.asList("a", "b"), 160).signature(),
                new OverlayLabel("m", "text", 1, 2, 0, 1, 2, 3,
                        Arrays.asList("a", "b"), 160).signature());
    }

    @Test
    public void labelLevelResolutionIsThePlannersLevel() {
        for (double extent : new double[] { 500, 12_000, 400_000, 5_000_000 })
            for (double px : new double[] { 160, 320, 480 })
                assertEquals(MapPlan.levelResolution(MapPlan.labelLevel(extent, px)),
                        Overlays.labelLevelResolution(extent, px), 0);
    }
}
