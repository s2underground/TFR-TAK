package com.atakmap.android.tfr.plugin.core.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.nas.Advisory;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The NAS monitor against the flaky FAA advisories server. */
public class NasMonitorTest {

    static final String D = "/fixtures/nas/2026-11-13/";

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    /** Answers like the real server: mostly "no advisories". */
    static class FlakySource implements NasMonitor.Source {
        int listCalls, textCalls;
        int goodEvery = 4; // 1 in 4 list answers is real
        String listFile = "adv_list.html";
        boolean airportsDown;

        @Override
        public byte[] airportEvents() throws IOException {
            if (airportsDown)
                throw new IOException("HTTP 503");
            return Fixtures.read(D + "airport-events.json");
        }

        @Override
        public byte[] advisoryList(int date) throws IOException {
            listCalls++;
            if (date != 20261113 || listCalls % goodEvery != 0)
                return Fixtures.read(D + "adv_list_empty_answer.html");
            return Fixtures.read(D + listFile);
        }

        @Override
        public byte[] advisoryText(int date, int number) throws IOException {
            textCalls++;
            if (textCalls % 2 == 1)
                return Fixtures.read(D + "no_advisory.html");
            try {
                return Fixtures.read(D + "adv/adv_" + number + ".html");
            } catch (IllegalStateException e) {
                return Fixtures.read(D + "no_advisory.html");
            }
        }
    }

    static NasMonitor monitor(TfrEngineTest.ManualScheduler s, FlakySource src,
            final List<NasSnapshot> out) {
        return monitor(s, src, null, out);
    }

    static NasMonitor monitor(TfrEngineTest.ManualScheduler s, FlakySource src,
            File dir, final List<NasSnapshot> out) {
        NasMonitor m = new NasMonitor(s, src, dir);
        m.setListener(new NasMonitor.Listener() {
            @Override
            public void onNas(NasSnapshot snap) {
                out.add(snap);
            }
        });
        return m;
    }

    @Test
    public void retriesThroughEmptyAnswersAndFindsTheGroundStop() {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T21:30");
        FlakySource src = new FlakySource();
        List<NasSnapshot> out = new ArrayList<>();
        NasMonitor m = monitor(s, src, out);
        m.start();
        s.advance(1000);
        NasSnapshot snap = out.get(out.size() - 1);
        assertTrue(snap.advisoriesOkMs > 0);
        assertNull(snap.advisoriesError);
        assertTrue(snap.severeNational());
        assertEquals(111, snap.national.get(0).advisory.number);
        assertNotNull(snap.national.get(0).text); // fetched despite flakiness
        assertTrue(snap.newNational.isEmpty()); // first load: no alert
        assertFalse(snap.airports.isEmpty());
    }

    @Test
    public void newNationalAdvisoryIsAlertedOnceAndListOnlyGrows() {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T22:40");
        FlakySource src = new FlakySource();
        List<NasSnapshot> out = new ArrayList<>();
        NasMonitor m = monitor(s, src, out);
        m.start();
        s.advance(1000);
        // ADVZY 120 (reissued ground stop) appears in the next list.
        src.listFile = "adv_list_2300Z.html";
        s.advance(NasMonitor.POLL_MS + 60_000);
        NasSnapshot snap = out.get(out.size() - 1);
        assertEquals(120, snap.national.get(0).advisory.number);
        boolean alerted = false;
        for (NasSnapshot x : out)
            for (com.atakmap.android.tfr.plugin.core.nas.National.Event e : x.newNational)
                if (e.advisory.number == 120)
                    alerted = true;
        assertTrue(alerted);
        // A shorter (older) answer later doesn't shrink the day's list.
        src.listFile = "adv_list.html";
        s.advance(NasMonitor.POLL_MS + 60_000);
        snap = out.get(out.size() - 1);
        assertEquals(120, snap.national.get(0).advisory.number);
        assertTrue(snap.newNational.isEmpty());
    }

    @Test
    public void serverAlwaysEmptyIsReportedNotAllClear() {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T21:30");
        FlakySource src = new FlakySource();
        src.goodEvery = Integer.MAX_VALUE;
        src.airportsDown = true;
        List<NasSnapshot> out = new ArrayList<>();
        NasMonitor m = monitor(s, src, out);
        m.start();
        s.advance(1000);
        NasSnapshot snap = out.get(out.size() - 1);
        assertEquals(0, snap.advisoriesOkMs);
        assertNotNull(snap.advisoriesError);
        assertNotNull(snap.airportsError);
        assertTrue(snap.stale());
        assertEquals(NasMonitor.LIST_TRIES * 2, src.listCalls); // today + yesterday
    }

    @Test
    public void stopHaltsPolling() {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T21:30");
        FlakySource src = new FlakySource();
        List<NasSnapshot> out = new ArrayList<>();
        NasMonitor m = monitor(s, src, out);
        m.start();
        s.advance(1000);
        int n = out.size();
        m.stop();
        s.advance(3 * NasMonitor.POLL_MS);
        assertEquals(n, out.size());
        assertEquals(20261113, Advisory.dateOf(s.now));
    }

    @Test
    public void manualRefreshDoesNotDoublePolling() {
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T21:30");
        FlakySource src = new FlakySource();
        src.goodEvery = 1;
        List<NasSnapshot> out = new ArrayList<>();
        NasMonitor m = monitor(s, src, out);
        m.start();
        s.advance(1000);
        m.refreshNow(); // within 30 s: ignored
        s.advance(1000);
        int afterStart = out.size();
        s.advance(60_000);
        m.refreshNow(); // starts a new chain; the old one dies
        s.advance(1000);
        int afterRefresh = out.size();
        assertEquals(afterStart + 1, afterRefresh);
        s.advance(3 * NasMonitor.POLL_MS + 1000);
        // One chain: about one poll per POLL_MS, not two.
        assertTrue(out.size() - afterRefresh <= 3);
    }

    // ---- offline cache (1.2) ------------------------------------------------

    /** Everything down: the server answers nothing at all. */
    static final class DownSource extends FlakySource {
        int calls;

        @Override
        public byte[] airportEvents() throws IOException {
            calls++;
            throw new IOException("offline");
        }

        @Override
        public byte[] advisoryList(int date) throws IOException {
            calls++;
            throw new IOException("offline");
        }

        @Override
        public byte[] advisoryText(int date, int number) throws IOException {
            calls++;
            throw new IOException("offline");
        }
    }

    @Test
    public void savedCopyIsShownAtStartUpAndNeverAlerts() throws Exception {
        File dir = tmp.newFolder("nas");
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T21:30");
        FlakySource src = new FlakySource();
        List<NasSnapshot> out = new ArrayList<>();
        monitor(s, src, dir, out).start();
        s.advance(1000);
        NasSnapshot live = out.get(out.size() - 1);
        assertFalse(live.fromCache);
        assertTrue(new File(dir, NasMonitor.STATE).isFile());
        assertTrue(new File(dir, NasMonitor.AIRPORTS).isFile());
        assertTrue(new File(dir, "list-20261113.html").isFile());
        assertTrue(new File(dir, "text-20261113-111.html").isFile());

        // Restart 20 minutes later with no network at all.
        TfrEngineTest.ManualScheduler s2 = new TfrEngineTest.ManualScheduler();
        s2.now = s.now + 20 * 60_000L;
        DownSource down = new DownSource();
        List<NasSnapshot> out2 = new ArrayList<>();
        monitor(s2, down, dir, out2).start();
        s2.advance(1000);
        NasSnapshot first = out2.get(0);
        assertTrue(first.fromCache);
        assertTrue(first.severeNational());
        assertEquals(111, first.national.get(0).advisory.number);
        assertNotNull(first.national.get(0).text);
        assertTrue(first.newNational.isEmpty());
        assertEquals(live.airports.size(), first.airports.size());
        assertEquals(live.airportsOkMs, first.airportsOkMs);
        assertEquals(live.advisoriesOkMs, first.advisoriesOkMs);
        // The failed live poll that follows keeps the saved data (aging).
        NasSnapshot after = out2.get(out2.size() - 1);
        assertFalse(after.fromCache);
        assertTrue(after.severeNational());
        assertTrue("no alert for what was already known", after.newNational.isEmpty());
        assertNotNull(after.airportsError);
    }

    @Test
    public void savedCopyFromTheFutureIsIgnored() throws Exception {
        File dir = tmp.newFolder("nas");
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T21:30");
        monitor(s, new FlakySource(), dir, new ArrayList<NasSnapshot>()).start();
        s.advance(1000);

        TfrEngineTest.ManualScheduler s2 = new TfrEngineTest.ManualScheduler();
        s2.now = s.now - 3 * 3600_000L; // clock went back
        List<NasSnapshot> out2 = new ArrayList<>();
        monitor(s2, new DownSource(), dir, out2).start();
        s2.advance(1000);
        for (NasSnapshot x : out2)
            assertFalse(x.fromCache);
        assertTrue(out2.get(out2.size() - 1).national.isEmpty());
    }

    @Test
    public void damagedSavedCopyIsIgnored() throws Exception {
        File dir = tmp.newFolder("nas");
        AtomicFiles.write(new File(dir, NasMonitor.STATE), "nonsense".getBytes(StandardCharsets.US_ASCII));
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T21:30");
        List<NasSnapshot> out = new ArrayList<>();
        monitor(s, new DownSource(), dir, out).start();
        s.advance(1000);
        for (NasSnapshot x : out)
            assertFalse(x.fromCache);
    }

    /** A saved copy whose airport time is 0 (airports never came), as 1.2 reads it. */
    @Test
    public void savedCopyWithoutAirportTime() throws Exception {
        File dir = tmp.newFolder("nas");
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T21:30");
        monitor(s, new FlakySource(), dir, new ArrayList<NasSnapshot>()).start();
        s.advance(1000);
        File state = new File(dir, NasMonitor.STATE);
        String[] saved = new String(AtomicFiles.read(state, 256), StandardCharsets.US_ASCII)
                .trim().split(" ");
        AtomicFiles.write(state, ("0 " + saved[1]).getBytes(StandardCharsets.US_ASCII));

        // the airport file is there but has no time: advisories only
        TfrEngineTest.ManualScheduler s2 = new TfrEngineTest.ManualScheduler();
        s2.now = s.now + 20 * 60_000L;
        List<NasSnapshot> out2 = new ArrayList<>();
        monitor(s2, new DownSource(), dir, out2).start();
        s2.advance(1000);
        NasSnapshot first = out2.get(0);
        assertTrue(first.fromCache);
        assertTrue(first.severeNational());
        assertTrue(first.airports.isEmpty());
        assertEquals(0, first.airportsOkMs);

        // an unreadable airport file drops the whole saved copy, time or not
        try (java.io.RandomAccessFile big = new java.io.RandomAccessFile(
                new File(dir, NasMonitor.AIRPORTS), "rw")) {
            big.setLength(NasMonitor.MAX_AIRPORTS_BYTES + 1L);
        }
        TfrEngineTest.ManualScheduler s3 = new TfrEngineTest.ManualScheduler();
        s3.now = s2.now;
        List<NasSnapshot> out3 = new ArrayList<>();
        monitor(s3, new DownSource(), dir, out3).start();
        s3.advance(1000);
        for (NasSnapshot x : out3)
            assertFalse(x.fromCache);
        assertTrue(out3.get(out3.size() - 1).national.isEmpty());
    }

    @Test
    public void oldDaysArePrunedFromTheCache() throws Exception {
        File dir = tmp.newFolder("nas");
        AtomicFiles.write(new File(dir, "list-20261101.html"), new byte[] { 1 });
        AtomicFiles.write(new File(dir, "text-20261101-5.html"), new byte[] { 1 });
        AtomicFiles.write(new File(dir, "list-20261112.html"), new byte[] { 1 });
        TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
        s.now = Fixtures.utc("2026-11-13T21:30");
        monitor(s, new FlakySource(), dir, new ArrayList<NasSnapshot>()).start();
        s.advance(1000);
        assertFalse(new File(dir, "list-20261101.html").exists());
        assertFalse(new File(dir, "text-20261101-5.html").exists());
        assertTrue("yesterday kept", new File(dir, "list-20261112.html").exists());
    }
}
