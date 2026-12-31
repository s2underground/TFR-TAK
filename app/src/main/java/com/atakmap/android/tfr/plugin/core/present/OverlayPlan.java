package com.atakmap.android.tfr.plugin.core.present;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure plan of the map outlines for the airspace layers and the GPS-quality
 * squares, worked out off the main thread and handed to
 * {@link com.atakmap.android.tfr.plugin.atak.ShapeGroup} to draw.
 *
 * <p>Only what is in (or a quarter-screen around) the view is planned, outlines
 * smaller than {@link #MIN_PX} pixels are skipped, and the totals are capped so
 * a zoomed-out view of the whole country stays responsive.
 */
public final class OverlayPlan {

    public static final String AIR_PREFIX = AirFeature.UID_PREFIX;
    public static final String GPS_PREFIX = "tfrtak-gps-";
    /** Most airspace outlines drawn at once. */
    public static final int MAX_AIR_SHAPES = 700;
    /** Most GPS squares drawn at once (high ones first). */
    public static final int MAX_GPS_SHAPES = 1500;
    /** Outlines smaller than this on screen are skipped. */
    public static final double MIN_PX = 4.0;

    /** GPS colours: red, amber, green, grey. */
    public static final int GPS_BAD = 0xFFD9615A;
    public static final int GPS_DEGRADED = 0xFFD9A441;
    public static final int GPS_GOOD = 0xFF5FB37A;
    public static final int GPS_UNKNOWN = 0xFF8D96A1;

    private OverlayPlan() {
    }

    /** One outline to draw. */
    public static final class Draw {
        public final String uid;
        /** What a tap on it opens: the feature uid or the GPS square key. */
        public final String owner;
        public final List<LatLon> points;
        public final int stroke;
        public final int fill;
        public final MapPlan.Line line;
        public final double weight;
        public final String title;

        Draw(String uid, String owner, List<LatLon> points, int stroke, int fill,
                MapPlan.Line line, double weight, String title) {
            this.uid = uid;
            this.owner = owner;
            this.points = points;
            this.stroke = stroke;
            this.fill = fill;
            this.line = line;
            this.weight = weight;
            this.title = title;
        }

        /** Cheap fingerprint: an unchanged outline is left alone on the map. */
        public String signature() {
            String pts = points.isEmpty() ? ""
                    : points.get(0) + "/" + points.get(points.size() / 2);
            return points.size() + ":" + pts + ":" + stroke + ":" + fill + ":"
                    + line + ":" + weight + ":" + title;
        }
    }

    public static List<Draw> airspace(Map<AirLayer, List<AirFeature>> layers,
            double south, double west, double north, double east, double metersPerPixel) {
        double padLat = (north - south) / 4;
        double padLon = (east - west) / 4;
        double s = south - padLat, n = north + padLat;
        double w = west - padLon, e = east + padLon;
        List<Draw> out = new ArrayList<>();
        for (AirLayer l : AirLayer.values()) {
            List<AirFeature> fs = layers.get(l);
            if (fs == null) {
                continue;
            }
            MapPlan.Line line = l.line == AirLayer.Line.DASHED ? MapPlan.Line.DASHED
                    : l.line == AirLayer.Line.DOTTED ? MapPlan.Line.DOTTED
                    : MapPlan.Line.SOLID;
            double weight = l == AirLayer.UAS_GRID ? 1.0
                    : (l == AirLayer.ARTCC || l == AirLayer.MOA_W_A || l == AirLayer.FIR) ? 1.5
                    : 2.5;
            for (AirFeature f : fs) {
                if (out.size() >= MAX_AIR_SHAPES) {
                    return out;
                }
                if (!f.intersects(s, w, n, e)) {
                    continue;
                }
                if (metersPerPixel > 0 && f.extentM() / metersPerPixel < MIN_PX) {
                    continue;
                }
                for (int i = 0; i < f.rings.size(); i++) {
                    out.add(new Draw(f.uid + "~" + i, f.uid, f.rings.get(i),
                            f.stroke, f.fill, line, weight, f.name));
                }
            }
        }
        return out;
    }

    /** The feature uid behind a drawn outline uid, or null if it is not airspace. */
    public static String airOwner(String drawUid) {
        if (drawUid == null || !drawUid.startsWith(AIR_PREFIX)) {
            return null;
        }
        int t = drawUid.lastIndexOf('~');
        return t > 0 ? drawUid.substring(0, t) : drawUid;
    }

    public static List<Draw> gps(DailyGrid g, double south, double west, double north,
            double east, double metersPerPixel) {
        if (g == null) {
            return Collections.emptyList();
        }
        double padLat = (north - south) / 4;
        double padLon = (east - west) / 4;
        double s = south - padLat, n = north + padLat;
        double w = west - padLon, e = east + padLon;
        double sizeM = g.cell * 111320.0 * 0.5;
        List<Draw> high = new ArrayList<>();
        List<Draw> medium = new ArrayList<>();
        for (DailyGrid.Square q : g.flagged) {
            if (q.south() > n || q.south() + g.cell < s || q.west() > e || q.west() + g.cell < w) {
                continue;
            }
            if (metersPerPixel > 0 && sizeM / metersPerPixel < 1.0) {
                continue;
            }
            int col = gpsColor(q.level);
            Draw d = new Draw(GPS_PREFIX + q.key(), q.key(), q.corners(),
                    (col & 0xFFFFFF) | 0xB0000000, (col & 0xFFFFFF) | 0x55000000,
                    MapPlan.Line.SOLID, 1.0,
                    String.format(Locale.US, "GPS: %.0f%% of %d aircraft degraded (%s)",
                            q.percent, q.aircraft, DailyGrid.hours(q.hours)));
            (q.level == DailyGrid.Level.BAD ? high : medium).add(d);
        }
        high.addAll(medium);
        return high.size() > MAX_GPS_SHAPES ? high.subList(0, MAX_GPS_SHAPES) : high;
    }

    public static int gpsColor(DailyGrid.Level l) {
        switch (l) {
            case BAD:
                return GPS_BAD;
            case DEGRADED:
                return GPS_DEGRADED;
            case GOOD:
                return GPS_GOOD;
            default:
                return GPS_UNKNOWN;
        }
    }
}
