package com.atakmap.android.tfr.plugin.core.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.notice.NoticeFixtures;
import com.atakmap.android.tfr.plugin.core.notice.NoticeList;
import com.atakmap.android.tfr.plugin.core.region.AreaReader;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Polling, the offline copy and failures, on the FAA's real page and files. */
public class NoticeMonitorTest {

    private static final long MIN = 60_000L, HOUR = 60 * MIN;
    private static final String CUBA = NoticeFixtures.CUBA;
    private static final String CUBA_PDF = "KICZ%20NOTAM%20A0062_26%20CUBA.pdf";

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final TfrEngineTest.ManualScheduler s = new TfrEngineTest.ManualScheduler();
    private final NoticeFixtures.Site site = new NoticeFixtures.Site();
    private final List<NoticeSnapshot> out = new ArrayList<>();

    private NoticeMonitor start(File dir) {
        if (s.now < Fixtures.utc("2026-12-30T02:35"))
            s.now = Fixtures.utc("2026-12-30T02:35");
        NoticeMonitor m = new NoticeMonitor(Desks.FAA, NoticeFixtures.atlas(), s, site, dir);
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

    @Test
    public void readsThePageAndEveryNotice() throws Exception {
        start(tmp.newFolder());
        s.advance(MIN);
        // the list is shown before the files are read, and the newest are read first
        assertEquals(24, out.get(0).items.size());
        assertFalse(out.get(0).find(CUBA).notice.isRead());
        assertTrue(out.get(1).find(CUBA).notice.isRead());

        NoticeSnapshot n = last();
        assertNull(n.error);
        assertFalse(n.fromCache);
        for (NoticeSnapshot.Item it : n.items) {
            assertTrue(it.notice.id, it.notice.isRead());
            assertNull(it.notice.id, it.error);
        }
        assertEquals(1, n.find(CUBA).notice.areas.size());
        assertEquals(24, n.inForce(Notice.Kind.PROHIBITION, s.now)
                + n.inForce(Notice.Kind.ADVISORY, s.now));
        List<String> asked = site.take();
        assertEquals(25, asked.size());
        assertEquals("page", asked.get(0));

        // every 15 minutes only the page; the files again after hours
        s.advance(5 * HOUR);
        assertEquals(Collections.nCopies(20, "page"), site.take());
        s.advance(2 * HOUR);
        List<String> again = site.take();
        assertTrue(again.toString(), again.size() < 8 + 4);
        assertTrue(again.toString(), again.toString().contains("A0062"));
    }

    @Test
    public void theSavedCopyShowsOfflineAfterARestart() throws Exception {
        File dir = tmp.newFolder();
        start(dir);
        s.advance(MIN);
        assertTrue(new File(dir, "notices.json").isFile());

        out.clear();
        site.down = true;
        s.shutdown();
        TfrEngineTest.ManualScheduler s2 = new TfrEngineTest.ManualScheduler();
        s2.now = s.now + 2 * HOUR;
        NoticeMonitor m = new NoticeMonitor(Desks.FAA, NoticeFixtures.atlas(), s2, site,
                dir);
        m.setListener(new NoticeEngine.Listener() {
            @Override
            public void onNotices(NoticeSnapshot n) {
                out.add(n);
            }
        });
        m.start();
        s2.advance(MIN);
        NoticeSnapshot n = last();
        assertTrue(n.fromCache);
        assertTrue(n.stale(s2.now));
        assertEquals("FAA list: HTTP 503", n.error);
        assertEquals(24, n.items.size());
        assertEquals(1, n.find(CUBA).notice.areas.size());
        assertEquals(Schedule.State.ACTIVE, n.find(CUBA).notice.stateAt(s2.now));

        // back online: tried again within 5 minutes, and nothing is stale
        site.down = false;
        s2.advance(5 * MIN);
        assertNull(last().error);
        assertFalse(last().fromCache);
        assertFalse(last().stale(s2.now));
    }

    @Test
    public void aBadSavedCopyIsIgnored() throws Exception {
        for (String t : new String[] { "", "{", "[]", "{\"okMs\":1}", "{\"okMs\":1,\"notices\":[1,"
                + "null,{\"id\":\"x\"},{\"id\":\"A0062/26\",\"path\":\"http://evil/x.pdf\"}]}" }) {
            File dir = tmp.newFolder();
            AtomicFiles.write(new File(dir, "notices.json"),
                    t.getBytes(StandardCharsets.UTF_8));
            out.clear();
            NoticeMonitor m = start(dir);
            s.advance(MIN);
            assertEquals(t, 24, last().items.size());
            assertTrue(t, last().find(CUBA).notice.isRead());
            m.stop();
        }
    }

    /** Found in the 1.2 audit: one notice that can't be read must not cost the others. */
    @Test
    public void oneBadSavedNoticeDoesNotSpoilTheRest() throws Exception {
        File dir = tmp.newFolder();
        start(dir).stop();
        start(dir);
        s.advance(MIN);
        s.shutdown();
        site.down = true;
        TfrEngineTest.ManualScheduler s2 = new TfrEngineTest.ManualScheduler();
        s2.now = s.now + HOUR;
        NoticeMonitor m = new NoticeMonitor(new NoticeMonitor.Desk() {
            @Override
            public Feed feed() {
                return Desks.FAA.feed();
            }

            @Override
            public String file() {
                return Desks.FAA.file();
            }

            @Override
            public boolean isId(String id) {
                return Desks.FAA.isId(id);
            }

            @Override
            public String order(String id) {
                return Desks.FAA.order(id);
            }

            @Override
            public List<NoticeList.Link> list(byte[] page) throws IOException {
                return Desks.FAA.list(page);
            }

            @Override
            public NoticeList.Link saved(String id, String country, String title, String path,
                    String stamp) {
                return Desks.FAA.saved(id, country, title, path, stamp);
            }

            @Override
            public Notice unread(NoticeList.Link l) {
                return Desks.FAA.unread(l);
            }

            @Override
            public Notice parse(NoticeList.Link l, String text, AreaReader regions)
                    throws IOException {
                if (l.id.equals(CUBA))
                    throw new IllegalStateException("odd");
                return Desks.FAA.parse(l, text, regions);
            }
        }, NoticeFixtures.atlas(), s2, site, dir);
        out.clear();
        m.setListener(new NoticeEngine.Listener() {
            @Override
            public void onNotices(NoticeSnapshot n) {
                out.add(n);
            }
        });
        m.start();
        s2.advance(MIN);
        assertEquals(24, last().items.size());
        int read = 0;
        for (NoticeSnapshot.Item it : last().items)
            read += it.notice.isRead() ? 1 : 0;
        assertEquals(23, read);
    }

    @Test
    public void aFailingPageKeepsTheListAndSaysSo() throws Exception {
        start(null);
        s.advance(MIN);
        site.take();
        for (String bad : new String[] { null, "<html><body>Down for maintenance</body></html>" }) {
            site.down = bad == null;
            site.html = bad;
            s.advance(16 * MIN);
            assertNotNull(last().error);
            assertEquals(24, last().items.size());
            assertFalse(last().find(CUBA).possiblyWithdrawn);
        }
        site.html = null;
        s.advance(5 * MIN);
        assertNull(last().error);
    }

    @Test
    public void aFailingFileIsRetriedAndTheEarlierTextKept() throws Exception {
        site.pdfsDown = true;
        start(null);
        s.advance(MIN);
        NoticeSnapshot.Item cuba = last().find(CUBA);
        assertEquals("Could not be read: HTTP 503", cuba.error);
        assertFalse(cuba.notice.isRead());
        // still listed, as in force
        assertEquals("Cuba", cuba.notice.place);
        assertEquals(Notice.Kind.PROHIBITION, cuba.notice.kind);
        assertEquals(Schedule.State.ACTIVE, cuba.notice.stateAt(s.now));

        site.pdfsDown = false;
        s.advance(5 * MIN);
        assertNull(last().find(CUBA).error);
        assertTrue(last().find(CUBA).notice.isRead());

        // read again hours later, and it fails: the earlier copy stays
        site.pdfsDown = true;
        s.advance(7 * HOUR);
        assertTrue(last().find(CUBA).error.contains("showing the earlier copy"));
        assertEquals(1, last().find(CUBA).notice.areas.size());
    }

    @Test
    public void filesThatKeepFailingAreNotHammered() throws Exception {
        site.pdfsDown = true;
        start(null);
        s.advance(5 * HOUR);
        int files = 0;
        for (String l : site.take())
            if (!l.equals("page"))
                files++;
        assertEquals(24 * NoticeMonitor.FAST_TRIES, files);
    }

    @Test
    public void aNoticeThatLeavesThePageIsMarkedThenDropped() throws Exception {
        start(null);
        s.advance(MIN);
        String page = new String(NoticeFixtures.page(), StandardCharsets.UTF_8);
        String without = page.replace("A0062/26", "A9962/25").replace("A0062_26", "A9962_25");
        assertFalse(without.equals(page));
        site.html = without;
        s.advance(15 * MIN);
        assertTrue(last().find(CUBA).possiblyWithdrawn);
        s.advance(15 * MIN);
        assertNull(last().find(CUBA));

        // and one that comes back is read again
        site.html = null;
        s.advance(15 * MIN);
        assertTrue(last().find(CUBA).notice.isRead());
        assertFalse(last().find(CUBA).possiblyWithdrawn);
    }

    @Test
    public void refreshLooksAtOnceButNotTwiceIn30Seconds() throws Exception {
        NoticeMonitor m = start(null);
        s.advance(MIN);
        site.take();
        m.refreshNow();
        m.refreshNow();
        s.advance(1);
        assertEquals(Arrays.asList("page"), site.take());
        // and only one chain of looks goes on
        s.advance(HOUR);
        assertEquals(Collections.nCopies(4, "page"), site.take());
        m.stop();
        s.advance(HOUR);
        assertTrue(site.take().isEmpty());
    }
}
