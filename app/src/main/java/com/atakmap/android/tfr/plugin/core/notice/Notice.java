package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.region.AreaReader.Fit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * One airspace notice that is not a TFR: an FAA ban on flying in another
 * country, a European conflict zone bulletin, a rocket launch area, a UK
 * restriction, a SIGMET ({@link Feed}). The text is the authority.
 */
public final class Notice {

    public enum Kind {
        PROHIBITION("Prohibition", 0xFFE53935, true),
        ADVISORY("Advisory", 0xFFFF8F00, false),
        /** Not read yet, or of no known kind. */
        OTHER("Notice", 0xFFFF8F00, false),
        CONFLICT("Conflict zone", 0xFFAB47BC, false),
        ROCKET("Rocket or space debris", 0xFFEC407A, true),
        FIRING("Missile or gunnery area", 0xFFEC407A, true),
        HAZARD("Hazardous operations", 0xFFEC407A, true),
        RESTRICTION("Airspace restriction", 0xFFEF5350, true),
        WARNING("Airspace warning", 0xFFFFB300, false),
        GPS_TEST("GPS jamming", 0xFFFFEE58, false),
        SIGMET("Weather warning", 0xFF29B6F6, false),
        ASH("Volcanic ash", 0xFFA1887F, true),
        AIRMET("Weather advisory", 0xFF80DEEA, false);

        public final String label;
        /** ARGB stroke. */
        public final int color;
        /** Drawn with a stronger fill, and red in lists. */
        public final boolean severe;

        Kind(String label, int color, boolean severe) {
            this.label = label;
            this.color = color;
            this.severe = severe;
        }
    }

    public final Feed feed;
    /** Unique in its feed: "A0062/26". */
    public final String id;
    /** What its publisher calls it: "KICZ A0062/26", "CZIB-2026-10", "HYDROPAC 3885/26". */
    public final String ref;
    /** Where or what: "Cuba", "Bay of Bengal, India", "Thunderstorms". */
    public final String place;
    /** Its publisher's title for it, if any. */
    public final String title;
    public final Kind kind;
    /** In force from, to (UTC ms); 0 = could not be read; {@link Schedule#FOREVER} = no end. */
    public final long fromMs, toMs;
    /** The times it is active in between, {from, to}, in order; empty = all of it, or see text. */
    public final List<long[]> windows;
    /** Daily times as published ("0700-2300"); empty if none. */
    public final String hours;
    /** "SFC–UNL"; empty if it could not be read. */
    public final String vertical;
    /** Ceiling in feet for drawing its height; NaN if unlimited or unknown. */
    public final double ceilingFt;
    /** Closed outlines to draw. */
    public final List<List<LatLon>> areas;
    /** Box around all {@link #areas}, for a quick look before a slow one; NaN if none. */
    public final double south, west, north, east;
    /** How {@link #areas} relate to what the notice says. */
    public final Fit fit;
    /** The region drawn, if it was named and not given by coordinates: "Kabul FIR (OAKX)". */
    public final String region;
    /** The notice, as published; empty until it has been read. */
    public final String text;
    /** Anything that could not be read with certainty. */
    public final List<String> warnings;

    /** A notice being put together. */
    static final class Draft {
        final Feed feed;
        final String id;
        String ref, place = "", title = "", hours = "", vertical = "", region = "", text = "";
        Kind kind = Kind.OTHER;
        long fromMs, toMs;
        double ceilingFt = Double.NaN;
        Fit fit = Fit.NONE;
        final List<long[]> windows = new ArrayList<>();
        final List<List<LatLon>> areas = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();

        Draft(Feed feed, String id, String ref) {
            this.feed = feed;
            this.id = id;
            this.ref = ref;
        }

        Notice build() {
            return new Notice(this);
        }
    }

    private Notice(Draft d) {
        feed = d.feed;
        id = d.id;
        ref = d.ref;
        place = d.place;
        title = d.title;
        kind = d.kind;
        fromMs = d.fromMs;
        toMs = d.toMs;
        windows = Collections.unmodifiableList(new ArrayList<>(d.windows));
        hours = d.hours;
        vertical = d.vertical;
        ceilingFt = d.ceilingFt;
        List<List<LatLon>> a = new ArrayList<>();
        for (List<LatLon> r : d.areas)
            a.add(Collections.unmodifiableList(new ArrayList<>(r)));
        areas = Collections.unmodifiableList(a);
        double[] b = { Double.NaN, Double.NaN, Double.NaN, Double.NaN };
        for (List<LatLon> r : areas)
            for (LatLon p : r) {
                b[0] = Double.isNaN(b[0]) ? p.lat : Math.min(b[0], p.lat);
                b[1] = Double.isNaN(b[1]) ? p.lon : Math.min(b[1], p.lon);
                b[2] = Double.isNaN(b[2]) ? p.lat : Math.max(b[2], p.lat);
                b[3] = Double.isNaN(b[3]) ? p.lon : Math.max(b[3], p.lon);
            }
        south = b[0];
        west = b[1];
        north = b[2];
        east = b[3];
        fit = areas.isEmpty() ? Fit.NONE : d.fit;
        region = d.region;
        text = d.text;
        warnings = Collections.unmodifiableList(new ArrayList<>(d.warnings));
    }

    /** Unique among all feeds: "OVERSEAS:A0062/26". */
    public String key() {
        return feed.name() + ":" + id;
    }

    /** The feed of a {@link #key}; null if it isn't one. */
    public static Feed feedOf(String key) {
        int i = key == null ? -1 : key.indexOf(':');
        return i < 0 ? null : Feed.of(key.substring(0, i));
    }

    public boolean isRead() {
        return !text.isEmpty();
    }

    public boolean hasOutline() {
        return !areas.isEmpty();
    }

    /**
     * In force, not yet (or between two of its times), or over. A time that
     * could not be read counts as in force: a notice is never hidden because
     * of its wording.
     */
    public Schedule.State stateAt(long now) {
        if (toMs > 0 && now >= toMs)
            return Schedule.State.EXPIRED;
        if (fromMs > now)
            return Schedule.State.PENDING;
        if (windows.isEmpty())
            return Schedule.State.ACTIVE;
        for (long[] w : windows)
            if (now < w[1])
                return now >= w[0] ? Schedule.State.ACTIVE : Schedule.State.PENDING;
        return Schedule.State.EXPIRED;
    }

    /** When it next becomes active, if it isn't; 0 if it is or never will be. */
    public long nextMs(long now) {
        if (stateAt(now) != Schedule.State.PENDING)
            return 0;
        for (long[] w : windows)
            if (w[0] > now)
                return Math.max(w[0], fromMs);
        return fromMs;
    }

    /** When it stops being active, if it is; 0 if unknown. */
    public long untilMs(long now) {
        for (long[] w : windows)
            if (now >= w[0] && now < w[1])
                return w[1];
        return toMs;
    }

    private static final Pattern ID = Pattern.compile("^[A-Z]\\d{4}/\\d{2}$");

    /** Whether this is an international NOTAM number. */
    public static boolean isId(String s) {
        return s != null && ID.matcher(s).matches();
    }
}
