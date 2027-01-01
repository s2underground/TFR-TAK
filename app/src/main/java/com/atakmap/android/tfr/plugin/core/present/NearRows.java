package com.atakmap.android.tfr.plugin.core.present;

import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.notice.Notice;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Everything published around one place, from every source: TFRs, airspace
 * notices and airport events that touch a circle. The place is the user's own
 * ("near you") or an alert zone. Pure Java.
 */
public final class NearRows {

    /** A TFR or a notice in the list; the other one is null. */
    public static final class Entry {
        public final Rows.Row tfr;
        public final NoticeRows.Row notice;
        public final double distanceM;

        Entry(Rows.Row tfr, NoticeRows.Row notice) {
            this.tfr = tfr;
            this.notice = notice;
            this.distanceM = tfr != null ? tfr.distanceM : notice.distanceM;
        }

        boolean now() {
            return tfr != null ? tfr.statusColor == Rows.ACTIVE_COLOR
                    : notice.state == Schedule.State.ACTIVE;
        }

        boolean severe() {
            return tfr != null || notice.notice.kind.severe;
        }

        String key() {
            return tfr != null ? tfr.id : notice.notice.key();
        }
    }

    /** The whole list: in force now, still to come, and airports; each nearest first. */
    public static final class Near {
        public final List<Entry> now = new ArrayList<>(), later = new ArrayList<>();
        public final List<NasRows.AirportRow> airports = new ArrayList<>();
    }

    /** How many there are, without the texts. */
    public static final class Count {
        /** In force, and still to come. */
        public int now, later;
        /** Of those in force, any that is a ban, a closure or a danger area. */
        public boolean severe;
        public int airports;
        /** Any airport stopped or closed. */
        public boolean stopped;

        public int all() {
            return now + later + airports;
        }
    }

    private NearRows() {
    }

    /**
     * @param on the sources of notices to look in (those switched on)
     * @param now the time to judge the notices by
     */
    public static Near list(LatLon at, double withinM, Snapshot tfrs,
            Collection<NoticeSnapshot> on, NasSnapshot nas, long now, Format f) {
        Near out = new Near();
        if (at == null)
            return out;
        for (Rows.Row r : Rows.near(tfrs, at, withinM, f))
            add(out, new Entry(r, null));
        for (NoticeRows.Row r : NoticeRows.near(on, at, withinM, now, f))
            add(out, new Entry(null, r));
        Collections.sort(out.now, NEAREST);
        Collections.sort(out.later, NEAREST);
        for (NasRows.AirportRow r : NasRows.airports(nas, at))
            if (r.distanceM <= withinM)
                out.airports.add(r);
        return out;
    }

    private static void add(Near out, Entry e) {
        (e.now() ? out.now : out.later).add(e);
    }

    public static Count count(LatLon at, double withinM, Snapshot tfrs,
            Collection<NoticeSnapshot> on, NasSnapshot nas, long now) {
        Count c = new Count();
        if (at == null)
            return c;
        if (tfrs != null)
            for (Snapshot.Item it : tfrs.items) {
                Schedule.State st = it.tfr == null ? Schedule.State.EXPIRED
                        : it.tfr.stateAt(tfrs.nowMs);
                if (st == Schedule.State.EXPIRED
                        || !(Rows.distance(it.tfr, at, withinM) <= withinM))
                    continue;
                if (st == Schedule.State.ACTIVE) {
                    c.now++;
                    c.severe = true;
                } else {
                    c.later++;
                }
            }
        for (NoticeSnapshot s : on)
            for (NoticeSnapshot.Item it : s.items) {
                Notice n = it.notice;
                Schedule.State st = n.stateAt(now);
                if (st == Schedule.State.EXPIRED
                        || !(NoticeRows.distance(n, at, withinM) <= withinM))
                    continue;
                if (st == Schedule.State.ACTIVE) {
                    c.now++;
                    c.severe |= n.kind.severe;
                } else {
                    c.later++;
                }
            }
        if (nas != null)
            for (AirportEvent e : nas.airports)
                if (!Double.isNaN(e.lat)
                        && Geo.distance(at, new LatLon(e.lat, e.lon)) <= withinM) {
                    c.airports++;
                    c.stopped |= stops(e);
                }
        return c;
    }

    /** A ground stop, or a closure without exceptions. */
    public static boolean stops(AirportEvent e) {
        return e.type == AirportEvent.Type.GROUND_STOP
                || e.type == AirportEvent.Type.CLOSED
                        && !e.partial;
    }

    /**
     * TFRs and notices not over yet that have no area on the map, so their
     * distance from anywhere is unknown.
     */
    public static int unplaced(Snapshot tfrs, Collection<NoticeSnapshot> on, long now) {
        int n = 0;
        if (tfrs != null)
            for (Snapshot.Item it : tfrs.items)
                if (it.tfr == null || !it.tfr.hasOutline()
                        && it.tfr.stateAt(tfrs.nowMs) != Schedule.State.EXPIRED)
                    n++;
        for (NoticeSnapshot s : on)
            for (NoticeSnapshot.Item it : s.items)
                if (!it.notice.hasOutline()
                        && it.notice.stateAt(now) != Schedule.State.EXPIRED)
                    n++;
        return n;
    }

    private static final Comparator<Entry> NEAREST = new Comparator<Entry>() {
        @Override
        public int compare(Entry a, Entry b) {
            int c = Double.compare(a.distanceM, b.distanceM);
            if (c == 0 && a.severe() != b.severe())
                c = a.severe() ? -1 : 1;
            return c != 0 ? c : a.key().compareTo(b.key());
        }
    };
}
