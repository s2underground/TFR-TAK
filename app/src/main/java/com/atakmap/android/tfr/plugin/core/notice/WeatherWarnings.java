package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.json.JSONArray;
import com.atakmap.android.tfr.plugin.core.json.JSONException;
import com.atakmap.android.tfr.plugin.core.json.JSONObject;
import com.atakmap.android.tfr.plugin.core.region.AreaReader.Fit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the Aviation Weather Center's warnings (GeoJSON): SIGMETs worldwide,
 * U.S. SIGMETs and convective SIGMETs, center weather advisories, and AIRMETs
 * for the current period.
 */
public final class WeatherWarnings {

    /** The products, as the service names them. */
    public static final String[] PARTS = { "isigmet", "airsigmet", "cwa", "gairmet" };
    public static final String[] NAMES = { "SIGMETs worldwide", "U.S. SIGMETs",
            "center weather advisories", "AIRMETs" };
    public static final int MAX_BYTES = 6 * 1024 * 1024;
    private static final int MAX_NOTICES = 1500;
    /**
     * An AIRMET outline is for one time, and the next is for 3 hours later. The
     * service changes to the next one halfway, so it is in force from then on.
     * It ends only when the next one is, for who can't get that one.
     */
    private static final long AIRMET_MS = 3 * 3600_000L;

    private WeatherWarnings() {
    }

    private static final Map<String, String> HAZARDS = new HashMap<>();
    static {
        String[] h = { "TS", "Thunderstorms", "CONVECTIVE", "Thunderstorms", "TSGR",
                "Thunderstorms with hail", "TURB", "Turbulence", "TURB-HI", "High-level turbulence",
                "TURB-LO", "Low-level turbulence", "ICE", "Icing", "ICING", "Icing", "MTW",
                "Mountain waves", "VA", "Volcanic ash", "ASH", "Volcanic ash", "TC",
                "Tropical cyclone", "DS", "Dust storm", "SS", "Sandstorm", "RDOACT CLD",
                "Radioactive cloud", "IFR", "Low clouds or visibility", "MT_OBSC",
                "Mountains obscured", "LLWS", "Low-level wind shear", "SFC_WND",
                "Strong surface winds", "PCPN", "Precipitation" };
        for (int i = 0; i < h.length; i += 2)
            HAZARDS.put(h[i], h[i + 1]);
    }

    /** What stands for the service's answer "no content": none in force. */
    public static byte[] none() {
        return "{\"features\":[]}".getBytes(StandardCharsets.UTF_8);
    }

    /**
     * One product's warnings.
     *
     * @param part index into {@link #PARTS}
     */
    public static List<Notice> parse(int part, byte[] json) throws IOException {
        if (json == null || json.length == 0)
            throw new IOException("empty answer");
        if (json.length > MAX_BYTES)
            throw new IOException("answer too large");
        List<Notice> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(new String(json, StandardCharsets.UTF_8))
                    .optJSONArray("features");
            if (a == null)
                throw new IOException("the weather warnings have changed form");
            Map<String, Integer> ids = new HashMap<>();
            for (int i = 0; i < a.length() && out.size() < MAX_NOTICES; i++) {
                JSONObject f = a.optJSONObject(i);
                JSONObject p = f == null ? null : f.optJSONObject("properties");
                if (p == null)
                    continue;
                Notice n = part == 3 ? airmet(p, f.optJSONObject("geometry"), ids)
                        : warning(part, p, f.optJSONObject("geometry"), ids);
                if (n != null)
                    out.add(n);
            }
        } catch (JSONException e) {
            throw new IOException("the weather warnings could not be read");
        }
        return out;
    }

    private static Notice warning(int part, JSONObject p, JSONObject geometry,
            Map<String, Integer> ids) {
        String hazard = str(p, "hazard").toUpperCase(Locale.US);
        String from = str(p, "validTimeFrom");
        String office = part == 2 ? str(p, "cwsu") : str(p, "icaoId");
        String series = str(p, "seriesId");
        String type = part == 2 ? "CWA" : part == 1 && hazard.equals("CONVECTIVE")
                ? "Convective SIGMET" : part == 1 && str(p, "airSigmetType").equals("AIRMET")
                        ? "AIRMET" : "SIGMET";
        String ref = (office + " " + type + " " + series).trim();
        Notice.Draft d = new Notice.Draft(Feed.WEATHER, unique(ids, part + " " + ref + " " + from),
                ref);
        String name = HAZARDS.get(hazard);
        d.kind = hazard.equals("VA") || hazard.equals("ASH") ? Notice.Kind.ASH
                : type.equals("AIRMET") ? Notice.Kind.AIRMET : Notice.Kind.SIGMET;
        String where = part == 2 ? str(p, "name") : str(p, "firName");
        String fir = str(p, "firId");
        // "MMFO MAZATLAN OCEANICA" comes with firId MMFR, "CZQX GANDER OCEANIC" with CZQX/O
        if (where.matches("[A-Z]{4} .+") && fir.startsWith(where.substring(0, 1)))
            where = where.substring(5);
        d.place = (name != null ? name : hazard.isEmpty() ? "Weather" : hazard)
                + (where.isEmpty() ? "" : " \u00b7 " + SeaWarnings.words(where));
        d.title = str(p, "qualifier");
        d.fromMs = time(from);
        d.toMs = time(str(p, "validTimeTo"));
        double low = num(p, "base", num(p, "altitudeLow1", num(p, "altitudeLow2", Double.NaN)));
        double high = num(p, "top", num(p, "altitudeHi2", num(p, "altitudeHi1", Double.NaN)));
        if (!Double.isNaN(low) || !Double.isNaN(high))
            d.vertical = (Double.isNaN(low) || low <= 0 ? "SFC" : feet(low)) + "\u2013"
                    + (Double.isNaN(high) ? "?" : feet(high));
        d.ceilingFt = high;
        String raw = str(p, "rawSigmet");
        if (raw.isEmpty())
            raw = str(p, "rawAirSigmet");
        if (raw.isEmpty())
            raw = str(p, "cwaText");
        d.text = raw.isEmpty() ? ref + " " + d.place : raw;
        outline(d, geometry);
        return d.build();
    }

    private static Notice airmet(JSONObject p, JSONObject geometry, Map<String, Integer> ids) {
        String hazard = str(p, "hazard").toUpperCase(Locale.US);
        // Freezing levels are lines on a chart, not a hazard area.
        if (hazard.endsWith("FZLVL"))
            return null;
        String ref = ("AIRMET " + str(p, "product") + " " + str(p, "tag")).trim();
        long at = time(str(p, "validTime"));
        Notice.Draft d = new Notice.Draft(Feed.WEATHER, unique(ids, "3 " + ref + " " + hazard + " "
                + str(p, "validTime")), ref);
        String name = HAZARDS.get(hazard);
        d.kind = Notice.Kind.AIRMET;
        d.place = name != null ? name : hazard.isEmpty() ? "Weather" : hazard;
        d.fromMs = at > 0 ? at - AIRMET_MS / 2 : 0;
        d.toMs = at > 0 ? at + AIRMET_MS : 0;
        String low = str(p, "base"), high = str(p, "top");
        if (!low.isEmpty() || !high.isEmpty())
            d.vertical = level(low, "SFC") + "\u2013" + level(high, "?");
        StringBuilder b = new StringBuilder(ref).append('\n').append(d.place);
        if (!str(p, "severity").isEmpty())
            b.append(" (").append(str(p, "severity")).append(')');
        if (!str(p, "dueTo").isEmpty())
            b.append("\nDue to: ").append(str(p, "dueTo"));
        if (!d.vertical.isEmpty())
            b.append("\nAltitudes: ").append(d.vertical);
        d.text = b.append("\nFor the hours around ").append(str(p, "validTime")).toString();
        outline(d, geometry);
        return d.build();
    }

    /** An id that is not taken yet: two outlines may share everything else. */
    private static String unique(Map<String, Integer> ids, String id) {
        id = id.replaceAll("\\s+", " ").trim();
        Integer n = ids.get(id);
        ids.put(id, n == null ? 1 : n + 1);
        return n == null ? id : id + " #" + (n + 1);
    }

    private static void outline(Notice.Draft d, JSONObject g) {
        String type = g == null ? "" : g.optString("type");
        JSONArray c = g == null ? null : g.optJSONArray("coordinates");
        if (c != null && type.equals("Polygon"))
            polygon(d, c);
        else if (c != null && type.equals("MultiPolygon"))
            for (int i = 0; i < c.length(); i++)
                if (c.optJSONArray(i) != null)
                    polygon(d, c.optJSONArray(i));
        d.fit = Fit.COORDINATES;
        if (d.areas.isEmpty())
            d.warnings.add("It comes without an area that can be drawn: read the text.");
    }

    /** The outer ring; holes are not used in warnings. */
    private static void polygon(Notice.Draft d, JSONArray rings) {
        JSONArray r = rings.optJSONArray(0);
        List<LatLon> p = new ArrayList<>();
        for (int i = 0; r != null && i < r.length() && i < 5000; i++) {
            JSONArray q = r.optJSONArray(i);
            if (q == null)
                return;
            double lon = q.optDouble(0, Double.NaN), lat = q.optDouble(1, Double.NaN);
            p.add(new LatLon(lat, lon > 180 ? lon - 360 : lon < -180 ? lon + 360 : lon));
        }
        List<List<LatLon>> o = Outlines.ring(p);
        if (o.isEmpty() && !p.isEmpty()) {
            o = Outlines.around(p);
            if (!o.isEmpty())
                d.warnings.add("Its corners don't make a simple outline as listed: the area "
                        + "around all of them is shown.");
        }
        d.areas.addAll(o);
    }

    // ---- fields ---------------------------------------------------------------

    private static String str(JSONObject o, String key) {
        Object v = o.opt(key);
        return v instanceof String || v instanceof Number ? String.valueOf(v).trim() : "";
    }

    private static double num(JSONObject o, String key, double none) {
        Object v = o.opt(key);
        return v instanceof Number ? ((Number) v).doubleValue() : none;
    }

    /** 25000 to "FL250", 8000 to "8,000 ft". */
    private static String feet(double ft) {
        return ft >= 18000 ? String.format(Locale.US, "FL%03d", Math.round(ft / 100))
                : String.format(Locale.US, "%,d ft", Math.round(ft));
    }

    /** "180" (hundreds of feet), "SFC", "FZL". */
    private static String level(String s, String none) {
        return s.isEmpty() ? none : s.matches("\\d{1,3}") ? feet(Integer.parseInt(s) * 100)
                : s.equals("FZL") ? "freezing level" : s;
    }

    private static final Pattern TIME = Pattern.compile(
            "^(\\d{4})-(\\d{2})-(\\d{2})T(\\d{2}):(\\d{2}).*Z$");

    private static long time(String s) {
        Matcher m = TIME.matcher(s);
        return !m.matches() ? 0 : ZoneBulletins.utc(Integer.parseInt(m.group(1)),
                Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)),
                Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
    }
}
