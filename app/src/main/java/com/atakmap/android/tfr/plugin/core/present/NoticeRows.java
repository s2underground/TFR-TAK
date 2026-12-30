package com.atakmap.android.tfr.plugin.core.present;

import com.atakmap.android.tfr.plugin.core.Boundary;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.notice.Notice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** What the pane says about the FAA's overseas security notices. Pure Java. */
public final class NoticeRows {

    /** A notice counts as new this long after it took effect. */
    public static final long NEW_MS = 7 * 24 * 3600_000L;

    /** One notice in the list. */
    public static final class Row {
        public final Notice notice;
        public final Schedule.State state;
        /** "Cuba" */
        public final String title;
        /** "ACTIVE until Dec 30, 2026 1900Z (14:00 EST)" */
        public final String status;
        /** "Prohibition · SFC–UNL · KICZ A0062/26" */
        public final String subtitle;
        public final List<String> notes;
        /** "inside", "12 NM"; empty if it has no outline or you have no position. */
        public final String distance;

        Row(Notice notice, Schedule.State state, String title, String status, String subtitle,
                List<String> notes, String distance) {
            this.notice = notice;
            this.state = state;
            this.title = title;
            this.status = status;
            this.subtitle = subtitle;
            this.notes = Collections.unmodifiableList(notes);
            this.distance = distance;
        }
    }

    private NoticeRows() {
    }

    /**
     * The notices of one kind, newest first. Ended ones are left out, and
     * those of no known kind (not read yet) go with the prohibitions.
     */
    public static List<Row> rows(NoticeSnapshot s, boolean advisories, LatLon self, long now,
            Format f) {
        List<Row> out = new ArrayList<>();
        for (NoticeSnapshot.Item it : s.items) {
            Notice n = it.notice;
            Schedule.State st = n.stateAt(now);
            if ((n.kind == Notice.Kind.ADVISORY) != advisories || st == Schedule.State.EXPIRED)
                continue;
            List<String> notes = new ArrayList<>();
            if (it.possiblyWithdrawn)
                notes.add("No longer on the FAA's page: possibly withdrawn.");
            if (it.error != null)
                notes.add(it.error);
            else if (!n.isRead())
                notes.add("Reading the FAA's file…");
            else if (!n.hasOutline())
                notes.add("Area described in words: not drawn. Tap to read it.");
            out.add(new Row(n, st, name(n), status(n, st, f), n.kind.label
                    + (n.vertical.isEmpty() ? "" : " · " + n.vertical) + " · KICZ " + n.id,
                    notes, Format.distance(distance(n, self))));
        }
        Collections.sort(out, new Comparator<Row>() {
            @Override
            public int compare(Row a, Row b) {
                return a.notice.fromMs != b.notice.fromMs
                        ? Long.compare(b.notice.fromMs, a.notice.fromMs)
                        : a.notice.id.compareTo(b.notice.id);
            }
        });
        return out;
    }

    static String name(Notice n) {
        return n.country.isEmpty() ? "KICZ " + n.id : n.country;
    }

    /** Metres to the nearest outline (0 inside); NaN if none or no position. */
    static double distance(Notice n, LatLon self) {
        double best = Double.NaN;
        if (self != null)
            for (List<LatLon> a : n.areas) {
                double d = Boundary.distanceTo(a, self);
                if (Double.isNaN(best) || d < best)
                    best = d;
            }
        return best;
    }

    private static String status(Notice n, Schedule.State st, Format f) {
        if (!n.isRead())
            return "IN FORCE (times not read)";
        if (st == Schedule.State.PENDING)
            return "STARTS " + f.whenWithYear(n.fromMs);
        if (n.toMs <= 0)
            return "IN FORCE (see text for times)";
        return n.toMs == Schedule.FOREVER ? "ACTIVE · no published end"
                : "ACTIVE until " + f.whenWithYear(n.toMs);
    }

    /** Whether any notice in force took effect in the last week. */
    public static boolean anyNew(NoticeSnapshot s, long now) {
        for (NoticeSnapshot.Item it : s.items)
            if (it.notice.stateAt(now) != Schedule.State.EXPIRED && it.notice.fromMs > 0
                    && now - it.notice.fromMs < NEW_MS)
                return true;
        return false;
    }

    /** "13 OVERSEAS BANS · 11 ADV" for the home page. */
    public static String summary(NoticeSnapshot s, long now) {
        int p = s.inForce(Notice.Kind.PROHIBITION, now), a = s.inForce(Notice.Kind.ADVISORY, now);
        return p + " OVERSEAS BAN" + (p == 1 ? "" : "S") + " · " + a + " ADV";
    }

    /** The line above the list. */
    public static String status(NoticeSnapshot s, long now) {
        if (s == null || s.okMs <= 0)
            return s != null && s.error != null ? "No overseas notices yet."
                    : "Reading the FAA's overseas notices…";
        return "FAA page read " + Format.ago(now, s.okMs) + (s.fromCache ? " · SAVED COPY" : "");
    }

    /** Full text of a notice's page. */
    public static String detail(NoticeSnapshot.Item it, long now, Format f) {
        Notice n = it.notice;
        StringBuilder b = new StringBuilder();
        b.append("KICZ ").append(n.id).append(" · ").append(n.kind.label).append('\n');
        if (!n.country.isEmpty())
            b.append(n.country).append('\n');
        b.append("FAA overseas security notice (not a TFR)\n");
        if (n.isRead()) {
            if (n.fromMs > 0)
                b.append("Effective: ").append(f.whenWithYear(n.fromMs)).append('\n');
            if (n.toMs > 0)
                b.append("Ends: ").append(f.whenWithYear(n.toMs)).append('\n');
            Schedule.State st = n.stateAt(now);
            b.append(st == Schedule.State.EXPIRED ? "Ended"
                    : st == Schedule.State.PENDING ? "Not in force yet" : "In force now")
                    .append('\n');
            if (!n.vertical.isEmpty())
                b.append("Altitudes: ").append(n.vertical).append('\n');
            b.append("Outline: ").append(n.hasOutline()
                    ? "from the coordinates in the text. The notice covers only the airspace its "
                            + "text names inside that outline."
                    : "none. The area is described in words, so it is not drawn.")
                    .append('\n');
        }
        if (it.possiblyWithdrawn)
            b.append("\nNo longer on the FAA's page. It may have been withdrawn or replaced.\n");
        if (it.error != null)
            b.append('\n').append(it.error).append('\n');
        if (!n.warnings.isEmpty()) {
            b.append("\nCould not be read with certainty:");
            for (String w : n.warnings)
                b.append("\n• ").append(w);
            b.append('\n');
        }
        if (n.isRead())
            b.append("\nNOTICE TEXT (the authority; the map is only a depiction):\n\n")
                    .append(n.text);
        else
            b.append('\n').append(n.title);
        b.append("\n\nSource: www.faa.gov/air_traffic/publications/us_restrictions");
        return b.toString();
    }

    /** "Prohibition · Cuba", for a map label. */
    static String head(Notice n) {
        return n.kind.label + " · " + name(n);
    }
}
