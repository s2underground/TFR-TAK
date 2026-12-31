package com.atakmap.android.tfr.plugin.jvm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import com.atakmap.android.tfr.plugin.core.engine.FeedMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngine;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngines;
import com.atakmap.android.tfr.plugin.core.engine.NoticeMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Scheduler;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.notice.NoticeFixtures;

import org.junit.Test;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class FeedClientTest {

    @Test
    public void addressesAreFixedAndSayNothingAboutTheUser() throws Exception {
        String[] want = { "https://msi.nga.mil/apology_objects/DailyMemIV.txt",
                "https://msi.nga.mil/apology_objects/DailyMemXII.txt",
                "https://msi.nga.mil/apology_objects/DailyMemLAN.txt",
                "https://msi.nga.mil/apology_objects/DailyMemPAC.txt",
                "https://msi.nga.mil/apology_objects/DailyMemARC.txt" };
        for (int i = 0; i < want.length; i++)
            assertEquals(want[i], FeedClient.url(Feed.RANGES, i).toString());
        assertEquals("https://pibs.nats.co.uk/operational/pibs/PIB.xml",
                FeedClient.url(Feed.UK, 0).toString());
        assertEquals("https://aviationweather.gov/api/data/isigmet?format=geojson",
                FeedClient.url(Feed.WEATHER, 0).toString());
        assertEquals("navcen.uscg.gov", FeedClient.url(Feed.GPS_TESTS, 0).getHost());
        for (Feed f : new Feed[] { Feed.OVERSEAS, Feed.EUROPE })
            try {
                FeedClient.url(f, 0);
                fail(f.name());
            } catch (IOException expected) {
                // read by the clients for documents
            }
    }

    @Test
    public void onlyBulletinsAreFetchedFromEasa() {
        ZoneClient c = new ZoneClient("test", null);
        for (String bad : new String[] { null, "", "https://evil.example/x.pdf", "/en/other",
                "/en/print/pdf/node/12/../../x", "/en/print/pdf/node/12?x=1",
                "/en/print/pdf/node/" })
            try {
                c.pdf(bad);
                fail(bad);
            } catch (IOException expected) {
                assertTrue(expected.getMessage(), expected.getMessage().startsWith("blocked"));
            }
    }

    /** Every source from its real publisher; only with -Ptfr.live=true. */
    @Test
    public void liveSourcesAllRead() throws Exception {
        assumeTrue(Boolean.getBoolean("tfr.live"));
        final Map<Feed, NoticeSnapshot> last = Collections.synchronizedMap(
                new EnumMap<Feed, NoticeSnapshot>(Feed.class));
        final List<Scheduler> all = new ArrayList<>();
        final String agent = "airspace-notice-reader/1.0";
        List<NoticeEngine> engines = NoticeEngines.all(new NoticeEngines.Sources() {
            @Override
            public NoticeMonitor.Source documents(Feed f) {
                return f == Feed.OVERSEAS ? new NoticeClient(agent, null)
                        : new ZoneClient(agent, null);
            }

            @Override
            public FeedMonitor.Source files(Feed f) {
                return new FeedClient(f, agent, null);
            }
        }, new NoticeEngines.Schedulers() {
            @Override
            public Scheduler next() {
                Scheduler s = new ExecutorScheduler();
                all.add(s);
                return s;
            }
        }, NoticeFixtures.atlas(), null);
        for (NoticeEngine e : engines) {
            e.setListener(new NoticeEngine.Listener() {
                @Override
                public void onNotices(NoticeSnapshot s) {
                    last.put(s.feed, s);
                }
            });
            e.start();
        }
        long end = System.currentTimeMillis() + 120_000;
        while (System.currentTimeMillis() < end && !done(last))
            Thread.sleep(500);
        for (NoticeEngine e : engines)
            e.stop();
        for (Scheduler s : all)
            s.shutdown();
        for (Feed f : Feed.values()) {
            NoticeSnapshot s = last.get(f);
            assertTrue("no answer: " + f, s != null);
            Map<String, Integer> kinds = new TreeMap<>();
            int undrawn = 0;
            for (NoticeSnapshot.Item it : s.items) {
                String k = it.notice.kind + "/" + it.notice.fit;
                kinds.put(k, kinds.containsKey(k) ? kinds.get(k) + 1 : 1);
                undrawn += it.notice.hasOutline() ? 0 : 1;
                assertNull(it.notice.key() + " " + it.error, it.error);
            }
            System.out.println("LIVE " + f + " " + s.items.size() + " notices, " + undrawn
                    + " without an area, published " + (s.madeMs == 0 ? "?"
                            : new java.util.Date(s.madeMs)) + " " + kinds);
            for (NoticeSnapshot.Item it : s.items)
                if (f != Feed.UK && f != Feed.WEATHER)
                    System.out.println("LIVE   " + it.notice.ref + " | " + it.notice.place + " | "
                            + it.notice.kind + " " + it.notice.fit + " " + it.notice.warnings);
            assertNull(f + " " + s.error, s.error);
            assertTrue(f + " never fully read", s.okMs > 0);
        }
    }

    private static boolean done(Map<Feed, NoticeSnapshot> last) {
        for (Feed f : Feed.values()) {
            NoticeSnapshot s = last.get(f);
            if (s == null)
                return false;
            for (NoticeSnapshot.Item it : s.items) {
                Notice n = it.notice;
                if (!n.isRead() && it.error == null)
                    return false;
            }
        }
        return true;
    }
}
