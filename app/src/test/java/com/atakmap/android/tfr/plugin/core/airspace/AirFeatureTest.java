package com.atakmap.android.tfr.plugin.core.airspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.json.JSONObject;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

/**
 * FAA airspace GeoJSON pages. SYNTHETIC: the real pages captured for 1.2 were
 * lost with the old chat sandbox, and the FAA host can't be reached from this
 * build machine. These hand-made pages use the FAA ADDS field names the
 * parser reads. Only the ADIZ and FIR pages are real ones.
 */
public class AirFeatureTest {

    static final String SQUARE = "[[[-77.05,38.88],[-77.03,38.88],[-77.03,38.90],[-77.05,38.90],[-77.05,38.88]]]";

    static byte[] page(boolean more, String... features) {
        StringBuilder b = new StringBuilder("{\"type\":\"FeatureCollection\",");
        if (more)
            b.append("\"exceededTransferLimit\":true,");
        b.append("\"features\":[");
        for (int i = 0; i < features.length; i++)
            b.append(i == 0 ? "" : ",").append(features[i]);
        return b.append("]}").toString().getBytes(StandardCharsets.UTF_8);
    }

    static String polygon(String props) {
        return "{\"type\":\"Feature\",\"properties\":" + props
                + ",\"geometry\":{\"type\":\"Polygon\",\"coordinates\":" + SQUARE + "}}";
    }

    /** The FAA's own pages of Dec 31, 2026: every line of both layers is kept. */
    @Test
    public void realDefenseZonesAndFlightRegions() throws Exception {
        assertTrue(AirLayer.ADIZ.defaultOn);
        assertFalse(AirLayer.FIR.defaultOn);
        AirFeature.Page p = AirFeature.parse(Fixtures.read("/fixtures/airspace/2026-12-31/ADIZ.json"),
                AirLayer.ADIZ, "ADIZ-0-0");
        assertFalse(p.more);
        assertEquals(13, p.features.size());
        int rings = 0;
        java.util.Set<String> names = new java.util.TreeSet<>();
        for (AirFeature f : p.features) {
            names.add(f.name);
            rings += f.rings.size();
        }
        assertEquals("Alaska's second ring is its part across 180\u00b0", 14, rings);
        assertEquals("[ALASKA ADIZ, CANADA ADIZ, CANADA ADIZ PACIFIC COAST, CONTIGUOUS U.S. ADIZ,"
                + " CUBA OUTER ADIZ, GUAM ADIZ INNER BOUNDARY, GUAM ADIZ OUTER BOUNDARY,"
                + " HAWAII ADIZ INNER BOUNDARY, HAWAII ADIZ OUTER BOUNDARY, PHILIPPINE ADIZ]",
                names.toString());
        p = AirFeature.parse(Fixtures.read("/fixtures/airspace/2026-12-31/FIR.json"), AirLayer.FIR,
                "FIR-0-0");
        assertEquals(44, p.features.size());
        for (AirFeature f : p.features)
            assertTrue(f.name, f.kind.contains("light information region"));
    }

    @Test
    public void prohibitedAreaWithLimits() throws Exception {
        AirFeature.Page p = AirFeature.parse(page(false, polygon(
                "{\"NAME\":\"P-56A\",\"TYPE_CODE\":\"P\",\"LOWER_VAL\":\"0\","
                        + "\"LOWER_UOM\":\"FT\",\"LOWER_CODE\":\"SFC\","
                        + "\"UPPER_VAL\":\"18000\",\"UPPER_UOM\":\"FT\","
                        + "\"UPPER_CODE\":\"MSL\",\"UPPER_DESC\":\"TNI\","
                        + "\"CITY\":\"WASHINGTON\",\"STATE\":\"DC\","
                        + "\"TIMESOFUSE\":\"CONTINUOUS\"}")),
                AirLayer.PROHIBITED, "PROHIBITED-0-0");
        assertFalse(p.more);
        assertEquals(1, p.features.size());
        AirFeature f = p.features.get(0);
        assertEquals("tfrtak-air-PROHIBITED-0-0-0", f.uid);
        assertEquals("P-56A", f.name);
        assertEquals("SFC up to but not including 18,000 ft MSL", f.vertical);
        assertTrue(f.kind.startsWith("Prohibited"));
        assertTrue(f.details.contains("When: CONTINUOUS"));
        assertTrue(f.details.contains("Near: WASHINGTON, DC"));
        assertEquals(1, f.rings.size());
        assertEquals("closing point dropped", 4, f.rings.get(0).size());
        assertEquals(38.88, f.south, 1e-9);
        assertEquals(-77.03, f.east, 1e-9);
        assertEquals(AirLayer.PROHIBITED.stroke, f.stroke);
        assertTrue(f.intersects(38.89, -77.04, 38.95, -77.0));
        assertFalse(f.intersects(39.0, -77.04, 39.1, -77.0));
    }

    @Test
    public void flightLevelsAndUnlimited() throws Exception {
        AirFeature f = AirFeature.parse(page(false, polygon(
                "{\"NAME\":\"R-1\",\"TYPE_CODE\":\"R\",\"LOWER_VAL\":\"180\","
                        + "\"LOWER_UOM\":\"FL\",\"UPPER_VAL\":\"-9998\","
                        + "\"UPPER_UOM\":\"FT\"}")),
                AirLayer.RESTRICTED, "R").features.get(0);
        assertEquals("FL180 to unlimited", f.vertical);
        assertEquals("Restricted area", f.kind);
    }

    @Test
    public void droneGridCeilingSetsColourAndText() throws Exception {
        AirFeature.Page p = AirFeature.parse(page(true,
                polygon("{\"CEILING\":0,\"APT1_NAME\":\"RONALD REAGAN\",\"APT1_FAAID\":\"DCA\",\"APT1_LAANC\":0}"),
                polygon("{\"CEILING\":200,\"APT1_LAANC\":1}")),
                AirLayer.UAS_GRID, "grid-1_2");
        assertTrue(p.more);
        AirFeature zero = p.features.get(0);
        assertEquals("Drone ceiling 0 ft AGL", zero.name);
        assertEquals(0xFFD9615A, zero.stroke);
        assertEquals(0x55D9615A, zero.fill);
        assertTrue(zero.details.contains("Airport: RONALD REAGAN (DCA)"));
        AirFeature two = p.features.get(1);
        assertEquals(0xFFD9C441, two.stroke);
        assertTrue(two.details.get(0).contains("LAANC available"));
    }

    @Test
    public void stadiumPointBecomesThreeMileCircle() throws Exception {
        AirFeature f = AirFeature.parse(page(false,
                "{\"type\":\"Feature\",\"properties\":{\"NAME\":\"Test Field\"},"
                        + "\"geometry\":{\"type\":\"Point\",\"coordinates\":[-90.0,40.0]}}"),
                AirLayer.STADIUMS, "S").features.get(0);
        assertEquals(48, f.rings.get(0).size());
        double r = Geo.distance(new LatLon(40, -90), f.rings.get(0).get(0));
        assertEquals(AirFeature.STADIUM_RADIUS_M, r, 1);
        assertEquals(3 * Geo.METERS_PER_NM, AirFeature.STADIUM_RADIUS_M, 0);
    }

    @Test
    public void pointsAreOnlyKeptForStadiums() throws Exception {
        assertEquals(0, AirFeature.parse(page(false,
                "{\"type\":\"Feature\",\"properties\":{},"
                        + "\"geometry\":{\"type\":\"Point\",\"coordinates\":[-90.0,40.0]}}"),
                AirLayer.PROHIBITED, "P").features.size());
    }

    @Test
    public void multiPolygonOuterRingsOnly() throws Exception {
        String hole = "[[-77.045,38.885],[-77.035,38.885],[-77.035,38.895],[-77.045,38.885]]";
        AirFeature f = AirFeature.parse(page(false,
                "{\"type\":\"Feature\",\"properties\":{\"NAME\":\"M\"},\"geometry\":"
                        + "{\"type\":\"MultiPolygon\",\"coordinates\":["
                        + "[" + SQUARE.substring(1, SQUARE.length() - 1) + "," + hole + "],"
                        + SQUARE.replace("-77.0", "-76.0") + "]}}"),
                AirLayer.SPECIAL_RULES, "M").features.get(0);
        assertEquals(2, f.rings.size());
        assertEquals(-77.05, f.west, 1e-9);
        assertEquals(-76.03, f.east, 1e-9);
    }

    @Test
    public void badGeometryAndPropertiesAreSkippedNotFatal() throws Exception {
        AirFeature.Page p = AirFeature.parse(page(false,
                "{\"type\":\"Feature\",\"properties\":{},\"geometry\":null}",
                "{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[[0,0],[1,1]]]}}",
                "{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[[0,0],[1,\"x\"],[1,0],[0,0]]]}}",
                "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Polygon\",\"coordinates\":" + SQUARE + "}}"),
                AirLayer.DEFENSE, "D");
        assertEquals(1, p.features.size());
        assertEquals("tfrtak-air-D-3", p.features.get(0).uid); // index kept
    }

    @Test
    public void serverErrorsAndJunkAreRefused() {
        for (String s : new String[] { "{\"error\":{\"code\":400}}", "{}", "<html>", "" }) {
            try {
                AirFeature.parse(s.getBytes(StandardCharsets.UTF_8), AirLayer.PROHIBITED, "P");
                fail("accepted " + s);
            } catch (AirFeature.ParseException expected) {
                // ok
            }
        }
        try {
            AirFeature.parse(new byte[AirFeature.MAX_BYTES + 1], AirLayer.PROHIBITED, "P");
            fail();
        } catch (AirFeature.ParseException expected) {
            // ok
        }
    }

    @Test
    public void levelEdgeCases() throws Exception {
        assertEquals("", AirFeature.vertical(new JSONObject()));
        assertEquals("1,500 ft AGL", AirFeature.level(new JSONObject(
                "{\"LOWER_VAL\":\"1500\",\"LOWER_UOM\":\"FT\",\"LOWER_CODE\":\"AGL\"}"), "LOWER_"));
        assertEquals("", AirFeature.level(new JSONObject("{\"LOWER_VAL\":\"abc\"}"), "LOWER_"));
        assertEquals("", AirFeature.level(new JSONObject("{\"LOWER_VAL\":\"-9998\"}"), "LOWER_"));
        assertEquals("? to 5,000 ft", AirFeature.vertical(new JSONObject(
                "{\"LOWER_VAL\":\"x\",\"UPPER_VAL\":\"5000\",\"UPPER_UOM\":\"FT\"}")));
    }

    @Test
    public void layerSourcesAreSane() {
        for (AirLayer l : AirLayer.values()) {
            assertFalse(l.name(), l.sources.isEmpty());
            assertEquals(l.name(), l == AirLayer.UAS_GRID, l.tiled());
            assertTrue(l.name(), (l.stroke >>> 24) == 0xFF);
        }
        assertTrue(AirLayer.PROHIBITED.defaultOn);
        assertTrue(AirLayer.SPECIAL_RULES.defaultOn);
        assertTrue(AirLayer.DEFENSE.defaultOn);
        assertFalse(AirLayer.RESTRICTED.defaultOn);
        assertFalse(AirLayer.UAS_GRID.defaultOn);
    }
}
