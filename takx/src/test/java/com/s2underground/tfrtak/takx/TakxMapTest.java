package com.s2underground.tfrtak.takx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayLabel;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.overlay.Style;

import gov.nasa.worldwind.event.SelectEvent;
import gov.nasa.worldwind.geom.Sector;
import gov.nasa.worldwind.render.AbstractSurfaceShape;
import gov.nasa.worldwind.render.Renderable;
import gov.nasa.worldwind.render.ShapeAttributes;
import gov.nasa.worldwind.render.SurfacePolygon;
import gov.nasa.worldwind.render.SurfacePolyline;
import gov.takx.api.coordinatesystem.RaptorLocation;
import gov.takx.api.globe.IGlobeDelegate;
import gov.takx.api.layer.LayerGroup;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import org.junit.Before;
import org.junit.Test;

/** The core's map on the TAK-X globe: layers, styles, labels, clicks and the view. */
public class TakxMapTest {

    private static final Style RED = new Style(0xFFFF0000, 0x40FF0000, 3, Style.Line.SOLID);
    private static final Style BLUE_DASHED = new Style(0xC00000FF, 0x00000000, 2,
            Style.Line.DASHED);
    private static final Style DOTS = new Style(0xFF00FF00, 0x00000000, 1, Style.Line.DOTTED);

    private FakeGlobe g;
    private final AtomicReference<IGlobeDelegate> current = new AtomicReference<>();
    private TakxMap m;
    private final List<String> taps = new ArrayList<>();
    private int moves;

    @Before
    public void map() {
        g = new FakeGlobe();
        current.set(g.delegate);
        m = new TakxMap(current::get);
        m.tapped = taps::add;
        m.moved = () -> moves++;
    }

    private static OverlayShape box(String id, double s, double w, double n, double e,
            Style st) {
        return OverlayShape.outline(id, new double[][] { { s, w }, { s, e }, { n, e },
                { n, w } }, true, id, st);
    }

    private static OverlayShape line(String id, Style st) {
        return OverlayShape.outline(id, new double[][] { { 38.0, -77.0 }, { 38.5, -76.5 } },
                false, id, st);
    }

    private static OverlayLabel label(String id, double s, double w, double n, double e,
            double minSpan) {
        return new OverlayLabel(id, "FDC " + id, (s + n) / 2, (w + e) / 2, s, w, n, e,
                Collections.singletonList(id), minSpan);
    }

    // ---- the globe --------------------------------------------------------

    @Test
    public void layersGoOnTheGlobeOnceItExists() {
        current.set(null);
        assertFalse(m.attach());
        assertTrue(g.layers.isEmpty());
        // what was drawn meanwhile goes on with the layers
        m.airspace(Collections.singletonList(box("tfrtak-air-1", 38, -78, 39, -77, RED)));

        current.set(g.delegate);
        assertTrue(m.attach());
        assertTrue("only once", m.attach());
        assertEquals(Arrays.asList(Overlays.GROUP_GPS, Overlays.GROUP_AIRSPACE,
                Overlays.GROUP_NOTICES, Overlays.GROUP_TFR, Overlays.GROUP_ZONES,
                "TFR labels (TFR-TAK)"), g.layerNames());
        for (Fakes.Call c : g.globe.calls("addLayer"))
            assertSame("not in TAK-X's layer list", LayerGroup.UNLISTED_OVERLAY, c.args[1]);
        assertEquals(1, m.air.size());
        assertEquals(1, g.listeners.size());

        m.detach();
        assertTrue(g.layers.isEmpty());
        assertTrue(g.listeners.isEmpty());
    }

    @Test
    public void aGlobeThatFailsHalfwayIsTriedAgainCleanly() {
        Object add = g.globe.answers.get("addLayer");
        int[] n = { 0 };
        g.globe.answer("addLayer", (Function<Object[], Object>) a -> {
            if (++n[0] == 3)
                throw new IllegalStateException("globe not ready");
            @SuppressWarnings("unchecked")
            Function<Object[], Object> real = (Function<Object[], Object>) add;
            return real.apply(a);
        });
        assertFalse(m.attach());
        assertTrue("the two that went on came off", g.layers.isEmpty());
        assertTrue(g.listeners.isEmpty());

        assertTrue(m.attach());
        assertEquals(6, g.layers.size());
        assertEquals(1, g.listeners.size());
    }

    // ---- shapes -------------------------------------------------------------

    @Test
    public void shapesKeepTheOverlayStyles() {
        AbstractSurfaceShape area = TakxMap.shape(box("tfrtak-26_1-0", 38, -78, 39, -77, RED));
        assertTrue(area instanceof SurfacePolygon);
        assertEquals("tfrtak-26_1-0", TakxMap.idOf(area));
        ShapeAttributes a = area.getAttributes();
        assertEquals(new Color(255, 0, 0), a.getOutlineMaterial().getDiffuse());
        assertEquals(1.0, a.getOutlineOpacity(), 1e-9);
        assertEquals(3.0, a.getOutlineWidth(), 1e-9);
        assertTrue(a.isDrawInterior());
        assertEquals(new Color(255, 0, 0), a.getInteriorMaterial().getDiffuse());
        assertEquals(0x40 / 255.0, a.getInteriorOpacity(), 1e-9);
        assertEquals("solid", 0, a.getOutlineStippleFactor());

        AbstractSurfaceShape dashed = TakxMap.shape(line("tfrtak-air-2", BLUE_DASHED));
        assertTrue(dashed instanceof SurfacePolyline);
        ShapeAttributes d = dashed.getAttributes();
        assertFalse(d.isDrawInterior());
        assertEquals(new Color(0, 0, 255), d.getOutlineMaterial().getDiffuse());
        assertEquals(0xC0 / 255.0, d.getOutlineOpacity(), 1e-9);
        assertEquals(TakxMap.DASHED, d.getOutlineStipplePattern());
        assertEquals(2, d.getOutlineStippleFactor());

        ShapeAttributes dots = TakxMap.shape(box("tfrtak-gps-3", 55, 20, 56, 21, DOTS))
                .getAttributes();
        assertFalse("no fill", dots.isDrawInterior());
        assertEquals(TakxMap.DOTTED, dots.getOutlineStipplePattern());
        assertEquals("ATAK weight 1 is still a visible line", 1.0, dots.getOutlineWidth(),
                1e-9);
    }

    @Test
    public void unchangedShapesAreKeptAndCirclesSkipped() {
        OverlayShape a = box("tfrtak-gps-1", 55, 20, 56, 21, DOTS);
        OverlayShape b = box("tfrtak-gps-2", 56, 20, 57, 21, DOTS);
        m.gps(Arrays.asList(a, b, OverlayShape.circle("tfrtak-gps-c", 1000, "c", DOTS)));
        assertEquals(2, m.gps.size());
        List<Renderable> first = renderables(m.gps);

        m.gps(Arrays.asList(a, box("tfrtak-gps-2", 56, 20, 57, 22, DOTS)));
        List<Renderable> second = renderables(m.gps);
        assertSame("unchanged: the same WorldWind shape", first.get(0), second.get(0));
        assertNotSame("changed: drawn again", first.get(1), second.get(1));

        m.gps(Collections.<OverlayShape>emptyList());
        assertEquals(0, m.gps.size());
    }

    @Test
    public void largerTfrAreasAreDrawnFirst() {
        OverlayShape inner = box("tfrtak-26_1-1", 38.8, -77.1, 38.9, -77.0, RED);
        OverlayShape outer = box("tfrtak-26_1-0", 38.0, -78.0, 39.5, -76.0, RED);
        m.tfrs(Arrays.asList(inner, outer), Collections.<OverlayLabel>emptyList());
        List<Renderable> r = renderables(m.tfr);
        assertEquals("tfrtak-26_1-0", TakxMap.idOf(r.get(0)));
        assertEquals("the inner ring on top", "tfrtak-26_1-1", TakxMap.idOf(r.get(1)));
        m.tfrs(null);
        assertEquals(0, m.tfr.size());
    }

    // ---- labels -------------------------------------------------------------

    @Test
    public void labelsShowOnceTheirBoxSpansTheMinimum() {
        m.attach();
        // a 0.1° box: about 14 px across at 100 px per degree, 141 px at 1000
        OverlayLabel l = label("4/1234", 38.8, -77.1, 38.9, -77.0, 60);
        g.scale = 100;
        m.tfrs(Collections.singletonList(box("tfrtak-26_1-0", 38.8, -77.1, 38.9, -77.0,
                RED)), Collections.singletonList(l));
        assertFalse(m.labelShown(l));
        assertEquals(0, m.labelsShown());

        g.scale = 1000;
        m.updateLabels();
        assertTrue(m.labelShown(l));
        assertEquals(1, m.labelsShown());

        m.labelsVisible(false);
        assertEquals(0, m.labelsShown());
        m.labelsVisible(true);
        assertEquals(1, m.labelsShown());
    }

    @Test
    public void withoutAViewLabelsShow() {
        current.set(null);
        OverlayLabel l = label("4/1234", 38.8, -77.1, 38.9, -77.0, 60);
        m.tfrs(Collections.<OverlayShape>emptyList(), Collections.singletonList(l));
        assertEquals(1, m.labelsShown());
    }

    // ---- clicks ---------------------------------------------------------------

    @Test
    public void aLeftClickOnAShapeOpensIt() {
        m.attach();
        m.tfrs(Collections.singletonList(box("tfrtak-26_1-0", 38, -78, 39, -77, RED)),
                Collections.<OverlayLabel>emptyList());
        Renderable shape = renderables(m.tfr).get(0);

        SelectEvent e = g.fire(SelectEvent.LEFT_CLICK, shape);
        assertEquals(Collections.singletonList("tfrtak-26_1-0"), taps);
        assertTrue("TAK-X doesn't handle it too", e.isConsumed());

        assertFalse(g.fire(SelectEvent.HOVER, shape).isConsumed());
        assertFalse(g.fire(SelectEvent.RIGHT_CLICK, shape).isConsumed());
        assertFalse("someone else's shape", g.fire(SelectEvent.LEFT_CLICK,
                new SurfacePolygon()).isConsumed());
        assertFalse("the bare globe", g.fire(SelectEvent.LEFT_CLICK, null).isConsumed());
        assertEquals(1, taps.size());
    }

    @Test
    public void aFailingClickNeverReachesTakx() {
        m.attach();
        m.tapped = id -> {
            throw new IllegalStateException("boom");
        };
        m.tfrs(Collections.singletonList(box("tfrtak-26_1-0", 38, -78, 39, -77, RED)),
                Collections.<OverlayLabel>emptyList());
        g.fire(SelectEvent.LEFT_CLICK, renderables(m.tfr).get(0)); // no exception
    }

    // ---- the view ---------------------------------------------------------------

    @Test
    public void theViewComesFromWorldWind() {
        m.attach();
        double[] b = m.bounds();
        assertEquals(38.0, b[0], 1e-9);
        assertEquals(-78.5, b[1], 1e-9);
        assertEquals(40.0, b[2], 1e-9);
        assertEquals(-75.5, b[3], 1e-9);
        g.visible = null;
        assertNull("nothing drawn yet", m.bounds());

        // eye 50 km up, looking straight down: 50 m a pixel in the stand-in
        assertEquals(50.0, m.resolution(), 1e-9);
        LatLon c = m.center();
        assertEquals(38.85, c.lat, 1e-9);
        assertEquals(-77.04, c.lon, 1e-9);

        current.set(null);
        m.detach();
        assertNull(m.center());
        assertEquals(Double.POSITIVE_INFINITY, m.resolution(), 0);
    }

    @Test
    public void panAndFitMoveTheGlobe() {
        m.panTo(40.0, -100.0);
        RaptorLocation at = (RaptorLocation) g.globe.calls("centerOn").get(0).args[0];
        assertEquals(40.0, at.getLatitude(), 1e-9);
        assertEquals(-100.0, at.getLongitude(), 1e-9);

        assertTrue(m.fit(Arrays.asList(new LatLon(25.0, -125.0), new LatLon(49.0, -66.0))));
        Sector s = (Sector) g.globe.calls("goTo").get(0).args[0];
        assertEquals(Sector.fromDegrees(25.0, 49.0, -125.0, -66.0), s);
        assertFalse(m.fit(Collections.<LatLon>emptyList()));

        // across 180°: centred on it
        assertTrue(m.fit(Arrays.asList(new LatLon(51.0, 172.0), new LatLon(53.0, -178.0))));
        RaptorLocation mid = (RaptorLocation) g.globe.calls("centerOn").get(1).args[0];
        assertEquals(52.0, mid.getLatitude(), 1e-9);
        assertEquals(177.0, mid.getLongitude(), 1e-9);
        assertEquals(1, g.globe.calls("goTo").size());
    }

    @Test
    public void viewChangesReachTheCore() {
        OverlayLabel l = label("4/1234", 38.8, -77.1, 38.9, -77.0, 60);
        m.tfrs(Collections.<OverlayShape>emptyList(), Collections.singletonList(l));
        current.set(null);
        m.checkView(); // no globe yet: nothing
        assertEquals(0, moves);

        current.set(g.delegate);
        m.checkView(); // attaches and takes the first look
        assertEquals(1, g.listeners.size());
        assertEquals(0, moves);
        assertEquals("100 px per degree: too small", 0, m.labelsShown());
        m.checkView();
        assertEquals("nothing changed", 0, moves);

        g.scale = 1000;
        g.eyeAlt = 5_000; // zoomed in
        m.checkView();
        assertEquals(1, moves);
        assertEquals(1, m.labelsShown());
        m.checkView();
        assertEquals(1, moves);
    }

    private static List<Renderable> renderables(TakxMap.Group group) {
        List<Renderable> out = new ArrayList<>();
        for (Renderable r : group.layer.getRenderables())
            out.add(r);
        return out;
    }
}
