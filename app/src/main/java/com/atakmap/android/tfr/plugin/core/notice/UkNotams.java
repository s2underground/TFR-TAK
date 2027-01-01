package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.region.AreaReader;
import com.atakmap.android.tfr.plugin.core.region.AreaReader.Fit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the United Kingdom's pre-flight information bulletin (XML, every NOTAM
 * for the next 7 days) and keeps what closes, restricts or endangers airspace:
 * NOTAM subjects R (restrictions), W (warnings), G (satellite navigation) and
 * the A ones (airspace) that add something. Aerodromes, obstacles, radio aids
 * and procedures are left out.
 */
public final class UkNotams {

    public static final int MAX_BYTES = 12 * 1024 * 1024;
    static final int MAX_NOTICES = 3000;

    private UkNotams() {
    }

    public static List<Notice> parse(byte[] xml, AreaReader regions) throws IOException {
        if (xml == null || xml.length == 0)
            throw new IOException("empty file");
        if (xml.length > MAX_BYTES)
            throw new IOException("file too large");
        String s = new String(xml, StandardCharsets.UTF_8);
        if (!s.contains("<Pib "))
            throw new IOException("not the UK NOTAM list");
        List<Notice> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int listed = 0;
        for (int at = s.indexOf("<Notam "); at >= 0; at = s.indexOf("<Notam ", at)) {
            int end = s.indexOf("</Notam>", at);
            if (end < 0)
                break;
            listed++;
            // A NOTAM for several aerodromes is listed under each.
            Notice n = notam(s.substring(at, end), regions);
            if (n != null && seen.add(n.id) && out.size() < MAX_NOTICES)
                out.add(n);
            at = end;
        }
        if (listed == 0)
            throw new IOException("no NOTAMs in the UK list");
        return out;
    }

    private static final Pattern ISSUED = Pattern.compile(
            "<Issued>(\\d{4})-(\\d{2})-(\\d{2})T(\\d{2}):(\\d{2})");

    /** When the list says it was made; 0 if it doesn't. */
    public static long madeMs(byte[] xml) {
        Matcher m = ISSUED.matcher(new String(xml, 0, Math.min(xml.length, 8000),
                StandardCharsets.UTF_8));
        return !m.find() ? 0 : ZoneBulletins.utc(Integer.parseInt(m.group(1)),
                Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)),
                Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
    }

    /** What a NOTAM is about (the second and third letter of its Q code). */
    private static final Map<String, String> ABOUT = new HashMap<>();
    static {
        String[] a = { "RD", "Danger area", "RP", "Prohibited area", "RR", "Restricted area", "RT",
                "Temporary restricted area", "RM", "Military or reserved area", "RO",
                "Overflight restriction", "RA", "Airspace reservation", "WA", "Air display", "WB",
                "Aerobatics", "WC", "Captive balloon or kite", "WD", "Demolition of explosives",
                "WE", "Military exercise", "WF", "Air refuelling", "WG", "Glider flying", "WH",
                "Blasting", "WJ", "Banner or target towing", "WL", "Free balloon ascent", "WM",
                "Missile, gun or rocket firing", "WP", "Parachuting or dropping", "WR",
                "Radioactive or toxic materials", "WS", "Burning or blowing gas", "WT",
                "Mass movement of aircraft", "WU", "Unmanned aircraft", "WV", "Formation flight",
                "WW", "Volcanic activity", "WY", "Aerial survey", "WZ", "Model flying", "GA",
                "GNSS (airfield)", "GW", "GPS jamming" };
        for (int i = 0; i < a.length; i += 2)
            ABOUT.put(a[i], a[i + 1]);
    }

    /** An emergency one is published as "other" (QAFXX), not as a change. */
    private static final Pattern MANDATORY = Pattern.compile("(?i)\\bMANDATORY\\s+ZONE\\b");
    private static final Pattern SWITCHED_OFF = Pattern.compile(
            "(?i)\\b(?:DEACTIVATED|DEACTIVATION|NOT\\s+ACT(?:IVE)?|WITHDRAWN|SUSPENDED|CANCELLED)\\b");

    private static Notice notam(String x, AreaReader regions) {
        String q = tag(x, "Code23"), state = tag(x, "Code45");
        char group = q.isEmpty() ? ' ' : q.charAt(0);
        // CD, CN, LC: switched off or cancelled, so there is nothing to avoid
        boolean off = state.equals("CD") || state.equals("CN") || state.equals("CC");
        if (off || group != 'R' && group != 'W' && group != 'G' && group != 'A')
            return null;
        boolean mandatory = group == 'A' && MANDATORY.matcher(tag(x, "ItemE")).find()
                && !SWITCHED_OFF.matcher(tag(x, "ItemE")).find();
        if (group == 'A' && !state.equals("CA") && !state.equals("CS") && !state.equals("LT")
                && !mandatory)
            return null;
        String number = tag(x, "Number");
        String series = tag(x, "Series"), year = tag(x, "Year");
        if (!series.matches("[A-Z]") || !number.matches("\\d{1,4}") || !year.matches("\\d{2}"))
            return null;
        String from = tag(x, "NOF");
        String id = series + ("0000" + number).substring(number.length()) + "/" + year;
        String place = from.matches("[A-Z]{4}") ? from : "UK";
        Notice.Draft d = new Notice.Draft(Feed.UK, place + " " + id, place + " " + id);
        String text = tag(x, "ItemE");
        String about = ABOUT.get(q);
        if (about == null)
            about = mandatory ? "Transponder or radio mandatory zone"
                    : group == 'W' ? "Warning" : group == 'A' ? "Airspace change"
                    : group == 'G' ? "GPS problem" : "Restriction";
        d.place = about;
        d.kind = group == 'G' ? Notice.Kind.GPS_TEST : q.equals("WM") ? Notice.Kind.FIRING
                : group == 'R' ? Notice.Kind.RESTRICTION : Notice.Kind.WARNING;
        d.fromMs = time(tag(x, "StartValidity"));
        String end = tag(x, "EndValidity");
        d.toMs = end.startsWith("PERM") ? Schedule.FOREVER : time(end);
        d.hours = tag(x, "ItemD").replace('-', '\u2013');
        String low = tag(x, "ItemF"), high = tag(x, "ItemG");
        if (!low.isEmpty() || !high.isEmpty())
            d.vertical = (low.isEmpty() ? "SFC" : level(low)) + "\u2013"
                    + (high.isEmpty() ? "UNL" : level(high));
        else {
            String l = tag(x, "Lower"), h = tag(x, "Upper");
            if (l.matches("\\d{1,3}") && h.matches("\\d{1,3}"))
                d.vertical = (Integer.parseInt(l) == 0 ? "SFC" : "FL" + three(l)) + "\u2013"
                        + (h.equals("999") ? "UNL" : "FL" + three(h));
        }
        d.ceilingFt = feet(high);
        d.text = id + "  " + tag(x, "FIR") + " Q" + q + state + "\n"
                + (d.hours.isEmpty() ? "" : "Times: " + d.hours + "\n") + text;
        area(d, x, text.toUpperCase(Locale.US).replaceAll("\\s+", " "), group, regions);
        return d.build();
    }

    // ---- area -----------------------------------------------------------------

    private static final Pattern POINT = Pattern.compile("(?<![\\d.])(\\d{6}(?:\\.\\d+)?|\\d{4})([NS])"
            + "[ ,/]{0,2}(\\d{7}(?:\\.\\d+)?|\\d{5})([EW])\\b");
    private static final Pattern BETWEEN = Pattern.compile(
            "[\\s,;-]*(?:(?:AND|TO|THENCE|THEN|DIRECT|STRAIGHT LINE TO)\\s+)*");
    private static final Pattern RADIUS = Pattern.compile("\\b(\\d{1,3}(?:\\.\\d+)?) ?(NM|KM|M)"
            + " (?:RADIUS |RAD |EITHER SIDE )?(?:CENTRED |CENTERED )?(?:OF|ON|AROUND|FROM)"
            + "(?: A)?(?: POINT)?(?: PSN)?(?: AT)? $");
    private static final Pattern ARC = Pattern.compile("\\bARC\\b|CLOCKWISE|EITHER SIDE");

    private static void area(Notice.Draft d, String x, String text, char group,
            AreaReader regions) {
        LatLon centre = null;
        Matcher c = POINT.matcher(tag(x, "Coordinates"));
        if (c.find())
            centre = point(c);
        double nm = number(tag(x, "Radius"));

        // Jammers reach far beyond where they stand: the NOTAM's own circle is the area.
        if (group != 'G') {
            boolean ok = own(d, text) && !ARC.matcher(text).find();
            if (ok)
                return;
            d.areas.clear();
        }
        if (centre != null && nm > 0 && nm < 400) {
            d.areas.addAll(Outlines.circle(centre, nm));
            d.fit = Fit.PART;
            d.region = "the circle the NOTAM gives around the area";
            return;
        }
        // "UK REGISTERED AIR OPERATORS ARE RECOMMENDED NOT TO ENTER FIR BEIRUT (OLBB)"
        AreaReader.Area a = regions.read(text, "");
        if (a.fit != Fit.NONE) {
            d.areas.addAll(a.outlines);
            d.fit = a.fit;
            d.region = a.name;
        } else
            d.warnings.add("It gives no area that can be drawn: read the text.");
    }

    /** The outlines and circles in the text itself; false if there are none, or some can't be drawn. */
    private static boolean own(Notice.Draft d, String text) {
        Matcher m = POINT.matcher(text);
        List<LatLon> group = new ArrayList<>();
        int start = 0, end = 0;
        boolean ok = true;
        while (true) {
            boolean more = m.find();
            if (!group.isEmpty() && (!more || m.start() - end > 40
                    || !BETWEEN.matcher(text.substring(end, m.start())).matches())) {
                if (group.size() == 1) {
                    Matcher r = RADIUS.matcher(text.substring(Math.max(0, start - 60), start));
                    if (r.find()) {
                        double v = number(r.group(1));
                        d.areas.addAll(Outlines.circle(group.get(0), r.group(2).equals("NM") ? v
                                : r.group(2).equals("KM") ? v / 1.852 : v / 1852));
                    } // else a position in passing
                } else {
                    List<List<LatLon>> r = group.size() < 3
                            ? new ArrayList<List<LatLon>>() : Outlines.ring(group);
                    ok &= !r.isEmpty();
                    d.areas.addAll(r);
                }
                group = new ArrayList<>();
            }
            if (!more)
                break;
            if (group.isEmpty())
                start = m.start();
            group.add(point(m));
            end = m.end();
        }
        d.fit = Fit.COORDINATES;
        return ok && !d.areas.isEmpty();
    }

    private static LatLon point(Matcher m) {
        return Outlines.point(Outlines.angle(m.group(1), 2), m.group(2),
                Outlines.angle(m.group(3), 3), m.group(4));
    }

    // ---- fields -----------------------------------------------------------------

    /** "2701040900", UTC. */
    private static long time(String s) {
        return !s.matches("\\d{10}") ? 0 : ZoneBulletins.utc(
                2000 + Integer.parseInt(s.substring(0, 2)), Integer.parseInt(s.substring(2, 4)),
                Integer.parseInt(s.substring(4, 6)), Integer.parseInt(s.substring(6, 8)),
                Integer.parseInt(s.substring(8, 10)));
    }

    private static double number(String s) {
        return s.matches("\\d{1,4}(?:\\.\\d{1,6})?") ? Double.parseDouble(s) : 0;
    }

    private static final Pattern FEET = Pattern.compile("^(\\d{1,5}) ?FT(?: (AMSL|AGL))?.*");

    private static String level(String s) {
        Matcher m = FEET.matcher(s);
        return !m.matches() ? s : String.format(Locale.US, "%,d ft", Integer.parseInt(m.group(1)))
                + (m.group(2) == null ? "" : m.group(2).equals("AMSL") ? " MSL" : " AGL");
    }

    private static double feet(String s) {
        Matcher m = FEET.matcher(s);
        if (m.matches())
            return Integer.parseInt(m.group(1));
        return s.matches("FL ?\\d{2,3}") ? Integer.parseInt(s.replaceAll("\\D", "")) * 100.0
                : Double.NaN;
    }

    private static String three(String s) {
        return ("000" + s).substring(s.length());
    }

    /** The text of the first element with this name; empty if there is none. */
    private static String tag(String x, String name) {
        int a = x.indexOf("<" + name + ">");
        if (a < 0)
            return "";
        a += name.length() + 2;
        int b = x.indexOf("</" + name + ">", a);
        return b < 0 ? "" : x.substring(a, b).replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'").replace("&#13;", "")
                .replace("&amp;", "&").trim();
    }
}
