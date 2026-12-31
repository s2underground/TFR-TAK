package com.atakmap.android.tfr.plugin.core.region;

import com.atakmap.android.tfr.plugin.core.LatLon;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Small helpers for outlines: fewer points, and long edges split. */
final class Lines {

    private Lines() {
    }

    /** Douglas-Peucker on a closed ring {x, y, x, y, ...}; no point moves more than tol. */
    static List<double[]> simplify(double[] r, double tol) {
        int n = r.length / 2;
        List<double[]> out = new ArrayList<>();
        if (n < 4) {
            for (int i = 0; i < n; i++)
                out.add(new double[] { r[2 * i], r[2 * i + 1] });
            return out;
        }
        // Split the ring at its first point and the one farthest from it.
        int far = 0;
        double best = -1;
        for (int i = 1; i < n; i++) {
            double d = Math.hypot(r[2 * i] - r[0], r[2 * i + 1] - r[1]);
            if (d > best) {
                best = d;
                far = i;
            }
        }
        BitSet keep = new BitSet(n + 1);
        keep.set(0);
        keep.set(far);
        int[] stack = new int[128];
        int sp = 0;
        stack[sp++] = 0;
        stack[sp++] = far;
        stack[sp++] = far;
        stack[sp++] = n;
        while (sp > 0) {
            int b = stack[--sp], a = stack[--sp];
            int m = -1;
            double worst = tol;
            for (int i = a + 1; i < b; i++) {
                double d = toSegment(r, i, a, b % n);
                if (d > worst) {
                    worst = d;
                    m = i;
                }
            }
            if (m < 0)
                continue;
            keep.set(m);
            if (sp + 4 > stack.length)
                stack = java.util.Arrays.copyOf(stack, 2 * stack.length);
            stack[sp++] = a;
            stack[sp++] = m;
            stack[sp++] = m;
            stack[sp++] = b;
        }
        for (int i = keep.nextSetBit(0); i >= 0 && i < n; i = keep.nextSetBit(i + 1))
            out.add(new double[] { r[2 * i], r[2 * i + 1] });
        return out;
    }

    private static double toSegment(double[] r, int p, int a, int b) {
        double ax = r[2 * a], ay = r[2 * a + 1];
        double dx = r[2 * b] - ax, dy = r[2 * b + 1] - ay;
        double px = r[2 * p] - ax, py = r[2 * p + 1] - ay;
        double len = dx * dx + dy * dy;
        double t = len == 0 ? 0 : Math.max(0, Math.min(1, (px * dx + py * dy) / len));
        return Math.hypot(px - t * dx, py - t * dy);
    }

    /** Longest edge of a drawn outline, in degrees. */
    static final double STEP_DEG = 0.5;

    /**
     * The ring with long edges split evenly in latitude and longitude, as
     * region limits run, so it draws the same on a flat map and a globe.
     */
    static List<LatLon> split(List<LatLon> ring) {
        List<LatLon> out = new ArrayList<>();
        for (int i = 0; i < ring.size(); i++) {
            LatLon a = ring.get(i), b = ring.get((i + 1) % ring.size());
            out.add(a);
            int n = (int) Math.ceil(Math.max(Math.abs(a.lat - b.lat), Math.abs(a.lon - b.lon))
                    / STEP_DEG);
            for (int k = 1; k < n; k++)
                out.add(new LatLon(a.lat + (b.lat - a.lat) * k / n,
                        a.lon + (b.lon - a.lon) * k / n));
        }
        return out;
    }
}
