package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads an overseas security notice's text: what kind it is, when it is in
 * force, its altitudes, and any area it gives as coordinates. Conservative:
 * what can't be read with certainty is left out and said so in
 * {@link Notice#warnings}, never guessed, and an area described in words ("the
 * Havana flight information region") is not drawn.
 */
public final class NoticeParser {

    private NoticeParser() {
    }

    /** A notice from the FAA page that has not been read yet. */
    public static Notice unread(NoticeList.Link l) {
        return new Notice(l.id, l.country, l.title, kind(l.title), 0, 0, "", Double.NaN,
                Collections.<List<LatLon>>emptyList(), "", Collections.<String>emptyList());
    }

    /**
     * The notice, from its PDF's text.
     *
     * @throws IOException if the text is not this notice (or none at all)
     */
    public static Notice parse(NoticeList.Link l, String pdfText) throws IOException {
        String text = tidy(pdfText);
        String flat = text.replaceAll("\\s+", " ").toUpperCase(Locale.US);
        Matcher id = ID.matcher(flat);
        if (!id.find())
            throw new IOException("no notice number in the FAA's file");
        if (!id.group(1).equals(l.id))
            throw new IOException("the FAA's file is another notice (" + id.group(1) + ")");

        List<String> warn = new ArrayList<>();
        if (text.indexOf('\uFFFD') >= 0)
            warn.add("Some characters could not be read.");
        long from = 0, to = 0;
        String vertical = "";
        double ceiling = Double.NaN;
        Matcher last = null, m = TIMES.matcher(flat);
        while (m.find()) {
            last = TIMES.matcher(flat);
            last.find(m.start());
        }
        if (last != null) {
            vertical = altitude(last.group(1)) + "\u2013" + altitude(last.group(2));
            ceiling = feet(last.group(2));
            from = time(last, 3);
            to = last.group(9).startsWith("PERM") ? Schedule.FOREVER : time(last, 10);
            if (to > 0 && from > 0 && to <= from)
                from = to = 0;
        }
        if (from <= 0 || to <= 0)
            warn.add("Its times could not be read, so it is shown as in force.");

        List<List<LatLon>> areas = new ArrayList<>();
        areas(flat, areas, warn);
        return new Notice(l.id, l.country, l.title, kind(flat), from, to, vertical, ceiling,
                areas, text, warn);
    }

    private static final Pattern ID = Pattern.compile("\\bKICZ ([A-Z]\\d{4}/\\d{2})\\b");

    /** The word that comes first decides: advisories mention other prohibitions. */
    static Notice.Kind kind(String s) {
        String u = s.toUpperCase(Locale.US);
        int p = u.indexOf("PROHIBITION"), a = u.indexOf("ADVISORY");
        if (p < 0 && a < 0)
            return Notice.Kind.OTHER;
        return a < 0 || p >= 0 && p < a ? Notice.Kind.PROHIBITION : Notice.Kind.ADVISORY;
    }

    /** The text without the FAA's page header and footer. */
    static String tidy(String s) {
        StringBuilder b = new StringBuilder();
        for (String line : s.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.equalsIgnoreCase("Federal Aviation Administration")
                    || t.matches("Page \\d+ of \\d+"))
                continue;
            // The files set a tab after "A." and it has no character of its own.
            b.append(t.replaceFirst("^([A-H])\\.(?=[A-Z]{2})", "$1. ")).append('\n');
        }
        return b.toString().trim();
    }

    // ---- times and altitudes: "SFC - UNL: 29 DEC 1843 UTC 2026 UNTIL 30 DEC 1900 UTC 2026" ----

    private static final String ALT = "(SFC|GND|UNL|FL ?\\d{1,3}|[\\d,]{1,7} ?FT(?: ?(?:MSL|AGL|AMSL))?)";
    /** Day, month, then time and year in either order, with the zone after the time. */
    private static final String DATE = "(\\d{1,2}) ([A-Z]{3,9}) (\\d{4}|\\d{1,2}:\\d{2})"
            + "( ?(?:UTC|Z|ET|EST|EDT)\\b)? (\\d{4}|\\d{1,2}:\\d{2})( ?(?:UTC|Z|ET|EST|EDT)\\b)?";
    private static final Pattern TIMES = Pattern.compile("\\b" + ALT + " ?[-\u2013\u2014] ?" + ALT
            + " ?[:;,]? ?" + DATE + " UNTIL (PERM|" + DATE + ")");

    private static final List<String> MONTHS = Arrays.asList("JAN", "FEB", "MAR", "APR", "MAY",
            "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC");

    /** The time in groups g to g+5 of a {@link #TIMES} match (day first); 0 if unreadable. */
    private static long time(Matcher m, int g) {
        String x = m.group(g + 2), y = m.group(g + 4);
        String zx = m.group(g + 3), zy = m.group(g + 5);
        boolean timeFirst;
        if (x.indexOf(':') >= 0 != y.indexOf(':') >= 0)
            timeFirst = x.indexOf(':') >= 0;
        else if (zx != null != (zy != null))
            timeFirst = zx != null;
        else {
            // "1340 2024" or "2024 1340": only one of them can be a year,
            // unless the time is in the 2000s too; then it can't be told.
            boolean xYear = x.startsWith("20"), yYear = y.startsWith("20");
            if (xYear == yYear)
                return 0;
            timeFirst = yYear;
        }
        String t = (timeFirst ? x : y).replace(":", ""), z = timeFirst ? zx : zy;
        int month = MONTHS.indexOf(m.group(g + 1).substring(0, 3));
        int day = Integer.parseInt(m.group(g));
        int year = Integer.parseInt((timeFirst ? y : x).replace(":", ""));
        int hm = Integer.parseInt(t), h = hm / 100, min = hm % 100;
        if (month < 0 || day < 1 || day > 31 || year < 2010 || year > 2100 || h > 24 || min > 59)
            return 0;
        boolean eastern = z != null && z.trim().startsWith("E");
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone(eastern ? "America/New_York"
                : "UTC"), Locale.US);
        c.clear();
        c.setLenient(false);
        c.set(year, month, day, 0, 0);
        try {
            return c.getTimeInMillis() + (h * 60L + min) * 60_000L;
        } catch (IllegalArgumentException e) {
            return 0; // 31 JUN
        }
    }

    /** "SFC", "UNL", "FL320", "9,999 ft MSL". */
    private static String altitude(String s) {
        String u = s.replace(" ", "");
        if (u.equals("GND"))
            return "SFC";
        if (u.equals("FL999"))
            return "UNL";
        int ft = u.indexOf("FT");
        if (ft < 0)
            return u;
        String ref = u.substring(ft + 2);
        return String.format(Locale.US, "%,d ft", Integer.parseInt(u.substring(0, ft)
                .replace(",", ""))) + (ref.isEmpty() ? "" : " " + ref);
    }

    /** A ceiling in feet, for drawing only; NaN for none. */
    private static double feet(String s) {
        String u = s.replace(" ", "").replace(",", "");
        if (u.equals("FL999"))
            return Double.NaN;
        if (u.startsWith("FL"))
            return Integer.parseInt(u.substring(2)) * 100.0;
        int ft = u.indexOf("FT");
        return ft > 0 ? Integer.parseInt(u.substring(0, ft)) : Double.NaN;
    }

    // ---- areas: "191338N0764941W TO 215806N0751026W TO ... TO POINT OF ORIGIN" ----

    /** Degrees and minutes, seconds optional: 191338N0764941W, 1913N07649W. */
    private static final String POINT = "(\\d{6}|\\d{4})([NS]) ?[,/]? ?(\\d{7}|\\d{5})([EW])\\b";
    private static final Pattern P = Pattern.compile("(?<![\\dA-Z])" + POINT);
    /** What may stand between two corners of one outline. */
    private static final Pattern BETWEEN = Pattern.compile(
            "[\\s,;.\\-\u2013\u2014]*(?:(?:THENCE|THEN|AND|TO)\\s*){0,3}[\\s,]*");
    private static final int MAX_BETWEEN = 40;
    private static final Pattern CLOSED = Pattern.compile("^[\\s,;.\\-\u2013\u2014]*(?:(?:THENCE|"
            + "THEN|AND|BACK|TO|THE)\\s+)*(?:POINT|PLACE) OF (?:ORIGIN|BEGINNING)");
    private static final Pattern NOT_INSIDE = Pattern.compile(
            "\\b(?:EXCEPT|EXCLUD\\w*|OUTSIDE|NOT INCLUDING)\\b");

    private static void areas(String flat, List<List<LatLon>> out, List<String> warn) {
        Matcher m = P.matcher(flat);
        List<LatLon> ring = new ArrayList<>();
        int start = 0, end = 0;
        boolean ok = true, any = false;
        while (true) {
            boolean more = m.find();
            if (more)
                any = true;
            if (!ring.isEmpty() && (!more || m.start() - end > MAX_BETWEEN
                    || !BETWEEN.matcher(flat.substring(end, m.start())).matches())) {
                ok &= finish(flat, start, end, ring, out);
                ring = new ArrayList<>();
            }
            if (!more)
                break;
            LatLon p = point(m);
            if (ring.isEmpty())
                start = m.start();
            ring.add(p); // null = bad numbers: the whole outline is refused
            end = m.end();
        }
        if (any && !ok) {
            // Half an area would be worse than none.
            out.clear();
            warn.add("It has coordinates that don't make a simple outline, so nothing is drawn.");
        }
    }

    /** Adds the outline from start to end if it is one; false if it isn't. */
    private static boolean finish(String flat, int start, int end, List<LatLon> ring,
            List<List<LatLon>> out) {
        if (ring.contains(null))
            return false;
        boolean closed = CLOSED.matcher(flat.substring(end,
                Math.min(flat.length(), end + 80))).find();
        if (ring.size() > 1 && ring.get(0).equals(ring.get(ring.size() - 1))) {
            closed = true;
            ring.remove(ring.size() - 1);
        }
        String before = flat.substring(Math.max(0, start - 80), start);
        if (!closed || ring.size() < 3 || NOT_INSIDE.matcher(before).find()
                || crosses(ring))
            return false;
        double w = 180, e = -180;
        for (LatLon p : ring) {
            w = Math.min(w, p.lon);
            e = Math.max(e, p.lon);
        }
        if (e - w > 180)
            return false; // across the date line: not drawn
        out.add(edges(ring));
        return true;
    }

    private static LatLon point(Matcher m) {
        double lat = angle(m.group(1), 2), lon = angle(m.group(3), 3);
        if (Double.isNaN(lat) || Double.isNaN(lon) || lat > 90 || lon > 180)
            return null;
        return new LatLon(m.group(2).equals("S") ? -lat : lat,
                m.group(4).equals("W") ? -lon : lon);
    }

    /** DDMM[SS] or DDDMM[SS] in degrees; NaN if minutes or seconds are 60 or more. */
    private static double angle(String s, int degDigits) {
        int d = Integer.parseInt(s.substring(0, degDigits));
        int min = Integer.parseInt(s.substring(degDigits, degDigits + 2));
        int sec = s.length() > degDigits + 2 ? Integer.parseInt(s.substring(degDigits + 2)) : 0;
        return min > 59 || sec > 59 ? Double.NaN : d + min / 60.0 + sec / 3600.0;
    }

    /** Whether two edges of the outline cross (then the corners are out of order or misread). */
    private static boolean crosses(List<LatLon> r) {
        int n = r.size();
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++) {
                if (j == i + 1 || i == 0 && j == n - 1)
                    continue;
                LatLon a = r.get(i), b = r.get((i + 1) % n), c = r.get(j), d = r.get((j + 1) % n);
                if (side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0)
                    return true;
            }
        return false;
    }

    private static double side(LatLon a, LatLon b, LatLon p) {
        return Math.signum((b.lon - a.lon) * (p.lat - a.lat) - (b.lat - a.lat) * (p.lon - a.lon));
    }

    static final double STEP_M = 20_000;

    /**
     * The outline with long edges split so they draw true on any map: along
     * the parallel between two corners at the same latitude (as airspace
     * limits run), else the shortest line.
     */
    static List<LatLon> edges(List<LatLon> ring) {
        List<LatLon> out = new ArrayList<>();
        for (int i = 0; i < ring.size(); i++) {
            LatLon a = ring.get(i), b = ring.get((i + 1) % ring.size());
            out.add(a);
            double d = Geo.distance(a, b);
            int n = (int) Math.min(2000, Math.ceil(d / STEP_M));
            boolean parallel = Math.abs(a.lat - b.lat) < 1e-9;
            double az = Geo.azimuth(a, b);
            for (int k = 1; k < n; k++)
                out.add(parallel ? new LatLon(a.lat, a.lon + (b.lon - a.lon) * k / n)
                        : Geo.destination(a, az, d * k / n));
        }
        return out;
    }
}
