package com.atakmap.android.tfr.plugin.core.present;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

/** GPS page text. */
public class GpsRowsTest {

    static DailyGrid grid(String rows) throws Exception {
        return DailyGrid.parse(("{\"format\":\"s2-gps-quality/1\",\"date\":\"2026-11-12\","
                + "\"cell_deg\":0.5,\"squares\":[" + rows + "]}").getBytes(StandardCharsets.UTF_8));
    }

    static final LatLon P = new LatLon(40.25, -100.25);

    @Test
    public void headlines() throws Exception {
        assertEquals("No aircraft data near you", GpsRows.headline(grid("").area(P, 150)));
        assertEquals("No degraded GPS reported near you",
                GpsRows.headline(grid("[80,-201,20,0,0]").area(P, 150)));
        assertEquals("1 high square", GpsRows.headline(grid("[80,-201,10,5,1]").area(P, 150)));
        assertEquals("2 medium squares",
                GpsRows.headline(grid("[80,-201,20,2,1],[81,-201,20,2,1]").area(P, 150)));
        assertEquals("1 high, 1 medium squares",
                GpsRows.headline(grid("[80,-201,10,5,1],[81,-201,20,2,1]").area(P, 150)));
    }

    @Test
    public void sentences() throws Exception {
        assertTrue(GpsRows.sentence(grid("").area(P, 150)).startsWith("No aircraft flew close enough"));
        assertEquals("Aircraft within 150 NM of you reported good GPS all day yesterday.",
                GpsRows.sentence(grid("[80,-201,20,0,0]").area(P, 150)));
        assertEquals("Nearest: at your position, 40% of 10 aircraft degraded, 03Z. Within 150 NM.",
                GpsRows.sentence(grid("[80,-201,10,5,8]").area(P, 150)));
        String away = GpsRows.sentence(grid("[80,-201,20,0,0],[82,-201,10,5,8]").area(P, 150));
        assertTrue(away, away.startsWith("Nearest: ") && away.contains(" away, 40% of 10"));
    }

    @Test
    public void rowsAndCompass() throws Exception {
        DailyGrid.Area a = grid("[80,-201,10,5,1],[84,-201,10,5,1]").area(P, 150);
        assertTrue(GpsRows.row(a.flagged.get(0), P).startsWith("here · 40% of 10 · 00Z"));
        assertTrue(GpsRows.row(a.flagged.get(1), P), GpsRows.row(a.flagged.get(1), P).contains(" N · "));
        assertEquals("N", GpsRows.compass(359));
        assertEquals("NE", GpsRows.compass(45));
        assertEquals("W", GpsRows.compass(-90));
        assertEquals("S", GpsRows.compass(540));
    }

    @Test
    public void statusLine() throws Exception {
        assertEquals("Starting…", GpsRows.status(null));
        assertEquals("Downloading the daily file…", GpsRows.status(new GpsSnapshot(0, null, 0, null)));
        assertEquals("GPS file: x", GpsRows.status(new GpsSnapshot(0, null, 0, "GPS file: x")));
        DailyGrid g = DailyGrid.parse(Fixtures.read("/fixtures/gps/2026-11-12.json.gz"));
        assertEquals("AIRCRAFT · THU 12 NOV (UTC)",
                GpsRows.status(new GpsSnapshot(Fixtures.utc("2026-11-13T12:00"), g, 1, null)));
        assertEquals("AIRCRAFT · THU 12 NOV (UTC) · OLD · e",
                GpsRows.status(new GpsSnapshot(Fixtures.utc("2026-11-20T12:00"), g, 1, "e")));
    }

    @Test
    public void areaNeedsFileAndPosition() throws Exception {
        DailyGrid g = grid("[80,-201,10,5,1]");
        assertNull(GpsRows.area(null, P));
        assertNull(GpsRows.area(new GpsSnapshot(0, null, 0, null), P));
        assertNull(GpsRows.area(new GpsSnapshot(0, g, 0, null), null));
        assertEquals(DailyGrid.Level.UNKNOWN, GpsRows.level(null));
        boolean[] h = GpsRows.hours(GpsRows.area(new GpsSnapshot(0, g, 0, null), P));
        assertTrue(h[0]);
        assertEquals(24, h.length);
        assertEquals(24, GpsRows.hours(null).length);
    }
}
