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
            // the Pacific side only: not Managua, not the Caribbean
            "A0054/26 LIMITS in 10,-90 out 12.13,-86.25 out 15.5,-82",
            "A0050/26 LIMITS in 4,-79.5 out 4.71,-74.07 out 11.5,-75.5", // not Bogota
            "A0062/26 COORDINATES in 19.91,-75.21 out 23.13,-82.36", // Cuba, corners given
            "A0051/26 LIMITS in -2,-85 out -0.18,-78.47", // not Quito
            // Port-au-Prince and the 17 NM circle; not Cap-Haitien, Les Cayes, Santo Domingo
            "A0046/26 LIMITS in 18.54,-72.34 in 19.4,-72.5 out 19.76,-72.20 out 18.2,-73.75"
                    + " out 18.47,-69.9",
            "A0011/24 REGION in 35.69,51.39 out 33.31,44.36", // Tehran
            "A0013/24 REGION in 33.31,44.36 out 35.69,51.39", // Baghdad
            "A0003/24 REGION in 39.03,125.75 out 37.57,126.98", // Pyongyang
            "A0005/25 REGION in 32.88,13.19 out 36.81,10.18", // Tripoli
            "A0023/26 REGION in 12.64,-8.00 out 13.51,2.11", // Bamako
            // the Pacific and the Gulf of California; not Mexico City, not the Gulf of Mexico
            "A0053/26 LIMITS in 26.5,-110.8 in 16,-100 out 19.43,-99.13 out 22,-95",
            "A0047/26 REGION in 20,-112 out 19.43,-99.13", // Mazatlan Oceanic
            "A0052/26 COORDINATES in 12,-105 out 5,-100",
            "A0048/26 LIMITS in 6.5,-80 out 8.98,-79.52 out 10,-79.5", // not Panama City
            // five regions, over the two gulfs only: not Riyadh, not the Red Sea
            "A0016/20 LIMITS in 27,51 in 24.3,58.3 in 29,48.7 out 24.7,46.7 out 20,38",
            // Rostov and Belgorod are within 160 NM of Ukraine's regions, Moscow isn't
            "A0005/22 LIMITS in 47.23,39.70 in 50.60,36.59 out 55.75,37.62 out 50.45,30.52",
            "A0057/26 REGION in 21.5,39.2 out 25.2,55.3", // Jeddah
            "A0020/22 REGION in 2.05,45.32 out -1.29,36.82", // Mogadishu
            "A0012/23 REGION in 33.51,36.29 out 33.89,35.50", // Damascus
            // 200 NM around the Damascus region
            "A0009/18 LIMITS in 33.89,35.50 in 35.17,33.36 out 41,29 out 24.7,46.7",
            "A0004/22 REGION in 50.45,30.52 in 46.48,30.72 out 52.23,21.01", // Ukraine
            "A0022/24 PART in 15.35,44.21 out 9.03,38.74" }; // Sanaa

    @Test
    public void everyOverseasNoticeHasAnArea() throws Exception {
        assertEquals(NoticeFixtures.links().size(), FAA.length);
        for (String s : FAA) {
            String[] w = s.split(" ");
            Notice n = NoticeFixtures.notice(w[0]);
            assertEquals(s, w[1], n.fit.name());
            assertTrue(s + n.warnings, n.warnings.isEmpty());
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
