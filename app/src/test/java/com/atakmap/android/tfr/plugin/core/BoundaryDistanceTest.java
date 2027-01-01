package com.atakmap.android.tfr.plugin.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** How far an area is, checked against points put close together along its edges. */
public class BoundaryDistanceTest {

    private static List<LatLon> ring(double... latLon) {
        List<LatLon> l = new ArrayList<>();
        for (int i = 0; i < latLon.length; i += 2)
            l.add(new LatLon(latLon[i], latLon[i + 1]));
        return l;
    }

    /** The slow way: every edge in 400 steps. */
    private static double slow(List<LatLon> ring, LatLon p) {
        if (Boundary.contains(ring, p))
            return 0;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < ring.size(); i++) {
            LatLon a = ring.get(i), b = ring.get((i + 1) % ring.size());
            for (int k = 0; k < 400; k++)
                best = Math.min(best, Geo.distance(p, new LatLon(
                        a.lat + (b.lat - a.lat) * k / 400, a.lon + (b.lon - a.lon) * k / 400)));
        }
        return best;
    }

    /** A country's straight border, 60 km off: its corners are 500 km away. */
    @Test
    public void aLongEdgeCountsBetweenItsCorners() {
        List<LatLon> box = ring(20, 0, 20, 10, 30, 10, 30, 0);
        LatLon south = new LatLon(19.46, 5);
        assertEquals(60_000, Boundary.distanceTo(box, south), 1000);
        assertEquals(60_000, Boundary.distanceTo(box, south, 100_000), 1000);
        assertTrue(Boundary.distanceTo(box, south, 30_000) > 30_000);
    }

    @Test
    public void anyAreaFromAnywhere() {
        Random r = new Random(20270101);
        for (int i = 0; i < 400; i++) {
            double lat = r.nextDouble() * 130 - 65, lon = r.nextDouble() * 300 - 150;
            double size = Math.pow(10, r.nextDouble() * 2.3 - 1); // 0.1 to 20 degrees
            int n = 3 + r.nextInt(8);
            List<LatLon> ring = new ArrayList<>();
            for (int k = 0; k < n; k++) {
                double a = 2 * Math.PI * k / n, d = size * (0.4 + 0.6 * r.nextDouble());
                ring.add(new LatLon(Math.max(-85, Math.min(85, lat + d * Math.sin(a))),
                        lon + d * Math.cos(a)));
            }
            LatLon p = new LatLon(Math.max(-88, Math.min(88,
                    lat + (r.nextDouble() - 0.5) * 6 * size)),
                    Math.max(-180, Math.min(180, lon + (r.nextDouble() - 0.5) * 6 * size)));
            double want = slow(ring, p), got = Boundary.distanceTo(ring, p);
            // close up: an edge's 400 steps are far apart, so a little under is right
            double slack = 0.03 * want + 0.03 * size * 111_000 / 4 + 200;
            assertTrue(ring + " from " + p + ": " + got + ", not " + want,
                    Math.abs(got - want) <= slack);

            double corner = Double.MAX_VALUE;
            for (LatLon q : ring)
                corner = Math.min(corner, Geo.distance(p, q));
            assertEquals("the nearest corner exactly", corner, Boundary.nearestVertex(ring, p), 0);

            // the quick look never says farther than it is
            double s = 90, w = 180, e = -180, north = -90;
            for (LatLon q : ring) {
                s = Math.min(s, q.lat);
                north = Math.max(north, q.lat);
                w = Math.min(w, q.lon);
                e = Math.max(e, q.lon);
            }
            double least = Boundary.atLeast(s, w, north, e, p);
            assertTrue(ring + " from " + p + ": at least " + least + ", but " + want,
                    least <= want * 1.001 + 1);
            double within = want * (0.5 + r.nextDouble());
            double limited = Boundary.distanceTo(ring, p, within);
            if (got <= within)
                assertEquals(got, limited, 0);
            else
                assertTrue(limited > within);
        }
    }

    /** Across the 180th meridian and near the poles. */
    @Test
    public void theQuickLookGoesRoundTheWorld() {
        LatLon east = new LatLon(50, 179.9), west = new LatLon(50, -179.9);
        double gap = Geo.distance(east, west);
        assertTrue(Boundary.atLeast(49, -180, 51, -179.9, east) <= gap);
        assertTrue(Boundary.atLeast(49, -180, 51, -179.9, east) > gap / 3);
        for (double lat : Arrays.asList(-89.0, -60.0, 0.0, 45.0, 89.0))
            for (double lon = -180; lon <= 180; lon += 15) {
                double d = Math.min(Geo.distance(new LatLon(lat, lon), new LatLon(88, 10)),
                        Geo.distance(new LatLon(lat, lon), new LatLon(88, 20)));
                assertTrue(lat + "," + lon, Boundary.atLeast(88, 10, 88, 20,
                        new LatLon(lat, lon)) <= d * 1.001 + 1);
            }
    }
}
