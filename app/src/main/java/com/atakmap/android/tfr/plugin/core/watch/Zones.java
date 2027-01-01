package com.atakmap.android.tfr.plugin.core.watch;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.json.JSONArray;
import com.atakmap.android.tfr.plugin.core.json.JSONException;
import com.atakmap.android.tfr.plugin.core.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** The user's alert zones as one saved setting, and the rules for them. */
public final class Zones {

    /** Most zones kept. */
    public static final int MAX = 20;
    public static final int MAX_NAME = 40;
    /** The sizes to choose from, NM: for a zone, and for what counts as near you. */
    private static final int[] SIZES = { 10, 25, 50, 100, 200 };
    public static final int DEFAULT_NM = 50;

    private static final Pattern ID = Pattern.compile("^z[1-9][0-9]{0,6}$");

    private Zones() {
    }

    public static int[] sizes() {
        return SIZES.clone();
    }

    /** One of {@link #sizes}, else the nearest of them; {@link #DEFAULT_NM} for nonsense. */
    public static int size(int nm) {
        if (nm <= 0)
            return DEFAULT_NM;
        int best = SIZES[0];
        for (int s : SIZES)
            if (Math.abs(s - nm) < Math.abs(best - nm))
                best = s;
        return best;
    }

    /** A name as typed, on one line and not too long; empty if nothing is left of it. */
    public static String name(String typed) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; typed != null && i < typed.length() && i < 1000; i++) {
            char c = typed.charAt(i);
            boolean gap = c <= ' ' || c == 0x7F || Character.isSpaceChar(c)
                    || Character.getType(c) == Character.CONTROL
                    || Character.getType(c) == Character.FORMAT;
            if (!gap)
                b.append(c);
            else if (b.length() > 0 && b.charAt(b.length() - 1) != ' ')
                b.append(' ');
        }
        int end = Math.min(b.length(), MAX_NAME);
        if (end > 0 && end < b.length() && Character.isHighSurrogate(b.charAt(end - 1)))
            end--; // not half of a character
        return b.substring(0, end).trim();
    }

    /** "Zone 3": the first number no zone is called by. */
    public static String nextName(List<Zone> zones) {
        for (int n = 1;; n++) {
            boolean used = false;
            for (Zone z : zones)
                used |= z.name.equals("Zone " + n);
            if (!used)
                return "Zone " + n;
        }
    }

    /** An id no zone has. */
    public static String nextId(List<Zone> zones) {
        int max = 0;
        for (Zone z : zones)
            max = Math.max(max, Integer.parseInt(z.id.substring(1)));
        if (max < 9_999_999)
            return "z" + (max + 1);
        for (int n = 1;; n++)
            if (find(zones, "z" + n) == null)
                return "z" + n;
    }

    public static Zone find(List<Zone> zones, String id) {
        for (Zone z : zones)
            if (z.id.equals(id))
                return z;
        return null;
    }

    public static String write(List<Zone> zones) {
        JSONArray a = new JSONArray();
        try {
            for (Zone z : zones) {
                JSONObject o = new JSONObject();
                o.put("id", z.id);
                o.put("name", z.name);
                o.put("lat", z.at.lat);
                o.put("lon", z.at.lon);
                o.put("nm", z.nm);
                o.put("alerts", z.alerts);
                a.put(o);
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e); // only for a place that isn't one
        }
        return a.toString();
    }

    /** The zones as saved; anything that isn't a zone is left out. */
    public static List<Zone> read(String saved) {
        List<Zone> out = new ArrayList<>();
        if (saved == null || saved.isEmpty())
            return out;
        try {
            JSONArray a = new JSONArray(saved);
            for (int i = 0; i < a.length() && out.size() < MAX; i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null)
                    continue;
                String id = o.optString("id", "");
                LatLon at = new LatLon(o.optDouble("lat", Double.NaN),
                        o.optDouble("lon", Double.NaN));
                if (!ID.matcher(id).matches() || find(out, id) != null || !at.isValid())
                    continue;
                String name = name(o.optString("name", ""));
                out.add(new Zone(id, name.isEmpty() ? nextName(out) : name, at,
                        size(o.optInt("nm", DEFAULT_NM)), o.optBoolean("alerts", true)));
            }
        } catch (JSONException e) {
            // not ours, or cut short: nothing to keep
        }
        return out;
    }
}
