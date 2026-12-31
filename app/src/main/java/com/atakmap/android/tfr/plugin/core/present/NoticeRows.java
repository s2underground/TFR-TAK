package com.atakmap.android.tfr.plugin.core.present;

import com.atakmap.android.tfr.plugin.core.Boundary;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** What the pane says about the airspace notices of each source. Pure Java. */
public final class NoticeRows {

    /** A notice counts as new this long after it took effect. */
    public static final long NEW_MS = 7 * 24 * 3600_000L;

    /** One notice in a list. */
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
        /** Metres to it, 0 inside; NaN if it has no outline or you have no position. */
        public final double distanceM;
        /** "inside", "12 NM"; empty if unknown. */
        public final String distance;

        Row(Notice notice, Schedule.State state, String title, String status, String subtitle,
                List<String> notes, double distanceM) {
            this.notice = notice;
            this.state = state;
            this.title = title;
            this.status = status;
            this.subtitle = subtitle;
            this.notes = Collections.unmodifiableList(notes);
            this.distanceM = distanceM;
            this.distance = Format.distance(distanceM);
        }
    }

    /** How a source is doing; anything but OK is said wherever it counts. */
    public enum Health {
        /** The first look is still going on. */
        WAITING(""),
        OK(""),
        /** Never read, and it doesn't answer. */
        NO_DATA("NO DATA"),
        /** Some of its files were never read. */
        INCOMPLETE("INCOMPLETE"),
        /** The last good look is too long ago. */
        OLD("OLD"),
        /** It answers, but its publisher stopped updating it. */
        DORMANT("NOT UPDATED");

        public final String word;

        Health(String word) {
            this.word = word;
        }

        public boolean bad() {
            return !word.isEmpty();
        }
    }

    private NoticeRows() {
    }

    // ---- lists ----------------------------------------------------------

    /**
     * A source's notices, without those that have ended: the overseas bans
     * and conflict zones newest first, the others nearest first (and those
     * in force first where there is no distance).
     *
     * @param kind only this kind; null for all
     */
    public static List<Row> rows(NoticeSnapshot s, Notice.Kind kind, LatLon self, long now,
            Format f) {
        List<Row> out = new ArrayList<>();
        for (NoticeSnapshot.Item it : s.items) {
            if (kind != null && list(it.notice) != kind
                    || it.notice.stateAt(now) == Schedule.State.EXPIRED)
                continue;
            out.add(row(it, distance(it.notice, self, Double.MAX_VALUE), now, f));
        }
        Collections.sort(out, newestFirst(s.feed) ? NEWEST : NEAREST);
        return out;
    }

    /** Overseas notices are listed as bans and advisories; one not read yet as a ban. */
    private static Notice.Kind list(Notice n) {
        return n.kind == Notice.Kind.ADVISORY ? n.kind : Notice.Kind.PROHIBITION;
    }

    public static boolean newestFirst(Feed f) {
        return f == Feed.OVERSEAS || f == Feed.EUROPE;
    }

    /** The nearest notices of several sources, out to {@code withinM}. */
    public static List<Row> near(Collection<NoticeSnapshot> of, LatLon self, double withinM,
            long now, Format f) {
        List<Row> out = new ArrayList<>();
        if (self == null)
            return out;
        for (NoticeSnapshot s : of)
            for (NoticeSnapshot.Item it : s.items) {
                if (it.notice.stateAt(now) == Schedule.State.EXPIRED)
                    continue;
                double d = distance(it.notice, self, withinM);
                if (d <= withinM)
                    out.add(row(it, d, now, f));
            }
        Collections.sort(out, NEAREST);
        return out;
    }

    private static final Comparator<Row> NEWEST = new Comparator<Row>() {
        @Override
        public int compare(Row a, Row b) {
            return a.notice.fromMs != b.notice.fromMs
                    ? Long.compare(b.notice.fromMs, a.notice.fromMs)
                    : a.notice.id.compareTo(b.notice.id);
        }
    };

    private static final Comparator<Row> NEAREST = new Comparator<Row>() {
        @Override
        public int compare(Row a, Row b) {
            int c = Double.compare(a.distanceM, b.distanceM); // unknown (NaN) last
            if (c == 0)
                c = Boolean.compare(b.state == Schedule.State.ACTIVE,
                        a.state == Schedule.State.ACTIVE);
            if (c == 0 && a.notice.kind.severe != b.notice.kind.severe)
                c = a.notice.kind.severe ? -1 : 1;
            return c != 0 ? c : a.notice.key().compareTo(b.notice.key());
        }
    };

    private static Row row(NoticeSnapshot.Item it, double distance, long now, Format f) {
        Notice n = it.notice;
        Schedule.State st = n.stateAt(now);
        List<String> notes = new ArrayList<>();
        if (it.possiblyWithdrawn)
            notes.add("No longer on the " + n.feed.publisher + " list: possibly withdrawn.");
        if (it.error != null)
            notes.add(it.error);
        else if (!n.isRead())
            notes.add("Reading the " + n.feed.publisher + " file…");
        else
            switch (n.fit) {
                case NONE:
                    notes.add("No area could be drawn. Tap to read it.");
                    break;
                case PART:
                    notes.add("Covers only part of the area drawn. Tap to read it.");
                    break;
                default:
                    break;
            }
        return new Row(n, st, name(n), status(n, st, now, f), n.kind.label
                + (n.vertical.isEmpty() ? "" : " · " + n.vertical) + " · " + n.ref, notes,
                distance);
    }

    static String name(Notice n) {
        return n.place.isEmpty() ? n.ref : n.place;
    }

    /**
     * Metres to the nearest outline (0 inside); NaN if none or no position.
     * Beyond {@code within} it may be any number larger than that.
     */
    static double distance(Notice n, LatLon self, double within) {
        if (self == null || !n.hasOutline())
            return Double.NaN;
        // A box further than that north or south can hold nothing nearer.
        double off = Math.max(n.south - self.lat, self.lat - n.north) * 110_500;
        if (off > within)
            return off;
        double best = Double.NaN;
        for (List<LatLon> a : n.areas) {
            double d = Boundary.distanceTo(a, self);
            if (Double.isNaN(best) || d < best)
                best = d;
        }
        return best;
    }

    private static String status(Notice n, Schedule.State st, long now, Format f) {
        if (!n.isRead())
            return "IN FORCE (times not read)";
        String hours = n.hours.isEmpty() ? "" : " · " + n.hours;
        if (st == Schedule.State.PENDING)
            return (n.fromMs > now ? "STARTS " : "NEXT ") + f.whenWithYear(n.nextMs(now)) + hours;
        long until = n.untilMs(now);
        if (until <= 0)
            return "IN FORCE (see text for times)" + hours;
        return (hours.isEmpty() ? "ACTIVE" : "IN FORCE") + (until == Schedule.FOREVER
                ? " · no published end" : " until " + f.whenWithYear(until)) + hours;
    }

    // ---- how a source is doing --------------------------------------------

    public static Health health(NoticeSnapshot s, long now) {
        if (s == null)
            return Health.WAITING;
        if (s.okMs <= 0)
            return s.error == null ? Health.WAITING
                    : s.items.isEmpty() ? Health.NO_DATA : Health.INCOMPLETE;
        return s.stale(now) ? Health.OLD : s.dormant(now) ? Health.DORMANT : Health.OK;
    }

    /** A source's line under its name: "24 IN FORCE · 3 TO COME · READ 5 MIN AGO". */
    public static String summary(NoticeSnapshot s, long now) {
        if (s == null)
            return "READING…";
        Health h = health(s, now);
        if (h == Health.NO_DATA)
            return "NO DATA · " + s.feed.publisher.toUpperCase(Locale.US) + " NOT ANSWERING";
        if (h == Health.WAITING && s.items.isEmpty())
            return "READING…";
        int active = 0, later = 0;
        for (NoticeSnapshot.Item it : s.items) {
            Schedule.State st = it.notice.stateAt(now);
            if (st == Schedule.State.ACTIVE)
                active++;
            else if (st == Schedule.State.PENDING)
                later++;
        }
        return (h.bad() ? h.word + " · " : "") + active + " IN FORCE"
                + (later > 0 ? " · " + later + " TO COME" : "") + " · "
                + (s.okMs <= 0 ? "PARTS NEVER READ"
                        : "READ " + Format.ago(now, s.okMs).toUpperCase(Locale.US));
    }

    /** The line above a source's list. */
    public static String status(NoticeSnapshot s, long now, Format f) {
        if (s == null || s.okMs <= 0 && s.error == null)
            return s == null ? "Reading it for the first time…"
                    : "Reading " + s.feed.source + "…";
        String read = s.okMs <= 0 ? "Not all of it could be read yet"
                : "Read " + Format.ago(now, s.okMs) + " from " + s.feed.source;
        return read + (s.madeMs > 0 ? " · published " + f.zuluWithDate(s.madeMs) : "")
                + (s.fromCache ? " · SAVED COPY" : "");
    }

    /** What is wrong with a source, for its page; null if nothing. */
    public static String trouble(NoticeSnapshot s, long now, Format f) {
        switch (health(s, now)) {
            case NO_DATA:
                return "This source does not answer and there is no saved copy: none of its "
                        + "notices are shown.";
            case INCOMPLETE:
                return "Some of this source could never be read: notices are missing.";
            case OLD:
                return "Not updated for " + Format.duration(now - s.okMs)
                        + ": newer notices are missing, and ended ones may still show.";
            case DORMANT:
                return s.feed.publisher + " has not updated this since "
                        + f.zuluWithDate(s.madeMs) + ": newer notices may be missing.";
            default:
                return null;
        }
    }

    /** Whether any notice in force took effect in the last week. */
    public static boolean anyNew(NoticeSnapshot s, long now) {
        for (NoticeSnapshot.Item it : s.items)
            if (it.notice.stateAt(now) != Schedule.State.EXPIRED && it.notice.fromMs > 0
                    && now - it.notice.fromMs < NEW_MS)
                return true;
        return false;
    }

    // ---- one notice --------------------------------------------------------

    /** Full text of a notice's page. */
    public static String detail(NoticeSnapshot.Item it, long now, Format f) {
        Notice n = it.notice;
        StringBuilder b = new StringBuilder();
        b.append(n.ref).append(" · ").append(n.kind.label).append('\n');
        if (!n.place.isEmpty())
            b.append(n.place).append('\n');
        b.append(n.feed.title).append(" (").append(n.feed.publisher).append("), not a TFR\n");
        if (n.isRead()) {
            if (n.fromMs > 0)
                b.append("Effective: ").append(f.whenWithYear(n.fromMs)).append('\n');
            if (n.toMs > 0)
                b.append("Ends: ").append(f.whenWithYear(n.toMs)).append('\n');
            if (!n.hours.isEmpty())
                b.append("Times: ").append(n.hours).append('\n');
            int shown = 0;
            for (long[] w : n.windows) {
                if (w[1] <= now || n.windows.size() == 1)
                    continue;
                if (shown == 8) {
                    b.append("  and later times: see the text\n");
                    break;
                }
                b.append(shown++ == 0 ? "Active times:\n  " : "  ").append(f.zuluWithDate(w[0]))
                        .append(" to ").append(f.zuluWithDate(w[1])).append('\n');
            }
            b.append(state(n, now, f)).append('\n');
            if (!n.vertical.isEmpty())
                b.append("Altitudes: ").append(n.vertical).append('\n');
            b.append("On the map: ").append(outline(n)).append('\n');
        }
        if (it.possiblyWithdrawn)
            b.append("\nNo longer on the ").append(n.feed.publisher)
                    .append(" list. It may have been withdrawn or replaced.\n");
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
        b.append("\n\nSource: ").append(n.feed.source);
        return b.toString();
    }

    private static String state(Notice n, long now, Format f) {
        switch (n.stateAt(now)) {
            case EXPIRED:
                return "Ended";
            case PENDING:
                return n.fromMs > now ? "Not in force yet"
                        : "Between two of its times; next " + f.whenWithYear(n.nextMs(now));
            default:
                return n.hours.isEmpty() ? "In force now" : "In force, at the times given";
        }
    }

    private static String outline(Notice n) {
        switch (n.fit) {
            case COORDINATES:
                return "the coordinates it gives.";
            case REGION:
                return "the outline of " + n.region + ", which it names. Approximate.";
            case LIMITS:
                return "worked out from " + n.region + " and the limits in the text. "
                        + "Approximate.";
            case PART:
                return n.region + ". It covers only PART of that: read the text for which part.";
            default:
                return "nothing. No area could be worked out from its text.";
        }
    }

    /** "Prohibition · Cuba", for a map label. */
    static String head(Notice n) {
        return n.kind.label + " · " + name(n);
    }
}
