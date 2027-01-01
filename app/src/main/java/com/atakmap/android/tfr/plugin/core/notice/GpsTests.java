package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.region.AreaReader.Fit;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the Coast Guard Navigation Center's schedule of GPS interference tests
 * (a one-page PDF table typed by hand): where, which days, and how far a
 * receiver may be disturbed at 10,000 ft and near the ground.
 *
 * <p>The coordinates sometimes have a digit too many or two digits swapped
 * ("197-43-341W" for a test in Texas). If exactly one such slip puts the test
 * in the state the table names, that is used and said; otherwise the test
 * is listed without a circle.
 */
public final class GpsTests {

    /** On navcen.uscg.gov. */
    public static final String PATH = "/sites/default/files/pdf/gps/gpsnotices/GPS_Interference.pdf";

    private GpsTests() {
    }

    private static final Pattern ROW = Pattern.compile("GPS ?(\\d{2}) ?- ?(\\d{1,3})\\s*(.{2,60}?)\\s*"
            + "(\\d{1,2}) ?-?([A-Za-z]{3,9})\\.?\\s*(\\d{1,2}) ?-?([A-Za-z]{3,9})\\.?\\s*"
            + "(\\d{1,3}) ?NM\\s*(\\d{1,3}) ?NM\\s*"
            + "(\\d{1,3})[- ](\\d{1,3})[- ](\\d{1,4}) ?([NS])[ ,/]*"
            + "(\\d{1,4})[- ](\\d{1,3})[- ](\\d{1,4}) ?([EW])");
    private static final Pattern NUMBER = Pattern.compile("GPS ?(\\d{2}) ?- ?(\\d{1,3})");
    private static final int MAX_TESTS = 500;
    private static final Pattern UPDATED = Pattern.compile(
            "LAST UPDATED? ?:? ?(\\d{1,2})/(\\d{1,2})/(\\d{2,4})");
    private static final String MONTHS = "JANFEBMARAPRMAYJUNJULAUGSEPOCTNOVDEC";

    /** @throws IOException if the text is not the schedule */
    public static List<Notice> parse(String pdfText) throws IOException {
        String flat = pdfText.replaceAll("\\s+", " ");
        String up = flat.toUpperCase(Locale.US);
        if (!up.contains("GPS TESTING"))
            throw new IOException("not the GPS test schedule");
        List<Notice> out = new ArrayList<>();
        Map<String, Integer> numbers = new HashMap<>();
        int read = 0;
        Matcher g = NUMBER.matcher(flat);
        boolean more = g.find();
        while (more && out.size() < MAX_TESTS) {
            int start = g.start();
            String number = "GPS " + g.group(1) + "-" + two(g.group(2));
            more = g.find();
            // one test at a time: a slip in one must not take the next one's numbers
            String row = flat.substring(start, more ? g.start() : flat.length()).trim();
            Integer n = numbers.get(number);
            numbers.put(number, n == null ? 1 : n + 1);
            String id = n == null ? number : number + " #" + (n + 1);
            Matcher m = ROW.matcher(row);
            if (m.lookingAt()) {
                out.add(test(m, id, number));
                read++;
            } else
                out.add(unread(row, id, number));
        }
        if (read == 0 && !out.isEmpty())
            throw new IOException("none of the " + out.size() + " GPS tests could be read");
        return out;
    }

    /** The schedule is typed by hand: a row in another form is listed, not left out. */
    private static Notice unread(String row, String id, String number) {
        Notice.Draft d = new Notice.Draft(Feed.GPS_TESTS, id, number);
        d.kind = Notice.Kind.GPS_TEST;
        d.place = "Not read: see the text";
        d.text = "GPS interference test " + number + ", as in the schedule:\n\n"
                + (row.length() > 300 ? row.substring(0, 300) + "…" : row);
        d.warnings.add("This line of the schedule is not in the usual form, so its dates and "
                + "place are not known and nothing is drawn.");
        return d.build();
    }

    /** When the schedule was last updated; 0 if it doesn't say. */
    public static long madeMs(String pdfText) {
        Matcher m = UPDATED.matcher(pdfText.replaceAll("\\s+", " ").toUpperCase(Locale.US));
        if (!m.find())
            return 0;
        int y = Integer.parseInt(m.group(3));
        return ZoneBulletins.utc(y < 100 ? 2000 + y : y, Integer.parseInt(m.group(1)),
                Integer.parseInt(m.group(2)), 0, 0);
    }

    private static Notice test(Matcher m, String id, String number) {
        int year = 2000 + Integer.parseInt(m.group(1));
        Notice.Draft d = new Notice.Draft(Feed.GPS_TESTS, id, number);
        d.place = m.group(3).trim();
        d.kind = Notice.Kind.GPS_TEST;
        int m1 = month(m.group(5)), m2 = month(m.group(7));
        d.fromMs = ZoneBulletins.utc(year, m1, Integer.parseInt(m.group(4)), 0, 0);
        long end = ZoneBulletins.utc(m2 < m1 ? year + 1 : year, m2,
                Integer.parseInt(m.group(6)), 0, 0);
        d.toMs = end > 0 ? end + 24 * 3600_000L : 0;
        int high = Integer.parseInt(m.group(8)), low = Integer.parseInt(m.group(9));
        d.vertical = high + " NM at 10,000 ft \u00b7 " + low + " NM near the ground";
        String at = m.group(10) + "-" + m.group(11) + "-" + m.group(12) + m.group(13) + " "
                + m.group(14) + "-" + m.group(15) + "-" + m.group(16) + m.group(17);
        d.text = "GPS interference test " + number + "\nNear: " + d.place + "\nDates: "
                + m.group(4) + " " + m.group(5) + " to " + m.group(6) + " " + m.group(7) + " "
                + (m2 < m1 ? year + 1 : year) + "\nGPS may be unreliable or unavailable within "
                + high + " NM at 10,000 ft and " + low + " NM at 50 ft\nCenter: " + at
                + "\n\nThe hours are not in this schedule: a NOTAM gives them shortly before.";
        double[] box = STATES.get(d.place.length() < 2 ? ""
                : d.place.substring(d.place.length() - 2).toUpperCase(Locale.US));
        double lat = angle(m.group(10), m.group(11), m.group(12), m.group(13), box, 0);
        double lon = angle(m.group(14), m.group(15), m.group(16), m.group(17), box, 1);
        LatLon c = Double.isNaN(lat) || Double.isNaN(lon) ? null : new LatLon(lat, lon);
        if (c == null) {
            d.warnings.add("The schedule's coordinates (" + at + ") are not near " + d.place
                    + ", so no circle is drawn.");
            return d.build();
        }
        if (Integer.parseInt(m.group(10)) != (int) Math.abs(lat)
                || Integer.parseInt(m.group(14)) != (int) Math.abs(lon)) {
            d.warnings.add("The schedule prints the center as " + at + ", which is not near "
                    + d.place + ". It is drawn with that slip corrected, at "
                    + String.format(Locale.US, "%.2f, %.2f", lat, lon) + ".");
        }
        d.areas.addAll(Outlines.circle(c, Math.max(high, low)));
        d.fit = Fit.COORDINATES;
        return d.build();
    }

    /**
     * An angle, checked against the state's box {south, west, north, east}.
     * Without a known state it only has to be possible.
     */
    private static double angle(String deg, String min, String sec, String side, double[] box,
            int axis) {
        double part = min.length() <= 2 && Integer.parseInt(min) < 60
                ? Integer.parseInt(min) / 60.0 : Double.NaN;
        if (Double.isNaN(part))
            return Double.NaN;
        // A bad seconds field moves the center by less than a mile.
        part += sec.length() <= 2 && Integer.parseInt(sec) < 60
                ? Integer.parseInt(sec) / 3600.0 : 0;
        int sign = side.equals("S") || side.equals("W") ? -1 : 1;
        double as = sign * (Integer.parseInt(deg) + part);
        if (box == null)
            return Math.abs(as) <= (axis == 0 ? 90 : 180) ? as : Double.NaN;
        if (as >= box[axis] - 1 && as <= box[axis + 2] + 1)
            return as;
        double found = Double.NaN;
        for (String s : slips(deg)) {
            double v = sign * (Integer.parseInt(s) + part);
            if (v < box[axis] || v > box[axis + 2] || v == found)
                continue;
            if (!Double.isNaN(found))
                return Double.NaN; // more than one way to put it right
            found = v;
        }
        return found;
    }

    /** The numbers one slip of the keys away: a digit too many, or two swapped. */
    private static List<String> slips(String s) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < s.length() && s.length() > 1; i++)
            out.add(s.substring(0, i) + s.substring(i + 1));
        for (int i = 0; i + 1 < s.length(); i++)
            out.add(s.substring(0, i) + s.charAt(i + 1) + s.charAt(i) + s.substring(i + 2));
        return out;
    }

    private static int month(String s) {
        int i = MONTHS.indexOf(s.substring(0, 3).toUpperCase(Locale.US));
        return i < 0 || i % 3 != 0 ? 0 : i / 3 + 1;
    }

    private static String two(String s) {
        return s.length() < 2 ? "0" + s : s;
    }

    /** {south, west, north, east} of the states, rounded outward. */
    private static final Map<String, double[]> STATES = new HashMap<>();
    static {
        String t = "AL 30 -88.6 35.1 -84.8,AK 51 -180 71.6 -129.9,AZ 31.3 -114.9 37.1 -109,"
                + "AR 33 -94.7 36.6 -89.6,CA 32.5 -124.5 42.1 -114.1,CO 36.9 -109.1 41.1 -102,"
                + "CT 40.9 -73.8 42.1 -71.7,DE 38.4 -75.8 39.9 -75,DC 38.7 -77.2 39.1 -76.9,"
                + "FL 24.3 -87.7 31.1 -79.9,GA 30.3 -85.7 35.1 -80.8,HI 18.9 -160.6 22.4 -154.8,"
                + "ID 41.9 -117.3 49.1 -111,IL 36.9 -91.6 42.6 -87,IN 37.7 -88.1 41.8 -84.7,"
                + "IA 40.3 -96.7 43.6 -90.1,KS 36.9 -102.1 40.1 -94.5,KY 36.4 -89.6 39.2 -81.9,"
                + "LA 28.9 -94.1 33.1 -88.8,ME 42.9 -71.1 47.5 -66.9,MD 37.8 -79.5 39.8 -75,"
                + "MA 41.2 -73.6 42.9 -69.9,MI 41.6 -90.5 48.3 -82.1,MN 43.4 -97.3 49.4 -89.4,"
                + "MS 30.1 -91.7 35.1 -88,MO 35.9 -95.8 40.7 -89.1,MT 44.3 -116.1 49.1 -104,"
                + "NE 39.9 -104.1 43.1 -95.3,NV 35 -120.1 42.1 -114,NH 42.6 -72.6 45.4 -70.6,"
                + "NJ 38.8 -75.6 41.4 -73.8,NM 31.3 -109.1 37.1 -103,NY 40.4 -79.8 45.1 -71.8,"
                + "NC 33.8 -84.4 36.6 -75.4,ND 45.9 -104.1 49.1 -96.5,OH 38.4 -84.9 42.4 -80.5,"
                + "OK 33.6 -103.1 37.1 -94.4,OR 41.9 -124.7 46.3 -116.4,PA 39.7 -80.6 42.6 -74.6,"
                + "RI 41.1 -71.9 42.1 -71.1,SC 32 -83.4 35.3 -78.5,SD 42.4 -104.1 46 -96.4,"
                + "TN 34.9 -90.4 36.7 -81.6,TX 25.8 -106.7 36.6 -93.5,UT 36.9 -114.1 42.1 -109,"
                + "VT 42.7 -73.5 45.1 -71.4,VA 36.5 -83.7 39.5 -75.2,WA 45.5 -124.9 49.1 -116.9,"
                + "WV 37.2 -82.7 40.7 -77.7,WI 42.4 -92.9 47.2 -86.7,WY 40.9 -111.1 45.1 -104,"
                + "PR 17.8 -67.4 18.6 -65.1,GU 13.2 144.6 13.7 145";
        for (String s : t.split(",")) {
            String[] f = s.split(" ");
            STATES.put(f[0], new double[] { Double.parseDouble(f[1]), Double.parseDouble(f[2]),
                    Double.parseDouble(f[3]), Double.parseDouble(f[4]) });
        }
    }
}
