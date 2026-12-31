package com.atakmap.android.tfr.plugin.core.notice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.Boundary;
import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.region.AreaReader.Fit;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Reading EASA's, the NGA's, the UK's, the weather's and the GPS tests' files as recorded. */
public class FeedReadTest {

    private static final long NOW = Fixtures.utc("2026-12-31T01:00");

    private static Notice find(List<Notice> l, String id) {
        for (Notice n : l)
            if (n.id.equals(id))
                return n;
        throw new AssertionError("no " + id);
    }

    private static boolean covers(Notice n, double lat, double lon) {
        for (List<LatLon> a : n.areas)
            if (Boundary.contains(a, new LatLon(lat, lon)))
                return true;
        return false;
    }

    /** What every notice must be: found by its id, and drawable without a stray line. */
    private static void sane(List<Notice> l) {
        Set<String> keys = new HashSet<>();
        for (Notice n : l) {
            assertTrue("twice: " + n.key(), keys.add(n.key()));
            assertTrue(n.id, n.isRead());
            assertFalse(n.id, n.ref.isEmpty());
            assertEquals(n.id, n.hasOutline(), n.fit != Fit.NONE);
            for (List<LatLon> a : n.areas) {
                assertTrue(n.id, a.size() >= 3);
                for (int i = 0; i < a.size(); i++) {
                    LatLon p = a.get(i), q = a.get((i + 1) % a.size());
                    assertTrue(n.id + " " + p, p.isValid());
                    assertTrue(n.id + " crosses the map: " + p + " " + q,
                            Math.abs(p.lon - q.lon) < 180);
                }
            }
        }
    }

    // ---- EASA ----

    /** Number, country, from, to, altitudes, how the area was found; by hand from the PDFs. */
    private static final String[] EASA = {
            "144756|CZIB-2026-10|Cuba|2026-12-28T00:00|2027-01-05T00:00|SFC\u2013UNL|REGION",
            "20599|CZIB-2017-03 R21|Syria|2017-03-31T00:00|2027-05-01T00:00|SFC\u2013UNL|REGION",
            "143861|CZIB-2026-04 R3|Iran|2026-07-08T00:00|2027-02-01T00:00|SFC\u2013UNL|REGION",
            "20585|CZIB-2017-01 R21|Mali|2017-03-31T00:00|2027-05-01T00:00|SFC\u2013FL260|LIMITS",
            "20587|CZIB-2018-02 R21|Pakistan|2018-01-10T00:00|2027-02-01T00:00||PART" };

    @Test
    public void readsEveryConflictZoneBulletin() throws Exception {
        List<Notice> l = new ArrayList<>();
        for (NoticeList.Link k : ZoneBulletins.parse(NoticeFixtures.bulletins()))
            l.add(ZoneBulletins.parse(k, PdfText.extract(NoticeFixtures.bulletin(k.path)),
                    NoticeFixtures.areas()));
        assertEquals(17, l.size());
        sane(l);
        for (Notice n : l) {
            assertTrue(n.ref + n.warnings, n.warnings.isEmpty());
            assertTrue(n.ref, n.hasOutline());
            assertEquals(n.ref, Schedule.State.ACTIVE, n.stateAt(NOW));
        }
        for (String e : EASA) {
            String[] w = e.split("\\|", -1);
            Notice n = find(l, w[0]);
            assertEquals(e, n.id + "|" + n.ref + "|" + n.place + "|" + w[3] + "|" + w[4] + "|"
                    + n.vertical + "|" + n.fit);
            assertEquals(e, Fixtures.utc(w[3]), n.fromMs);
            assertEquals(e, Fixtures.utc(w[4]), n.toMs);
        }
        assertTrue("Havana", covers(find(l, "144756"), 23.13, -82.36));
        assertFalse("Miami", covers(find(l, "144756"), 25.76, -80.19));
        assertTrue("Aleppo", covers(find(l, "20599"), 36.2, 37.15));
    }

    @Test
    public void aBulletinListInAnotherFormIsAnError() {
        for (String s : new String[] { "", "[]", "{}", "{\"conflict_zones\":{}}", "<html>",
                "{\"conflict_zones\":[]}" })
            try {
                assertTrue(ZoneBulletins.parse(s.getBytes(StandardCharsets.UTF_8)).isEmpty());
                fail(s);
            } catch (IOException expected) {
                // the old list is kept
            }
    }

    // ---- NGA ----

    private static List<Notice> sea(int part) throws IOException {
        return SeaWarnings.parse(NoticeFixtures.part(Feed.RANGES, part), NOW);
    }

    @Test
    public void readsRocketAndFiringAreas() throws Exception {
        List<Notice> all = new ArrayList<>();
        for (int i = 0; i < SeaWarnings.PARTS.length; i++) {
            all.addAll(sea(i));
            assertEquals(Fixtures.utc("2026-12-30T14:20"),
                    SeaWarnings.madeMs(NoticeFixtures.part(Feed.RANGES, i), NOW));
        }
        sane(all);
        assertEquals(42, all.size());
        List<String> undrawn = new ArrayList<>();
        for (Notice n : all)
            if (!n.hasOutline())
                undrawn.add(n.id);
        assertEquals("[HYDROPAC 2985/26]", undrawn.toString()); // a line, not an area

        // a launch off California: three areas, a window a day for a week
        Notice n = find(all, "NAVAREA XII 916/26");
        assertEquals(Notice.Kind.ROCKET, n.kind);
        assertEquals("North Pacific, California", n.place);
        assertEquals(3, n.areas.size());
        assertEquals(7, n.windows.size());
        assertEquals(Fixtures.utc("2027-01-04T00:11"), n.windows.get(0)[0]);
        assertEquals(Fixtures.utc("2027-01-04T04:54"), n.windows.get(0)[1]);
        assertEquals(Fixtures.utc("2027-01-04T23:57"), n.windows.get(1)[0]);
        assertEquals(Fixtures.utc("2027-01-10T03:31"), n.windows.get(6)[1]);
        assertTrue(covers(n, 34.0, -120.05));
        assertEquals(Schedule.State.PENDING, n.stateAt(NOW));
        assertEquals(Schedule.State.ACTIVE, n.stateAt(Fixtures.utc("2027-01-04T02:00")));
        assertEquals(Schedule.State.PENDING, n.stateAt(Fixtures.utc("2027-01-04T12:00")));
        assertEquals(Fixtures.utc("2027-01-04T23:57"), n.nextMs(Fixtures.utc("2027-01-04T12:00")));

        // falling debris over new year: months named only now and then
        n = find(all, "HYDROPAC 3836/26");
        assertEquals(Notice.Kind.ROCKET, n.kind);
        assertEquals(4, n.windows.size());
        assertEquals(Fixtures.utc("2026-12-30T20:08"), n.windows.get(0)[0]);
        assertEquals(Fixtures.utc("2027-01-01T00:32"), n.windows.get(1)[1]);
        assertEquals(Fixtures.utc("2027-01-03T00:03"), n.windows.get(3)[1]);

        // set days only: not called daily
        n = find(all, "HYDROPAC 3873/26");
        assertEquals("0900\u20131200Z and 1230Z\u20131430Z on some days: see the text", n.hours);
        assertEquals("0934\u20131014Z daily", find(all, "NAVAREA IV 2033/26").hours);
    }

    @Test
    public void refusesWhatIsNotAMemorandum() {
        for (String s : new String[] { "", "<html>Down for maintenance</html>", "NAVAREA" })
            try {
                SeaWarnings.parse(s.getBytes(StandardCharsets.UTF_8), NOW);
                fail(s);
            } catch (IOException expected) {
                // the old copy is kept
            }
    }

    // ---- UK (made-up NOTAMs in the real form) ----

    @Test
    public void readsUkNotams() throws Exception {
        byte[] xml = NoticeFixtures.part(Feed.UK, 0);
        List<Notice> l = UkNotams.parse(xml, NoticeFixtures.areas());
        sane(l);
        List<String> got = new ArrayList<>();
        for (Notice n : l)
            got.add(n.id.substring(5) + " " + n.kind + " " + n.fit + " " + n.vertical);
        // not the crane, nor the danger area that was switched off
        assertEquals("[J9001/26 RESTRICTION COORDINATES SFC\u20132,500 ft MSL, "
                + "J9002/26 RESTRICTION PART SFC\u2013FL550, "
                + "H9003/26 WARNING COORDINATES SFC\u20131,600 ft MSL, "
                + "H9004/26 FIRING COORDINATES SFC\u201310,000 ft MSL, "
                + "G9005/26 GPS_TEST PART SFC\u2013UNL, "
                + "V9006/26 RESTRICTION REGION SFC\u2013UNL, "
                + "H9009/26 WARNING NONE SFC\u2013FL100]", got.toString());
        Notice n = find(l, "EGGN J9001/26");
        assertEquals("Temporary restricted area", n.place);
        assertEquals(Fixtures.utc("2026-12-30T08:00"), n.fromMs);
        assertEquals(Fixtures.utc("2027-01-05T18:00"), n.toMs);
        assertTrue(covers(n, 51.5, -0.16));
        assertFalse(covers(n, 51.5, -0.30));
        // half a mile around Testtown
        n = find(l, "EGGN H9003/26");
        assertTrue(covers(n, 52.25 + 0.4 / 60, -1.5));
        assertFalse(covers(n, 52.25 + 0.6 / 60, -1.5));
        // jamming reaches as far as the NOTAM's own circle, not just the 5 NM of the trial
        n = find(l, "EGGN G9005/26");
        assertTrue(covers(n, 58.5 + 140 / 60.0, -5));
        assertFalse(covers(n, 58.5 + 160 / 60.0, -5));
        assertEquals(Schedule.FOREVER, find(l, "EGGN V9006/26").toMs);
        assertTrue("Damascus", covers(find(l, "EGGN V9006/26"), 33.51, 36.29));
        assertEquals(1, find(l, "EGGN H9009/26").warnings.size());
        assertEquals(Fixtures.utc("2026-12-31T00:00"), UkNotams.madeMs(xml));
    }

    @Test
    public void refusesWhatIsNotANotamList() {
        for (String s : new String[] { "", "<html></html>", "<Pib></Pib>", "{}" })
            try {
                UkNotams.parse(s.getBytes(StandardCharsets.UTF_8), NoticeFixtures.areas());
                fail(s);
            } catch (IOException expected) {
                // the old copy is kept
            }
    }

    // ---- weather ----

    private static List<Notice> weather(int part) throws IOException {
        return WeatherWarnings.parse(part, NoticeFixtures.part(Feed.WEATHER, part));
    }

    @Test
    public void readsWeatherWarnings() throws Exception {
        List<Notice> all = new ArrayList<>();
        int[] want = { 113, 4, 2, 29 };
        for (int i = 0; i < want.length; i++) {
            List<Notice> l = weather(i);
            assertEquals(WeatherWarnings.PARTS[i], want[i], l.size());
            all.addAll(l);
        }
        sane(all);
        int ash = 0, crossing = 0;
        for (Notice n : all) {
            assertTrue(n.id, n.hasOutline());
            assertTrue(n.id, n.fromMs > 0 && n.toMs > n.fromMs);
            if (n.kind == Notice.Kind.ASH)
                ash++;
            if (n.west == -180 && n.east == 180)
                crossing++;
        }
        assertTrue("volcanic ash", ash > 0);
        assertTrue("one lies across 180\u00b0", crossing > 0);

        Notice n = weather(1).get(0);
        assertEquals("KKCI SIGMET OSCAR 2", n.ref);
        assertEquals("FL200\u2013FL450", n.vertical);
        assertEquals(Fixtures.utc("2026-12-31T02:23"), n.toMs);
        assertTrue(n.text.contains("OCNL SEV TURB"));
        assertTrue("Boise", covers(n, 43.6, -116.2));
        assertFalse("Seattle", covers(n, 47.6, -122.3));
    }

    /** None at all is normal for the U.S. files; a page in another form is an error. */
    @Test
    public void anEmptyWeatherFileIsNotAnError() throws Exception {
        byte[] none = "{\"type\":\"FeatureCollection\",\"features\":[]}"
                .getBytes(StandardCharsets.UTF_8);
        assertTrue(WeatherWarnings.parse(1, none).isEmpty());
        assertTrue(WeatherWarnings.parse(2, none).isEmpty());
        assertTrue("\"no content\"", WeatherWarnings.parse(2, WeatherWarnings.none()).isEmpty());
        for (String s : new String[] { "", "[]", "{}", "{\"error\":\"x\"}", "<html>" })
            for (int i = 0; i < WeatherWarnings.PARTS.length; i++)
                try {
                    WeatherWarnings.parse(i, s.getBytes(StandardCharsets.UTF_8));
                    fail(s);
                } catch (IOException expected) {
                    // the old copy is kept
                }
    }

    // ---- GPS tests ----

    @Test
    public void readsTheGpsTestSchedule() throws Exception {
        String t = PdfText.extract(NoticeFixtures.part(Feed.GPS_TESTS, 0));
        List<Notice> l = GpsTests.parse(t);
        sane(l);
        assertEquals(2, l.size());
        Notice n = find(l, "GPS 27-08");
        assertEquals("Lampasas, TX", n.place);
        assertEquals(Fixtures.utc("2027-01-11T00:00"), n.fromMs);
        assertEquals(Fixtures.utc("2027-01-14T00:00"), n.toMs);
        // printed as 197-43-341W: drawn in Texas, and said
        assertTrue("Lampasas", covers(n, 31.06, -98.18));
        assertTrue("149 NM", covers(n, 31.18 + 140 / 60.0, -97.72));
        assertFalse(covers(n, 31.18 + 160 / 60.0, -97.72));
        assertEquals(1, n.warnings.size());
        assertEquals(Fixtures.utc("2026-12-28T00:00"), GpsTests.madeMs(t));
        try {
            GpsTests.parse("Some other document");
            fail();
        } catch (IOException expected) {
            // the old copy is kept
        }
    }

    // ---- bad input ----

    /** Any damage gives notices or an IOException, never another failure or a hang. */
    @Test(timeout = 120_000)
    public void damagedFilesNeverCrash() throws Exception {
        Random r = new Random(31);
        for (int round = 0; round < 60; round++) {
            byte[] sea = damage(NoticeFixtures.part(Feed.RANGES, round % 5), r);
            byte[] uk = damage(NoticeFixtures.part(Feed.UK, 0), r);
            byte[] wx = damage(NoticeFixtures.part(Feed.WEATHER, 1 + round % 3), r);
            byte[] easa = damage(NoticeFixtures.bulletins(), r);
            try {
                sane(SeaWarnings.parse(sea, NOW));
            } catch (IOException expected) {
                // unreadable
            }
            try {
                sane(UkNotams.parse(uk, NoticeFixtures.areas()));
            } catch (IOException expected) {
                // unreadable
            }
            try {
                WeatherWarnings.parse(1 + round % 3, wx);
            } catch (IOException expected) {
                // unreadable
            }
            try {
                ZoneBulletins.parse(easa);
            } catch (IOException expected) {
                // unreadable
            }
        }
    }

    private static byte[] damage(byte[] good, Random r) {
        byte[] b = good.clone();
        for (int k = 1 + r.nextInt(200); k > 0; k--) {
            int i = r.nextInt(b.length);
            b[i] = r.nextInt(3) == 0 ? (byte) r.nextInt(256) : b[r.nextInt(b.length)];
        }
        return b;
    }

    /** Long junk is read (or refused) at once: no pattern goes quadratic. */
    @Test(timeout = 120_000)
    public void hostileInputIsNotSlow() throws Exception {
        String[] junk = { "0900Z TO 1200Z DAILY ", "040011Z TO 040434Z ", "01, ", "AND ",
                "32-05.00N 119-08.00W, ", "WITHIN 5 MILES OF ", "A. ", "513200N 0001300W - ",
                "FIR ", "(OAKX) ", "WITHIN 160 NM OF ", "NORTH OF ", "KICZ A0001/26 ", "THRU ",
                "CLOCKWISE ARC ", "IN THE TEHRAN FIR ", "1", " ", "\n" };
        for (String j : junk) {
            StringBuilder b = new StringBuilder();
            while (b.length() < 100_000)
                b.append(j);
            long t0 = System.nanoTime();
            String t = b.toString();
            SeaWarnings.parse(("HYDROPAC IN FORCE AS OF 301420Z DEC.\n\n291111Z DEC 26\n"
                    + "HYDROPAC 1/26\nSEA.\n1. HAZARDOUS OPERATIONS ROCKET " + t)
                    .getBytes(StandardCharsets.UTF_8), NOW);
            took(j, "NGA", t0);
            t0 = System.nanoTime();
            UkNotams.parse(new String(NoticeFixtures.part(Feed.UK, 0), StandardCharsets.UTF_8)
                    .replace("MILITARY EXERCISE.", t.replace("<", "")).getBytes(
                            StandardCharsets.UTF_8), NoticeFixtures.areas());
            took(j, "UK", t0);
            t0 = System.nanoTime();
            NoticeFixtures.areas().read(t.toUpperCase(java.util.Locale.US)
                    .replaceAll("\\s+", " "), "");
            took(j, "areas", t0);
            t0 = System.nanoTime();
            try {
                GpsTests.parse("2027 GPS TESTING SCHEDULE " + t);
            } catch (IOException expected) {
                // no tests
            }
            took(j, "GPS", t0);
        }
    }

    private static void took(String junk, String what, long t0) {
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(what + " \"" + junk + "\" took " + ms + " ms", ms < 4000);
    }

    @Test
    public void feedsAreFoundByName() {
        for (Feed f : Feed.values()) {
            assertEquals(f, Feed.of(f.name()));
            assertEquals(f, Notice.feedOf(f.name() + ":x"));
        }
        assertNull(Feed.of("NOPE"));
        assertNull(Notice.feedOf("NOPE:x"));
        assertNull(Notice.feedOf("A0062/26"));
        assertNull(Notice.feedOf(null));
    }
}
