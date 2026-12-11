package com.atakmap.android.tfr.plugin.core.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

/**
 * Airspace layers: paging, offline copies, weekly refresh, failures and the
 * drone grid tiles. Pages are SYNTHETIC (see AirFeatureTest).
 */
public class AirspaceStoreTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    /** n features per page; "more" until the last page. */
    static final class Src implements AirspaceStore.Source {
        int pages = 1;
        int perPage = 3;
        boolean down;
        int failOnPage = -1;
        int pageCalls, boxCalls;
        boolean boxMore;
        final List<double[]> boxes = new ArrayList<>();

        @Override
        public byte[] page(AirLayer.Source s, int offset) throws IOException {
            pageCalls++;
            if (down)
                throw new IOException("HTTP 503");
            int p = offset / perPage;
            if (p == failOnPage)
                throw new IOException("reset");
            return page(perPage, p < pages - 1, 38.0 + p);
        }

        @Override
        public byte[] box(AirLayer.Source s, double south, double west,
                double north, double east, int offset) throws IOException {
            boxCalls++;
            boxes.add(new double[] { south, west, north, east });
            if (down)
                throw new IOException("HTTP 503");
            return page(2, boxMore && offset == 0, south + 0.01, west + 0.01);
        }

        static byte[] page(int n, boolean more, double lat) {
            return page(n, more, lat, -77.0);
        }

        static byte[] page(int n, boolean more, double lat, double lon) {
            StringBuilder b = new StringBuilder("{\"type\":\"FeatureCollection\",");
            if (more)
                b.append("\"exceededTransferLimit\":true,");
            b.append("\"features\":[");
            for (int i = 0; i < n; i++) {
                double la = lat + i * 0.02, lo = lon;
                b.append(i == 0 ? "" : ",").append(String.format(Locale.US,
                        "{\"type\":\"Feature\",\"properties\":{\"NAME\":\"A%d\",\"CEILING\":100},"
                                + "\"geometry\":{\"type\":\"Polygon\",\"coordinates\":"
                                + "[[[%.4f,%.4f],[%.4f,%.4f],[%.4f,%.4f],[%.4f,%.4f]]]}}",
                        i, lo, la, lo + 0.01, la, lo + 0.01, la + 0.01, lo, la));
            }
            return b.append("]}").toString().getBytes(StandardCharsets.UTF_8);
        }
    }

    private AirspaceStore store(TfrEngineTest.ManualScheduler s, Src src, File dir,
            final List<AirspaceSnapshot> out) {
        AirspaceStore st = new AirspaceStore(s, src, dir);
        st.setListener(new AirspaceStore.Listener() {
            @Override
            public void onAirspace(AirspaceSnapshot snap) {
                out.add(snap);
            }
        });
        return st;
    }

    static AirspaceSnapshot last(List<AirspaceSnapshot> out) {
        return out.get(out.size() - 1);
    }

    @Test
    public void downloadsEveryPageAndSavesForOffline() throws Exception {
        File dir = tmp.newFolder("air");
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        Src src = new Src();
        src.pages = 3;
        List<AirspaceSnapshot> out = new ArrayList<>();
        store(s, src, dir, out).setEnabled(EnumSet.of(AirLayer.PROHIBITED));
        s.advance(1000);
        AirspaceSnapshot a = last(out);
        assertEquals(9, a.features.get(AirLayer.PROHIBITED).size());
        AirspaceSnapshot.Status st = a.status.get(AirLayer.PROHIBITED);
        assertTrue(st.on);
        assertEquals(9, st.count);
        assertNull(st.error);
        assertEquals(s.now - 1000, st.okMs, 1000);
        File ld = new File(dir, "prohibited");
        assertTrue(new File(ld, "ok.txt").isFile());
        assertTrue(new File(ld, "s0-p2.geojson").isFile());
        // Feature ids are unique across pages.
        assertNotNull(a.find("tfrtak-air-PROHIBITED-0-2-0"));
        // Layers that are off are reported off.
        assertFalse(a.status.get(AirLayer.RESTRICTED).on);

        // Offline next time: loaded from the device, no download (not due).
        TfrEngineTest.ManualScheduler s2 = new TfrEngineTest.ManualScheduler();
        s2.now = s.now + 3600_000L;
        Src down = new Src();
        down.down = true;
        List<AirspaceSnapshot> out2 = new ArrayList<>();
        store(s2, down, dir, out2).setEnabled(EnumSet.of(AirLayer.PROHIBITED));
        s2.advance(1000);
        assertEquals(9, last(out2).status.get(AirLayer.PROHIBITED).count);
        assertEquals(0, down.pageCalls);
    }

    @Test
    public void failedPageLeavesTheOldCopyAndRetriesLater() throws Exception {
        File dir = tmp.newFolder("air");
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        Src src = new Src();
        List<AirspaceSnapshot> out = new ArrayList<>();
        AirspaceStore st = store(s, src, dir, out);
        st.setEnabled(EnumSet.of(AirLayer.PROHIBITED));
        s.advance(1000);
        assertEquals(3, last(out).status.get(AirLayer.PROHIBITED).count);

        // A week later the refresh dies on page 2 of 3: all-or-nothing.
        src.pages = 3;
        src.failOnPage = 1;
        s.advance(AirspaceStore.REFRESH_MS + AirspaceStore.TICK_MS);
        AirspaceSnapshot.Status status = last(out).status.get(AirLayer.PROHIBITED);
        assertEquals(3, status.count);
        assertTrue(status.error, status.error.startsWith("Update failed; using the copy"));
        int calls = src.pageCalls;
        // Next tick is within the 30-minute back-off? Ticks are 6 h apart, so it retries.
        src.failOnPage = -1;
        s.advance(AirspaceStore.TICK_MS);
        assertTrue(src.pageCalls > calls);
        status = last(out).status.get(AirLayer.PROHIBITED);
        assertEquals(9, status.count);
        assertNull(status.error);
    }

    @Test
    public void firstDownloadFailureIsReported() throws Exception {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        Src src = new Src();
        src.down = true;
        List<AirspaceSnapshot> out = new ArrayList<>();
        AirspaceStore st = store(s, src, tmp.newFolder("air"), out);
        st.setEnabled(EnumSet.of(AirLayer.DEFENSE));
        s.advance(1000);
        AirspaceSnapshot.Status status = last(out).status.get(AirLayer.DEFENSE);
        assertEquals(-1, status.count);
        assertTrue(status.error.startsWith("Download failed."));
        // refreshNow ignores the back-off.
        src.down = false;
        st.refreshNow();
        s.advance(1000);
        // Two FAA sources, three areas each.
        assertEquals(6, last(out).status.get(AirLayer.DEFENSE).count);
    }

    @Test
    public void switchingOffDropsTheLayer() throws Exception {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        Src src = new Src();
        List<AirspaceSnapshot> out = new ArrayList<>();
        AirspaceStore st = store(s, src, tmp.newFolder("air"), out);
        st.setEnabled(EnumSet.of(AirLayer.PROHIBITED, AirLayer.STADIUMS));
        s.advance(1000);
        st.setEnabled(EnumSet.of(AirLayer.STADIUMS));
        s.advance(1000);
        AirspaceSnapshot a = last(out);
        assertNull(a.features.get(AirLayer.PROHIBITED));
        assertFalse(a.status.get(AirLayer.PROHIBITED).on);
        assertNotNull(a.features.get(AirLayer.STADIUMS));
    }

    @Test
    public void damagedSavedCopyIsDownloadedAgain() throws Exception {
        File dir = tmp.newFolder("air");
        File ld = new File(dir, "prohibited");
        AtomicFiles.write(new File(ld, "ok.txt"), "123 1".getBytes(StandardCharsets.US_ASCII));
        AtomicFiles.write(new File(ld, "s0-p0.geojson"), "junk".getBytes(StandardCharsets.US_ASCII));
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        Src src = new Src();
        List<AirspaceSnapshot> out = new ArrayList<>();
        store(s, src, dir, out).setEnabled(EnumSet.of(AirLayer.PROHIBITED));
        s.advance(1000);
        assertEquals(1, src.pageCalls);
        assertEquals(3, last(out).status.get(AirLayer.PROHIBITED).count);
    }

    @Test
    public void droneGridOnlyWhenZoomedInAndTilesAreCached() throws Exception {
        File dir = tmp.newFolder("air");
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        Src src = new Src();
        List<AirspaceSnapshot> out = new ArrayList<>();
        AirspaceStore st = store(s, src, dir, out);
        st.setEnabled(EnumSet.of(AirLayer.UAS_GRID));
        s.advance(1000);
        assertEquals("Waiting for the map.", last(out).status.get(AirLayer.UAS_GRID).note);
        // Zoomed out: nothing fetched.
        st.setView(38.0, -78.0, 39.0, -77.0);
        s.advance(1000);
        assertEquals(0, src.boxCalls);
        assertTrue(last(out).status.get(AirLayer.UAS_GRID).note.startsWith("Zoom in"));
        // Zoomed in over one tile's corner: 2x2 tiles.
        st.setView(38.2, -77.3, 38.3, -77.2);
        s.advance(1000);
        assertEquals(4, src.boxCalls);
        AirspaceSnapshot.Status g = last(out).status.get(AirLayer.UAS_GRID);
        assertEquals("", g.note);
        assertTrue(g.count > 0);
        assertEquals(0.25, src.boxes.get(0)[2] - src.boxes.get(0)[0], 1e-9);
        // Same view again: from memory.
        st.setView(38.2, -77.3, 38.3, -77.2);
        s.advance(1000);
        assertEquals(4, src.boxCalls);
        // New store, offline: from the device.
        TfrEngineTest.ManualScheduler s2 = new TfrEngineTest.ManualScheduler();
        s2.now = s.now + 3600_000L;
        Src down = new Src();
        down.down = true;
        List<AirspaceSnapshot> out2 = new ArrayList<>();
        AirspaceStore st2 = store(s2, down, dir, out2);
        st2.setEnabled(EnumSet.of(AirLayer.UAS_GRID));
        st2.setView(38.2, -77.3, 38.3, -77.2);
        s2.advance(1000);
        assertEquals(0, down.boxCalls);
        assertEquals(g.count, last(out2).status.get(AirLayer.UAS_GRID).count);
    }

    @Test
    public void staleTileIsRefetchedButKeptIfOffline() throws Exception {
        File dir = tmp.newFolder("air");
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        Src src = new Src();
        List<AirspaceSnapshot> out = new ArrayList<>();
        AirspaceStore st = store(s, src, dir, out);
        st.setEnabled(EnumSet.of(AirLayer.UAS_GRID));
        st.setView(38.0, -77.25, 38.1, -77.15); // one tile
        s.advance(1000);
        assertEquals(1, src.boxCalls);
        int count = last(out).status.get(AirLayer.UAS_GRID).count;
        assertEquals(2, count);

        TfrEngineTest.ManualScheduler s2 = new TfrEngineTest.ManualScheduler();
        s2.now = s.now + AirspaceStore.TILE_MAX_AGE_MS + 1;
        Src down = new Src();
        down.down = true;
        List<AirspaceSnapshot> out2 = new ArrayList<>();
        AirspaceStore st2 = store(s2, down, dir, out2);
        st2.setEnabled(EnumSet.of(AirLayer.UAS_GRID));
        st2.setView(38.0, -77.25, 38.1, -77.15);
        s2.advance(1000);
        assertEquals("tried to refresh the old tile", 1, down.boxCalls);
        assertEquals("but kept it", count, last(out2).status.get(AirLayer.UAS_GRID).count);
    }

    @Test
    public void tileThatNeedsMorePagesIsNotSaved() throws Exception {
        File dir = tmp.newFolder("air");
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        Src src = new Src();
        src.boxMore = true;
        List<AirspaceSnapshot> out = new ArrayList<>();
        AirspaceStore st = store(s, src, dir, out);
        st.setEnabled(EnumSet.of(AirLayer.UAS_GRID));
        st.setView(38.05, -77.2, 38.1, -77.1);
        s.advance(1000);
        assertEquals(2, src.boxCalls);
        File gd = new File(dir, "uas_grid");
        String[] files = gd.list();
        assertTrue(files == null || files.length == 0);
    }

    @Test
    public void viewHandoffKeepsOnlyTheLatest() throws Exception {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T12:00");
        Src src = new Src();
        List<AirspaceSnapshot> out = new ArrayList<>();
        AirspaceStore st = store(s, src, tmp.newFolder("air"), out);
        st.setEnabled(EnumSet.of(AirLayer.UAS_GRID));
        st.setView(10.05, 10.05, 10.1, 10.1);
        st.setView(20.05, 20.05, 20.1, 20.1);
        st.setView(38.05, -77.2, 38.1, -77.1);
        s.advance(1000);
        assertEquals(1, src.boxCalls);
        assertEquals(38.0, src.boxes.get(0)[0], 1e-9);
    }
}
