package com.atakmap.android.tfr.plugin.core.overlay;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;
import com.atakmap.android.tfr.plugin.core.present.MapPlan;
import com.atakmap.android.tfr.plugin.core.present.NoticePlan;
import com.atakmap.android.tfr.plugin.core.present.OverlayPlan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Everything TFR-TAK puts on a map, as host-neutral shapes and labels: the
 * TFR areas and their labels ({@link MapPlan}), the airspace outlines and
 * the GPS squares ({@link OverlayPlan}), the map groups they go in, and
 * what a tap on one of them opens. The ATAK layer (and later a desktop map
 * or TAK-X) only renders these, so the drawing rules live in one place.
 */
public final class Overlays {

    /** Map group of the TFR areas. */
    public static final String GROUP_TFR = "TFR-TAK";
    /** The TFR group's name in 0.1-0.3; a host removes it if left over. */
    public static final String OLD_GROUP_TFR = "TFRs (TFR-TAK)";
    public static final String GROUP_AIRSPACE = "FAA airspace (TFR-TAK)";
    public static final String GROUP_GPS = "GPS quality (TFR-TAK)";

    /** Line width of a TFR area. */
    public static final double TFR_WIDTH = 3.0;
    /** A TFR label shows once its area spans this much on screen. */
    public static final double LABEL_MIN_DP = MapPlan.LABEL_MIN_DP;

    /** What a tapped map item is. */
    public enum Tap {
        TFR, NOTICE, AIRSPACE, GPS, NONE
    }

    private Overlays() {
    }

    /** The TFR layer: area shapes and their labels. */
    public static final class TfrMap {
        public final List<OverlayShape> shapes;
        public final List<OverlayLabel> labels;

        TfrMap(List<OverlayShape> shapes, List<OverlayLabel> labels) {
            this.shapes = Collections.unmodifiableList(shapes);
            this.labels = Collections.unmodifiableList(labels);
        }

        /** Both together, this one first. */
        public TfrMap plus(TfrMap o) {
            List<OverlayShape> s = new ArrayList<>(shapes);
            s.addAll(o.shapes);
            List<OverlayLabel> l = new ArrayList<>(labels);
            l.addAll(o.labels);
            return new TfrMap(s, l);
        }
    }

    /** The TFRs to draw from a snapshot; empty for none (null). */
    public static TfrMap tfrs(Snapshot s, boolean securityOnly) {
        return map(s == null ? Collections.<MapPlan.Shape>emptyList()
                : MapPlan.build(s, securityOnly));
    }

    /**
     * The FAA's overseas security notices that give an outline; they go in
     * the TFR group, with the same kind of label. Empty for none (null).
     */
    public static TfrMap notices(NoticeSnapshot s, long now) {
        return map(s == null ? Collections.<MapPlan.Shape>emptyList()
                : NoticePlan.build(s, now));
    }

    private static TfrMap map(List<MapPlan.Shape> plan) {
        List<OverlayShape> shapes = new ArrayList<>();
        List<OverlayLabel> labels = new ArrayList<>();
        for (MapPlan.Shape sh : plan)
            shapes.add(OverlayShape.area(sh.uid, sh.tfrId, points(sh.outline),
                    true, sh.title, new Style(sh.stroke, sh.fill, TFR_WIDTH,
                            line(sh.line)),
                    sh.heightM, sh.label, sh.extentM));
        for (MapPlan.Label l : MapPlan.labels(plan))
            labels.add(new OverlayLabel(l.uid, l.text, l.anchor.lat,
                    l.anchor.lon, l.sw.lat, l.sw.lon, l.ne.lat, l.ne.lon,
                    l.shapeUids, LABEL_MIN_DP));
        return new TfrMap(shapes, labels);
    }

    /** Airspace outlines in (around) the view; see {@link OverlayPlan#airspace}. */
    public static List<OverlayShape> airspace(Map<AirLayer, List<AirFeature>> layers,
            double south, double west, double north, double east,
            double metersPerPixel) {
        return shapes(OverlayPlan.airspace(layers, south, west, north, east,
                metersPerPixel));
    }

    /** GPS squares in (around) the view; see {@link OverlayPlan#gps}. */
    public static List<OverlayShape> gps(DailyGrid g, double south, double west,
            double north, double east, double metersPerPixel) {
        return shapes(OverlayPlan.gps(g, south, west, north, east,
                metersPerPixel));
    }

    /** Whether a label is shown at this on-screen span (NaN: not shown). */
    public static boolean bigEnough(double screenPx, double minPixels) {
        return MapPlan.bigEnough(screenPx, minPixels);
    }

    /**
     * For a host that labels shapes by map tile level (ATAK's center label):
     * the resolution (m/pixel) of the coarsest level at which an area of
     * {@code extentM} spans {@code minPixels}; the label shows from there in.
     */
    public static double labelLevelResolution(double extentM, double minPixels) {
        return MapPlan.levelResolution(MapPlan.labelLevel(extentM, minPixels));
    }

    /** What a map item with this id is (one of ours or not). */
    public static Tap tapKind(String id) {
        if (id == null)
            return Tap.NONE;
        if (id.startsWith(OverlayPlan.AIR_PREFIX))
            return Tap.AIRSPACE;
        if (id.startsWith(OverlayPlan.GPS_PREFIX))
            return Tap.GPS;
        if (NoticePlan.idOf(id) != null)
            return Tap.NOTICE;
        return MapPlan.idOf(id) != null ? Tap.TFR : Tap.NONE;
    }

    /**
     * What a tap on it opens: the TFR's or notice's NOTAM id, the airspace feature's id,
     * or null (GPS squares open the GPS page; anything else, nothing).
     */
    public static String tapOwner(String id) {
        switch (tapKind(id)) {
            case TFR:
                return MapPlan.idOf(id);
            case NOTICE:
                return NoticePlan.idOf(id);
            case AIRSPACE:
                return OverlayPlan.airOwner(id);
            default:
                return null;
        }
    }

    static Style.Line line(MapPlan.Line l) {
        return l == MapPlan.Line.DASHED ? Style.Line.DASHED
                : l == MapPlan.Line.DOTTED ? Style.Line.DOTTED : Style.Line.SOLID;
    }

    static double[][] points(List<LatLon> ring) {
        double[][] p = new double[ring.size()][];
        for (int i = 0; i < p.length; i++)
            p[i] = new double[] { ring.get(i).lat, ring.get(i).lon };
        return p;
    }

    private static List<OverlayShape> shapes(List<OverlayPlan.Draw> plan) {
        List<OverlayShape> out = new ArrayList<>(plan.size());
        for (OverlayPlan.Draw d : plan)
            out.add(OverlayShape.area(d.uid, d.owner, points(d.points), true,
                    d.title, new Style(d.stroke, d.fill, d.weight, line(d.line)),
                    Double.NaN, null, Double.NaN));
        return out;
    }
}
