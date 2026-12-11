package com.atakmap.android.tfr.plugin.core.present;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** What the airspace and GPS overlays draw for a view. */
public class OverlayPlanTest {

    /** n SYNTHETIC square areas of size deg, in a row eastwards from (lat, lon). */
    static List<AirFeature> areas(AirLayer l, int n, double lat, double lon, double deg)
            throws Exception {
        StringBuilder b = new StringBuilder("{\"features\":[");
        for (int i = 0; i < n; i++) {
            double w = lon + i * deg * 2;
            b.append(i == 0 ? "" : ",").append(String.format(Locale.US,
                    "{\"properties\":{\"NAME\":\"A%d\"},\"geometry\":{\"type\":\"Polygon\","
                            + "\"coordinates\":[[[%f,%f],[%f,%f],[%f,%f],[%f,%f]]]}}",
                    i, w, lat, w + deg, lat, w + deg, lat + deg, w, lat));
        }
        b.append("]}");
        return AirFeature.parse(b.toString().getBytes(StandardCharsets.UTF_8), l,
                l.name()).features;
    }

    @Test
    public void airspaceDrawsWhatIsInViewWithLayerStyle() throws Exception {
        Map<AirLayer, List<AirFeature>> m = new EnumMap<>(AirLayer.class);
        m.put(AirLayer.PROHIBITED, areas(AirLayer.PROHIBITED, 3, 38.0, -77.0, 0.1));
        m.put(AirLayer.MOA_W_A, areas(AirLayer.MOA_W_A, 1, 38.0, -77.0, 0.1));
        // View covers only the first area (padding adds a quarter each side).
        List<OverlayPlan.Draw> d = OverlayPlan.airspace(m, 37.95, -77.05, 38.15, -76.95, 10);
        assertEquals(2, d.size());
        OverlayPlan.Draw p = d.get(0);
        assertEquals("tfrtak-air-PROHIBITED-0~0", p.uid);
        assertEquals("tfrtak-air-PROHIBITED-0", p.owner);
        assertEquals(AirLayer.PROHIBITED.stroke, p.stroke);
        assertEquals(2.5, p.weight, 0);
        assertEquals(1.5, d.get(1).weight, 0); // MOA
        assertEquals(MapPlan.Line.DASHED == mapLine(AirLayer.MOA_W_A), d.get(1).line == MapPlan.Line.DASHED);
        assertEquals("A0", p.title);
    }

    private static MapPlan.Line mapLine(AirLayer l) {
        return l.line == AirLayer.Line.DASHED ? MapPlan.Line.DASHED
                : l.line == AirLayer.Line.DOTTED ? MapPlan.Line.DOTTED : MapPlan.Line.SOLID;
    }

    @Test
    public void tinyAreasAreSkippedAndTotalIsCapped() throws Exception {
        Map<AirLayer, List<AirFeature>> m = new EnumMap<>(AirLayer.class);
        m.put(AirLayer.PROHIBITED, areas(AirLayer.PROHIBITED, 5, 38.0, -77.0, 0.001));
        // ~110 m areas at 100 m/px: about 1 px, skipped.
        assertTrue(OverlayPlan.airspace(m, 37, -78, 39, -76, 100).isEmpty());
        // Zoomed in: drawn.
        assertEquals(5, OverlayPlan.airspace(m, 37, -78, 39, -76, 1).size());
        // Unknown resolution (0): nothing is skipped for size.
        assertEquals(5, OverlayPlan.airspace(m, 37, -78, 39, -76, 0).size());

        m.put(AirLayer.PROHIBITED, areas(AirLayer.PROHIBITED, 800, 38.0, -100.0, 0.01));
        assertEquals(OverlayPlan.MAX_AIR_SHAPES,
                OverlayPlan.airspace(m, 30, -110, 45, -60, 0).size());
    }

    @Test
    public void ownerOfADrawnOutline() {
        assertEquals("tfrtak-air-X-0-0-3", OverlayPlan.airOwner("tfrtak-air-X-0-0-3~1"));
        assertEquals("tfrtak-air-Y", OverlayPlan.airOwner("tfrtak-air-Y"));
        assertNull(OverlayPlan.airOwner("tfrtak-gps-1_2"));
        assertNull(OverlayPlan.airOwner(null));
        assertEquals(AirFeature.UID_PREFIX, OverlayPlan.AIR_PREFIX);
        assertFalse(OverlayPlan.GPS_PREFIX.startsWith(OverlayPlan.AIR_PREFIX));
    }

    @Test
    public void gpsHighSquaresFirstAndCapped() throws Exception {
        DailyGrid g = DailyGrid.parse(Fixtures.read("/fixtures/gps/2026-11-12.json.gz"));
        List<OverlayPlan.Draw> all = OverlayPlan.gps(g, -90, -180, 90, 180, 0);
        assertEquals(g.flagged.size(), all.size()); // 443 < cap
        boolean seenMedium = false;
        for (OverlayPlan.Draw d : all) {
            boolean high = (d.stroke & 0xFFFFFF) == (OverlayPlan.GPS_BAD & 0xFFFFFF);
            if (!high)
                seenMedium = true;
            else
                assertFalse("high after medium", seenMedium);
            assertTrue(d.uid.startsWith(OverlayPlan.GPS_PREFIX));
            assertEquals(0xB0, d.stroke >>> 24);
            assertEquals(0x55, d.fill >>> 24);
            assertEquals(4, d.points.size());
            assertTrue(d.title, d.title.startsWith("GPS: "));
        }
        assertTrue(seenMedium);
        // Zoomed far out (one square < 1 px): nothing.
        assertTrue(OverlayPlan.gps(g, -90, -180, 90, 180, 100_000).isEmpty());
        assertTrue(OverlayPlan.gps(null, 0, 0, 1, 1, 1).isEmpty());
    }

    @Test
    public void gpsCapKeepsHighSquares() throws Exception {
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < 1000; i++)
            rows.append(i == 0 ? "" : ",").append("[").append(i % 100).append(",")
                    .append(i / 100).append(",20,2,1]"); // medium
        for (int i = 0; i < 1000; i++)
            rows.append(",[").append(-1 - i % 100).append(",").append(i / 100)
                    .append(",10,5,1]"); // high
        DailyGrid g = DailyGrid.parse(("{\"format\":\"s2-gps-quality/1\",\"date\":\"2026-11-12\","
                + "\"cell_deg\":0.5,\"squares\":[" + rows + "]}").getBytes(StandardCharsets.UTF_8));
        List<OverlayPlan.Draw> d = OverlayPlan.gps(g, -90, -180, 90, 180, 0);
        assertEquals(OverlayPlan.MAX_GPS_SHAPES, d.size());
        int high = 0;
        for (OverlayPlan.Draw x : d)
            if ((x.stroke & 0xFFFFFF) == (OverlayPlan.GPS_BAD & 0xFFFFFF))
                high++;
        assertEquals(1000, high);
    }

    @Test
    public void signatureChangesWithStyle() throws Exception {
        Map<AirLayer, List<AirFeature>> m = new EnumMap<>(AirLayer.class);
        m.put(AirLayer.PROHIBITED, areas(AirLayer.PROHIBITED, 1, 38.0, -77.0, 0.1));
        m.put(AirLayer.RESTRICTED, areas(AirLayer.RESTRICTED, 1, 38.0, -77.0, 0.1));
        List<OverlayPlan.Draw> d = OverlayPlan.airspace(m, 37, -78, 39, -76, 0);
        assertFalse(d.get(0).signature().equals(d.get(1).signature()));
        assertEquals(d.get(0).signature(),
                OverlayPlan.airspace(m, 37, -78, 39, -76, 0).get(0).signature());
    }
}
