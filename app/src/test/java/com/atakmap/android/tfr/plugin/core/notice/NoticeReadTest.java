package com.atakmap.android.tfr.plugin.core.notice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.Boundary;
import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.region.AreaReader;
import com.atakmap.android.tfr.plugin.core.Schedule;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Reading the FAA's page, its PDFs and the notices in them, on the real files. */
public class NoticeReadTest {

    // ---- the page ----

    @Test
    public void findsEveryNoticeOnTheRealPage() throws Exception {
        List<NoticeList.Link> l = NoticeFixtures.links();
        assertEquals(24, l.size());
        NoticeList.Link cuba = NoticeFixtures.link("A0062/26");
        assertEquals("Cuba", cuba.country);
        assertEquals("/air_traffic/publications/us_restrictions/KICZ_NOTAM_A0062_26_CUBA.pdf",
                cuba.path);
        assertEquals("Korea, North", NoticeFixtures.link("A0003/24").country);
        // a relative link and one with spaces
        assertEquals("/air_traffic/publications/media/KICZ_Advisory_NOTAM_A0009-18-Syria.pdf",
                NoticeFixtures.link("A0009/18").path);
        assertTrue(NoticeFixtures.link("A0022/24").path.endsWith(
                "/KICZ NOTAM A0022_24 - Sanaa Pointer.pdf"));
        for (NoticeList.Link x : l) {
            assertTrue(x.id, x.path != null);
            assertFalse(x.id, x.country.isEmpty());
        }
    }

    private static List<NoticeList.Link> page(String html) throws IOException {
        return NoticeList.parse(html.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void refusesPathsOutsideTheFaasPublications() throws Exception {
        for (String href : new String[] { "https://example.com/air_traffic/publications/a.pdf",
                "//example.com/a.pdf", "/media/82386", "/air_traffic/publications/../x.pdf",
                "/air_traffic/publications/%2e%2e/x.pdf", "/air_traffic/publications/a.pdf?x=1",
                "http://www.faa.gov/air_traffic/publications/a.pdf", "javascript:alert(1)" })
            assertNull(href, page("<h2>Cuba</h2><a href=\"" + href
                    + "\">KICZ NOTAM A0062/26</a>").get(0).path);
        assertEquals("/air_traffic/publications/x/a b.pdf", page("<a href=\""
                + "https://www.faa.gov/air_traffic/publications/x/a%20b.pdf\">KICZ A0001/26</a>")
                .get(0).path);
    }

    @Test
    public void aPageWithoutNoticesIsAnError() {
        for (String s : new String[] { "", "<html>Access Denied</html>",
                "<h2>Cuba</h2><a href=\"/x.pdf\">Rule</a>" })
            try {
                page(s);
                fail(s);
            } catch (IOException expected) {
                // the old list is kept
            }
    }

    // ---- the Cuba notice ----

    @Test
    public void readsTheCubaNotice() throws Exception {
        Notice n = NoticeFixtures.notice(NoticeFixtures.CUBA);
        assertEquals(Notice.Kind.PROHIBITION, n.kind);
        assertEquals(Fixtures.utc("2026-12-29T18:43"), n.fromMs);
        assertEquals(Fixtures.utc("2026-12-30T19:00"), n.toMs);
        assertEquals("SFC\u2013UNL", n.vertical);
        assertTrue(Double.isNaN(n.ceilingFt));
        assertTrue(n.warnings.toString(), n.warnings.isEmpty());
        assertEquals(1, n.areas.size());
        List<LatLon> a = n.areas.get(0);
        // 191338N0764941W, 215806N0751026W, 200000N0732000W, 183448N0750000W
        double[][] corners = { { 19 + 13 / 60.0 + 38 / 3600.0, -(76 + 49 / 60.0 + 41 / 3600.0) },
                { 21 + 58 / 60.0 + 6 / 3600.0, -(75 + 10 / 60.0 + 26 / 3600.0) },
                { 20, -(73 + 20 / 60.0) }, { 18 + 34 / 60.0 + 48 / 3600.0, -75 } };
        int found = 0;
        for (double[] c : corners)
            for (LatLon p : a)
                if (Math.abs(p.lat - c[0]) < 1e-9 && Math.abs(p.lon - c[1]) < 1e-9)
                    found++;
        assertEquals(4, found);
        assertTrue("Guantanamo Bay", Boundary.contains(a, new LatLon(19.906, -75.207)));
        assertFalse("Havana", Boundary.contains(a, new LatLon(23.0, -82.4)));
        assertFalse("Port-au-Prince", Boundary.contains(a, new LatLon(18.58, -72.29)));
        assertTrue(n.text.startsWith("KICZ A0062/26 NOTAM"));
        assertTrue(n.text.contains("\nA. APPLICABILITY. THIS NOTAM APPLIES TO"));
        assertFalse(n.text.contains("Page 1 of 1"));

        assertEquals(Schedule.State.PENDING, n.stateAt(n.fromMs - 1));
        assertEquals(Schedule.State.ACTIVE, n.stateAt(n.fromMs));
        assertEquals(Schedule.State.ACTIVE, n.stateAt(n.toMs - 1));
        assertEquals(Schedule.State.EXPIRED, n.stateAt(n.toMs));
    }

    // ---- all of them ----

    /** Each notice: id, kind, from, to, altitudes, outlines (checked by hand against the PDFs). */
    private static final String[] ALL = {
            "A0007/25 PROHIBITION 2025-07-01T13:46 2028-07-25T23:59 SFC\u2013FL319 1",
            "A0003/22 PROHIBITION 2022-02-24T19:30 PERM SFC\u2013UNL 1",
            "A0054/26 ADVISORY 2026-09-14T18:23 2027-03-13T05:00 SFC\u2013UNL 1",
            "A0050/26 ADVISORY 2026-09-10T14:23 2027-03-13T05:00 SFC\u2013UNL 1",
            "A0062/26 PROHIBITION 2026-12-29T18:43 2026-12-30T19:00 SFC\u2013UNL 1",
            "A0051/26 ADVISORY 2026-09-10T14:36 2027-03-13T05:00 SFC\u2013UNL 2",
            "A0046/26 PROHIBITION 2026-09-01T12:30 2027-03-02T05:00 SFC\u20139,999 ft MSL 1",
            "A0011/24 PROHIBITION 2024-10-04T15:30 2027-10-31T23:59 SFC\u2013UNL 1",
            "A0013/24 PROHIBITION 2024-10-16T13:40 2027-10-26T23:59 SFC\u2013FL320 1",
            "A0003/24 PROHIBITION 2024-03-13T13:35 2028-09-18T23:59 SFC\u2013UNL 1",
            "A0005/25 PROHIBITION 2025-03-20T16:00 2028-03-20T23:59 SFC\u2013UNL 1",
            "A0023/26 ADVISORY 2026-02-20T20:01 2027-02-21T23:59 SFC\u2013UNL 1",
            "A0053/26 ADVISORY 2026-09-10T14:54 2027-03-13T05:00 SFC\u2013UNL 1",
            "A0047/26 ADVISORY 2026-09-10T13:33 2027-03-13T05:00 SFC\u2013UNL 1",
            "A0052/26 ADVISORY 2026-09-10T14:48 2027-03-13T05:00 SFC\u2013UNL 1",
            "A0048/26 ADVISORY 2026-09-10T13:46 2027-03-13T05:00 SFC\u2013UNL 1",
            "A0016/20 ADVISORY 2020-02-17T19:54 PERM SFC\u2013UNL 3",
            "A0005/22 PROHIBITION 2022-02-24T19:30 PERM SFC\u2013UNL 1",
            "A0057/26 ADVISORY 2026-12-09T12:49 2027-03-10T05:00 SFC\u2013UNL 1",
            "A0020/22 PROHIBITION 2022-12-29T11:27 2027-01-07T23:59 SFC\u2013FL259 1",
            "A0012/23 PROHIBITION 2023-12-27T14:30 2028-12-30T23:59 SFC\u2013UNL 1",
            "A0009/18 ADVISORY 2018-04-14T00:16 PERM SFC\u2013UNL 1",
            "A0004/22 PROHIBITION 2022-02-24T19:30 PERM SFC\u2013UNL 5",
            // its end is given in Eastern time: 07 JAN 23:59 ET
            "A0022/24 PROHIBITION 2024-12-30T14:30 2028-01-08T04:59 SFC\u2013UNL 1" };

    @Test
    public void readsEveryNoticeOnThePage() throws Exception {
        List<String> got = new ArrayList<>(), want = new ArrayList<>();
        for (NoticeList.Link l : NoticeFixtures.links()) {
            Notice n = NoticeFixtures.notice(l.id);
            assertFalse(l.id, n.text.indexOf('\uFFFD') >= 0);
            got.add(n.id + "|" + n.kind + "|" + n.fromMs + "|" + n.toMs + "|" + n.vertical + "|"
                    + n.areas.size());
            assertTrue(l.id + n.warnings, n.warnings.isEmpty());
        }
        for (String s : ALL) {
            String[] w = s.split(" ", 5);
            int sp = w[4].lastIndexOf(' ');
            want.add(w[0] + "|" + w[1] + "|" + Fixtures.utc(w[2]) + "|"
                    + (w[3].equals("PERM") ? Schedule.FOREVER : Fixtures.utc(w[3])) + "|"
                    + w[4].substring(0, sp) + "|" + w[4].substring(sp + 1));
        }
        assertEquals(String.join("\n", want), String.join("\n", got));
    }

    /** The no-FIR area of the Pacific: a closing corner, a line break inside a coordinate. */
    @Test
    public void readsThePacificOutline() throws Exception {
        List<LatLon> a = NoticeFixtures.notice("A0052/26").areas.get(0);
        assertTrue(Boundary.contains(a, new LatLon(12, -105)));
        assertFalse(Boundary.contains(a, new LatLon(5, -100)));
        assertFalse(Boundary.contains(a, new LatLon(16, -105)));
        // the 14-58-57N side runs along the parallel, not over a great circle
        double north = -90;
        for (LatLon p : a)
            north = Math.max(north, p.lat);
        assertEquals(14 + 58 / 60.0 + 57 / 3600.0, north, 1e-9);
    }

    // ---- wording the FAA may use ----

    private static Notice text(String body) throws IOException {
        return NoticeParser.parse(new NoticeList.Link("A0099/26", "Cuba", "t", null, ""),
                "KICZ A0099/26 SECURITY PROHIBITION\n" + body, NoticeFixtures.areas());
    }

    private static final String SQUARE = "2000N07500W TO 2000N07400W TO 2100N07400W TO 2100N07500W";
    private static final String WHEN = "\nSFC - UNL: 29 DEC 1843 UTC 2026 UNTIL 30 DEC 1900 UTC 2026.";

    @Test
    public void drawsOnlyACompleteOutline() throws Exception {
        assertEquals(1, text("WITHIN " + SQUARE + " TO POINT OF ORIGIN" + WHEN).areas.size());
        assertEquals(1, text("WITHIN " + SQUARE + " THENCE TO THE POINT OF BEGINNING" + WHEN)
                .areas.size());
        assertEquals(1, text("AREA: " + SQUARE.replace(" TO ", ", ") + ", 2000N07500W" + WHEN)
                .areas.size());
        assertEquals(2, text("A) " + SQUARE + " TO POINT OF ORIGIN AND B) " + SQUARE
                + " TO POINT OF ORIGIN" + WHEN).areas.size());
        String[] none = { "WITHIN " + SQUARE + WHEN, // never closed
                "EXCEPT WITHIN " + SQUARE + " TO POINT OF ORIGIN" + WHEN, // the area left out
                "WITHIN " + SQUARE.replace("2000N07400W", "2060N07400W")
                        + " TO POINT OF ORIGIN" + WHEN, // 60 minutes
                "WITHIN 2000N07500W TO 2100N07400W TO 2100N07500W TO 2000N07400W"
                        + " TO POINT OF ORIGIN" + WHEN, // crosses itself
                "WITHIN 2000N07500W TO 2000N07400W TO POINT OF ORIGIN" + WHEN }; // a line
        for (String s : none) {
            Notice n = text(s);
            // not half an area, but all of Cuba, and that is said
            assertEquals(s, AreaReader.Fit.PART, n.fit);
            assertEquals(s, "Cuba", n.region);
            assertEquals(s, 1, n.warnings.size());
        }
        Notice n = text("THE HAVANA FIR" + WHEN);
        assertEquals(AreaReader.Fit.REGION, n.fit);
        assertTrue(n.warnings.isEmpty());
        n = text("WITHIN 17NM OF 191000N0723100W" + WHEN);
        assertEquals(AreaReader.Fit.LIMITS, n.fit);
        assertEquals(34 / 60.0, n.north - n.south, 0.03);
        assertTrue(n.warnings.isEmpty());
        // across 180 degrees: one outline on each side
        n = text("WITHIN 1000N17500E TO 1000N17500W TO 2000N17500W TO POINT OF ORIGIN" + WHEN);
        assertEquals(AreaReader.Fit.COORDINATES, n.fit);
        assertEquals(2, n.areas.size());
    }

    @Test
    public void unreadableTimesCountAsInForce() throws Exception {
        for (String s : new String[] { "", "\nSFC - UNL: EFFECTIVE IMMEDIATELY",
                "\nSFC - UNL: 31 NOV 1843 UTC 2026 UNTIL 30 JAN 1900 UTC 2027",
                "\nSFC - UNL: 30 DEC 1900 UTC 2026 UNTIL 29 DEC 1843 UTC 2026",
                // 20:27 in 2026, or 20:26 in 2027?
                "\nSFC - UNL: 29 DEC 2026 2027 UNTIL 30 DEC 2026 2028" }) {
            Notice n = text("ALL ALTITUDES" + s);
            assertEquals(s, Schedule.State.ACTIVE, n.stateAt(Fixtures.utc("2026-12-30T00:00")));
            assertEquals(s, 1, n.warnings.size());
        }
        // but an end that can be read counts, whatever the start says
        assertEquals(Schedule.State.EXPIRED, text("ALL ALTITUDES\nSFC - UNL: 31 JUN 1843 UTC"
                + " 2026 UNTIL 30 JUL 1900 UTC 2026").stateAt(Fixtures.utc("2026-12-30T00:00")));
    }

    @Test
    public void refusesAnotherNoticesFile() throws Exception {
        String t = PdfText.extract(NoticeFixtures.pdf("x/KICZ_NOTAM_A0062_26_CUBA.pdf"));
        for (String s : new String[] { t, "", "KICZ" })
            try {
                NoticeParser.parse(new NoticeList.Link("A0061/26", "Cuba", "t", null, ""), s,
                        NoticeFixtures.areas());
                fail();
            } catch (IOException expected) {
                // shown as not readable
            }
    }

    /** Long junk is read (or refused) at once: no pattern goes quadratic. */
    @Test(timeout = 30_000)
    public void hostileInputIsNotSlow() throws Exception {
        String[] junk = { ", ", "SFC - ", "TO ", "2000N07500W TO ", "2000N07500W,", "29 DEC ",
                "1", "SFC - UNL: 29 DEC 1843 UTC ", "KICZ A", "<a href=\"", "<h2>", "<", "&#1", "<a>", "</a>", "<a href=\"KICZ\">",
                "KICZ A0062/26 ", "KICZ",
                "<a href=\"KICZ ", " " };
        for (String j : junk) {
            long t0 = System.nanoTime();
            StringBuilder b = new StringBuilder("WITHIN 2000N07500W");
            while (b.length() < 200_000)
                b.append(j);
            text(b.toString());
            try {
                NoticeList.parse(b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (IOException expected) {
                // no notices
            }
            long ms = (System.nanoTime() - t0) / 1_000_000;
            assertTrue("\"" + j + "\" took " + ms + " ms", ms < 5000);
        }
    }

    // ---- damaged PDFs ----

    /** Any damage gives text or an IOException, never another failure or a hang. */
    @Test(timeout = 120_000)
    public void damagedPdfsNeverCrash() throws Exception {
        Random r = new Random(62);
        for (String f : Arrays.asList("KICZ_NOTAM_A0062_26_CUBA.pdf",
                "KICZ_Pointer_NOTAM_A0020-22_Somalia_SFAR_107.pdf",
                "KICZ_A0016-20_Advisory_NOTAM-Persian_Gulf_and_Gulf_of_Oman.pdf")) {
            byte[] good = NoticeFixtures.pdf("x/" + f);
            for (int i = 0; i < 400; i++) {
                byte[] b = i % 4 == 0 ? Arrays.copyOf(good, r.nextInt(good.length))
                        : good.clone();
                for (int k = r.nextInt(30); k >= 0 && b.length > 5; k--)
                    b[4 + r.nextInt(b.length - 4)] = (byte) r.nextInt(256);
                try {
                    PdfText.extract(b);
                } catch (IOException expected) {
                    // unreadable
                }
            }
        }
    }

    @Test
    public void refusesWhatIsNotAPlainPdf() throws Exception {
        StringBuilder deep = new StringBuilder("%PDF-1.4\n1 0 obj ");
        for (int i = 0; i < 100_000; i++)
            deep.append('[');
        for (byte[] b : new byte[][] { null, {}, "<html>".getBytes("UTF-8"),
                "%PDF-1.4\n%%EOF".getBytes("UTF-8"), new byte[PdfText.MAX_BYTES + 1],
                deep.toString().getBytes("UTF-8"),
                ("%PDF-1.4\n1 0 obj <</Type/Catalog/Pages 2 0 R>> endobj\n"
                        + "trailer <</Root 1 0 R/Encrypt 3 0 R>>").getBytes("UTF-8"),
                // a page tree that contains itself
                ("%PDF-1.4\n1 0 obj <</Pages 2 0 R>> endobj\n2 0 obj <</Kids[2 0 R]>> endobj\n"
                        + "trailer <</Root 1 0 R>>").getBytes("UTF-8") })
            try {
                PdfText.extract(b);
                fail();
            } catch (IOException expected) {
                // refused
            }
    }
}
