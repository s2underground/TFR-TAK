package com.atakmap.android.tfr.plugin.core.app;

import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.Tfr;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.nas.National;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.port.Notifier;
import com.atakmap.android.tfr.plugin.core.port.PositionSource;
import com.atakmap.android.tfr.plugin.core.present.Format;
import com.atakmap.android.tfr.plugin.core.present.NearRows;
import com.atakmap.android.tfr.plugin.core.present.NoticeRows;
import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.android.tfr.plugin.core.watch.Topic;
import com.atakmap.android.tfr.plugin.core.watch.Zone;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * TFR-TAK's notifications: what is newly published near you or in one of your
 * alert zones (TFRs, airspace notices, airport ground stops and closures), and
 * national Command Center events wherever you are.
 *
 * <p>Only what is new: what was there at the first look, or in the copy saved on
 * the device, never alerts. What appeared while TFR-TAK was not running does,
 * once the source answers. Each thing alerts once for you and once for your zones
 * at most. UI thread only.
 */
public final class Alerts {

    /** What the user wants to hear about, asked each time. */
    public interface Watch {
        /** Metres around the user's own position; 0 or less: no alerts for it. */
        double nearM();

        List<Zone> zones();

        /** Whether this is alerted to (and its source is on). */
        boolean on(Topic t);

        /** The TFR list shows security TFRs only: so do the alerts. */
        boolean securityOnly();
    }

    /**
     * Notification ids: base + 0-999 new TFRs, + 500 national, + 600-899 airports,
     * + 1000-1999 new notices, + 2000 several new notices of one source.
     */
    public static final int NOTIFY_BASE = 0x7F70;
    /** More new notices of a source than this at once are one notification. */
    static final int MAX_EACH = 3;
    /** How long something new waits to be read, or for a position. */
    static final long GIVE_UP_MS = 6 * 3600_000L;
    /** A notice that comes back after less than this is not new. */
    static final long FORGET_MS = 7 * 24 * 3600_000L;

    private final PositionSource position;
    private final Notifier out;
    private final Watch watch;

    private final Set<String> alertedAirports = new HashSet<>();
    private boolean nasFirst = true;

    /** The notices of a source seen so far, and when last. */
    private static final class Seen {
        final Map<String, Long> ids = new HashMap<>();
        /** All of the source was read once: what comes now is new. */
        boolean complete;
    }

    /** Something new that not everyone has been told about. */
    private static final class Fresh {
        final Topic topic;
        final String id;
        final long sinceMs;
        /** The zones were looked at; it waits for a position. */
        boolean zonesDone;

        Fresh(Topic topic, String id, long sinceMs) {
            this.topic = topic;
            this.id = id;
            this.sinceMs = sinceMs;
        }
    }

    private final Map<Feed, Seen> seen = new EnumMap<>(Feed.class);
    private final Map<String, Fresh> fresh = new LinkedHashMap<>();

    public Alerts(PositionSource position, Notifier out, Watch watch) {
        this.position = position;
        this.out = out;
        this.watch = watch;
    }

    // ---- what is new ----------------------------------------------------------

    /** Newly posted TFRs ({@link Snapshot#newIds}). */
    public void tfrs(Snapshot s) {
        for (String id : s.newIds)
            add(Topic.TFR, id, s.nowMs);
    }

    /** A source's notices: notes which are new since the last look. */
    public void notices(NoticeSnapshot s) {
        Seen had = seen.get(s.feed);
        if (had == null)
            seen.put(s.feed, had = new Seen());
        for (NoticeSnapshot.Item it : s.items)
            if (had.ids.put(it.notice.id, s.nowMs) == null && had.complete && !s.fromCache)
                add(Topic.of(s.feed), it.notice.id, s.nowMs);
        // A source is read in parts: until each was read once, nothing tells new from old.
        had.complete |= s.okMs > 0;
        for (Iterator<Long> i = had.ids.values().iterator(); i.hasNext();)
            if (s.nowMs - i.next() > FORGET_MS)
                i.remove();
    }

    private void add(Topic t, String id, long now) {
        String key = t + ":" + id;
        if (!fresh.containsKey(key))
            fresh.put(key, new Fresh(t, id, now));
    }

    // ---- who to tell -----------------------------------------------------------

    /**
     * Posts what is new and near you or in a zone. Call it after the above and
     * now and then: something may have been read since, or your position found.
     */
    public void look(Snapshot tfrs, Map<Feed, NoticeSnapshot> notices, long now, Format f) {
        if (fresh.isEmpty())
            return;
        LatLon self = position.self();
        double nearM = watch.nearM();
        Map<Topic, List<Post>> posts = new EnumMap<>(Topic.class);
        for (Iterator<Fresh> i = fresh.values().iterator(); i.hasNext();) {
            Fresh n = i.next();
            boolean old = Math.abs(now - n.sinceMs) > GIVE_UP_MS;
            if (!watch.on(n.topic)) {
                i.remove();
                continue;
            }
            Found x = n.topic == Topic.TFR ? tfr(tfrs, n.id, f)
                    : notice(notices.get(n.topic.feed), n.id, now, f);
            if (x == null || x.ready && !x.wanted || !x.ready && old) {
                i.remove(); // withdrawn, over, no area, or never readable
                continue;
            }
            if (!x.ready)
                continue;
            Where w = new Where();
            if (self != null && nearM > 0) {
                double d = x.distance(self, nearM);
                if (d <= nearM)
                    w.fromYou = d;
            }
            if (!n.zonesDone)
                for (Zone z : watch.zones())
                    if (z.alerts && x.distance(z.at, z.nm * Geo.METERS_PER_NM)
                            <= z.nm * Geo.METERS_PER_NM)
                        w.zones.add(z.name);
            n.zonesDone = true;
            if (self != null || nearM <= 0 || old)
                i.remove();
            if (w.none())
                continue;
            List<Post> l = posts.get(n.topic);
            if (l == null)
                posts.put(n.topic, l = new ArrayList<>());
            l.add(new Post(x, w, n.id));
        }
        for (Map.Entry<Topic, List<Post>> e : posts.entrySet())
            post(e.getKey(), e.getValue());
    }

    private void post(Topic t, List<Post> l) {
        if (t == Topic.TFR) {
            for (Post p : l)
                out.post(NOTIFY_BASE + Math.abs(p.id.hashCode() % 1000), true,
                        "New TFR: " + p.what.kind + ", " + p.where.text(),
                        p.what.text + p.where.also());
            return;
        }
        if (l.size() <= MAX_EACH) {
            for (Post p : l)
                out.post(NOTIFY_BASE + 1000 + Math.abs((t + ":" + p.id).hashCode() % 1000),
                        p.what.red, "New notice: " + p.what.kind + ", " + p.where.text(),
                        p.what.text + p.where.also());
            return;
        }
        boolean red = false;
        StringBuilder b = new StringBuilder();
        int named = 0;
        for (Post p : l) {
            red |= p.what.red;
            if (named < MAX_EACH) {
                b.append(named++ == 0 ? "" : "; ").append(p.what.name).append(", ")
                        .append(p.where.text());
            }
        }
        out.post(NOTIFY_BASE + 2000 + t.ordinal(), red, l.size() + " new: " + t.title,
                b + "; and " + (l.size() - MAX_EACH) + " more. Open TFR-TAK to see them.");
    }

    private static final class Post {
        final Found what;
        final Where where;
        final String id;

        Post(Found what, Where where, String id) {
            this.what = what;
            this.where = where;
            this.id = id;
        }
    }

    /** Where something is, as said in a notification. */
    private static final class Where {
        double fromYou = Double.NaN;
        final List<String> zones = new ArrayList<>();

        boolean none() {
            return Double.isNaN(fromYou) && zones.isEmpty();
        }

        String text() {
            return Double.isNaN(fromYou) ? zoneText()
                    : fromYou <= 0 ? "you are inside it"
                    : Format.distance(fromYou) + " from you";
        }

        /** What {@link #text} left out. */
        String also() {
            return Double.isNaN(fromYou) || zones.isEmpty() ? "" : " · also " + zoneText();
        }

        private String zoneText() {
            if (zones.size() > 3)
                return "in " + zones.size() + " of your zones";
            StringBuilder b = new StringBuilder(zones.size() == 1 ? "in zone " : "in zones ");
            for (int i = 0; i < zones.size(); i++)
                b.append(i == 0 ? "" : ", ").append(zones.get(i));
            return b.toString();
        }
    }

    /** Something new, as found in its source now. */
    private abstract static class Found {
        /** It has been read (else: wait). */
        boolean ready;
        /** It is not over, has an area, and isn't filtered out. */
        boolean wanted;
        boolean red;
        String kind = "", name = "", text = "";

        abstract double distance(LatLon from, double within);
    }

    /** Null if it is gone. */
    private Found tfr(Snapshot s, String id, Format f) {
        Snapshot.Item it = s == null ? null : s.find(id);
        if (it == null)
            return null;
        final Tfr t = it.tfr;
        Found x = new Found() {
            @Override
            double distance(LatLon from, double within) {
                return Rows.distance(t, from, within);
            }
        };
        x.ready = t != null;
        if (t == null)
            return x;
        Schedule.State st = t.stateAt(s.nowMs);
        x.wanted = st != Schedule.State.EXPIRED && t.hasOutline()
                && (!watch.securityOnly() || t.category.isSecurity());
        x.red = true;
        x.kind = t.category.label;
        x.name = t.place();
        x.text = t.place() + " · FDC " + t.id + " · " + (st == Schedule.State.ACTIVE ? "active now"
                : "starts " + f.when(t.nextChange(s.nowMs)));
        return x;
    }

    /** Null if it is gone. */
    private static Found notice(NoticeSnapshot s, String id, long now, Format f) {
        NoticeSnapshot.Item it = s == null ? null : s.find(id);
        if (it == null)
            return null;
        final Notice n = it.notice;
        Found x = new Found() {
            @Override
            double distance(LatLon from, double within) {
                return NoticeRows.distance(n, from, within);
            }
        };
        x.ready = n.isRead();
        Schedule.State st = n.stateAt(now);
        x.wanted = st != Schedule.State.EXPIRED && n.hasOutline();
        x.red = n.kind.severe;
        x.kind = n.kind.label;
        x.name = NoticeRows.name(n);
        x.text = (n.place.isEmpty() ? "" : n.place + " · ") + n.ref + " · "
                + (st == Schedule.State.PENDING ? "starts " + f.when(n.nextMs(now))
                        : n.hours.isEmpty() ? "active now" : "in force, times " + n.hours);
        return x;
    }

    // ---- national and airports ---------------------------------------------------

    /**
     * National Command Center events first seen now (not on the first
     * load), and airport ground stops / closures near you or in a zone
     * that weren't there before. Not for the saved copy read at start-up.
     */
    public void nas(NasSnapshot s, Format f) {
        if (watch.on(Topic.NATIONAL))
            for (National.Event e : s.newNational) {
                String title = (e.kind.severe ? "NATIONAL: " : "National: ")
                        + e.advisory.title;
                String msg = "FAA Command Center advisory " + e.advisory.number
                        + (e.text != null && e.text.eventEndMs > 0
                                ? " · planned to " + f.zulu(e.text.eventEndMs)
                                : "");
                out.post(NOTIFY_BASE + 500 + e.kind.ordinal(), e.kind.severe, title, msg);
            }
        if (s.airportsOkMs <= 0)
            return; // no airport data yet: nothing to compare against
        boolean quiet = nasFirst || !watch.on(Topic.AIRPORT);
        nasFirst = false;
        LatLon self = position.self();
        double nearM = watch.nearM();
        Set<String> now = new HashSet<>();
        for (AirportEvent e : s.airports) {
            if (!NearRows.stops(e))
                continue;
            now.add(e.key());
            if (quiet || alertedAirports.contains(e.key()) || Double.isNaN(e.lat))
                continue;
            LatLon at = new LatLon(e.lat, e.lon);
            Where w = new Where();
            if (self != null && nearM > 0) {
                double d = Geo.distance(self, at);
                if (d <= nearM)
                    w.fromYou = Math.max(1, d); // an airport has no inside
            }
            for (Zone z : watch.zones())
                if (z.alerts && Geo.distance(z.at, at) <= z.nm * Geo.METERS_PER_NM)
                    w.zones.add(z.name);
            if (w.none())
                continue;
            out.post(NOTIFY_BASE + 600 + Math.abs(e.key().hashCode() % 300), true,
                    e.type.label + ": " + e.airport + ", " + w.text(),
                    e.what + (e.reason.isEmpty() ? "" : " · " + e.reason) + w.also());
        }
        alertedAirports.retainAll(now);
        alertedAirports.addAll(now);
    }
}
