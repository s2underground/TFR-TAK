package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;

import java.util.ArrayList;
import java.util.List;

/** Outlines from a notice's own corners and circles; and the circles of alert zones. */
public final class Outlines {

    private static final double STEP_M = 20_000;
    private static final double EPS = 1e-6;

    private Outlines() {
    }

    /**
     * An outline from its corners in order (a repeated first corner at the end
     * is fine), as one ring, or two when it crosses the date line. Empty if
     * the corners don't make an outline: too few, invalid, or edges that cross.
     */
    static List<List<LatLon>> ring(List<LatLon> corners) {
        List<LatLon> r = new ArrayList<>();
        for (LatLon p : corners) {
            if (p == null || !p.isValid())
                return NONE;
            if (r.isEmpty() || !r.get(r.size() - 1).equals(p))
                r.add(p);
        }
        while (r.size() > 1 && r.get(0).equals(r.get(r.size() - 1)))
            r.remove(r.size() - 1);
        return r.size() < 3 || crosses(unwrap(r)) ? NONE : split(edges(r));
    }

    /** The smallest outline around all these points, corners in any order; empty if there is none. */
    static List<List<LatLon>> around(List<LatLon> points) {
        for (LatLon p : points)
            if (p == null || !p.isValid())
                return NONE;
        List<double[]> p = new ArrayList<>(unwrap(points));
        java.util.Collections.sort(p, new java.util.Comparator<double[]>() {
            @Override
            public int compare(double[] a, double[] b) {
                return a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]);
            }
        });
        List<double[]> hull = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++) { // lower side, then upper
            int start = hull.size();
            for (double[] q : p) {
                while (hull.size() >= start + 2 && side(hull.get(hull.size() - 2),
                        hull.get(hull.size() - 1), q) <= 0)
                    hull.remove(hull.size() - 1);
                hull.add(q);
            }
            hull.remove(hull.size() - 1);
            java.util.Collections.reverse(p);
        }
        List<LatLon> r = new ArrayList<>();
        for (double[] q : hull)
            r.add(new LatLon(q[1], wrap(q[0])));
        return ring(r);
    }

    private static final List<List<LatLon>> NONE = java.util.Collections.emptyList();

    private static double wrap(double lon) {
        return lon > 180 ? lon - 360 : lon < -180 ? lon + 360 : lon;
    }

    /** {lon, lat} with longitudes running on across the date line. */
    private static List<double[]> unwrap(List<LatLon> r) {
        List<double[]> out = new ArrayList<>();
        double last = Double.NaN, shift = 0;
        for (LatLon p : r) {
            if (!Double.isNaN(last))
                shift += p.lon - last > 180 ? -360 : p.lon - last < -180 ? 360 : 0;
            last = p.lon;
            out.add(new double[] { p.lon + shift, p.lat });
        }
        return out;
    }

    /** Cuts a ring at the date line if it crosses it. */
    private static List<List<LatLon>> split(List<LatLon> ring) {
        List<double[]> r = unwrap(ring);
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (double[] p : r) {
            lo = Math.min(lo, p[0]);
            hi = Math.max(hi, p[0]);
        }
        List<List<LatLon>> out = new ArrayList<>();
        if (hi - lo >= 360)
            return out; // around the pole: can't be drawn as an outline
        if (lo >= -180 - EPS && hi <= 180 + EPS || lo >= 180 - EPS || hi <= -180 + EPS) {
            // On one side, though a point on the date line may have either sign.
            double turn = lo >= 180 - EPS ? -360 : hi <= -180 + EPS ? 360 : 0;
            List<LatLon> one = new ArrayList<>(r.size());
            for (double[] p : r)
                one.add(new LatLon(p[1], Math.max(-180, Math.min(180, p[0] + turn))));
            out.add(one);
            return out;
        }
        double line = hi > 180 ? 180 : -180;
        for (int s = -1; s <= 1; s += 2) {
            List<LatLon> part = new ArrayList<>();
            for (int i = 0; i < r.size(); i++) {
                double[] a = r.get(i), b = r.get((i + 1) % r.size());
                double da = (a[0] - line) * s, db = (b[0] - line) * s;
                if (da >= 0)
                    part.add(back(a[0], a[1], line, s));
                if (da > 0 && db < 0 || da < 0 && db > 0)
                    part.add(back(line, a[1] + (b[1] - a[1]) * da / (da - db), line, s));
            }
            if (part.size() >= 3)
                out.add(part);
        }
        return out;
    }

    /** Back to a normal longitude, a point on the line itself on the side it was cut for. */
    private static LatLon back(double lon, double lat, double line, int side) {
        double x = line > 0 ? side > 0 ? lon - 360 : lon : side < 0 ? lon + 360 : lon;
        return new LatLon(lat, Math.max(-180, Math.min(180, x)));
    }

    /** Whether two edges of the outline cross (then the corners are out of order or misread). */
    private static boolean crosses(List<double[]> r) {
        int n = r.size();
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++) {
                if (j == i + 1 || i == 0 && j == n - 1)
                    continue;
                double[] a = r.get(i), b = r.get((i + 1) % n), c = r.get(j), d = r.get((j + 1) % n);
                if (side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0)
                    return true;
            }
        return false;
    }

    private static double side(double[] a, double[] b, double[] p) {
        return Math.signum((b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0]));
    }

    /**
     * The outline with long edges split so they draw true on any map: along
     * the parallel between two corners at the same latitude (as airspace
     * limits run), else the shortest line.
     */
    private static List<LatLon> edges(List<LatLon> ring) {
        List<LatLon> out = new ArrayList<>();
        for (int i = 0; i < ring.size(); i++) {
            LatLon a = ring.get(i), b = ring.get((i + 1) % ring.size());
            out.add(a);
            double d = Geo.distance(a, b);
            int n = (int) Math.min(2000, Math.ceil(d / STEP_M));
            boolean parallel = Math.abs(a.lat - b.lat) < 1e-9;
            double az = Geo.azimuth(a, b);
            for (int k = 1; k < n; k++)
                out.add(parallel ? new LatLon(a.lat, wrap(a.lon + wrap(b.lon - a.lon) * k / n))
                        : Geo.destination(a, az, d * k / n));
        }
        return out;
    }

    /** A circle, in two parts across the date line; empty if it can't be drawn. */
    public static List<List<LatLon>> circle(LatLon c, double nm) {
        if (c == null || !c.isValid() || !(nm > 0) || nm > 2000)
            return NONE;
        List<LatLon> out = new ArrayList<>();
        int n = nm < 3 ? 36 : 72;
        for (int i = 0; i < n; i++)
            out.add(Geo.destination(c, i * 360.0 / n, nm * Geo.METERS_PER_NM));
        return split(out);
    }

    /** DDMM[SS[.s]] or DDDMM[SS[.s]] in degrees; NaN if minutes or seconds are 60 or more. */
    static double angle(String s, int degDigits) {
        int dot = s.indexOf('.');
        int whole = dot < 0 ? s.length() : dot;
        if (whole != degDigits + 2 && whole != degDigits + 4)
            return Double.NaN;
        int d = Integer.parseInt(s.substring(0, degDigits));
        double v;
        if (whole == degDigits + 2) {
            v = Double.parseDouble(s.substring(degDigits));
            return v >= 60 ? Double.NaN : d + v / 60;
        }
        int min = Integer.parseInt(s.substring(degDigits, degDigits + 2));
        v = Double.parseDouble(s.substring(degDigits + 2));
        return min > 59 || v >= 60 ? Double.NaN : d + min / 60.0 + v / 3600.0;
    }

    /** A point from its two angles and sides; null if out of range. */
    static LatLon point(double lat, String ns, double lon, String ew) {
        if (Double.isNaN(lat) || Double.isNaN(lon) || lat > 90 || lon > 180)
            return null;
        return new LatLon(ns.equals("S") ? -lat : lat, ew.equals("W") ? -lon : lon);
    }
}
