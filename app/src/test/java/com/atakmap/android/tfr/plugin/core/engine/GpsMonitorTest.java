package com.atakmap.android.tfr.plugin.core.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.Fixtures;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** The daily GPS file: download, offline copy, hourly checks, failures. */
public class GpsMonitorTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    static final byte[] REAL = Fixtures.read("/fixtures/gps/2026-11-12.json.gz");

    static final class Src implements GpsMonitor.Source {
        byte[] file = REAL;
        boolean down;
        int calls;

        @Override
        public byte[] latest() throws IOException {
            calls++;
            if (down)
                throw new IOException("HTTP 503");
            return file;
        }
    }

    static byte[] file(String date) {
        return ("{\"format\":\"s2-gps-quality/1\",\"date\":\"" + date
                + "\",\"cell_deg\":0.5,\"squares\":[[80,-201,10,5,1]]}")
                .getBytes(StandardCharsets.UTF_8);
    }

    private GpsMonitor monitor(TfrEngineTest.ManualScheduler s, Src src, File dir,
            final List<GpsSnapshot> out) {
        GpsMonitor m = new GpsMonitor(s, src, dir);
        m.setListener(new GpsMonitor.Listener() {
            @Override
            public void onGps(GpsSnapshot snap) {
                out.add(snap);
            }
        });
        return m;
    }

    @Test
    public void downloadsSavesAndWorksOffline() throws Exception {
        File dir = tmp.newFolder("gps");
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T12:00");
        Src src = new Src();
        List<GpsSnapshot> out = new ArrayList<>();
        monitor(s, src, dir, out).start();
        s.advance(1000);
        GpsSnapshot last = out.get(out.size() - 1);
        assertNotNull(last.grid);
        assertEquals("2026-11-12", last.grid.date);
        assertNull(last.error);
        assertFalse(last.old());
        assertTrue(new File(dir, GpsMonitor.FILE).isFile());

        // Next start, no network: the saved copy is shown at once.
        TfrEngineTest.ManualScheduler s2 = new TfrEngineTest.ManualScheduler();
        s2.now = s.now + 3600_000L;
        Src down = new Src();
        down.down = true;
        List<GpsSnapshot> out2 = new ArrayList<>();
        monitor(s2, down, dir, out2).start();
        s2.advance(1000);
        assertNotNull(out2.get(0).grid); // published before any download
        GpsSnapshot l2 = out2.get(out2.size() - 1);
        assertEquals("2026-11-12", l2.grid.date);
        // Yesterday's file is current: no download attempted.
        assertEquals(0, down.calls);
    }

    @Test
    public void checksHourlyUntilYesterdaysFileArrives() throws Exception {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-14T03:00"); // wants 2026-11-13
        Src src = new Src();
        List<GpsSnapshot> out = new ArrayList<>();
        monitor(s, src, null, out).start();
        s.advance(1000);
        assertEquals(1, src.calls);
        s.advance(GpsMonitor.CHECK_MS);
        assertEquals(2, src.calls);
        src.file = file("2026-11-13");
        s.advance(GpsMonitor.CHECK_MS);
        assertEquals(3, src.calls);
        assertEquals("2026-11-13", out.get(out.size() - 1).grid.date);
        s.advance(5 * GpsMonitor.CHECK_MS);
        assertEquals("current file: no more downloads", 3, src.calls);
    }

    @Test
    public void neverReplacesANewerFileWithAnOlderOne() throws Exception {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-15T03:00");
        Src src = new Src();
        src.file = file("2026-11-13");
        List<GpsSnapshot> out = new ArrayList<>();
        GpsMonitor m = monitor(s, src, null, out);
        m.start();
        s.advance(1000);
        src.file = REAL; // 2026-11-12 from a stale mirror
        s.advance(GpsMonitor.CHECK_MS);
        assertEquals("2026-11-13", out.get(out.size() - 1).grid.date);
    }

    @Test
    public void failureKeepsTheCopyAndSaysSo() throws Exception {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T12:00");
        Src src = new Src();
        List<GpsSnapshot> out = new ArrayList<>();
        GpsMonitor m = monitor(s, src, null, out);
        m.start();
        s.advance(1000);
        src.down = true;
        s.advance(2 * Tuning.TICK_MS);
        m.refreshNow();
        s.advance(1000);
        GpsSnapshot last = out.get(out.size() - 1);
        assertNotNull(last.grid);
        assertTrue(last.error, last.error.contains("using the copy on this device"));
        // Junk is an error too, not a crash.
        src.down = false;
        src.file = "<html>".getBytes(StandardCharsets.UTF_8);
        s.advance(2 * Tuning.TICK_MS);
        m.refreshNow();
        s.advance(1000);
        last = out.get(out.size() - 1);
        assertNotNull(last.error);
        assertEquals("2026-11-12", last.grid.date);
    }

    /** Starts offline on what dir holds and returns the first snapshot. */
    private GpsSnapshot restart(File dir, long now) {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = now;
        Src down = new Src();
        down.down = true;
        List<GpsSnapshot> out = new ArrayList<>();
        monitor(s, down, dir, out).start();
        s.advance(1000);
        return out.get(0);
    }

    @Test
    public void saveTimeIsKeptBesideTheFileNotInItsDate() throws Exception {
        File dir = tmp.newFolder("gps");
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        long saved = Fixtures.utc("2026-11-13T12:00");
        s.now = saved;
        List<GpsSnapshot> out = new ArrayList<>();
        monitor(s, new Src(), dir, out).start();
        s.advance(1000);
        assertEquals(Long.toString(saved), new String(Files.readAllBytes(
                new File(dir, GpsMonitor.OK_FILE).toPath()), StandardCharsets.US_ASCII));

        // A copy or restore of the folder changes the file dates; the save
        // time still comes back right.
        for (File f : dir.listFiles())
            assertTrue(f.setLastModified(Fixtures.utc("2026-12-01T00:00")));
        assertEquals(saved, restart(dir, saved + 3600_000L).okMs);
    }

    @Test
    public void copySavedBy12IsDatedByItsFileTime() throws Exception {
        // 1.2 wrote only the file: its date is the save time.
        File dir = tmp.newFolder("gps");
        File f = new File(dir, GpsMonitor.FILE);
        AtomicFiles.write(f, REAL);
        long saved = Fixtures.utc("2026-11-13T07:00");
        assertTrue(f.setLastModified(saved));
        GpsSnapshot g = restart(dir, saved + 3600_000L);
        assertEquals("2026-11-12", g.grid.date);
        assertEquals(saved, g.okMs);

        // A damaged ok.txt is ignored the same way.
        AtomicFiles.write(new File(dir, GpsMonitor.OK_FILE),
                "not a time".getBytes(StandardCharsets.US_ASCII));
        assertEquals(saved, restart(dir, saved + 3600_000L).okMs);
    }

    @Test
    public void damagedSavedCopyIsQuarantined() throws Exception {
        File dir = tmp.newFolder("gps");
        AtomicFiles.write(new File(dir, GpsMonitor.FILE), "garbage".getBytes(StandardCharsets.UTF_8));
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T12:00");
        Src src = new Src();
        src.down = true;
        List<GpsSnapshot> out = new ArrayList<>();
        monitor(s, src, dir, out).start();
        s.advance(1000);
        assertNull(out.get(out.size() - 1).grid);
        assertFalse(new File(dir, GpsMonitor.FILE).exists());
        String[] left = dir.list();
        assertEquals(1, left.length);
        assertTrue(left[0].startsWith(GpsMonitor.FILE + ".corrupt-"));
    }

    @Test
    public void oldAfterThreeDays() throws Exception {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-16T12:00");
        Src src = new Src();
        List<GpsSnapshot> out = new ArrayList<>();
        monitor(s, src, null, out).start();
        s.advance(1000);
        assertTrue(out.get(out.size() - 1).old());
    }

    @Test
    public void refreshIsRateLimitedAndStopHalts() throws Exception {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T12:00");
        Src src = new Src();
        List<GpsSnapshot> out = new ArrayList<>();
        GpsMonitor m = monitor(s, src, null, out);
        m.start();
        s.advance(1000);
        m.refreshNow();
        s.advance(1000);
        assertEquals(1, src.calls);
        s.advance(Tuning.TICK_MS);
        m.refreshNow();
        s.advance(1000);
        assertEquals(2, src.calls);
        m.stop();
        int n = out.size();
        s.advance(10 * GpsMonitor.CHECK_MS);
        assertEquals(n, out.size());
    }
}
