package com.atakmap.android.tfr.plugin.core.region;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.Boundary;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.notice.NoticeFixtures;
import com.atakmap.android.tfr.plugin.core.region.AreaReader.Fit;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Turning regions named in words into areas, with the bundled outlines and the FAA's notices. */
public class AreaReaderTest {

    private static boolean covers(List<List<LatLon>> areas, double lat, double lon) {
        for (List<LatLon> a : areas)
            if (Boundary.contains(a, new LatLon(lat, lon)))
                return true;
        return false;
    }

    /**
     * Every overseas notice of Dec 30: how its area was found, places it must
     * cover and places it must not ("in lat,lon", "out lat,lon"), by hand.
     */
    private static final String[] FAA = {
            "A0007/25 REGION in 34.53,69.17 out 41.30,69.24 out 33.69,73.05", // Kabul
            "A0003/22 REGION in 53.90,27.56 out 54.69,25.28 out 52.23,21.01", // Minsk
            "A0062/26 COORDINATES in 19.91,-75.21 out 23.13,-82.36", // Cuba, corners given
            "A0004/22 REGION in 50.45,30.52 in 46.48,30.72 out 52.23,21.01", // Ukraine
            "A0005/22 REGION in 55.75,37.62 in 47.23,39.70 out 59.93,30.34", // Moscow, Rostov
            "A0011/24 REGION in 35.69,51.39 out 33.31,44.36", // Tehran
            "A0013/24 REGION in 33.31,44.36 out 35.69,51.39", // Baghdad
            "A0003/24 REGION in 39.03,125.75 out 37.57,126.98", // Pyongyang
            "A0005/25 REGION in 32.88,13.19 out 36.81,10.18", // Tripoli
            "A0012/23 REGION in 33.51,36.29 out 33.89,35.50", // Damascus
            "A0052/26 COORDINATES in 12,-105 out 5,-100" };

    @Test
    public void everyOverseasNoticeHasAnArea() throws Exception {
        for (com.atakmap.android.tfr.plugin.core.notice.Notice n : NoticeFixtures.all())
            assertTrue(n.id + " " + n.place, n.hasOutline());
        for (String s : FAA) {
            String[] w = s.split(" ");
            Notice n = NoticeFixtures.notice(w[0]);
            assertEquals(s, w[1], n.fit.name());
            for (int i = 2; i < w.length; i += 2) {
                String[] p = w[i + 1].split(",");
                assertEquals(w[0] + " " + n.place + " " + w[i] + " " + w[i + 1],
                        w[i].equals("in"), covers(n.areas, Double.parseDouble(p[0]),
                                Double.parseDouble(p[1])));
            }
        }
    }

    private static AreaReader.Area read(String s) throws IOException {
        return NoticeFixtures.areas().read(s, "");
    }

    @Test
    public void readsLimitsInWords() throws Exception {
        // over the water of a gulf, not the land around it
        AreaReader.Area a = NoticeFixtures.areas().read("U.S. OPERATORS SHOULD EXERCISE CAUTION "
                + "IN THE OVERWATER AIRSPACE ABOVE THE PERSIAN GULF AND THE GULF OF OMAN.", "");
        assertTrue(a.fit.name(), a.fit != Fit.NONE);
        assertTrue(covers(a.outlines, 27, 51.5));
        assertTrue(covers(a.outlines, 25, 58));
        assertFalse("Riyadh", covers(a.outlines, 24.7, 46.7));
    }

    @Test
    public void nothingFoundIsNothingDrawn() throws Exception {
        for (String s : new String[] { "", "SEE THE TEXT", "THE XQZW FIR (XQZW)",
                "AIRSPACE OF ATLANTIS" }) {
            AreaReader.Area a = read(s);
            assertEquals(s, Fit.NONE, a.fit);
            assertTrue(s, a.outlines.isEmpty());
        }
        AreaReader none = new AreaReader(Regions.NONE);
        assertEquals(Fit.NONE, none.read("THE TEHRAN FIR (OIIX)", "").fit);
    }

    // ---- the outline file -------------------------------------------------

    private static byte[] file() throws IOException {
        try (InputStream in = NoticeFixtures.regions()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0;)
                out.write(b, 0, n);
            return out.toByteArray();
        }
    }

    @Test
    public void theOutlinesAreAllThere() throws Exception {
        Regions r = Regions.read(new ByteArrayInputStream(file()));
        int firs = 0, countries = 0, seas = 0;
        for (Regions.Region x : r.all()) {
            if (x.kind == Regions.Kind.FIR)
                firs++;
            else if (x.kind == Regions.Kind.COUNTRY)
                countries++;
            else if (x.kind == Regions.Kind.SEA)
                seas++;
        }
        assertTrue("" + firs, firs > 380);
        assertTrue("" + countries, countries > 230);
        assertTrue("" + seas, seas > 50);
        for (String f : new String[] { "MUFH", "OIIX", "UKBV", "ZKKP", "KZAK", "LTAA", "EGTT",
                "HSSS", "OYSC" })
            assertNotNull(f, r.fir(f));
        assertNotNull(r.land());
    }

    /** A damaged file is refused or read; it never fails another way or takes long. */
    @Test(timeout = 60_000)
    public void aDamagedFileNeverCrashes() throws Exception {
        byte[] good = file();
        Random r = new Random(7);
        for (int i = 0; i < 60; i++) {
            byte[] b = i % 3 == 0 ? Arrays.copyOf(good, r.nextInt(good.length)) : good.clone();
            for (int k = 0; k < 1 + r.nextInt(20) && b.length > 0; k++)
                b[r.nextInt(b.length)] = (byte) r.nextInt(256);
            try {
                Regions.read(new ByteArrayInputStream(b));
            } catch (IOException expected) {
                // refused
            }
        }
        for (byte[] b : new byte[][] { {}, "<html>".getBytes("UTF-8") })
            try {
                Regions.read(new ByteArrayInputStream(b));
                fail();
            } catch (IOException expected) {
                // refused
            }
    }

    @Test
    public void aMissingFileIsSaidAndFindsNothing() {
        Atlas a = new Atlas(new Regions.Opener() {
            @Override
            public InputStream open() throws IOException {
                throw new IOException("gone");
            }
        });
        assertEquals(Fit.NONE, a.reader().read("THE TEHRAN FIR (OIIX)", "").fit);
        assertTrue(a.failed());
    }
}
