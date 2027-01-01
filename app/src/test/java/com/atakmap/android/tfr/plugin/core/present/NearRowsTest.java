package com.atakmap.android.tfr.plugin.core.present;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.TfrListParser;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.PaneFixtures;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.notice.NoticeMaker;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.TimeZone;

/** The list around a place: what is in it, its order, and the quick count. */
public class NearRowsTest {

    private static final long HOUR = 3600_000L;
    private static final long NOW = Fixtures.utc("2026-11-02T15:00");
    private static final LatLon DC = new LatLon(38.9, -77.05);
    private final Format f = new Format(TimeZone.getTimeZone("UTC"));

    private static Snapshot tfrs() throws Exception {
        List<Snapshot.Item> items = new ArrayList<>();
        for (TfrListParser.Entry e : TfrListParser.parse(Fixtures.list()).entries)
            items.add(new Snapshot.Item(e, Fixtures.tfr(e.id), null, false, 0));
        return new Snapshot(items, NOW, NOW, NOW, null, false, new ArrayList<String>());
    }

    private static NasSnapshot nas() throws Exception {
        return PaneFixtures.airports(NOW, AirportEvent.parse(Fixtures.read(
                "/fixtures/nas/2026-11-13/airport-events_2249Z.json")));
    }

    /** Made-up notices all over the United States. */
    private static List<NoticeSnapshot> notices(int n) {
        Random r = new Random(7);
        Notice.Kind[] kinds = Notice.Kind.values();
        List<NoticeSnapshot> out = new ArrayList<>();
        for (Feed x : new Feed[] { Feed.RANGES, Feed.WEATHER }) {
            Notice[] l = new Notice[n];
            for (int i = 0; i < n; i++) {
                long from = NOW + (r.nextInt(40) - 30) * HOUR;
                l[i] = i % 10 == 0 ? NoticeMaker.placeless(x, "N" + i, "?", from)
                        : NoticeMaker.circle(x, "N" + i, kinds[r.nextInt(kinds.length)], "P" + i,
                                new LatLon(25 + 25 * r.nextDouble(), -125 + 55 * r.nextDouble()),
                                1 + r.nextInt(150), from, from + (1 + r.nextInt(40)) * HOUR);
            }
            out.add(PaneFixtures.notices(x, NOW, false, true, l));
        }
        return out;
    }

    /** The numbers on the home page are those of the list they lead to. */
    @Test
    public void theCountIsTheListsLength() throws Exception {
        Snapshot tfrs = tfrs();
        NasSnapshot nas = nas();
        List<NoticeSnapshot> on = notices(300);
        Random r = new Random(1);
        int most = 0, later = 0, airports = 0;
        for (int i = 0; i < 150; i++) {
            LatLon at = i == 0 ? DC : new LatLon(20 + 35 * r.nextDouble(),
                    -130 + 65 * r.nextDouble());
            double m = (1 + r.nextInt(200)) * Geo.METERS_PER_NM;
            NearRows.Near l = NearRows.list(at, m, tfrs, on, nas, NOW, f);
            NearRows.Count c = NearRows.count(at, m, tfrs, on, nas, NOW);
            assertEquals(l.now.size(), c.now);
            assertEquals(l.later.size(), c.later);
            assertEquals(l.airports.size(), c.airports);
            boolean severe = false;
            double last = -1;
            for (NearRows.Entry e : l.now) {
                severe |= e.tfr != null || e.notice.notice.kind.severe;
                assertTrue("nearest first", e.distanceM >= last && e.distanceM <= m);
                last = e.distanceM;
            }
            assertEquals(severe, c.severe);
            most = Math.max(most, c.now);
            later += c.later;
            airports += c.airports;
        }
        assertTrue(most + " " + later + " " + airports, most > 5 && later > 20 && airports > 2);
    }

    @Test
    public void nowAndLaterAreApartAndWhatIsOverIsGone() {
        NoticeSnapshot s = PaneFixtures.notices(Feed.RANGES, NOW, false, true,
                circle("FAR", 0.5, -HOUR, HOUR), circle("IN", 0, -HOUR, HOUR),
                circle("SOON", 0.1, HOUR, 2 * HOUR), circle("OVER", 0, -2 * HOUR, -HOUR),
                circle("TOO-FAR", 2, -HOUR, HOUR));
        NearRows.Near l = NearRows.list(DC, 50 * Geo.METERS_PER_NM, null,
                Collections.singletonList(s), null, NOW, f);
        List<String> ids = new ArrayList<>();
        for (NearRows.Entry e : l.now)
            ids.add(e.notice.notice.id);
        assertEquals(Arrays.asList("IN", "FAR"), ids);
        assertEquals(1, l.later.size());
        assertEquals("SOON", l.later.get(0).notice.notice.id);
        assertTrue(NearRows.list(null, 1e6, null, Collections.singletonList(s), null, NOW, f)
                .now.isEmpty());
        assertEquals(0, NearRows.count(null, 1e6, null, Collections.singletonList(s), null, NOW)
                .all());
    }

    private static Notice circle(String id, double north, long from, long to) {
        return NoticeMaker.circle(Feed.RANGES, id, Notice.Kind.FIRING, id,
                new LatLon(DC.lat + north, DC.lon), 5, NOW + from, NOW + to);
    }

    @Test
    public void whatHasNoAreaIsCountedOut() {
        NoticeSnapshot s = PaneFixtures.notices(Feed.OVERSEAS, NOW, false, true,
                NoticeMaker.placeless(Feed.OVERSEAS, "A", "x", NOW - HOUR),
                NoticeMaker.unread(Feed.OVERSEAS, "B", "y"), circle("C", 0, -HOUR, HOUR));
        assertEquals(2, NearRows.unplaced(null, Collections.singletonList(s), NOW));
    }

    /** The home page counts around you and each zone at every redraw: it has to be quick. */
    @Test
    public void twentyZonesAreQuick() throws Exception {
        Snapshot tfrs = tfrs();
        NasSnapshot nas = nas();
        List<NoticeSnapshot> on = notices(300);
        Random r = new Random(3);
        long best = Long.MAX_VALUE;
        for (int run = 0; run < 8; run++) {
            long t = System.nanoTime();
            for (int z = 0; z < 21; z++)
                NearRows.count(new LatLon(25 + 25 * r.nextDouble(), -125 + 55 * r.nextDouble()),
                        200 * Geo.METERS_PER_NM, tfrs, on, nas, NOW);
            best = Math.min(best, System.nanoTime() - t);
        }
        System.out.println("21 places: " + best / 1_000_000.0 + " ms");
        assertTrue(best / 1_000_000 + " ms", best < 150_000_000L);
    }
}
