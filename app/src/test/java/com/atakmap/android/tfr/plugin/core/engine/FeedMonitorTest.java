package com.atakmap.android.tfr.plugin.core.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.NoticeFixtures;
import com.atakmap.android.tfr.plugin.core.present.NoticeRows;
import com.atakmap.android.tfr.plugin.core.present.NoticeRows.Health;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Polling, the offline copy and failures of the sources that come as whole files. */
public class FeedMonitorTest {

    private static final long MIN = 60_000L, HOUR = 60 * MIN;

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
    private final List<NoticeSnapshot> out = new ArrayList<>();
    private final Set<Integer> down = new HashSet<>();
    private final List<Integer> asked = new ArrayList<>();
    private byte[] instead;
    private int broken = -1;
    private FeedMonitor m;

    private FeedMonitor start(FeedMonitor.Reader r, TfrEngineTest.ManualScheduler on, File dir) {
        final Feed f = r.feed();
        if (on.now < Fixtures.utc("2026-12-31T01:00"))
            on.now = Fixtures.utc("2026-12-31T01:00");
        m = new FeedMonitor(r, on, new FeedMonitor.Source() {
            @Override
            public byte[] part(int part) throws IOException {
                asked.add(part);
                if (down.contains(part))
                    throw new IOException("HTTP 503");
                if (broken == part)
                    throw new OutOfMemoryError();
                return instead != null ? instead : NoticeFixtures.part(f, part);
            }
        }, dir);
        m.setListener(new NoticeEngine.Listener() {
            @Override
            public void onNotices(NoticeSnapshot n) {
                out.add(n);
            }
        });
        m.start();
        return m;
    }

    private NoticeSnapshot last() {
        return out.get(out.size() - 1);
    }

    private static int from(NoticeSnapshot n, String prefix) {
        int c = 0;
        for (NoticeSnapshot.Item it : n.items)
            if (it.notice.id.startsWith(prefix))
                c++;
        return c;
    }

    @Test
    public void readsEveryPartAndKeepsReading() throws Exception {
        start(Readers.ranges(), s, null);
        s.advance(MIN);
        assertEquals("[0, 1, 2, 3, 4]", asked.toString());
        NoticeSnapshot n = last();
        assertEquals(Feed.RANGES, n.feed);
        assertNull(n.error);
        assertEquals(42, n.items.size());
        assertEquals(Fixtures.utc("2026-12-30T14:20"), n.madeMs);
        assertEquals(Health.OK, NoticeRows.health(n, s.now));
        asked.clear();
        s.advance(3 * HOUR);
        assertEquals(15, asked.size());
    }

    /** One file that fails keeps its last copy, and is named; the others go on. */
    @Test
    public void aFailingPartKeepsItsOldCopyAndIsNamed() throws Exception {
        start(Readers.ranges(), s, null);
        s.advance(MIN);
        int pacific = from(last(), "HYDROPAC");
        assertTrue(pacific > 0);
        down.add(3);
        asked.clear();
        s.advance(HOUR);
        NoticeSnapshot n = last();
        assertEquals(42, n.items.size());
        assertEquals(pacific, from(n, "HYDROPAC"));
        assertTrue(n.error, n.error.startsWith("NGA ") && n.error.endsWith(": HTTP 503"));
        assertFalse(n.error, n.error.equals("NGA: HTTP 503"));
        // tried again every 5 minutes, and a short failure is no alarm yet
        assertEquals(Health.OK, NoticeRows.health(n, s.now));
        s.advance(7 * HOUR);
        assertEquals(Health.OLD, NoticeRows.health(last(), s.now));
        down.clear();
        s.advance(5 * MIN);
        assertNull(last().error);
        assertEquals(Health.OK, NoticeRows.health(last(), s.now));
    }

    private static int first(NoticeSnapshot n) {
        int c = 0;
        for (NoticeSnapshot.Item it : n.items)
            if (it.first)
                c++;
        return c;
    }

    /** What tells an old notice from a new one: each file's first reading on this device. */
    @Test
    public void whatWasThereAtTheFirstReadingIsMarked() throws Exception {
        File dir = tmp.newFolder();
        down.add(3);
        FeedMonitor m = start(Readers.ranges(), s, dir);
        s.advance(MIN);
        int n = last().items.size();
        assertEquals(n, first(last()));
        down.clear(); // a file that failed at first: all of it is old news too
        s.advance(10 * MIN);
        assertEquals(42, last().items.size());
        assertEquals(42, first(last()));
        s.advance(10 * HOUR);
        assertEquals(42, first(last()));
        m.stop();

        // after a restart the saved copy tells, and nothing in it or after it is "first"
        TfrEngineTest.ManualScheduler s2 = new TfrEngineTest.ManualScheduler();
        s2.now = s.now + HOUR;
        out.clear();
        start(Readers.ranges(), s2, dir);
        s2.advance(MIN);
        assertTrue(out.get(0).fromCache);
        assertFalse(last().fromCache);
        assertEquals(42, last().items.size());
        assertEquals(0, first(last()));
    }

    /** Found in the 1.2 audit: an Error would have ended the looking for good. */
    @Test
    public void noFailureOfAnyKindIsTheLastLook() throws Exception {
        broken = 3;
        start(Readers.ranges(), s, null);
        s.advance(MIN);
        assertEquals("[0, 1, 2, 3, 4]", asked.toString());
        assertTrue(last().error, last().error.contains("OutOfMemoryError"));
        assertTrue(from(last(), "HYDROARC") > 0);
        broken = -1;
        s.advance(5 * MIN);
        assertNull(last().error);

        // not even one where nothing was expected
        m.setListener(new NoticeEngine.Listener() {
            @Override
            public void onNotices(NoticeSnapshot n) {
                throw new AssertionError("from outside");
            }
        });
        asked.clear();
        for (int i = 0; i < 3; i++)
            try {
                s.advance(HOUR);
            } catch (AssertionError expected) {
                // the real scheduler swallows it
            }
        assertTrue(asked.toString(), asked.size() >= 10);
    }

    /** The clock was set back: "read a moment ago" must not last until then. */
    @Test
    public void refreshWorksAfterTheClockWasSetBack() throws Exception {
        FeedMonitor m = start(Readers.ranges(), s, null);
        s.advance(MIN);
        asked.clear();
        s.now -= 48 * HOUR;
        m.refreshNow();
        s.advance(MIN);
        assertEquals(5, asked.size());
    }

    @Test
    public void aPartNeverReadIsMissedOutLoud() throws Exception {
        down.add(1);
        start(Readers.weather(), s, null);
        s.advance(MIN);
        assertTrue(last().items.size() > 100);
        assertEquals(0, last().okMs);
        assertEquals(Health.INCOMPLETE, NoticeRows.health(last(), s.now));
        for (int i = 0; i < 4; i++)
            down.add(i);
    }

    @Test
    public void nothingAtAllIsNoData() throws Exception {
        down.add(0);
        start(Readers.uk(NoticeFixtures.atlas()), s, null);
        s.advance(MIN);
        assertEquals("NATS: HTTP 503", last().error);
        assertEquals(Health.NO_DATA, NoticeRows.health(last(), s.now));
        assertEquals(Health.WAITING, NoticeRows.health(null, s.now));
    }

    /** The source answers, but with the same old file: its publisher stopped. */
    @Test
    public void aFileNobodyUpdatesIsSaid() throws Exception {
        start(Readers.ranges(), s, null);
        s.advance(MIN);
        assertEquals(Health.OK, NoticeRows.health(last(), s.now));
        s.advance(60 * HOUR);
        assertNull(last().error);
        assertFalse(last().stale(s.now));
        assertEquals(Health.DORMANT, NoticeRows.health(last(), s.now));
    }

    @Test
    public void aFileInAnotherFormKeepsTheOldOne() throws Exception {
        start(Readers.uk(NoticeFixtures.atlas()), s, null);
        s.advance(MIN);
        int n = last().items.size();
        instead = "<html>Under maintenance</html>".getBytes("UTF-8");
        s.advance(HOUR);
        assertEquals(n, last().items.size());
        assertTrue(last().error, last().error.startsWith("NATS: "));
    }

    @Test
    public void theSavedCopyShowsOfflineAfterARestart() throws Exception {
        File dir = tmp.newFolder();
        FeedMonitor.Reader[] all = { Readers.ranges(), Readers.weather(), Readers.gpsTests(),
                Readers.uk(NoticeFixtures.atlas()) };
        for (FeedMonitor.Reader r : all) {
            down.clear();
            TfrEngineTest.ManualScheduler s1 = new TfrEngineTest.ManualScheduler();
            start(r, s1, dir);
            s1.advance(MIN);
            int n = last().items.size();
            long ok = last().okMs;
            assertTrue(n > 0);
            s1.shutdown();

            for (int i = 0; i < 5; i++)
                down.add(i);
            out.clear();
            TfrEngineTest.ManualScheduler s2 = new TfrEngineTest.ManualScheduler();
            s2.now = s1.now + 30 * HOUR;
            start(r, s2, dir);
            // before any answer
            assertTrue(out.isEmpty() || out.get(0).fromCache);
            s2.advance(MIN);
            assertEquals(r.feed().name(), n, last().items.size());
            assertTrue(last().fromCache);
            // read from the oldest of its files on
            assertTrue(Math.abs(last().okMs - ok) < MIN);
            assertEquals(Health.OLD, NoticeRows.health(last(), s2.now));

            down.clear();
            s2.advance(5 * MIN);
            assertFalse(last().fromCache);
            assertFalse(last().stale(s2.now));
        }
    }

    @Test
    public void aBadSavedCopyIsIgnored() throws Exception {
        byte[] future = ByteBuffer.allocate(20).putLong(Fixtures.utc("2027-12-31T01:00")).array();
        for (byte[] b : new byte[][] { {}, { 1, 2, 3 }, new byte[8], new byte[100], future }) {
            File dir = tmp.newFolder();
            AtomicFiles.write(new File(dir, "gps_tests-0.dat"), b);
            out.clear();
            FeedMonitor m = start(Readers.gpsTests(), s, dir);
            s.advance(MIN);
            assertEquals(1, out.size()); // the live one
            assertEquals(2, last().items.size());
            assertFalse(last().fromCache);
            m.stop();
        }
    }

    @Test
    public void refreshLooksAtOnceButNotTwiceIn30Seconds() throws Exception {
        FeedMonitor m = start(Readers.gpsTests(), s, null);
        s.advance(MIN);
        asked.clear();
        m.refreshNow();
        m.refreshNow();
        s.advance(1);
        assertEquals(1, asked.size());
        s.advance(3 * HOUR);
        assertEquals(2, asked.size());
        m.stop();
        s.advance(9 * HOUR);
        assertEquals(2, asked.size());
    }

    /** Built as a host builds them: one engine for each source, none forgotten. */
    @Test
    public void everySourceHasAnEngine() {
        List<NoticeEngine> all = NoticeEngines.all(new NoticeFixtures.All(),
                new NoticeEngines.Schedulers() {
                    @Override
                    public Scheduler next() {
                        return s;
                    }
                }, NoticeFixtures.atlas(), null);
        assertEquals(Feed.values().length, all.size());
        for (int i = 0; i < all.size(); i++)
            assertEquals(Feed.values()[i], all.get(i).feed());
    }
}
