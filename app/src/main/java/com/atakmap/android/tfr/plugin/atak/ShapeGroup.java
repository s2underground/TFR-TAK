package com.atakmap.android.tfr.plugin.atak;

import com.atakmap.android.maps.DefaultMapGroup;
import com.atakmap.android.maps.MapGroup;
import com.atakmap.android.maps.MapItem;
import com.atakmap.android.maps.MapView;
import com.atakmap.android.maps.Polyline;
import com.atakmap.android.maps.Shape;
import com.atakmap.android.overlay.DefaultMapGroupOverlay;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Style;
import com.atakmap.coremap.log.Log;
import com.atakmap.coremap.maps.coords.GeoPoint;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One named map group of flat outlines (an airspace layer set or the GPS
 * squares), listed in the Overlay Manager so users can hide it there. Only
 * draws the overlay model's shapes (core/overlay); must be used on the main
 * thread.
 */
public final class ShapeGroup {

    private static final String TAG = "TfrShapeGroup";

    private final MapView mapView;
    private final String name;
    private final String iconUri;
    /** uid -> signature of what is on the map now. */
    private final Map<String, String> drawn = new HashMap<>();
    private MapGroup group;
    private DefaultMapGroupOverlay overlay;

    public ShapeGroup(MapView mapView, String name, String iconUri) {
        this.mapView = mapView;
        this.name = name;
        this.iconUri = iconUri;
    }

    private MapGroup group() {
        if (group == null) {
            MapGroup existing = mapView.getRootGroup().findMapGroup(name);
            if (existing != null) {
                // Left over from a crash or an older load: start clean.
                group = existing;
                group.clearItems();
            } else {
                group = new DefaultMapGroup(name);
                mapView.getRootGroup().addGroup(group);
            }
            try {
                overlay = new DefaultMapGroupOverlay(mapView, group, iconUri);
                mapView.getMapOverlayManager().addOverlay(overlay);
            } catch (RuntimeException e) {
                Log.e(TAG, "Overlay Manager registration failed", e);
                overlay = null;
            }
        }
        return group;
    }

    /** Makes the map match the plan: adds, restyles and removes outlines. */
    public void apply(List<OverlayShape> plan) {
        if (plan.isEmpty() && group == null) {
            return;
        }
        MapGroup g = group();
        Set<String> wanted = new HashSet<>();
        for (OverlayShape d : plan) {
            wanted.add(d.id);
            String sig = d.signature();
            MapItem item = g.deepFindUID(d.id);
            if (item != null && item.getGroup() != null && sig.equals(drawn.get(d.id))) {
                continue;
            }
            try {
                if (item instanceof Polyline && item.getGroup() != null) {
                    style((Polyline) item, d);
                } else {
                    Polyline p = new Polyline(d.id);
                    style(p, d);
                    p.setVisible(g.getVisible());
                    g.addItem(p);
                }
                drawn.put(d.id, sig);
            } catch (RuntimeException e) {
                Log.e(TAG, "could not draw " + d.id, e);
            }
        }
        for (String uid : new HashSet<>(drawn.keySet())) {
            if (!wanted.contains(uid)) {
                MapItem it = g.deepFindUID(uid);
                if (it != null) {
                    it.removeFromGroup();
                }
                drawn.remove(uid);
            }
        }
    }

    /** ATAK's basic line style for a model line (DEFAULT: solid). */
    static int lineStyle(Style.Line l) {
        return l == Style.Line.DASHED ? Shape.BASIC_LINE_STYLE_DASHED
                : l == Style.Line.DOTTED ? Shape.BASIC_LINE_STYLE_DOTTED
                : Shape.BASIC_LINE_STYLE_SOLID;
    }

    private static void style(Polyline p, OverlayShape d) {
        GeoPoint[] pts = new GeoPoint[d.pointCount()];
        for (int i = 0; i < pts.length; i++) {
            pts[i] = new GeoPoint(d.lat(i), d.lon(i));
        }
        p.setPoints(pts);
        int style = Polyline.STYLE_CLOSED_MASK | Shape.STYLE_STROKE_MASK;
        if (!d.style.noFill()) {
            style |= Shape.STYLE_FILLED_MASK;
        }
        p.setStyle(style);
        p.setStrokeColor(d.style.strokeArgb);
        p.setFillColor(d.style.fillArgb);
        p.setStrokeWeight(d.style.width);
        p.setBasicLineStyle(lineStyle(d.style.line));
        p.setTitle(d.title);
        p.setClickable(true);
        p.setEditable(false);
        p.setMovable(false);
        p.setMetaBoolean("ignoreMenu", true);
        p.setMetaBoolean("archive", false);
        p.setMetaBoolean("nevercot", true);
        p.setMetaBoolean("removable", false);
    }

    public void dispose() {
        if (overlay != null) {
            try {
                mapView.getMapOverlayManager().removeOverlay(overlay);
            } catch (RuntimeException e) {
                Log.e(TAG, "Overlay Manager removal failed", e);
            }
            overlay = null;
        }
        if (group != null) {
            group.clearItems();
            try {
                mapView.getRootGroup().removeGroup(group);
            } catch (RuntimeException e) {
                Log.e(TAG, "group removal failed", e);
            }
            group = null;
        }
        drawn.clear();
    }
}
