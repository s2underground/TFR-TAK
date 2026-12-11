package com.atakmap.android.tfr.plugin.core.gps;

import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Num;
import com.atakmap.android.tfr.plugin.core.json.JSONArray;
import com.atakmap.android.tfr.plugin.core.json.JSONException;
import com.atakmap.android.tfr.plugin.core.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Yesterday's worldwide GPS-quality picture from the s2underground
 * gps-quality-daily file (format "s2-gps-quality/1"): squares of
 * {@code cell_deg} degrees, each with how many aircraft were seen in the air
 * and how many of them reported degraded GPS, plus the UTC hours it happened.
 *
 * <p>Percent and bands follow GPSJam's method so the two read the same:
 * percent = 100 × (bad − 1) / aircraft; under 2 % good, 2–10 % degraded
 * (medium), over 10 % bad (high).
 */
public final class DailyGrid {

    public static final String FORMAT = "s2-gps-quality/1";
    /** Largest download accepted (the file is ~90 KB gzipped). */
    public static final int MAX_GZ = 8 * 1024 * 1024;
    /** Largest unpacked JSON accepted. */
    public static final int MAX_JSON = 32 * 1024 * 1024;
    /** "Close" for the area stoplight: within 50 NM. */
    public static final double CLOSE_NM = 50.0;

    public enum Level {
        UNKNOWN("NO DATA"),
        GOOD("GOOD"),
        DEGRADED("DEGRADED"),
        BAD("BAD");

        public final String word;

        Level(String word) {
            this.word = word;
        }
    }

    public static Level level(double percent) {
        return percent > 10 ? Level.BAD : percent >= 2 ? Level.DEGRADED : Level.GOOD;
    }

    /** GPSJam's percentage: one degraded aircraft alone counts as none. */
    public static double percentBad(int aircraft, int bad) {
        if (aircraft <= 0) {
            return 0;
        }
        return Math.max(0, (bad - 1) * 100.0 / aircraft);
    }

    /** One square of the grid. Row i and column j count from the equator and Greenwich. */
    public static final class Square {
        public final int i;
        public final int j;
        public final int aircraft;
        public final int bad;
        /** Bit h set = degraded aircraft seen during hour h UTC. */
        public final int hours;
        public final double percent;
        public final Level level;
        private final double cell;

        Square(int i, int j, int aircraft, int bad, int hours, double cell) {
            this.i = i;
            this.j = j;
            this.aircraft = aircraft;
            this.bad = bad;
            this.hours = hours;
            this.percent = percentBad(aircraft, bad);
            this.level = DailyGrid.level(percent);
            this.cell = cell;
        }

        public double south() {
            return i * cell;
        }

        public double west() {
            return j * cell;
        }

        public LatLon center() {
            return new LatLon((i + 0.5) * cell, (j + 0.5) * cell);
        }

        /** SW, NW, NE, SE. */
        public List<LatLon> corners() {
            double s = south(), w = west(), n = s + cell, e = w + cell;
            List<LatLon> out = new ArrayList<>(4);
            out.add(new LatLon(s, w));
            out.add(new LatLon(n, w));
            out.add(new LatLon(n, e));
            out.add(new LatLon(s, e));
            return out;
        }

        public String key() {
            return i + "_" + j;
        }
    }

    public final String date;
    public final double cell;
    public final String attribution;
    /** Squares that are not GOOD, in file order. */
    public final List<Square> flagged;
    private final Map<Long, Square> all;

    private DailyGrid(String date, double cell, String attribution,
            Map<Long, Square> all, List<Square> flagged) {
        this.date = date;
        this.cell = cell;
        this.attribution = attribution;
        this.all = all;
        this.flagged = Collections.unmodifiableList(flagged);
    }

    /** Number of squares with data. */
    public int size() {
        return all.size();
    }

    public Square at(LatLon p) {
        return all.get(key((int) Math.floor(p.lat / cell), (int) Math.floor(p.lon / cell)));
    }

    private static long key(int i, int j) {
        return ((long) i << 32) ^ (j & 0xFFFFFFFFL);
    }

    /** A square near a point, with its distance (0 when the point is inside it). */
    public static final class Near {
        public final Square square;
        public final double distanceM;

        Near(Square square, double distanceM) {
            this.square = square;
            this.distanceM = distanceM;
        }
    }

    /** Squares with data within {@code radiusNm} of p, nearest first. Wraps at 180°. */
    public List<Near> near(LatLon p, double radiusNm) {
        double r = radiusNm * Geo.METERS_PER_NM;
        double dLat = radiusNm / 60.0 + cell;
        double cos = Math.max(0.05, Math.cos(Math.toRadians(p.lat)));
        double dLon = Math.min(180, radiusNm / (60.0 * cos) + cell);
        int i0 = (int) Math.floor((p.lat - dLat) / cell);
        int i1 = (int) Math.floor((p.lat + dLat) / cell);
        int j0 = (int) Math.floor((p.lon - dLon) / cell);
        int j1 = (int) Math.floor((p.lon + dLon) / cell);
        int half = (int) Math.round(180 / cell);
        int cols = (int) Math.round(360 / cell);
        List<Near> out = new ArrayList<>();
        for (int i = i0; i <= i1; i++) {
            for (int j = j0; j <= j1; j++) {
                int jj = Num.floorMod(j + half, cols) - half;
                Square s = all.get(key(i, jj));
                if (s == null) {
                    continue;
                }
                double d = distanceToSquare(p, s);
                if (d <= r) {
                    out.add(new Near(s, d));
                }
            }
        }
        Collections.sort(out, new Comparator<Near>() {
            @Override
            public int compare(Near a, Near b) {
                return Double.compare(a.distanceM, b.distanceM);
            }
        });
        return out;
    }

    static double distanceToSquare(LatLon p, Square s) {
        double lat = Math.max(s.south(), Math.min(s.south() + s.cell, p.lat));
        double w = s.west(), e = w + s.cell;
        double lon = p.lon;
        if (lon < w || lon > e) {
            double toW = Math.abs(((lon - w) + 540) % 360 - 180);
            double toE = Math.abs(((lon - e) + 540) % 360 - 180);
            lon = toW < toE ? w : e;
        }
        return Geo.distance(p, new LatLon(lat, lon));
    }

    /** The stoplight for an area around a point, and what it is based on. */
    public static final class Area {
        public final Level level;
        /** Squares with data in the radius. */
        public final int squares;
        public final int medium;
        public final int high;
        /** Nearest flagged square, or null. */
        public final Near nearest;
        /** Union of the flagged squares' hours. */
        public final int hours;
        /** Flagged squares, nearest first. */
        public final List<Near> flagged;

        Area(Level level, int squares, int medium, int high, Near nearest,
                int hours, List<Near> flagged) {
            this.level = level;
            this.squares = squares;
            this.medium = medium;
            this.high = high;
            this.nearest = nearest;
            this.hours = hours;
            this.flagged = Collections.unmodifiableList(flagged);
        }
    }

    /**
     * BAD if a high square is within 50 NM; DEGRADED if a medium one is within
     * 50 NM or a high one anywhere in the radius; GOOD if any square with data
     * is within 50 NM; otherwise UNKNOWN (no aircraft close enough to judge).
     */
    public Area area(LatLon p, double radiusNm) {
        List<Near> near = near(p, radiusNm);
        double closeM = CLOSE_NM * Geo.METERS_PER_NM;
        int closeData = 0, medium = 0, high = 0, hours = 0;
        boolean closeHigh = false, closeMedium = false;
        Near nearest = null;
        List<Near> flaggedNear = new ArrayList<>();
        for (Near n : near) {
            boolean close = n.distanceM <= closeM;
            if (close) {
                closeData++;
            }
            Level l = n.square.level;
            if (l == Level.GOOD) {
                continue;
            }
            flaggedNear.add(n);
            hours |= n.square.hours;
            if (nearest == null) {
                nearest = n;
            }
            if (l == Level.BAD) {
                high++;
                closeHigh |= close;
            } else {
                medium++;
                closeMedium |= close;
            }
        }
        Level level = closeHigh ? Level.BAD
                : closeMedium || high > 0 ? Level.DEGRADED
                : closeData > 0 ? Level.GOOD : Level.UNKNOWN;
        return new Area(level, near.size(), medium, high, nearest, hours, flaggedNear);
    }

    public static final class ParseException extends Exception {
        public ParseException(String m) {
            super(m);
        }
    }

    /** Parses the file, gzipped or not. Rows that don't make sense are skipped. */
    public static DailyGrid parse(byte[] data) throws ParseException {
        if (data == null || data.length > MAX_GZ) {
            throw new ParseException("missing or too large");
        }
        byte[] json = data.length > 2 && (data[0] & 0xFF) == 0x1F && (data[1] & 0xFF) == 0x8B
                ? gunzip(data) : data;
        try {
            JSONObject root = new JSONObject(new String(json, StandardCharsets.UTF_8));
            if (!FORMAT.equals(root.optString("format"))) {
                throw new ParseException("unknown format");
            }
            String date = root.optString("date", "");
            if (!date.matches("\\d{4}-\\d{2}-\\d{2}")) {
                throw new ParseException("bad date");
            }
            double cell = root.optDouble("cell_deg", Double.NaN);
            if (!(cell >= 0.05 && cell <= 5)) {
                throw new ParseException("bad square size");
            }
            JSONArray sq = root.optJSONArray("squares");
            if (sq == null || sq.length() > 500000) {
                throw new ParseException("no squares");
            }
            Map<Long, Square> all = new HashMap<>(sq.length() * 2);
            List<Square> flagged = new ArrayList<>();
            int maxI = (int) Math.ceil(90 / cell);
            int maxJ = (int) Math.ceil(180 / cell);
            for (int k = 0; k < sq.length(); k++) {
                JSONArray a = sq.optJSONArray(k);
                if (a == null || a.length() < 5) {
                    continue;
                }
                int i = a.optInt(0, Integer.MIN_VALUE);
                int j = a.optInt(1, Integer.MIN_VALUE);
                int n = a.optInt(2, -1);
                int b = a.optInt(3, -1);
                int h = a.optInt(4, 0);
                if (i < -maxI || i >= maxI || j < -maxJ || j >= maxJ
                        || n < 1 || b < 0 || b > n) {
                    continue;
                }
                Square s = new Square(i, j, n, b, h & 0xFFFFFF, cell);
                all.put(key(i, j), s);
                if (s.level != Level.GOOD) {
                    flagged.add(s);
                }
            }
            String attr = root.optString("attribution", "");
            if (attr.length() > 300) {
                attr = attr.substring(0, 300);
            }
            return new DailyGrid(date, cell, attr, all, flagged);
        } catch (JSONException e) {
            throw new ParseException("not JSON");
        }
    }

    private static byte[] gunzip(byte[] gz) throws ParseException {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(gz.length * 6);
            byte[] buf = new byte[16384];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_JSON) {
                    throw new ParseException("too large unpacked");
                }
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new ParseException("damaged file");
        }
    }

    /** "03-05Z, 14Z" or "all day" from an hour mask. */
    public static String hours(int mask) {
        StringBuilder b = new StringBuilder();
        int h = 0;
        while (h < 24) {
            if ((mask & (1 << h)) == 0) {
                h++;
                continue;
            }
            int start = h;
            while (h < 24 && (mask & (1 << h)) != 0) {
                h++;
            }
            if (start == 0 && h == 24) {
                return "all day";
            }
            if (b.length() > 0) {
                b.append(", ");
            }
            b.append(String.format(Locale.US, "%02d", start));
            if (h - 1 > start) {
                b.append('-').append(String.format(Locale.US, "%02d", h - 1));
            }
            b.append('Z');
        }
        return b.toString();
    }
}
