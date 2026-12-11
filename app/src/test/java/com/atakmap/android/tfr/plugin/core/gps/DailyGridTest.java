package com.atakmap.android.tfr.plugin.core.gps;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.GZIPOutputStream;

/**
 * The daily GPS-quality file. The first tests use the real file published by
 * s2underground/gps-quality-daily for 2026-11-12 (fetched Dec 11, 2026); the
 * rest use small hand-made grids to pin the rules.
 */
public class DailyGridTest {

    static final String REAL = "/fixtures/gps/2026-11-12.json.gz";

    @Test
    public void readsTheRealFile() throws Exception {
        DailyGrid g = DailyGrid.parse(Fixtures.read(REAL));
        assertEquals("2026-11-12", g.date);
        assertEquals(0.5, g.cell, 0);
        // The producer's own stats in the same file: 21,633 squares,
        // 314 medium and 129 high.
        assertEquals(21633, g.size());
        int high = 0, medium = 0;
        for (DailyGrid.Square s : g.flagged) {
            if (s.level == DailyGrid.Level.BAD)
                high++;
            else if (s.level == DailyGrid.Level.DEGRADED)
                medium++;
            else
                fail("flagged square that is " + s.level);
        }
        assertEquals("our percent and bands match the producer's", 129, high);
        assertEquals(314, medium);
        assertTrue(g.attribution.startsWith("Contains data from adsb.lol"));
    }

    @Test
    public void realFileGzippedOrNotParsesTheSame() throws Exception {
        byte[] gz = Fixtures.read(REAL);
        DailyGrid a = DailyGrid.parse(gz);
        byte[] json = gunzip(gz);
        DailyGrid b = DailyGrid.parse(json);
        assertEquals(a.size(), b.size());
        assertEquals(a.flagged.size(), b.flagged.size());
    }

    @Test
    public void percentAndBandsFollowGpsJam() {
        assertEquals(0, DailyGrid.percentBad(10, 1), 0); // one alone counts as none
        assertEquals(0, DailyGrid.percentBad(10, 0), 0);
        assertEquals(10, DailyGrid.percentBad(10, 2), 1e-9);
        assertEquals(DailyGrid.Level.GOOD, DailyGrid.level(1.99));
        assertEquals(DailyGrid.Level.DEGRADED, DailyGrid.level(2));
        assertEquals(DailyGrid.Level.DEGRADED, DailyGrid.level(10));
        assertEquals(DailyGrid.Level.BAD, DailyGrid.level(10.01));
        assertEquals(0, DailyGrid.percentBad(0, 0), 0);
    }

    @Test
    public void negativeRowsAndColumnsDontCollide() throws Exception {
        // i=-1,j=5 and i=0,j=-(2^32-5) can't happen, but -1/-1 vs 0/-1 etc. must not mix.
        DailyGrid g = grid(0.5, "[-1,-1,10,0,0]", "[0,-1,10,5,1]", "[-1,0,10,0,0]");
        assertEquals(DailyGrid.Level.GOOD, g.at(new LatLon(-0.25, -0.25)).level);
        assertEquals(DailyGrid.Level.BAD, g.at(new LatLon(0.25, -0.25)).level);
        assertEquals(DailyGrid.Level.GOOD, g.at(new LatLon(-0.25, 0.25)).level);
        assertNull(g.at(new LatLon(0.25, 0.25)));
    }

    @Test
    public void nearWrapsAcrossTheDateLine() throws Exception {
        // Square j=359 spans 179.5..180 E; the point is at 179.9 W.
        DailyGrid g = grid(0.5, "[100,359,10,5,1]");
        List<DailyGrid.Near> n = g.near(new LatLon(50.2, -179.9), 50);
        assertEquals(1, n.size());
        assertTrue(n.get(0).distanceM < 10_000);
    }

    @Test
    public void stoplightRules() throws Exception {
        LatLon p = new LatLon(40.25, -100.25); // inside square i=80, j=-201
        // High square within 50 NM: BAD.
        assertEquals(DailyGrid.Level.BAD,
                grid(0.5, "[80,-201,10,5,1]").area(p, 150).level);
        // Medium within 50 NM: DEGRADED.
        assertEquals(DailyGrid.Level.DEGRADED,
                grid(0.5, "[80,-201,20,2,1]").area(p, 150).level);
        // High only ~120 NM away (4 rows north), good data here: DEGRADED.
        DailyGrid.Area a = grid(0.5, "[80,-201,20,0,0]", "[84,-201,10,5,1]").area(p, 150);
        assertEquals(DailyGrid.Level.DEGRADED, a.level);
        assertEquals(1, a.high);
        assertNotNull(a.nearest);
        // Good data within 50 NM, nothing flagged: GOOD.
        a = grid(0.5, "[80,-201,20,0,0]").area(p, 150);
        assertEquals(DailyGrid.Level.GOOD, a.level);
        assertNull(a.nearest);
        // Data only far away: NO DATA.
        assertEquals(DailyGrid.Level.UNKNOWN,
                grid(0.5, "[84,-201,20,0,0]").area(p, 150).level);
        assertEquals(DailyGrid.Level.UNKNOWN, grid(0.5).area(p, 150).level);
    }

    @Test
    public void areaHoursAreTheUnionOfFlaggedSquares() throws Exception {
        LatLon p = new LatLon(40.25, -100.25);
        DailyGrid.Area a = grid(0.5, "[80,-201,10,5,3]", "[81,-201,10,5,12]",
                "[80,-200,10,0,255]").area(p, 150);
        assertEquals(3 | 12, a.hours); // the good square's hours don't count
        assertEquals(2, a.flagged.size());
        assertEquals(0, a.flagged.get(0).distanceM, 0); // nearest first
    }

    @Test
    public void hoursText() {
        assertEquals("", DailyGrid.hours(0));
        assertEquals("all day", DailyGrid.hours(0xFFFFFF));
        assertEquals("03-05Z, 14Z", DailyGrid.hours((1 << 3) | (1 << 4) | (1 << 5) | (1 << 14)));
        assertEquals("00Z, 23Z", DailyGrid.hours(1 | (1 << 23)));
    }

    @Test
    public void rejectsWhatIsNotTheFile() {
        bad("{}");
        bad("not json");
        bad("{\"format\":\"s2-gps-quality/2\",\"date\":\"2026-11-12\",\"cell_deg\":0.5,\"squares\":[]}");
        bad("{\"format\":\"s2-gps-quality/1\",\"date\":\"12/11/2026\",\"cell_deg\":0.5,\"squares\":[]}");
        bad("{\"format\":\"s2-gps-quality/1\",\"date\":\"2026-11-12\",\"cell_deg\":0,\"squares\":[]}");
        bad("{\"format\":\"s2-gps-quality/1\",\"date\":\"2026-11-12\",\"cell_deg\":\"NaN\",\"squares\":[]}");
        bad("{\"format\":\"s2-gps-quality/1\",\"date\":\"2026-11-12\",\"cell_deg\":0.5}");
        try {
            DailyGrid.parse(null);
            fail();
        } catch (DailyGrid.ParseException expected) {
            // ok
        }
    }

    @Test
    public void skipsRowsThatDontMakeSense() throws Exception {
        DailyGrid g = grid(0.5, "[1,1,0,0,0]", "[1,2,5,6,0]", "[1,3,-1,0,0]",
                "[999,1,5,0,0]", "[1,4,5]", "\"x\"", "[1,5,5,0,0]");
        assertEquals(1, g.size());
    }

    @Test
    public void refusesAGzipBomb() throws Exception {
        // Highly compressible, over the unpacked limit.
        byte[] big = new byte[DailyGrid.MAX_JSON + 1024];
        java.util.Arrays.fill(big, (byte) ' ');
        try {
            DailyGrid.parse(gzip(big));
            fail();
        } catch (DailyGrid.ParseException expected) {
            assertEquals("too large unpacked", expected.getMessage());
        }
    }

    @Test
    public void distanceToSquareIsZeroInside() throws Exception {
        DailyGrid g = grid(0.5, "[80,-201,10,5,1]");
        DailyGrid.Square s = g.at(new LatLon(40.25, -100.25));
        assertEquals(0, DailyGrid.distanceToSquare(new LatLon(40.25, -100.25), s), 0);
        double d = DailyGrid.distanceToSquare(new LatLon(41.5, -100.25), s);
        assertEquals(1.0 * 60 * Geo.METERS_PER_NM, d, 2000); // a degree north of its top
    }

    // ---- helpers

    static DailyGrid grid(double cell, String... rows) throws DailyGrid.ParseException {
        StringBuilder b = new StringBuilder("{\"format\":\"s2-gps-quality/1\","
                + "\"date\":\"2026-11-12\",\"cell_deg\":" + cell + ",\"squares\":[");
        for (int i = 0; i < rows.length; i++)
            b.append(i == 0 ? "" : ",").append(rows[i]);
        b.append("]}");
        return DailyGrid.parse(b.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void bad(String json) {
        try {
            DailyGrid.parse(json.getBytes(StandardCharsets.UTF_8));
            fail("accepted " + json);
        } catch (DailyGrid.ParseException expected) {
            // ok
        }
    }

    static byte[] gzip(byte[] b) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(out)) {
            z.write(b);
        }
        return out.toByteArray();
    }

    static byte[] gunzip(byte[] gz) throws IOException {
        java.util.zip.GZIPInputStream in = new java.util.zip.GZIPInputStream(
                new java.io.ByteArrayInputStream(gz));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0)
            out.write(buf, 0, n);
        return out.toByteArray();
    }
}
