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

    private static Notice warning(String body) throws IOException {
        List<Notice> l = SeaWarnings.parse(("HYDROPAC WARNINGS IN FORCE AS OF 301420Z DEC 26.\n\n"
                + "291111Z DEC 26\nHYDROPAC 1/26.\nBAY OF BENGAL.\n" + body + "\n")
                        .getBytes(StandardCharsets.US_ASCII), NOW);
        sane(l);
        assertEquals(1, l.size());
        return l.get(0);
    }

    /** Found in the 1.2 audit: half of its times would have hidden the other half. */
    @Test
    public void daysAndATimeSpanTogetherAreInForceAllAlong() throws Exception {
        Notice n = warning("1. HAZARDOUS OPERATIONS 0130Z TO 1430Z DAILY\n"
                + "   01 THRU 05, 07 THRU 12, AND 131831Z TO 311829Z DEC\n"
                + "   IN AREA BOUND BY:\n   19-14.60N 084-53.70E, 19-07.39N 085-35.94E,\n"
                + "   18-52.00N 085-29.95E.\n2. CANCEL THIS MSG 311929Z DEC 26.");
        assertTrue(n.windows.isEmpty());
        assertEquals("0130\u20131430Z and other times: see the text", n.hours);
        assertEquals(Fixtures.utc("2026-12-01T01:30"), n.fromMs);
        assertEquals(Fixtures.utc("2026-12-31T19:29"), n.toMs);
        assertEquals(Schedule.State.ACTIVE, n.stateAt(Fixtures.utc("2026-12-03T03:00")));
        assertEquals("at some times: see the text", warning("1. HAZARDOUS OPERATIONS SUNRISE TO "
                + "SUNSET\n   DAILY UNTIL 14 JUN IN AREA BOUND BY\n   19-14N 084-53E, 19-07N "
                + "085-35E,\n   18-52N 085-29E.").hours);
    }

    /** Found in the 1.2 audit: off Guam. */
    @Test
    public void aDistanceFromEachOfAListIsDrawnAroundEach() throws Exception {
        String s = "1. HAZARDOUS OPERATIONS 0100Z TO 1300Z\n   DAILY 05 THRU 07 JAN 27 IN AREAS "
                + "WITHIN\n   THREE MILES OF:\n   A. 13-25.58N 145-09.86E.\n"
                + "   B. 13-42.00N 144-36.00E.\n   C. 14-00.00N 144-36.00E.\n"
                + "2. CANCEL THIS MSG 071400Z JAN 27.";
        Notice n = warning(s);
        assertEquals(3, n.areas.size());
        assertTrue(n.warnings.toString(), n.warnings.isEmpty());
        assertTrue(covers(n, 13 + 28 / 60.0, 145 + 9.86 / 60));
        assertTrue(covers(n, 13 + 44.5 / 60, 144.6));
        assertFalse(covers(n, 13 + 46 / 60.0, 144.6));
        assertTrue(covers(n, 14.02, 144.6));
        n = warning(s.replace("OF:\n   A. 13-25.58N 145-09.86E.\n   B. ",
                "OF POSITIONS\n   13-25.58N 145-09.86E AND "));
        assertEquals(2, n.areas.size());
        assertEquals("the last one has no distance", 1, n.warnings.size());
        // a distance from a line is not a distance from its ends
        n = warning(s.replace("OF:\n   A. ", "OF TRACKLINE JOINING\n   "));
        assertFalse(n.hasOutline());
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

    /** An emergency transponder zone is published as "other"; one switched off is no news. */
    @Test
    public void aNewMandatoryZoneIsShown() throws Exception {
        String s = "<Pib x=\"1\"><Notam a=\"b\"><NOF>EGGN</NOF><Series>B</Series><Number>9020</Number>"
                + "<Year>26</Year><Code23>AF</Code23><Code45>XX</Code45><StartValidity>2612300000"
                + "</StartValidity><EndValidity>2701122359</EndValidity><ItemE>EMERG TRANSPONDER "
                + "MANDATORY\nZONE INSTALLED WI AREA BOUNDED BY: 551100N 0040200W - 550600N 0040800W"
                + " - 550300N 0040000W - 551100N 0040200W.</ItemE></Notam></Pib>";
        List<Notice> l = UkNotams.parse(s.getBytes(StandardCharsets.UTF_8), NoticeFixtures.areas());
        assertEquals(1, l.size());
        assertEquals("Transponder or radio mandatory zone", l.get(0).place);
        assertTrue(covers(l.get(0), 55.11, -4.05));
        s = s.replace("INSTALLED", "DEACTIVATED");
        assertTrue(UkNotams.parse(s.getBytes(StandardCharsets.UTF_8), NoticeFixtures.areas())
                .isEmpty());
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

    /** Typed by hand: one row in another form must not take the others with it. */
    @Test
    public void aGpsTestInAnotherFormIsListedAnyway() throws Exception {
        String one = "GPS 27-04 Honolulu, HI 5 Jan 7 Jan 200 NM 60 NM 21-28-46N 158-01-47W ";
        String odd = "GPS 27-05 Reno, NV (dates to follow) 39-30-00N 119-46-00W ";
        String two = "GPS 27-08 Lampasas, TX 11 Jan 13 Jan 149 NM 50 NM 31-10-34N 97-43-34W ";
        List<Notice> l = GpsTests.parse("GPS TESTING " + one + odd + two + two);
        sane(l);
        assertEquals(4, l.size());
        assertTrue(l.get(0).hasOutline());
        Notice n = find(l, "GPS 27-05");
        assertFalse(n.hasOutline());
        assertEquals(1, n.warnings.size());
        assertTrue(n.text, n.text.contains("Reno, NV (dates to follow)"));
        assertEquals("not the next row's place", "Lampasas, TX", find(l, "GPS 27-08").place);
        assertEquals("GPS 27-08", find(l, "GPS 27-08 #2").ref);
        try {
            GpsTests.parse("GPS TESTING " + odd);
            fail();
        } catch (IOException expected) {
            // the old copy is kept
        }
    }

    /** As the service sends it: the outlines for 15Z from 13:30Z on. */
    @Test
    public void anAirmetIsInForceAsSoonAsTheServiceGivesIt() throws Exception {
        Notice n = weather(3).get(0);
        long at = n.toMs - 3 * 3600_000L;
        assertEquals(Schedule.State.ACTIVE, n.stateAt(at - 89 * 60_000L));
        assertEquals(Schedule.State.ACTIVE, n.stateAt(at + 179 * 60_000L));
        assertEquals(Schedule.State.EXPIRED, n.stateAt(at + 180 * 60_000L));
    }

    @Test
    public void aWarningWithoutAUsableAreaDoesNotClaimOne() throws Exception {
        List<Notice> l = WeatherWarnings.parse(0, ("{\"features\":[{\"properties\":{\"icaoId\":"
                + "\"SEGU\",\"seriesId\":\"8\",\"hazard\":\"TS\",\"rawSigmet\":\"X\"},\"geometry\":"
                + "{\"type\":\"Polygon\",\"coordinates\":[[[-80,-2],[-80,-2],[-80,-2]]]}}]}")
                        .getBytes(StandardCharsets.UTF_8));
        assertEquals("[It comes without an area that can be drawn: read the text.]",
                l.get(0).warnings.toString());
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
