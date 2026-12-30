package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * One FAA overseas security notice (an international NOTAM from KICZ): a ban
 * on, or a warning about, flying in another country's airspace. These are
 * not TFRs and never appear in the TFR list. The text is the authority.
 */
public final class Notice {

    public enum Kind {
        PROHIBITION("Prohibition", 0xFFE53935),
        ADVISORY("Advisory", 0xFFFF8F00),
        /** Not read yet, or neither word is in it. */
        OTHER("Notice", 0xFFFF8F00);

        public final String label;
        /** ARGB stroke. */
        public final int color;

        Kind(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }

    /** "A0062/26" */
    public final String id;
    /** The heading it is listed under on the FAA's page: "Cuba". */
    public final String country;
    /** The FAA's own title for it on that page. */
    public final String title;
    public final Kind kind;
    /** In force from, to (UTC ms); 0 = could not be read; {@link Schedule#FOREVER} = no end. */
    public final long fromMs, toMs;
    /** "SFC–UNL"; empty if it could not be read. */
    public final String vertical;
    /** Ceiling in feet for drawing its height; NaN if unlimited or unknown. */
    public final double ceilingFt;
    /** Closed outlines given as coordinates in the text; most notices have none. */
    public final List<List<LatLon>> areas;
    /** The notice, as published; empty until it has been read. */
    public final String text;
    /** Anything that could not be read with certainty. */
    public final List<String> warnings;

    Notice(String id, String country, String title, Kind kind, long fromMs, long toMs,
            String vertical, double ceilingFt, List<List<LatLon>> areas, String text,
            List<String> warnings) {
        this.id = id;
        this.country = country;
        this.title = title;
        this.kind = kind;
        this.fromMs = fromMs;
        this.toMs = toMs;
        this.vertical = vertical;
        this.ceilingFt = ceilingFt;
        List<List<LatLon>> a = new ArrayList<>();
        for (List<LatLon> r : areas)
            a.add(Collections.unmodifiableList(new ArrayList<>(r)));
        this.areas = Collections.unmodifiableList(a);
        this.text = text;
        this.warnings = Collections.unmodifiableList(new ArrayList<>(warnings));
    }

    public boolean isRead() {
        return !text.isEmpty();
    }

    public boolean hasOutline() {
        return !areas.isEmpty();
    }

    /**
     * In force, not yet, or over. A time that could not be read counts as
     * in force: a notice is never hidden because of its wording.
     */
    public Schedule.State stateAt(long now) {
        if (toMs > 0 && now >= toMs)
            return Schedule.State.EXPIRED;
        if (fromMs > now)
            return Schedule.State.PENDING;
        return Schedule.State.ACTIVE;
    }

    private static final Pattern ID = Pattern.compile("^[A-Z]\\d{4}/\\d{2}$");

    public static boolean isId(String s) {
        return s != null && ID.matcher(s).matches();
    }
}
