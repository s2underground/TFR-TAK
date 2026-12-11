package com.atakmap.android.tfr.plugin.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayLabel;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Style;
import com.atakmap.android.tfr.plugin.host.FixedPosition;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

/** The offline map as the core's map: view, zoom-to, taps and labels. */
public class MapPanelTest {

    private static final Style RED = new Style(0xFFFF0000, 0x40FF0000, 3, Style.Line.SOLID);
    private MapPanel m;
    private int moves;

    @Before
    public void map() {
        m = new MapPanel(new FixedPosition(null), 38.9, -77.0, 8);
        m.setSize(800, 600);
        m.moved = () -> moves++;
    }

    @Test
    public void boundsSurroundTheCentre() {
        double[] b = m.viewBounds();
        assertTrue(b[0] < 38.9 && 38.9 < b[2]);
        assertTrue(b[1] < -77.0 && -77.0 < b[3]);
        double[] ll = m.latLon(400, 300);
        assertEquals(38.9, ll[0], 1e-9);
        assertEquals(-77.0, ll[1], 1e-9);
        // metres per pixel: about 611 m at zoom 8 at the equator, less at 38.9°N
        assertEquals(MapPanel.MPP0 / 256 * Math.cos(Math.toRadians(38.9)), m.resolution(), 1e-6);
    }

    @Test
    public void boundsAcross180HaveWestAboveEast() {
        m.goTo(-17.0, 179.5, 6);
        double[] b = m.viewBounds();
        assertTrue("west " + b[1] + " east " + b[3], b[1] > b[3]);
        m.goTo(0, 0, 1);
        b = m.viewBounds();
        assertEquals(-180, b[1], 0);
        assertEquals(180, b[3], 0);
    }

    @Test
    public void fitShowsTheWholeBox() {
        int before = moves;
        assertTrue(m.control().fit(Arrays.asList(new LatLon(25.0, -125.0),
                new LatLon(49.0, -66.0))));
        double[] b = m.viewBounds();
        assertTrue(b[0] <= 25.0 && 49.0 <= b[2]);
        assertTrue(b[1] <= -125.0 && -66.0 <= b[3]);
        assertTrue("the core hears the view moved", moves > before);
        assertFalse(m.control().fit(Collections.<LatLon>emptyList()));
    }

    @Test
    public void fitAcross180() {
        assertTrue(m.control().fit(Arrays.asList(new LatLon(50, 170), new LatLon(55, -170))));
        assertEquals(180, Math.abs(m.center().lon), 0.5);
    }

    @Test
    public void panToKeepsTheZoom() {
        double z = m.zoom();
        m.control().panTo(40.0, -100.0);
        assertEquals(40.0, m.center().lat, 1e-9);
        assertEquals(-100.0, m.center().lon, 1e-9);
        assertEquals(z, m.zoom(), 0);
    }

    @Test
    public void aClickPicksTheInnermostTfrThenAirspaceThenGps() {
        OverlayShape outer = square("tfrtak-4_9383-0", 38.9, -77.0, 0.5);
        OverlayShape inner = square("tfrtak-4_3634-0", 38.9, -77.0, 0.1);
        m.tfrs(Arrays.asList(outer, inner), Collections.<OverlayLabel>emptyList());
        int x = (int) Math.round(m.x(-77.0)), y = (int) Math.round(m.y(38.9));
        assertEquals(inner.id, m.shapeAt(x, y));
        int ox = (int) Math.round(m.x(-76.7));
        assertEquals(outer.id, m.shapeAt(ox, y));
        assertNull(m.shapeAt(5, 5));
        // TFRs are on top of airspace, airspace on top of GPS squares
        OverlayShape air = square("tfrtak-air-x", 38.0, -78.0, 0.3);
        OverlayShape gps = square("tfrtak-gps-x", 38.0, -78.0, 1.0);
        m.airspace(Collections.singletonList(air));
        m.gps(Collections.singletonList(gps));
        int ax = (int) Math.round(m.x(-78.0)), ay = (int) Math.round(m.y(38.0));
        assertEquals(air.id, m.shapeAt(ax, ay));
        m.airspace(Collections.<OverlayShape>emptyList());
        assertEquals(gps.id, m.shapeAt(ax, ay));
    }

    @Test
    public void aLabelShowsOnceItsBoxIsBigEnough() {
        OverlayLabel l = new OverlayLabel("l", "TFR", 38.9, -77.0, 38.8, -77.1, 39.0, -76.9,
                Collections.singletonList("s"), 160);
        m.goTo(38.9, -77.0, 4);
        assertFalse(m.labelShown(l));
        m.goTo(38.9, -77.0, 10);
        assertTrue(m.labelShown(l));
    }

    @Test
    public void drawsEveryGroupWithoutAScreen() {
        m.tfrs(Collections.singletonList(square("tfrtak-4_9383-0", 38.9, -77.0, 0.5)),
                Collections.singletonList(new OverlayLabel("l", "SFRA\nDC", 38.9, -77.0, 38.4,
                        -77.5, 39.4, -76.5, Collections.singletonList("s"), 160)));
        m.airspace(Collections.singletonList(square("tfrtak-air-x", 38.0, -78.0, 0.3)));
        m.gps(Collections.singletonList(square("tfrtak-gps-x", 39.5, -76.0, 0.5)));
        BufferedImage img = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
        m.paint(img.createGraphics());
        // the TFR's red fill over the grid at the centre
        int c = img.getRGB(400, 300);
        assertTrue(Integer.toHexString(c), ((c >> 16) & 0xFF) > ((c >> 8) & 0xFF));
    }

    private static OverlayShape square(String id, double lat, double lon, double half) {
        List<double[]> p = Arrays.asList(new double[] { lat - half, lon - half },
                new double[] { lat - half, lon + half }, new double[] { lat + half, lon + half },
                new double[] { lat + half, lon - half });
        return OverlayShape.area(id, id, p.toArray(new double[0][]), true, "t", RED,
                Double.NaN, null, Double.NaN);
    }
}
