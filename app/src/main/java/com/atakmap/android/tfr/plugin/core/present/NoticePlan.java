package com.atakmap.android.tfr.plugin.core.present;

import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.region.AreaReader.Fit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * What to draw for the airspace notices, styled like the TFRs (solid = in
 * force, dashed = not yet, dotted = gone from its publisher's list) with a
 * fainter fill, since they can be hundreds of miles across. As with the
 * airspace layers, only what is in or around the view and big enough to
 * see; and labels that would sit on top of each other become one.
 */
public final class NoticePlan {

    public static final String UID_PREFIX = "tfrtak-ntc-";
    /** Most outlines drawn at once (the largest first). */
    public static final int MAX_SHAPES = 700;
    /** Outlines smaller than this on screen are skipped. */
    static final double MIN_PX = 4.0;
    /** Areas wider than this are drawn flat: as a box they would wall off the map. */
    static final double MAX_BOX_M = 600_000;
    /** Labels closer than this on screen are joined. */
    static final double JOIN_X_PX = 260, JOIN_Y_PX = 60;
    /** Most lines in a joined label. */
    static final int MAX_LINES = 3;

    private NoticePlan() {
    }

    /** Every outline of a source's notices. */
    public static List<MapPlan.Shape> build(NoticeSnapshot s, long now) {
        List<MapPlan.Shape> out = new ArrayList<>();
        for (NoticeSnapshot.Item it : s.items) {
            Notice n = it.notice;
            Schedule.State st = n.stateAt(now);
            if (st == Schedule.State.EXPIRED)
                continue;
            boolean active = st == Schedule.State.ACTIVE;
            MapPlan.Line line = it.possiblyWithdrawn ? MapPlan.Line.DOTTED
                    : active ? MapPlan.Line.SOLID : MapPlan.Line.DASHED;
            boolean strong = active && !it.possiblyWithdrawn && n.kind.severe;
            int fill = (strong ? 0x30000000 : 0x14000000) | n.kind.color & 0x00FFFFFF;
            String state = it.possiblyWithdrawn ? "possibly withdrawn"
                    : !active ? "not active now" : n.hours.isEmpty() ? "ACTIVE" : "SEE TIMES";
            if (n.fit == Fit.PART)
                state += " · PART OF THIS AREA";
            String range = n.vertical.isEmpty() ? "see notice" : n.vertical;
            int i = 0;
            for (List<LatLon> a : n.areas)
                out.add(new MapPlan.Shape(UID_PREFIX + n.key() + "~" + ++i, n.key(), "", a,
                        n.kind.color, fill, line, height(n), NoticeRows.head(n), range, state,
                        n.ref + " " + NoticeRows.head(n)));
        }
        return Collections.unmodifiableList(out);
    }

    /** Metres to raise it to; NaN = flat (unlimited, unknown or too wide). */
    private static double height(Notice n) {
        if (Double.isNaN(n.ceilingFt) || n.ceilingFt <= 0)
            return Double.NaN;
        double wide = Geo.distance(new LatLon(n.south, n.west), new LatLon(n.north, n.east));
        return wide > MAX_BOX_M ? Double.NaN : n.ceilingFt * Geo.METERS_PER_FOOT;
    }

    /**
     * The outlines to draw in a view, largest first so that small ones lie on
     * top; at most {@link #MAX_SHAPES}.
     */
    public static List<MapPlan.Shape> inView(List<MapPlan.Shape> all, double south, double west,
            double north, double east, double metersPerPixel) {
        double padLat = (north - south) / 4, padLon = (east - west) / 4;
        List<MapPlan.Shape> out = new ArrayList<>();
        for (MapPlan.Shape s : all) {
            if (s.sw.lat > north + padLat || s.ne.lat < south - padLat
                    || s.sw.lon > east + padLon || s.ne.lon < west - padLon)
                continue;
            if (metersPerPixel > 0 && s.extentM / metersPerPixel < MIN_PX)
                continue;
            out.add(s);
        }
        Collections.sort(out, new Comparator<MapPlan.Shape>() {
            @Override
            public int compare(MapPlan.Shape a, MapPlan.Shape b) {
                int c = Double.compare(b.extentM, a.extentM);
                return c != 0 ? c : a.uid.compareTo(b.uid);
            }
        });
        return out.size() > MAX_SHAPES ? new ArrayList<>(out.subList(0, MAX_SHAPES)) : out;
    }

    /**
     * One label per notice. An FAA ban and a European bulletin for the same
     * country have the same middle: labels that would cover each other at
     * this zoom become one with a line for each.
     */
    public static List<MapPlan.Label> labels(List<MapPlan.Shape> plan, double metersPerPixel) {
        List<Joined> done = new ArrayList<>();
        for (MapPlan.Label l : MapPlan.labels(plan)) {
            Joined to = null;
            if (metersPerPixel > 0) {
                if (l.extentM / metersPerPixel < MapPlan.LABEL_MIN_DP)
                    continue; // too small to be shown at this zoom by any host
                for (Joined j : done)
                    if (j.covers(l, metersPerPixel)) {
                        to = j;
                        break;
                    }
            }
            if (to == null)
                done.add(new Joined(l));
            else
                to.add(l);
        }
        List<MapPlan.Label> out = new ArrayList<>(done.size());
        for (Joined j : done)
            out.add(j.label());
        return out;
    }

    private static final class Joined {
        final MapPlan.Label first;
        final List<String> lines = new ArrayList<>();
        final List<String> shapes = new ArrayList<>();
        int more;

        Joined(MapPlan.Label l) {
            first = l;
            lines.add(l.text);
            shapes.addAll(l.shapeUids);
        }

        boolean covers(MapPlan.Label l, double mpp) {
            LatLon a = first.anchor, b = l.anchor;
            double y = Math.abs(a.lat - b.lat) * 111_320 / mpp;
            double x = Math.abs(a.lon - b.lon) * 111_320 * Math.cos(Math.toRadians(a.lat)) / mpp;
            return x < JOIN_X_PX && y < JOIN_Y_PX;
        }

        void add(MapPlan.Label l) {
            shapes.addAll(l.shapeUids);
            if (lines.contains(l.text))
                return;
            if (lines.size() < MAX_LINES)
                lines.add(l.text);
            else
                more++;
        }

        MapPlan.Label label() {
            StringBuilder b = new StringBuilder();
            for (String s : lines)
                b.append(b.length() == 0 ? "" : "\n").append(s);
            if (more > 0)
                b.append("\n+ ").append(more).append(" more here");
            return new MapPlan.Label(first.uid, b.toString(), first.anchor, first.extentM, shapes,
                    first.sw, first.ne);
        }
    }

    /** The notice a map item of ours belongs to ("OVERSEAS:A0062/26"); null if it isn't one. */
    public static String keyOf(String uid) {
        if (uid == null || !uid.startsWith(UID_PREFIX))
            return null;
        int t = uid.lastIndexOf('~');
        String key = t < 0 ? "" : uid.substring(UID_PREFIX.length(), t);
        return Notice.feedOf(key) == null ? null : key;
    }
}
