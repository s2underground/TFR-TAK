package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.region.AreaReader.Fit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the NGA's daily memorandums (all navigational warnings in force for one
 * part of the world's seas) and keeps those about rockets, falling space
 * debris, missiles, gunnery and other hazardous operations: what is dangerous
 * to a ship below is dangerous to an aircraft above.
 */
public final class SeaWarnings {

    /** The files, one for each part of the world. */
    public static final String[] PARTS = { "IV", "XII", "LAN", "PAC", "ARC" };
    public static final String[] NAMES = { "western Atlantic", "eastern Pacific", "Atlantic",
            "Pacific and Indian Ocean", "Arctic" };
    public static final int MAX_BYTES = 1024 * 1024;

    private SeaWarnings() {
    }

    private static final Pattern START = Pattern.compile(
            "(?m)^(NAVAREA [IVX]{1,5}|HYDROLANT|HYDROPAC|HYDROARC) (\\d{1,4}/\\d{2})(?:\\([^)\\n]*\\))?\\.? *$");
    private static final Pattern IN_FORCE = Pattern.compile(
            "\\bIN FORCE AS OF (\\d{2})(\\d{2})(\\d{2})Z ([A-Z]{3})\\b");
    /** "301103Z DEC 26" on a line of its own: the next warning's time. */
    private static final Pattern SENT = Pattern.compile(
            "(?m)^(\\d{2})(\\d{2})(\\d{2})Z ([A-Z]{3}) (\\d{2}) *$");

    private static final Pattern ROCKET = Pattern.compile(
            "\\bROCKET|\\bSPACE (?:DEBRIS|VEHICLE|CRAFT|LAUNCH)|\\bRE-?ENTRY\\b");
    private static final Pattern FIRING = Pattern.compile(
            "\\bMISSILES?\\b|\\bGUNNERY\\b|\\bFIRING\\b|\\bBOMBING\\b|\\bLIVE FIRE\\b");
    private static final Pattern HAZARD = Pattern.compile(
            "\\bHAZARDOUS (?:OPERATIONS|ACTIVIT)|\\bLASER\\b|\\bUNMANNED AIRCRAFT\\b");

    /**
     * The warnings that matter in the air.
     *
     * @param now to tell which year a date without one is in
     * @throws IOException if the file is not a list of warnings
     */
    public static List<Notice> parse(byte[] file, long now) throws IOException {
        if (file == null || file.length == 0)
            throw new IOException("empty file");
        if (file.length > MAX_BYTES)
            throw new IOException("file too large");
        String s = new String(file, StandardCharsets.US_ASCII).replace("\r", "");
        List<Notice> out = new ArrayList<>();
        Matcher m = START.matcher(s);
        int warnings = 0;
        int next = m.find() ? m.start() : -1;
        while (next >= 0) {
            int start = next;
            String series = m.group(1), number = m.group(2);
            int body = m.end();
            next = m.find() ? m.start() : -1;
            warnings++;
            String text = s.substring(body, next < 0 ? s.length() : next);
            // the next warning's time stands before its number
            Matcher t = SENT.matcher(text);
            int end = text.length();
            while (t.find())
                end = t.start();
            if (next >= 0)
                text = text.substring(0, end);
            int tail = text.indexOf("\nMSGID/");
            if (tail >= 0)
                text = text.substring(0, tail);
            Notice n = warning(series, number, text.trim(), sent(s, start), now);
            if (n != null)
                out.add(n);
        }
        if (warnings == 0 && !IN_FORCE.matcher(s).find())
            throw new IOException("no warnings in the NGA's file");
        return out;
    }

    /** When the file says it was made; 0 if it doesn't. */
    public static long madeMs(byte[] file, long now) {
        Matcher m = IN_FORCE.matcher(new String(file, 0, Math.min(file.length, 500),
                StandardCharsets.US_ASCII));
        if (!m.find())
            return 0;
        long t = last(m.group(1) + m.group(2) + m.group(3), m.group(4), null,
                now + 24 * 3600_000L);
        return t;
    }

    /** The time on the line before a warning's number; 0 if there is none. */
    private static long sent(String s, int start) {
        Matcher m = SENT.matcher(s.substring(Math.max(0, start - 40), start));
        return m.find() ? last(m.group(1) + m.group(2) + m.group(3), m.group(4), m.group(5),
                Long.MAX_VALUE) : 0;
    }

    private static Notice warning(String series, String number, String text, long sent, long now) {
        String flat = text.replaceAll("\\s+", " ");
        Notice.Kind kind = ROCKET.matcher(flat).find() ? Notice.Kind.ROCKET
                : FIRING.matcher(flat).find() ? Notice.Kind.FIRING
                : HAZARD.matcher(flat).find() ? Notice.Kind.HAZARD : null;
        if (kind == null)
            return null;
        Notice.Draft d = new Notice.Draft(Feed.RANGES, series + " " + number,
                series + " " + number);
        d.kind = kind;
        d.place = place(text);
        d.text = text;
        times(d, flat, sent, now);
        areas(d, flat);
        return d.build();
    }

    private static final Pattern NOT_PLACE = Pattern.compile("^(?:DNC|CHARTS?) .*|^[\\d. ]*$");

    /** The lines before the first paragraph: "Bay of Bengal, India". */
    static String place(String text) {
        StringBuilder b = new StringBuilder();
        for (String line : text.split("\n")) {
            String l = line.trim();
            if (l.isEmpty())
                continue;
            if (!l.endsWith(".") || l.length() > 45 || l.matches("^\\d+\\. .*"))
                break;
            l = l.substring(0, l.length() - 1);
            if (NOT_PLACE.matcher(l).matches())
                continue;
            b.append(b.length() == 0 ? "" : ", ").append(words(l));
        }
        return b.toString();
    }

    /** "BAY OF BENGAL" to "Bay of Bengal". */
    static String words(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.trim().split("\\s+")) {
            if (b.length() > 0)
                b.append(' ');
            boolean small = b.length() > 0 && Arrays.asList("OF", "AND", "THE", "TO").contains(w);
            b.append(small || w.length() < 2 ? w.toLowerCase(Locale.US)
                    : w.charAt(0) + w.substring(1).toLowerCase(Locale.US));
        }
        return b.length() == 0 ? "" : Character.toUpperCase(b.charAt(0)) + b.substring(1);
    }

    // ---- times --------------------------------------------------------------

    private static final Pattern CANCEL = Pattern.compile(
            "\\bCANCEL THIS (?:MSG|MESSAGE) (\\d{6})Z ([A-Z]{3}) (\\d{2})\\b");
    private static final String MON = "(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)";
    private static final Pattern WINDOW = Pattern.compile(
            "\\b(\\d{6})Z(?: " + MON + "\\b(?: (\\d{2})\\b)?)? (?:TO|THRU|UNTIL) "
                    + "(\\d{6})Z(?: " + MON + "\\b(?: (\\d{2})\\b)?)?");
    private static final Pattern DAILY = Pattern.compile(
            "\\b(\\d{4})Z(?: TO | ?- ?)(\\d{4}Z|SUNSET)( AND \\d{4}Z TO \\d{4}Z)? DAILY\\b"
                    + "(?: FROM)?(?: (\\d{2})\\b(?: ([A-Z]{3})\\b(?: \\d{2}\\b)?)?(?:,| THRU| AND| TO))?");
    private static final Pattern MONTH = Pattern.compile("\\b" + MON + "\\b");
    private static final Pattern LETTER = Pattern.compile("(?:^|\\s)[A-Z]\\. (?=\\d{6}Z)");

    private static void times(Notice.Draft d, String flat, long sent, long now) {
        Matcher m = CANCEL.matcher(flat);
        String what = flat;
        if (m.find()) {
            d.toMs = last(m.group(1), m.group(2), m.group(3), Long.MAX_VALUE);
            what = flat.substring(0, m.start());
        } else if (flat.contains("FURTHER NOTICE"))
            d.toMs = Schedule.FOREVER;
        long latest = d.toMs > 0 && d.toMs != Schedule.FOREVER ? d.toMs : now + 400 * DAY;
        // Each lettered area may have its own times.
        for (String part : LETTER.split(what))
            windows(part, latest, d.windows);
        tidy(d.windows);
        m = DAILY.matcher(what);
        boolean daily = m.find();
        if (!d.windows.isEmpty() && !daily) {
            d.fromMs = d.windows.get(0)[0];
            return;
        }
        // "0130Z TO 1430Z DAILY 01 THRU 05, AND 131831Z TO 311829Z DEC": with
        // only the second part it would look over, or not begun, when it isn't.
        boolean both = !d.windows.isEmpty();
        d.windows.clear();
        if (daily) {
            d.hours = m.group(1) + "\u2013" + m.group(2).toLowerCase(Locale.US).replace("z", "Z")
                    + (m.group(3) == null ? "" : m.group(3).toLowerCase(Locale.US)
                            .replace("z", "Z").replace(" to ", "\u2013"))
                    + (both ? " and other times: see the text"
                            : everyDay(what.substring(what.indexOf("DAILY", m.start()) + 5)) ? " daily"
                            : " on some days: see the text");
            if (m.group(4) != null) {
                String mon = m.group(5);
                if (mon == null) {
                    Matcher x = MONTH.matcher(what);
                    if (x.find(m.end()))
                        mon = x.group(1);
                }
                if (mon != null)
                    d.fromMs = last(m.group(4) + m.group(1), mon, null, latest);
            }
        } else if (SOME_HOURS.matcher(what).find())
            d.hours = "at some times: see the text";
    }

    /** Not all day long, but in words: "SUNRISE TO SUNSET DAILY UNTIL 14 JUN". */
    private static final Pattern SOME_HOURS = Pattern.compile("\\bDAILY\\b|\\bSUNRISE\\b|\\bSUNSET\\b");
    private static final Pattern WHERE = Pattern.compile("\\bIN AREAS?\\b|\\bWITHIN\\b|\\bBY\\b");
    private static final Pattern SOME_DAYS = Pattern.compile("\\bEVERY\\b|\\bEXCEPT\\b|\\d,|\\bAND \\d");

    /** "02 THRU 29 JAN 27", but not "01, 08 AND 15 JAN" or "EVERY WEDNESDAY". */
    private static boolean everyDay(String after) {
        Matcher m = WHERE.matcher(after);
        String days = m.find() ? after.substring(0, m.start()) : after;
        return !SOME_DAYS.matcher(days).find();
    }

    private static final long DAY = 24 * 3600_000L;

    /**
     * "040011Z TO 040434Z JAN 27, ALTERNATE 042357Z TO 050420Z, …": a month or
     * year is often given only once, at the end, so they are read backwards,
     * each time the latest that fits before the one after it.
     */
    private static void windows(String s, long latest, List<long[]> out) {
        List<String[]> found = new ArrayList<>();
        Matcher m = WINDOW.matcher(s);
        while (m.find())
            found.add(new String[] { m.group(1), m.group(2), m.group(3), m.group(4), m.group(5),
                    m.group(6) });
        long next = latest;
        for (int i = found.size() - 1; i >= 0; i--) {
            String[] w = found.get(i);
            long to = last(w[3], w[4], w[5], next);
            long from = to <= 0 ? 0 : last(w[0], w[1], w[2], to);
            if (from <= 0) {
                out.clear(); // some of its times would be worse than none
                return;
            }
            out.add(new long[] { from, to });
            next = from + DAY; // they may follow each other closely, or overlap
        }
    }

    /** In order, overlapping ones joined. */
    private static void tidy(List<long[]> w) {
        Collections.sort(w, new Comparator<long[]>() {
            @Override
            public int compare(long[] a, long[] b) {
                return Long.compare(a[0], b[0]);
            }
        });
        for (int i = w.size() - 1; i > 0; i--)
            if (w.get(i)[0] <= w.get(i - 1)[1]) {
                w.get(i - 1)[1] = Math.max(w.get(i - 1)[1], w.get(i)[1]);
                w.remove(i);
            }
    }

    private static final List<String> MONTHS = Arrays.asList("JAN", "FEB", "MAR", "APR", "MAY",
            "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC");

    /**
     * The latest time up to a limit that is this day and hour ("310330"), in
     * this month and year if they are known; 0 if there is none.
     */
    static long last(String ddhhmm, String month, String year, long limit) {
        int day = Integer.parseInt(ddhhmm.substring(0, 2));
        int hour = Integer.parseInt(ddhhmm.substring(2, 4));
        int min = Integer.parseInt(ddhhmm.substring(4, 6));
        int mon = month == null ? 0 : MONTHS.indexOf(month) + 1;
        if (month != null && mon == 0)
            return 0;
        if (year != null && mon > 0)
            return ZoneBulletins.utc(2000 + Integer.parseInt(year), mon, day, hour, min);
        if (limit == Long.MAX_VALUE)
            return 0;
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US);
        c.setTimeInMillis(limit);
        int y = c.get(Calendar.YEAR), mo = c.get(Calendar.MONTH) + 1;
        for (int i = 0; i < 14; i++) {
            if (mon == 0 || mo == mon) {
                long t = ZoneBulletins.utc(y, mo, day, hour, min);
                if (t > 0 && t <= limit)
                    return t;
            }
            if (--mo == 0) {
                mo = 12;
                y--;
            }
        }
        return 0;
    }

    // ---- areas --------------------------------------------------------------

    private static final Pattern POINT = Pattern.compile("\\b(\\d{2})-(\\d{2}(?:\\.\\d+)?)([NS])"
            + "[ ,/]{0,2}(\\d{3})-(\\d{2}(?:\\.\\d+)?)([EW])\\b");
    private static final String LISTED = "[A-Z]\\. \\d{2}-[\\d.]{2,9}[NS][ ,/]{0,2}\\d{3}-[\\d.]{2,9}[EW][.,]? ?";
    private static final Pattern BETWEEN = Pattern.compile("[\\s,;]*(?:(?:AND|TO|THENCE)\\s+)?");
    private static final Pattern RADIUS = Pattern.compile("\\bWITHIN (?:A )?(\\d{1,3}(?:\\.\\d+)?"
            + "|ONE|TWO|THREE|FOUR|FIVE|SIX|SEVEN|EIGHT|NINE|TEN|FIFTEEN|TWENTY)[ -]"
            + "(?:NAUTICAL )?MILES? (?:RADIUS )?(?:OF|AROUND|FROM)(?: POSITIONS?)?:? "
            // "WITHIN THREE MILES OF: A. 13-25.58N 145-09.86E. B. ": for each of them
            + "(?:(?:" + LISTED + ")*[A-Z]\\. )?$");
    private static final List<String> COUNT = Arrays.asList("", "ONE", "TWO", "THREE", "FOUR",
            "FIVE", "SIX", "SEVEN", "EIGHT", "NINE", "TEN");

    private static void areas(Notice.Draft d, String flat) {
        Matcher m = POINT.matcher(flat);
        List<LatLon> group = new ArrayList<>();
        int start = 0, end = 0;
        boolean left = false; // something with coordinates that isn't drawn
        while (true) {
            boolean more = m.find();
            if (!group.isEmpty() && (!more || m.start() - end > 20
                    || !BETWEEN.matcher(flat.substring(end, m.start())).matches())) {
                left |= !area(d, flat.substring(0, start), group);
                group = new ArrayList<>();
            }
            if (!more)
                break;
            if (group.isEmpty())
                start = m.start();
            group.add(Outlines.point(degrees(m.group(1), m.group(2)), m.group(3),
                    degrees(m.group(4), m.group(5)), m.group(6)));
            end = m.end();
        }
        if (d.areas.isEmpty())
            d.warnings.add("No area could be read from it, so nothing is drawn: read the text.");
        else if (left)
            d.warnings.add("It gives other positions that are not drawn: read the text.");
        if (d.fit == Fit.NONE)
            d.fit = Fit.COORDINATES;
    }

    private static double degrees(String deg, String min) {
        double v = Double.parseDouble(min);
        return v >= 60 ? Double.NaN : Integer.parseInt(deg) + v / 60;
    }

    /** Adds what a group of positions means after these words; false if nothing to draw. */
    private static boolean area(Notice.Draft d, String before, List<LatLon> group) {
        Matcher m = RADIUS.matcher(before);
        if (m.find()) {
            String n = m.group(1);
            int word = COUNT.indexOf(n);
            double nm = word > 0 ? word : n.equals("FIFTEEN") ? 15 : n.equals("TWENTY") ? 20
                    : Double.parseDouble(n);
            boolean all = true;
            for (LatLon p : group) {
                List<List<LatLon>> c = Outlines.circle(p, nm);
                all &= !c.isEmpty();
                d.areas.addAll(c);
            }
            return all;
        }
        int bound = Math.max(before.lastIndexOf("BOUND"), before.lastIndexOf("AREA"));
        int line = Math.max(before.lastIndexOf("TRACKLINE"), before.lastIndexOf("JOINING"));
        if (group.size() < 3 || line > bound)
            return false;
        List<List<LatLon>> r = Outlines.ring(group);
        if (r.isEmpty()) {
            // Corners out of order: around all of them, and say so.
            r = Outlines.around(group);
            if (r.isEmpty())
                return false;
            d.fit = Fit.PART;
            d.warnings.add("Its corners don't make a simple outline as listed: the area "
                    + "around all of them is shown.");
        }
        return d.areas.addAll(r);
    }
}
