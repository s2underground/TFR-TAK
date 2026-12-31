package com.atakmap.android.tfr.plugin.core.region;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.region.Regions.Kind;
import com.atakmap.android.tfr.plugin.core.region.Regions.Region;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the area a notice describes in words, so that it can be shown on the
 * map: whole flight information regions and countries, the overwater part of
 * them, a named sea, a distance from a boundary or a point, and limits such as
 * "south of 191000N". It works on any notice's wording, not on a list of
 * today's notices.
 *
 * <p>Every result says how good it is ({@link Fit}). When a notice says it
 * covers only part of a region and the limits can't be read, the whole region
 * comes back as {@link Fit#PART}: too much is shown, and said to be so,
 * rather than nothing.
 */
public final class AreaReader {

    /** How an area on the map relates to the notice's words. */
    public enum Fit {
        /** From coordinates in the text. */
        COORDINATES,
        /** The whole region it names, from the bundled outlines. */
        REGION,
        /** Worked out from the region it names and the limits it gives. */
        LIMITS,
        /** The notice covers only part of what is shown. */
        PART,
        /** No area found. */
        NONE
    }

    /** The area found. */
    public static final class Area {
        public final Fit fit;
        public final List<List<LatLon>> outlines;
        /** "Kabul FIR (OAKX)", "Cuba"; empty for none. */
        public final String name;

        Area(Fit fit, List<List<LatLon>> outlines, String name) {
            this.fit = fit;
            this.outlines = outlines;
            this.name = name;
        }
    }

    private static final Area NOTHING = new Area(Fit.NONE, new ArrayList<List<LatLon>>(), "");
    /** Most separate pieces drawn for one notice. */
    static final int MAX_PIECES = 24;
    /** Longer texts are cut; the longest real one has under 5,000 letters, and says where first. */
    private static final int MAX_TEXT = 10_000;
    private static final int MAX_DISTANCES = 8;

    private final Regions regions;
    /** Upper-case name to country; longer names are tried first. */
    private final Map<String, Region> countries = new LinkedHashMap<>();
    private final Map<String, List<Region>> seas = new LinkedHashMap<>();
    private final Map<String, Region> firNames = new LinkedHashMap<>();
    private final Pattern country, sea, firName;

    public AreaReader(Regions regions) {
        this.regions = regions;
        for (Region r : regions.all())
            for (String n : r.names) {
                if (r.kind == Kind.COUNTRY && !countries.containsKey(n))
                    countries.put(n, r);
                else if (r.kind == Kind.FIR && !firNames.containsKey(n))
                    firNames.put(n, r);
                else if (r.kind == Kind.SEA) {
                    if (!seas.containsKey(n))
                        seas.put(n, new ArrayList<Region>());
                    seas.get(n).add(r);
                }
            }
        country = anyOf(new ArrayList<>(countries.keySet()), "\\b", "\\b");
        sea = anyOf(new ArrayList<>(seas.keySet()), "\\b", "\\b");
        firName = anyOf(new ArrayList<>(firNames.keySet()), "\\b",
                " (?:OCEANIC )?(?:FLIGHT INFORMATION REGION|FIR|UIR)S?\\b");
    }

    /** A pattern for any of these names, the longest first; null for none. */
    private static Pattern anyOf(List<String> names, String before, String after) {
        if (names.isEmpty())
            return null;
        java.util.Collections.sort(names, new java.util.Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return a.length() != b.length() ? b.length() - a.length() : a.compareTo(b);
            }
        });
        StringBuilder b = new StringBuilder(before).append("(");
        for (int i = 0; i < names.size(); i++)
            b.append(i == 0 ? "" : "|").append(Pattern.quote(names.get(i)));
        return Pattern.compile(b.append(")").append(after).toString());
    }

    // ---- the words that describe the area ---------------------------------

    private static final Pattern END = Pattern.compile("\\bA ?\\. ?APPLICABILITY\\b"
            + "|\\bTHIS NOTAM APPLIES\\b|\\bREFER TO\\b|\\b14 CFR\\b|\\bTITLE 14\\b"
            + "|\\bPERMITTED OPERATIONS\\b");
    private static final Pattern ORDER = Pattern.compile(
            "\\b(?:THOSE PERSONS|U\\.? ?S\\.? OPERATORS ARE)\\b");
    /** "…, WHICH PROHIBITS … IN THE TEHRAN FIR (OIIX), REMAINS IN EFFECT". */
    private static final Pattern OTHER = Pattern.compile(
            "\\b(?:NOTAM KICZ|KICZ|SFAR|SPECIAL FEDERAL)\\b[^.]*(?:\\.\\s*\\d[^.]*)?"
                    + "\\bREMAINS? IN EFFECT\\b");
    private static final Pattern WHY = Pattern.compile("\\b(?:DUE TO|BECAUSE OF)\\b");

    /**
     * The part of the text that says where: the order itself, without who it
     * applies to, why, and what other notices say.
     */
    static String where(String flat) {
        String s = flat;
        Matcher m = END.matcher(s);
        if (m.find())
            s = s.substring(0, m.start());
        s = OTHER.matcher(s).replaceAll(" ");
        return s;
    }

    private static String order(String where) {
        Matcher m = ORDER.matcher(where);
        if (!m.find())
            return cut(where);
        return cut(where.substring(m.start()));
    }

    private static String cut(String s) {
        Matcher m = WHY.matcher(s);
        return m.find() ? s.substring(0, m.start()) : s;
    }

    // ---- reading ----------------------------------------------------------

    /** "(OAKX)", "(OSTT FIR)", "(FIR OYSC)", "(BAHRAIN FIR - OBBB)", "FIR OAKX". */
    private static final Pattern CODE = Pattern.compile(
            "\\b([A-Z]{4})(?: FIR| UIR)? ?\\)|\\bFIR ([A-Z]{4})\\b");
    private static final Pattern WITHIN = Pattern.compile(
            "\\bWITHIN (\\d{1,3}) ?(NM|NAUTICAL MILES?|KM|KILOMETERS?|MILES?)\\b(?: \\(\\w+\\))? (?:OF|FROM)\\b");
    private static final String P = "(\\d{6}|\\d{4})([NS]) ?[,/]? ?(\\d{7}|\\d{5})([EW])\\b";
    private static final Pattern POINT_AFTER = Pattern.compile("^ ?(?:POINT |THE POINT )?" + P);
    private static final Pattern SIDE = Pattern.compile(
            "\\b(NORTH|SOUTH|EAST|WEST) OF (?:LATITUDE |LONGITUDE )?"
                    + "(\\d{4,7}|\\d{1,3})(?: ?\\u00b0| DEG(?:REES)?)? ?"
                    + "([NSEW])(?:ORTH|OUTH|AST|EST)?\\b");
    private static final Pattern MERIDIANS = Pattern.compile("\\bBETWEEN (?:LONGITUDES? )?"
            + "(\\d{5,7}) ?([EW]) AND (\\d{5,7}) ?([EW])\\b");
    private static final Pattern PARALLELS = Pattern.compile("\\bBETWEEN (?:LATITUDES? )?"
            + "(\\d{4,6}) ?([NS]) AND (\\d{4,6}) ?([NS])\\b");
    private static final Pattern BORDER = Pattern.compile("\\bBETWEEN THE ([A-Z ]+?) ?/ ?([A-Z ]+?)"
            + " BORDER AND (?:LONGITUDE )?(\\d{5,7}) ?([EW])\\b");
    private static final Pattern PARTLY = Pattern.compile(
            "\\b(?:SPECIFIED|CERTAIN) (?:AREAS?|PORTIONS?|PARTS?)\\b|\\bPORTIONS? OF\\b|\\bPARTS? OF\\b"
                    + "|\\bEXCEPT\\b|\\bPROVINCES?\\b|\\bEXCLUDING\\b|\\bRADIAL\\b|\\bAIRWAYS?\\b|\\bTRIANGLE\\b");
    private static final Pattern OVERWATER = Pattern.compile(
            "\\bOVER ?WATER ?(?:AREAS?|AIRSPACE)?|\\bINTERNATIONAL WATERS\\b");
    private static final Pattern NUMBERS = Pattern.compile(
            "\\b\\d{4,7} ?[NSEW]\\b|\\b\\d+ ?(?:NM|NAUTICAL|KM)\\b");

    /**
     * The area a notice's text describes.
     *
     * @param flat the text in upper case with single spaces
     * @param heading what it is listed under ("Cuba"), the last resort
     */
    public Area read(String flat, String heading) {
        if (regions.isEmpty())
            return NOTHING;
        String where = where(flat.length() > MAX_TEXT ? flat.substring(0, MAX_TEXT) : flat);
        Area a = readOrder(order(where));
        if (a == null)
            a = readOrder(cut(where));
        if (a == null) {
            // Nothing recognised in the text: where it is listed.
            List<Region> rs = named(heading.toUpperCase(Locale.US));
            if (rs.isEmpty())
                return NOTHING;
            a = whole(rs, Fit.PART);
        }
        return a;
    }

    /** One statement; null if it names no region this knows. */
    private Area readOrder(String s) {
        List<Region> base = new ArrayList<>();
        List<Region> near = new ArrayList<>();
        double nm = Double.NaN;
        LatLon centre = null;
        boolean alsoCentre = false;
        String rest = s;

        Matcher m = WITHIN.matcher(s);
        for (int i = 0; i < MAX_DISTANCES && m.find(); i++) {
            double d = Integer.parseInt(m.group(1)) * (m.group(2).startsWith("K") ? 1 / 1.852 : 1);
            Matcher p = POINT_AFTER.matcher(s.substring(m.end()).trim());
            if (p.find()) {
                LatLon c = point(p);
                if (c == null || centre != null)
                    continue;
                centre = c;
                nm = d;
                alsoCentre = s.substring(0, m.start()).trim().endsWith("AND");
                rest = rest.replace(s.substring(m.start(), m.end()), " ").replace(p.group().trim(),
                        " ");
                continue;
            }
            List<Region> t = firs(s.substring(m.end()));
            if (!t.isEmpty() && near.isEmpty()) {
                near = t;
                nm = d;
                base = firs(s.substring(0, m.start()));
                rest = s.substring(0, m.start());
            }
        }
        boolean toBoundary = !near.isEmpty();
        if (!toBoundary)
            base = firs(s);
        Matcher over = OVERWATER.matcher(s);
        boolean water = over.find();
        List<Region> waters = seas(s);
        Region inside = null;
        if (base.isEmpty() && !toBoundary)
            base = land(s, false);
        else if (!base.isEmpty()) {
            // "FIR KHARTOUM (HSSS) OVER THE TERRITORY OF SUDAN",
            // "MALI AIRSPACE, FIR NIAMEY (DRRR) AND FIR DAKAR (GOOO)"
            List<Region> c = land(s, true);
            Matcher o = OVER_LAND.matcher(s);
            if (c.size() == 1 && (base.size() > 1 || o.find()))
                inside = c.get(0);
        }

        // limits by latitude and longitude
        double[] box = { -90, -180, 90, 180 };
        boolean limited = false;
        m = SIDE.matcher(rest);
        while (m.find()) {
            double v = degrees(m.group(2), m.group(3));
            if (Double.isNaN(v))
                continue;
            char side = m.group(1).charAt(0);
            boolean lat = "NS".contains(m.group(3));
            if (lat != (side == 'N' || side == 'S'))
                continue;
            limit(box, side, v);
            limited = true;
            rest = rest.replace(m.group(), " ");
        }
        m = MERIDIANS.matcher(rest);
        if (m.find()) {
            double a = degrees(m.group(1), m.group(2)), b = degrees(m.group(3), m.group(4));
            if (!Double.isNaN(a + b)) {
                limit(box, 'E', Math.min(a, b));
                limit(box, 'W', Math.max(a, b));
                limited = true;
                rest = rest.replace(m.group(), " ");
            }
        }
        m = PARALLELS.matcher(rest);
        if (m.find()) {
            double a = degrees(m.group(1), m.group(2)), b = degrees(m.group(3), m.group(4));
            if (!Double.isNaN(a + b)) {
                limit(box, 'N', Math.min(a, b));
                limit(box, 'S', Math.max(a, b));
                limited = true;
                rest = rest.replace(m.group(), " ");
            }
        }
        m = BORDER.matcher(rest);
        if (m.find() && base.size() == 1) {
            // The side of the meridian where the neighbour is.
            Region a = countries.get(m.group(1).trim()), b = countries.get(m.group(2).trim());
            Region other = a == base.get(0) ? b : a;
            double v = degrees(m.group(3), m.group(4));
            if (other != null && !Double.isNaN(v)) {
                limit(box, middle(other) > v ? 'E' : 'W', v);
                limited = true;
                rest = rest.replace(m.group(), " ");
            }
        }

        if (base.isEmpty() && !toBoundary && centre == null && !(water && !waters.isEmpty()))
            return waters.isEmpty() ? null : whole(waters, Fit.PART);
        boolean partly = PARTLY.matcher(rest).find();
        boolean unread = NUMBERS.matcher(rest).find();
        boolean cut = limited || toBoundary || centre != null || water || inside != null;
        if (!cut)
            return whole(base, partly || unread ? Fit.PART : Fit.REGION);

        List<Region> frame = !base.isEmpty() ? base : toBoundary ? near : waters;
        Mask r = null;
        double[] f = bounds(frame);
        if (base.isEmpty() && toBoundary)
            f = grow(f, nm);
        if (frame.isEmpty())
            f = grow(new double[] { centre.lat, centre.lon, centre.lat, centre.lon }, nm);
        // Only what the limits leave matters: a finer grid.
        if (centre != null && !alsoCentre) {
            double[] c = grow(new double[] { centre.lat, centre.lon, centre.lat, centre.lon }, nm);
            f = new double[] { Math.max(f[0], c[0]), Math.max(f[1], c[1]), Math.min(f[2], c[2]),
                    Math.min(f[3], c[3]) };
        }
        if (f[2] <= f[0] || f[3] <= f[1])
            return base.isEmpty() ? null : whole(base, Fit.PART);
        r = new Mask(f[0], f[1], f[2], f[3]);
        if (base.isEmpty())
            r.fill();
        else
            for (Region b : base)
                r.or(r.blank().add(b));
        if (inside != null)
            r.and(r.blank().add(inside));
        Mask all = r.copy();
        if (water) {
            if (regions.land() != null)
                r.minus(r.blank().add(regions.land()));
            if (!waters.isEmpty()) {
                Mask w = r.blank();
                for (Region x : waters)
                    w.or(r.blank().add(x));
                r.and(w);
            }
        }
        if (toBoundary) {
            // The target has to be on the grid to be measured from.
            double[] g = grow(f, nm);
            Mask t = new Mask(g[0], g[1], g[2], g[3]);
            Mask u = t.blank();
            for (Region x : near)
                u.or(t.blank().add(x));
            r.keep(u.within(nm));
        }
        if (limited)
            r.clip(box[0], box[1], box[2], box[3]);
        if (centre != null) {
            Mask c = r.blank().add(centre, nm);
            if (alsoCentre && (limited || water || toBoundary))
                r.or(c.and(all));
            else
                r.and(c);
        }
        List<List<LatLon>> o = r.outlines(MAX_PIECES);
        if (o.isEmpty()) // the words and the outlines disagree: show the region they name
            return base.isEmpty() ? null : whole(base, Fit.PART);
        // "PORTION" is explained by limits that were read; numbers left over are not.
        boolean part = unread || partly && inside != null && !limited;
        return new Area(part ? Fit.PART : Fit.LIMITS, split(o), inside != null
                ? name(java.util.Collections.singletonList(inside)) : name(!base.isEmpty() ? base
                        : toBoundary ? near : waters));
    }

    // ---- names ------------------------------------------------------------

    /** The flight information regions a text names, by code or else by name. */
    private List<Region> firs(String s) {
        List<Region> out = new ArrayList<>();
        Matcher m = CODE.matcher(s);
        while (m.find())
            add(out, regions.fir(m.group(1) != null ? m.group(1) : m.group(2)));
        if (out.isEmpty() && firName != null) {
            m = firName.matcher(s);
            while (m.find())
                add(out, firNames.get(m.group(1)));
        }
        return out;
    }

    private static final Pattern OF_LAND = Pattern.compile("\\b(?:TERRITORY AND AIRSPACE OF"
            + "|TERRITORY OF|AIRSPACE OF|AIRSPACE OVER|AIRSPACE ABOVE|OVER|WITHIN|IN)"
            + " (?:THE )?");
    private static final Pattern OVER_LAND = Pattern.compile("\\bOVER THE TERRITORY OF\\b");
    private static final Pattern LAND_AIRSPACE = Pattern.compile("^ AIRSPACE\\b");
    private static final Pattern MORE_LAND = Pattern.compile("^(?:,|,? AND|/) ?(?:THE )?");

    /** "IN THE KUWAIT FLIGHT INFORMATION REGION (FIR) (OKAC)" names no country. */
    private static final Pattern FIR_AFTER = Pattern.compile("^ (?:OCEANIC |UPPER )?"
            + "(?:FLIGHT INFORMATION|INFORMATION REGION|FIR\\b|UIR\\b|\\([A-Z]{4}\\))");

    /**
     * The countries named after "territory and airspace of", "in", "over"...
     *
     * @param besideFirs names of flight information regions are not countries
     */
    private List<Region> land(String s, boolean besideFirs) {
        List<Region> out = new ArrayList<>();
        if (country == null)
            return out;
        Matcher m = OF_LAND.matcher(s);
        int at = 0;
        while (m.find(at)) {
            at = m.end();
            Matcher c = country.matcher(s);
            c.region(at, s.length());
            while (c.lookingAt()) {
                at = c.end();
                if (!besideFirs || !FIR_AFTER.matcher(s.substring(at)).find())
                    add(out, countries.get(c.group(1)));
                Matcher more = MORE_LAND.matcher(s.substring(at));
                if (!more.find())
                    break;
                c.region(at + more.end(), s.length());
            }
        }
        if (out.isEmpty()) { // "MALI AIRSPACE"
            Matcher c = country.matcher(s);
            while (c.find())
                if (LAND_AIRSPACE.matcher(s.substring(c.end())).find())
                    add(out, countries.get(c.group(1)));
        }
        return out;
    }

    private List<Region> seas(String s) {
        List<Region> out = new ArrayList<>();
        if (sea == null)
            return out;
        Matcher m = sea.matcher(s);
        while (m.find())
            for (Region r : seas.get(m.group(1)))
                add(out, r);
        return out;
    }

    /** What a heading names: "Cuba", "Persian Gulf and Gulf of Oman", "Pyongyang FIR (ZKKP)". */
    private List<Region> named(String s) {
        List<Region> out = firs(s);
        if (out.isEmpty() && country != null) {
            Matcher m = country.matcher(s);
            while (m.find())
                add(out, countries.get(m.group(1)));
        }
        return out.isEmpty() ? seas(s) : out;
    }

    private static void add(List<Region> out, Region r) {
        if (r != null && !out.contains(r))
            out.add(r);
    }

    /** "Kabul FIR (OAKX)", "Cuba", "Lviv, Kyiv, Dnipro + 3 more FIRs". */
    static String name(List<Region> rs) {
        StringBuilder b = new StringBuilder();
        int shown = rs.size() > 4 ? 3 : rs.size();
        for (int i = 0; i < shown; i++) {
            Region r = rs.get(i);
            b.append(i == 0 ? "" : ", ").append(r.names.isEmpty() ? r.key : title(r.name()));
            if (r.kind == Kind.FIR && rs.size() == 1)
                b.append(r.name().endsWith("UIR") ? "" : " FIR").append(
                        r.name().equals(r.key) ? "" : " (" + r.key + ")");
        }
        if (rs.size() > shown)
            b.append(" + ").append(rs.size() - shown).append(" more");
        if (rs.size() > 1 && rs.get(0).kind == Kind.FIR)
            b.append(" FIRs");
        return b.toString();
    }

    /** "PORT-AU-PRINCE" to "Port-Au-Prince", "CENTRAL AMERICAN" to "Central American". */
    static String title(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (String w : s.split("(?<=[ -])")) {
            boolean small = b.length() > 0 && Arrays.asList("OF", "AND", "THE").contains(w.trim());
            b.append(small ? w.toLowerCase(Locale.US)
                    : w.equals("UIR") ? w : w.substring(0, 1) + w.substring(1).toLowerCase(Locale.US));
        }
        return b.toString();
    }

    // ---- numbers ----------------------------------------------------------

    private static LatLon point(Matcher m) {
        double lat = degrees(m.group(1), m.group(2)), lon = degrees(m.group(3), m.group(4));
        return Double.isNaN(lat) || Double.isNaN(lon) ? null : new LatLon(lat, lon);
    }

    /** DDMM[SS]N, DDDMM[SS]E, or whole degrees; NaN if it isn't one. */
    static double degrees(String s, String side) {
        boolean lat = side.equals("N") || side.equals("S");
        int dd = lat ? 2 : 3, n = s.length();
        double v;
        if (n <= 3)
            v = Integer.parseInt(s);
        else if (n == dd + 2 || n == dd + 4) {
            int min = Integer.parseInt(s.substring(dd, dd + 2));
            int sec = n == dd + 4 ? Integer.parseInt(s.substring(dd + 2)) : 0;
            if (min > 59 || sec > 59)
                return Double.NaN;
            v = Integer.parseInt(s.substring(0, dd)) + min / 60.0 + sec / 3600.0;
        } else
            return Double.NaN;
        if (v > (lat ? 90 : 180))
            return Double.NaN;
        return side.equals("S") || side.equals("W") ? -v : v;
    }

    /** Keeps the side of a line: {south, west, north, east}. */
    private static void limit(double[] box, char side, double v) {
        switch (side) {
            case 'N':
                box[0] = Math.max(box[0], v);
                break;
            case 'S':
                box[2] = Math.min(box[2], v);
                break;
            case 'E':
                box[1] = Math.max(box[1], v);
                break;
            default:
                box[3] = Math.min(box[3], v);
        }
    }

    // ---- shapes -----------------------------------------------------------

    private static double[] bounds(List<Region> rs) {
        double[] b = { 90, 180, -90, -180 };
        for (Region r : rs)
            for (float[] p : r.rings)
                for (int i = 0; i < p.length; i += 2) {
                    b[0] = Math.min(b[0], p[i + 1]);
                    b[1] = Math.min(b[1], p[i]);
                    b[2] = Math.max(b[2], p[i + 1]);
                    b[3] = Math.max(b[3], p[i]);
                }
        return b;
    }

    private static double[] grow(double[] b, double nm) {
        double s = Math.max(-90, b[0] - nm / 60), n = Math.min(90, b[2] + nm / 60);
        double k = Math.max(0.05, Math.cos(Math.toRadians(Math.max(Math.abs(s), Math.abs(n)))));
        return new double[] { s, Math.max(-180, b[1] - nm / 60 / k), n,
                Math.min(180, b[3] + nm / 60 / k) };
    }

    private static double middle(Region r) {
        double[] b = bounds(java.util.Collections.singletonList(r));
        return (b[1] + b[3]) / 2;
    }

    /** The bundled outlines as they are; several regions stay separate. */
    private Area whole(List<Region> rs, Fit fit) {
        List<Region> use = new ArrayList<>(rs);
        // An upper region over regions that are all named adds nothing but a second line.
        for (Region r : rs)
            if (r.name().endsWith(" UIR") && rs.size() > 1)
                use.remove(r);
        List<List<LatLon>> out = new ArrayList<>();
        for (Region r : use) {
            List<float[]> rings = new ArrayList<>(Arrays.asList(r.rings));
            java.util.Collections.sort(rings, new java.util.Comparator<float[]>() {
                @Override
                public int compare(float[] a, float[] b) {
                    return Double.compare(Math.abs(area(b)), Math.abs(area(a)));
                }
            });
            int n = 0;
            for (float[] p : rings) {
                if (area(p) <= 0 || n++ >= MAX_PIECES)
                    continue; // a hole, or one island too many
                List<LatLon> o = new ArrayList<>(p.length / 2);
                for (int i = 0; i < p.length; i += 2)
                    o.add(new LatLon(p[i + 1], p[i]));
                out.add(o);
            }
        }
        return new Area(fit, split(out), name(use));
    }

    private static List<List<LatLon>> split(List<List<LatLon>> rings) {
        List<List<LatLon>> out = new ArrayList<>();
        for (List<LatLon> r : rings)
            out.add(Lines.split(r));
        return out;
    }

    private static double area(float[] r) {
        double a = 0;
        for (int i = 0; i < r.length; i += 2) {
            int j = (i + 2) % r.length;
            a += (double) r[i] * r[j + 1] - (double) r[j] * r[i + 1];
        }
        return a / 2;
    }
}
