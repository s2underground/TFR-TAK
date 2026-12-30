package com.atakmap.android.tfr.plugin.jvm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import com.atakmap.android.tfr.plugin.core.engine.NoticeMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;

import org.junit.Test;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class NoticeClientTest {

    private static final String DIR = "/air_traffic/publications/us_restrictions/";

    @Test
    public void urlsStayOnTheFaasPublications() throws Exception {
        assertEquals("https://www.faa.gov" + DIR + "KICZ%20A0062%E2%80%9326%20(Cuba)%20%26%20Haiti%2B.pdf",
                NoticeClient.url(DIR + "KICZ A0062\u201326 (Cuba) & Haiti+.pdf").toString());
        for (String bad : new String[] { null, "", "https://evil.example/x.pdf",
                "//evil.example/air_traffic/publications/x.pdf", "/other/x.pdf",
                DIR + "../../../x.pdf", DIR + "x.html", DIR + "a\\b.pdf", DIR + "x?.pdf", DIR + "x#.pdf",
                DIR + "x\n.pdf" })
            try {
                NoticeClient.url(bad);
                fail(bad);
            } catch (IOException expected) {
                // refused
            }
    }

    /** End to end against the real www.faa.gov; only with -Ptfr.live=true. */
    @Test
    public void liveNoticesAllRead() throws Exception {
        assumeTrue(Boolean.getBoolean("tfr.live"));
        final AtomicReference<NoticeSnapshot> last = new AtomicReference<>();
        final CountDownLatch done = new CountDownLatch(1);
        ExecutorScheduler sched = new ExecutorScheduler();
        NoticeMonitor m = new NoticeMonitor(sched,
                new NoticeClient("airspace-notice-reader/1.0", null), null);
        m.setListener(new NoticeMonitor.Listener() {
            @Override
            public void onNotices(NoticeSnapshot s) {
                last.set(s);
                boolean all = s.error != null || !s.items.isEmpty();
                for (NoticeSnapshot.Item it : s.items)
                    all &= it.notice.isRead() || it.error != null;
                if (all)
                    done.countDown();
            }
        });
        m.start();
        assertTrue("timed out", done.await(3, TimeUnit.MINUTES));
        m.stop();
        NoticeSnapshot s = last.get();
        assertNull(s.error, s.error);
        assertFalse(s.items.isEmpty());
        for (NoticeSnapshot.Item it : s.items) {
            System.out.println("LIVE " + it.notice.id + " " + it.notice.country + " "
                    + it.notice.kind + " areas " + it.notice.areas.size() + " "
                    + it.notice.stateAt(s.nowMs) + " " + it.notice.warnings);
            assertNull(it.notice.id + " " + it.error, it.error);
        }
    }
}
