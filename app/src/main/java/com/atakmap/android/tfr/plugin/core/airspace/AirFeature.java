package com.atakmap.android.tfr.plugin.core.airspace;

import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.json.JSONArray;
import com.atakmap.android.tfr.plugin.core.json.JSONException;
import com.atakmap.android.tfr.plugin.core.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * One permanent airspace area from the FAA's feature services (1.2): its
 * outline rings, what it is, its vertical limits and the details shown when
 * it is tapped. Parsed from the services' GeoJSON pages, defensively: anything
 * malformed is skipped, and sizes are capped.
 */
public final class AirFeature {

    /** Largest page accepted (whole-layer pages can be large). */
    public static final int MAX_BYTES = 24 * 1024 * 1024;
    static final int MAX_FEATURES = 5000;
    static final int MAX_POINTS = 600000;

    /** Map ids of airspace areas start with this. */
    public static final String UID_PREFIX = "tfrtak-air-";

    /** A stadium's game-day restriction radius: 3 NM. */
    static final double STADIUM_RADIUS_M = 3 * Geo.METERS_PER_NM;

    public final AirLayer layer;
    public final String uid;
    public final String name;
    /** What kind of area this is, in plain words. */
    public final String kind;
    /** Floor to ceiling, as published ("" when not published). */
    public final String vertical;
    /** "Label: value" lines for the detail page. */
    public final List<String> details;
    public final List<List<LatLon>> rings;
    public final int stroke;
    public final int fill;
    public final double south;
    public final double west;
    public final double north;
    public final double east;

    AirFeature(AirLayer layer, String uid, String name, String kind,
            String vertical, List<String> details, List<List<LatLon>> rings,
            int stroke, int fill) {
        this.layer = layer;
        this.uid = uid;
        this.name = name;
        this.kind = kind;
        this.vertical = vertical;
        this.details = Collections.unmodifiableList(details);
        this.rings = Collections.unmodifiableList(rings);
        this.stroke = stroke;
        this.fill = fill;
        double s = 90, w = 180, n = -90, e = -180;
        for (List<LatLon> r : rings) {
            for (LatLon p : r) {
                s = Math.min(s, p.lat);
                n = Math.max(n, p.lat);
                w = Math.min(w, p.lon);
                e = Math.max(e, p.lon);
            }
        }
        this.south = s;
        this.west = w;
        this.north = n;
        this.east = e;
    }

    /** True if the area's bounding box touches the given box. */
    public boolean intersects(double s, double w, double n, double e) {
        return north >= s && south <= n && east >= w && west <= e;
    }

    /** The larger side of the bounding box, in metres (rough). */
    public double extentM() {
        double mid = Math.cos(Math.toRadians((north + south) / 2));
        return Math.max(north - south, (east - west) * mid) * 111320.0;
    }

    public LatLon center() {
        return new LatLon((north + south) / 2, (east + west) / 2);
    }

    public static final class ParseException extends Exception {
        public ParseException(String m) {
            super(m);
        }
    }

    /** One page of a layer: its areas, and whether the server has more. */
    public static final class Page {
        public final List<AirFeature> features;
        public final boolean more;

        Page(List<AirFeature> features, boolean more) {
            this.features = Collections.unmodifiableList(features);
            this.more = more;
        }
    }

    /**
     * Parses one GeoJSON page. {@code uidBase} makes the map ids unique per
     * layer and page (e.g. "PROHIBITED-0-0"); each area gets "-index".
     */
    public static Page parse(byte[] json, AirLayer layer, String uidBase)
            throws ParseException {
        if (json == null || json.length > MAX_BYTES) {
            throw new ParseException("missing or too large");
        }
        try {
            JSONObject root = new JSONObject(new String(json, StandardCharsets.UTF_8));
            if (root.has("error")) {
                throw new ParseException("FAA server error");
            }
            JSONArray arr = root.optJSONArray("features");
            if (arr == null) {
                throw new ParseException("no features");
            }
            JSONObject props = root.optJSONObject("properties");
            boolean more = root.optBoolean("exceededTransferLimit", false)
                    || (props != null && props.optBoolean("exceededTransferLimit", false));
            List<AirFeature> out = new ArrayList<>();
            int points = 0;
            for (int i = 0; i < arr.length() && i < MAX_FEATURES; i++) {
                JSONObject f = arr.optJSONObject(i);
                if (f == null) {
                    continue;
                }
                JSONObject p = f.optJSONObject("properties");
                if (p == null) {
                    p = new JSONObject();
                }
                List<List<LatLon>> rings = rings(f.optJSONObject("geometry"), layer);
                if (rings.isEmpty()) {
                    continue;
                }
                for (List<LatLon> r : rings) {
                    points += r.size();
                }
                if (points > MAX_POINTS) {
                    continue;
                }
                out.add(make(layer, UID_PREFIX + uidBase + "-" + i, p, rings));
            }
            return new Page(out, more);
        } catch (JSONException e) {
            throw new ParseException("not JSON");
        }
    }

    /**
     * Outer rings only: holes are not drawn (outlines are what matter here).
     * But the boundary layers' second rings are not holes: the server gives
     * the part across 180° that way.
     */
    private static List<List<LatLon>> rings(JSONObject g, AirLayer layer) {
        List<List<LatLon>> out = new ArrayList<>();
        if (g == null) {
            return out;
        }
        String type = g.optString("type", "");
        JSONArray c = g.optJSONArray("coordinates");
        if (c == null) {
            return out;
        }
        if ("Point".equals(type)) {
            LatLon p = point(c);
            if (p != null && layer == AirLayer.STADIUMS) {
                out.add(circle(p, STADIUM_RADIUS_M, 48));
            }
        } else if ("Polygon".equals(type)) {
            boolean all = layer == AirLayer.ADIZ || layer == AirLayer.FIR;
            for (int i = 0; i < (all ? Math.min(c.length(), 500) : 1); i++) {
                List<LatLon> r = ring(c.optJSONArray(i));
                if (r != null) {
                    out.add(r);
                }
            }
        } else if ("MultiPolygon".equals(type)) {
            for (int i = 0; i < c.length() && i < 500; i++) {
                JSONArray poly = c.optJSONArray(i);
                List<LatLon> r = poly == null ? null : ring(poly.optJSONArray(0));
                if (r != null) {
                    out.add(r);
                }
            }
        }
        return out;
    }

    private static List<LatLon> ring(JSONArray a) {
        if (a == null || a.length() < 4 || a.length() > 50000) {
            return null;
        }
        List<LatLon> r = new ArrayList<>(a.length());
        for (int i = 0; i < a.length(); i++) {
            LatLon p = point(a.optJSONArray(i));
            if (p == null) {
                return null;
            }
            r.add(p);
        }
        // GeoJSON repeats the first point at the end; the map closes rings itself.
        if (r.size() > 3 && r.get(0).equals(r.get(r.size() - 1))) {
            r.remove(r.size() - 1);
        }
        return r.size() >= 3 ? r : null;
    }

    /** GeoJSON order is [lon, lat]. */
    private static LatLon point(JSONArray a) {
        if (a == null || a.length() < 2) {
            return null;
        }
        LatLon p = new LatLon(a.optDouble(1, Double.NaN), a.optDouble(0, Double.NaN));
        return p.isValid() ? p : null;
    }

    static List<LatLon> circle(LatLon c, double radiusM, int n) {
        List<LatLon> r = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            r.add(Geo.destination(c, i * 360.0 / n, radiusM));
        }
        return r;
    }

    private static AirFeature make(AirLayer layer, String uid, JSONObject p,
            List<List<LatLon>> rings) {
        List<String> d = new ArrayList<>();
        String name = s(p, "NAME");
        String vertical = vertical(p);
        String kind;
        int stroke = layer.stroke;
        int fill = layer.fill;
        String type = s(p, "TYPE_CODE");
        String local = s(p, "LOCAL_TYPE");
        switch (layer) {
            case PROHIBITED:
                kind = "Prohibited area: no flight without permission";
                break;
            case SPECIAL_RULES:
                kind = local.equals("SFRA") ? "Special flight rules area"
                        : "Special air traffic rules";
                break;
            case DEFENSE:
                kind = local.equals("NDA_TFR")
                        ? "National defense airspace (active by NOTAM)"
                        : "National security area: avoid flight below the ceiling";
                break;
            case RESTRICTED:
                kind = type.equals("D") ? "Danger area" : "Restricted area";
                break;
            case MOA_W_A:
                kind = type.equals("MOA") ? "Military operations area"
                        : type.equals("W") ? "Warning area" : "Alert area";
                break;
            case CLASS_BCD: {
                String cls = s(p, "CLASS");
                kind = "Class " + (cls.isEmpty() ? "?" : cls) + " airspace";
                stroke = "C".equals(cls) ? 0xFFC25BB8 : 0xFF4F8FD9;
                break;
            }
            case ADIZ:
                add(d, "Country", s(p, "COUNTRY"));
                d.add("To fly in or through it: a flight plan, two-way radio and a "
                        + "transponder with altitude reporting, or you may be intercepted "
                        + "(U.S.: 14 CFR part 99).");
                kind = "Air defense identification zone";
                break;
            case FIR:
                add(d, "Region", s(p, "IDENT"));
                add(d, "Country", s(p, "COUNTRY"));
                kind = "Flight information region";
                break;
            case ARTCC:
                if (!s(p, "IDENT").isEmpty()) {
                    d.add("Center: " + s(p, "IDENT"));
                }
                kind = "Air route traffic control center (low altitude)";
                vertical = "";
                break;
            case UAS_GRID: {
                int ceil = p.optInt("CEILING", -1);
                String apt = s(p, "APT1_NAME");
                String id = s(p, "APT1_FAAID");
                name = ceil < 0 ? "Drone ceiling unknown"
                        : "Drone ceiling " + ceil + " ft AGL";
                kind = "FAA UAS facility map";
                vertical = ceil < 0 ? "" : "Up to " + ceil + " ft AGL with authorization";
                if (!apt.isEmpty()) {
                    d.add("Airport: " + apt + (id.isEmpty() ? "" : " (" + id + ")"));
                }
                d.add(p.optInt("APT1_LAANC", 0) == 1
                        ? "Authorization: LAANC available (instant, through an approved app)"
                        : "Authorization: through FAA DroneZone (no LAANC here)");
                d.add("Part 107 pilots need authorization to fly here; the number is "
                        + "the most the FAA will normally approve.");
                stroke = ceil == 0 ? 0xFFD9615A
                        : ceil <= 100 ? 0xFFE08A3C
                        : ceil <= 300 ? 0xFFD9C441 : 0xFF4F8FD9;
                fill = (stroke & 0x00FFFFFF) | (ceil == 0 ? 0x55000000 : 0x2A000000);
                break;
            }
            case UAS_NATSEC:
                name = first(s(p, "Facility"), s(p, "Base"), "Restricted site");
                vertical = join(s(p, "Floor"), s(p, "Ceiling"));
                add(d, "Reason", s(p, "Reason"));
                add(d, "Active", s(p, "ALERTYPE"));
                add(d, "Note", s(p, "ADVISENOTE"));
                kind = "National security drone restriction (14 CFR 99.7)";
                break;
            case STADIUMS:
                d.add("No aircraft or drones within 3 NM, up to 3,000 ft AGL, from "
                        + "1 hour before to 1 hour after MLB, NFL, NCAA Division I "
                        + "football and major motor speedway events (stadiums of "
                        + "30,000+ seats; standing FDC NOTAM).");
                add(d, "Status", s(p, "STATUS_CODE"));
                kind = "Stadium: 3 NM, SFC to 3,000 ft AGL during major events";
                vertical = "SFC to 3,000 ft AGL (event days only)";
                break;
            default:
                kind = layer.title;
                break;
        }
        if (name.isEmpty()) {
            name = s(p, "IDENT").isEmpty() ? kind : s(p, "IDENT");
        }
        add(d, "When", clean(first(s(p, "TIMESOFUSE"), s(p, "WKHR_RMK"), "")));
        add(d, "Controlled by", s(p, "CONT_AGENT"));
        add(d, "Near", join2(s(p, "CITY"), first(s(p, "STATE"), s(p, "State"), "")));
        add(d, "Remarks", clean(s(p, "REMARKS")));
        return new AirFeature(layer, uid, name, kind, vertical, d, rings, stroke, fill);
    }

    /** "SFC to 17,999 ft MSL", "FL180 up to but not including FL600", or "". */
    static String vertical(JSONObject p) {
        if (!p.has("LOWER_VAL") && !p.has("UPPER_VAL")) {
            return "";
        }
        String lo = level(p, "LOWER_");
        String hi = level(p, "UPPER_");
        if (lo.isEmpty() && hi.isEmpty()) {
            return "";
        }
        String to = s(p, "UPPER_DESC").equals("TNI") ? " up to but not including " : " to ";
        return (lo.isEmpty() ? "?" : lo) + to + (hi.isEmpty() ? "?" : hi);
    }

    /** One limit, as published: SFC, FLnnn, "n ft AGL/MSL", unlimited, or "". */
    static String level(JSONObject p, String pre) {
        String v = s(p, pre + "VAL");
        String uom = s(p, pre + "UOM").toUpperCase(Locale.US);
        String code = s(p, pre + "CODE").toUpperCase(Locale.US);
        double d;
        try {
            d = Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return "";
        }
        if (d <= -9998) {
            // The FAA codes "no upper limit" as -9998.
            return pre.equals("UPPER_") ? "unlimited" : "";
        }
        if (d == 0 && !uom.equals("FL")) {
            return "SFC";
        }
        if (uom.equals("FL")) {
            return "FL" + Math.round(d);
        }
        String n = NumberFormat.getIntegerInstance(Locale.US).format(Math.round(d));
        String ref = code.equals("SFC") || code.equals("AGL") ? "AGL"
                : code.equals("MSL") ? "MSL" : "";
        return n + " ft" + (ref.isEmpty() ? "" : " " + ref);
    }

    private static String s(JSONObject o, String k) {
        Object v = o.opt(k);
        if (v == null || v == JSONObject.NULL) {
            return "";
        }
        String t = String.valueOf(v).trim();
        return t.length() > 600 ? t.substring(0, 600) + "…" : t;
    }

    static String clean(String t) {
        return t.replace("%", " ").replaceAll("\\s+", " ").trim();
    }

    private static String first(String a, String b, String c) {
        return !a.isEmpty() ? a : !b.isEmpty() ? b : c;
    }

    private static String join(String lo, String hi) {
        if (lo.isEmpty() && hi.isEmpty()) {
            return "";
        }
        return (lo.isEmpty() ? "?" : lo) + " to " + (hi.isEmpty() ? "?" : hi);
    }

    private static String join2(String a, String b) {
        return a.isEmpty() ? b : b.isEmpty() ? a : a + ", " + b;
    }

    private static void add(List<String> d, String label, String v) {
        if (!v.isEmpty()) {
            d.add(label + ": " + v);
        }
    }
}
