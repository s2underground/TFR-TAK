package com.atakmap.android.tfr.plugin.core.region;

import com.atakmap.android.tfr.plugin.core.LatLon;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.List;

/**
 * An area as a grid of squares, for putting together what a notice says in
 * words: "the overwater areas above the Pacific Ocean in the Panama FIR",
 * "within 160 NM of the boundary". Regions are filled in, combined, and the
 * result traced back into outlines ({@link #outlines}), good to about one
 * square (one to a few miles, depending on the size of the region).
 */
final class Mask {

    private static final double NM_PER_DEG = 60.0;
    /** Longest side of the grid, and its finest square (degrees). */
    static final int MAX_CELLS = 1100;
    static final double MIN_CELL = 0.02;

    final double west, south, cell;
    final int w, h;
    private final BitSet[] rows;

    /** An empty grid over this box, widened by one square on each side. */
    Mask(double south, double west, double north, double east) {
        double c = Math.max(MIN_CELL, Math.max(north - south, east - west) / MAX_CELLS);
        this.cell = c;
        this.west = west - c;
        this.south = south - c;
        this.w = (int) Math.ceil((east - west) / c) + 2;
        this.h = (int) Math.ceil((north - south) / c) + 2;
        rows = new BitSet[h];
        for (int y = 0; y < h; y++)
            rows[y] = new BitSet(w);
    }

    /** An empty grid of the same shape. */
    private Mask(Mask m) {
        west = m.west;
        south = m.south;
        cell = m.cell;
        w = m.w;
        h = m.h;
        rows = new BitSet[h];
        for (int y = 0; y < h; y++)
            rows[y] = new BitSet(w);
    }

    Mask blank() {
        return new Mask(this);
    }

    Mask copy() {
        return new Mask(this).or(this);
    }

    /** Fills the whole grid. */
    Mask fill() {
        for (BitSet r : rows)
            r.set(0, w);
        return this;
    }

    /** Keeps what is also in a mask with another grid. */
    Mask keep(Mask o) {
        for (int y = 0; y < h; y++)
            for (int x = rows[y].nextSetBit(0); x >= 0; x = rows[y].nextSetBit(x + 1))
                if (!o.contains(lat(y), lon(x)))
                    rows[y].clear(x);
        return this;
    }

    private double lat(int y) {
        return south + (y + 0.5) * cell;
    }

    private double lon(int x) {
        return west + (x + 0.5) * cell;
    }

    boolean isEmpty() {
        for (BitSet r : rows)
            if (!r.isEmpty())
                return false;
        return true;
    }

    boolean get(int x, int y) {
        return x >= 0 && y >= 0 && x < w && y < h && rows[y].get(x);
    }

    boolean contains(double lat, double lon) {
        return get((int) Math.floor((lon - west) / cell), (int) Math.floor((lat - south) / cell));
    }

    /** Adds a region: the squares whose centre is in it (rings by even-odd). */
    Mask add(Regions.Region r) {
        return add(Arrays.asList(r.rings));
    }

    Mask add(Collection<float[]> rings) {
        // Where the rings cross each row's centre line.
        double[][] cross = new double[h][];
        int[] n = new int[h];
        for (float[] r : rings) {
            int len = r.length;
            for (int i = 0; i < len; i += 2) {
                int j = (i + 2) % len;
                double y1 = r[i + 1], y2 = r[j + 1];
                if (y1 == y2)
                    continue;
                double x1 = r[i], x2 = r[j];
                double lo = Math.min(y1, y2), hi = Math.max(y1, y2);
                int from = Math.max(0, (int) Math.ceil((lo - south) / cell - 0.5));
                int to = Math.min(h - 1, (int) Math.ceil((hi - south) / cell - 0.5) - 1);
                for (int y = from; y <= to; y++) {
                    double x = x1 + (lat(y) - y1) / (y2 - y1) * (x2 - x1);
                    if (cross[y] == null)
                        cross[y] = new double[8];
                    else if (n[y] == cross[y].length)
                        cross[y] = Arrays.copyOf(cross[y], 2 * n[y]);
                    cross[y][n[y]++] = x;
                }
            }
        }
        for (int y = 0; y < h; y++) {
            if (n[y] < 2)
                continue;
            Arrays.sort(cross[y], 0, n[y]);
            for (int i = 0; i + 1 < n[y]; i += 2)
                span(rows[y], cross[y][i], cross[y][i + 1]);
        }
        return this;
    }

    /** Sets the squares of a row whose centres lie in these longitudes. */
    private void span(BitSet row, double from, double to) {
        int a = Math.max(0, (int) Math.ceil((from - west) / cell - 0.5));
        int b = Math.min(w, (int) Math.floor((to - west) / cell - 0.5) + 1);
        if (b > a)
            row.set(a, b);
    }

    Mask and(Mask o) {
        for (int y = 0; y < h; y++)
            rows[y].and(o.rows[y]);
        return this;
    }

    Mask or(Mask o) {
        for (int y = 0; y < h; y++)
            rows[y].or(o.rows[y]);
        return this;
    }

    Mask minus(Mask o) {
        for (int y = 0; y < h; y++)
            rows[y].andNot(o.rows[y]);
        return this;
    }

    /** Keeps what is inside these limits (NaN = no limit). */
    Mask clip(double south, double west, double north, double east) {
        for (int y = 0; y < h; y++) {
            if (lat(y) < south || lat(y) > north) {
                rows[y].clear();
                continue;
            }
            for (int x = rows[y].nextSetBit(0); x >= 0; x = rows[y].nextSetBit(x + 1))
                if (lon(x) < west || lon(x) > east)
                    rows[y].clear(x);
        }
        return this;
    }

    /** Everything within this distance of the area, the area included. */
    Mask within(double nm) {
        Mask out = blank();
        int reach = (int) Math.ceil(nm / NM_PER_DEG / cell);
        for (int from = 0; from < h; from++) {
            if (rows[from].isEmpty())
                continue;
            for (int y = Math.max(0, from - reach); y <= Math.min(h - 1, from + reach); y++) {
                double dy = (y - from) * cell * NM_PER_DEG;
                if (Math.abs(dy) > nm)
                    continue;
                double k = Math.max(0.02, Math.cos(Math.toRadians((lat(y) + lat(from)) / 2)));
                int side = (int) (Math.sqrt(nm * nm - dy * dy) / (NM_PER_DEG * k * cell));
                for (int a = rows[from].nextSetBit(0); a >= 0;) {
                    int b = rows[from].nextClearBit(a);
                    out.rows[y].set(Math.max(0, a - side), Math.min(w, b + side));
                    a = rows[from].nextSetBit(b);
                }
            }
        }
        return out;
    }

    /** A disc around a point. */
    Mask add(LatLon p, double nm) {
        for (int y = 0; y < h; y++) {
            double dy = (lat(y) - p.lat) * NM_PER_DEG;
            if (Math.abs(dy) > nm)
                continue;
            double k = Math.max(0.02, Math.cos(Math.toRadians((lat(y) + p.lat) / 2)));
            double side = Math.sqrt(nm * nm - dy * dy) / (NM_PER_DEG * k);
            span(rows[y], p.lon - side, p.lon + side);
        }
        return this;
    }

    // ---- back to outlines -------------------------------------------------

    /** Pieces and holes smaller than this many squares are dropped. */
    private static final int MIN_CELLS = 12;

    /**
     * The outlines of the area's pieces, largest first. An outline can't have
     * a hole, so a piece around a large hole is cut in two through it; small
     * holes (islands) are covered.
     */
    List<List<LatLon>> outlines(int max) {
        List<double[]> rings = new ArrayList<>();
        trace(0, w, rings, 0);
        // largest first
        List<double[]> sorted = new ArrayList<>(rings);
        java.util.Collections.sort(sorted, new java.util.Comparator<double[]>() {
            @Override
            public int compare(double[] a, double[] b) {
                return Double.compare(Math.abs(area(b)), Math.abs(area(a)));
            }
        });
        List<List<LatLon>> out = new ArrayList<>();
        for (double[] r : sorted) {
            if (out.size() == max)
                break;
            List<LatLon> o = new ArrayList<>();
            for (double[] p : Lines.simplify(r, 0.75)) {
                double lat = Math.max(-90, Math.min(90, south + p[1] * cell));
                double lon = Math.max(-180, Math.min(180, west + p[0] * cell));
                o.add(new LatLon(lat, lon));
            }
            if (o.size() >= 3)
                out.add(o);
        }
        return out;
    }

    /** Traces the columns x0 to x1 (exclusive); corners in squares, {x, y, x, y, ...}. */
    private void trace(int x0, int x1, List<double[]> out, int depth) {
        List<double[]> outer = new ArrayList<>();
        BitSet[] seen = new BitSet[h + 1];
        for (int y = 0; y <= h; y++)
            seen[y] = new BitSet(w + 1);
        for (int y = 0; y < h; y++) {
            for (int x = rows[y].nextSetBit(x0); x >= 0 && x < x1; x = rows[y].nextSetBit(x + 1)) {
                // a bottom edge not walked yet starts a ring, walked with the area on the left
                if (in(x, y - 1, x0, x1) || seen[y].get(x))
                    continue;
                double[] r = walk(x, y, x0, x1, seen);
                double a = area(r);
                if (Math.abs(a) < MIN_CELLS)
                    continue;
                if (a > 0)
                    outer.add(r);
                else if (depth < 6 && -a > 0.01 * (x1 - x0) * h && x1 - x0 > 8) {
                    double lo = Double.MAX_VALUE, hi = -1;
                    for (int i = 0; i < r.length; i += 2) {
                        lo = Math.min(lo, r[i]);
                        hi = Math.max(hi, r[i]);
                    }
                    int cut = (int) Math.round((lo + hi) / 2);
                    if (cut > x0 && cut < x1) {
                        trace(x0, cut, out, depth + 1);
                        trace(cut, x1, out, depth + 1);
                        return;
                    }
                }
            }
        }
        out.addAll(outer);
    }

    private boolean in(int x, int y, int x0, int x1) {
        return x >= x0 && x < x1 && y >= 0 && y < h && rows[y].get(x);
    }

    /**
     * Walks a ring from the bottom-left corner of square (x, y), along square
     * edges with the area on the left, giving the middle of each edge: a
     * slanting line then comes out slanting, not as stairs.
     */
    private double[] walk(int sx, int sy, int x0, int x1, BitSet[] seen) {
        double[] r = new double[64];
        int n = 0;
        int x = sx, y = sy, dx = 1, dy = 0;
        do {
            if (dx == 1)
                seen[y].set(x);
            if (n + 2 > r.length)
                r = Arrays.copyOf(r, 2 * n);
            r[n++] = x + dx / 2.0;
            r[n++] = y + dy / 2.0;
            x += dx;
            y += dy;
            // squares ahead, to the left and right of the next edge
            boolean left = side(x, y, dx, dy, true, x0, x1);
            boolean right = side(x, y, dx, dy, false, x0, x1);
            if (right) { // turn right
                int t = dx;
                dx = dy;
                dy = -t;
            } else if (!left) { // turn left
                int t = dx;
                dx = -dy;
                dy = t;
            }
        } while (x != sx || y != sy || dx != 1 || dy != 0);
        return Arrays.copyOf(r, n);
    }

    /** Whether the square ahead-left (or ahead-right) of a corner, facing (dx, dy), is set. */
    private boolean side(int x, int y, int dx, int dy, boolean left, int x0, int x1) {
        int cx, cy;
        if (dx == 1) {
            cx = x;
            cy = left ? y : y - 1;
        } else if (dx == -1) {
            cx = x - 1;
            cy = left ? y - 1 : y;
        } else if (dy == 1) {
            cx = left ? x - 1 : x;
            cy = y;
        } else {
            cx = left ? x : x - 1;
            cy = y - 1;
        }
        return in(cx, cy, x0, x1);
    }

    /** Signed area of {x, y, x, y, ...}: positive when the ring runs anticlockwise. */
    static double area(double[] r) {
        double a = 0;
        for (int i = 0; i < r.length; i += 2) {
            int j = (i + 2) % r.length;
            a += r[i] * r[j + 1] - r[j] * r[i + 1];
        }
        return a / 2;
    }
}
