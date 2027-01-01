package com.s2underground.tfrtak.takx;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayLabel;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.overlay.Style;
import com.atakmap.android.tfr.plugin.core.port.MapControl;
import com.atakmap.android.tfr.plugin.core.port.MapLayers;

import gov.nasa.worldwind.SceneController;
import gov.nasa.worldwind.View;
import gov.nasa.worldwind.WorldWindow;
import gov.nasa.worldwind.avlist.AVKey;
import gov.nasa.worldwind.avlist.AVList;
import gov.nasa.worldwind.event.SelectEvent;
import gov.nasa.worldwind.event.SelectListener;
import gov.nasa.worldwind.geom.Position;
import gov.nasa.worldwind.geom.Sector;
import gov.nasa.worldwind.geom.Vec4;
import gov.nasa.worldwind.globes.Globe;
import gov.nasa.worldwind.layers.RenderableLayer;
import gov.nasa.worldwind.render.AbstractSurfaceShape;
import gov.nasa.worldwind.render.AnnotationAttributes;
import gov.nasa.worldwind.render.BasicShapeAttributes;
import gov.nasa.worldwind.render.DrawContext;
import gov.nasa.worldwind.render.GlobeAnnotation;
import gov.nasa.worldwind.render.Material;
import gov.nasa.worldwind.render.SurfacePolygon;
import gov.nasa.worldwind.render.SurfacePolyline;
import gov.tak.api.maps.coords.GeoPoint;
import gov.takx.api.coordinatesystem.RaptorLocation;
import gov.takx.api.globe.IGlobeDelegate;
import gov.takx.api.layer.IRaptorLayer;
import gov.takx.api.layer.LayerGroup;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Color;
import java.awt.Font;
import java.awt.Insets;
import java.awt.Point;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The TAK-X globe for the core: its map groups and their labels as
 * WorldWind layers, the view, and clicks on TFR-TAK's shapes.
 *
 * <ul>
 * <li>GPS squares, FAA airspace, notices, TFRs and alert zones are surface shapes
 * in a layer each, in that order (TFRs over the rest, but for the zones' lines), with the colours, fills, widths and
 * line kinds of the overlay model, as ATAK draws them seen from above.
 * Larger TFR areas are drawn first, so a click on the DC rings picks the
 * inner one.</li>
 * <li>TFR labels are annotations, shown while the label's box spans its
 * {@link OverlayLabel#minSpanDp} on screen (the ATAK label layer's rule),
 * checked whenever the view moves.</li>
 * <li>A left click on a shape hands its map id to {@link #tapped}.</li>
 * <li>The view is watched ({@link #checkView}, from a timer): when it
 * changes, {@link #moved} runs and the labels are checked again.</li>
 * </ul>
 *
 * <p>The globe may not exist when the plugin starts: the layers go on it
 * once it does ({@link #attach}), with what was drawn meanwhile. The UI
 * thread only (the event dispatch thread).
 */
final class TakxMap implements MapControl, MapLayers {

    private static final Logger LOG = LoggerFactory.getLogger(TakxMap.class);

    /** The map id on each shape TFR-TAK draws. */
    static final String KEY_ID = "tfrtak.id";
    /** Bit patterns for dashed and dotted lines (Blast's TAK-X build). */
    static final short DASHED = (short) 0xFF00, DOTTED = (short) 0xAAAA;

    private final Supplier<IGlobeDelegate> globe;
    final Group gps = new Group(Overlays.GROUP_GPS);
    final Group air = new Group(Overlays.GROUP_AIRSPACE);
    final Group notices = new Group(Overlays.GROUP_NOTICES);
    final Group tfr = new Group(Overlays.GROUP_TFR);
    final Group zones = new Group(Overlays.GROUP_ZONES);
    final RenderableLayer labelLayer = new RenderableLayer();
    private final AnnotationAttributes labelStyle = new AnnotationAttributes();
    private final List<IRaptorLayer> added = new ArrayList<>();
    private IGlobeDelegate attachedTo;
    private WorldWindow window;
    private final SelectListener clicks = this::selected;
    private List<OverlayLabel> labels = Collections.emptyList();
    private List<OverlayLabel> noticeLabels = Collections.emptyList();
    private List<OverlayLabel> zoneLabels = Collections.emptyList();
    private final Map<String, GlobeAnnotation> labelViews = new HashMap<>();
    private boolean labelsOn = true;
    private String lastView;

    /** A click on one of TFR-TAK's shapes: its map id. */
    Consumer<String> tapped = id -> { };
    /** The view moved or zoomed (the core waits for it to settle). */
    Runnable moved = () -> { };

    TakxMap(Supplier<IGlobeDelegate> globe) {
        this.globe = globe;
        labelLayer.setName("TFR labels (TFR-TAK)");
        labelLayer.setPickEnabled(false);
        labelStyle.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        labelStyle.setTextColor(Color.WHITE);
        labelStyle.setBackgroundColor(new Color(0, 0, 0, 150));
        labelStyle.setBorderWidth(0);
        labelStyle.setCornerRadius(2);
        labelStyle.setInsets(new Insets(2, 5, 2, 5));
        labelStyle.setLeader(AVKey.SHAPE_NONE);
        labelStyle.setFrameShape(AVKey.SHAPE_RECTANGLE);
        labelStyle.setAdjustWidthToText(AVKey.SIZE_FIT_TEXT);
        labelStyle.setTextAlign(AVKey.CENTER);
        labelStyle.setDrawOffset(new Point(0, 0));
    }

    // ---- the globe --------------------------------------------------------

    /** Puts the layers on the globe if it is there now; true once on. */
    boolean attach() {
        if (attachedTo != null)
            return true;
        IGlobeDelegate g = globe();
        if (g == null)
            return false;
        try {
            for (RenderableLayer l : new RenderableLayer[] { gps.layer, air.layer,
                    notices.layer, tfr.layer, zones.layer, labelLayer })
                added.add(g.addLayer(l, LayerGroup.UNLISTED_OVERLAY));
            window = windowOf(g);
            if (window != null)
                window.addSelectListener(clicks);
            attachedTo = g;
            redraw();
            return true;
        } catch (RuntimeException | LinkageError e) {
            LOG.warn("could not put TFR-TAK's layers on the globe", e);
            // take off what went on, so the next try doesn't add them twice
            try {
                for (IRaptorLayer l : added)
                    if (l != null)
                        g.removeLayer(l);
            } catch (RuntimeException | LinkageError e2) {
                LOG.debug("could not take the layers off again", e2);
            }
            added.clear();
            window = null;
            return false;
        }
    }

    /** Takes everything off the globe (plugin stopping). */
    void detach() {
        IGlobeDelegate g = attachedTo;
        attachedTo = null;
        try {
            if (window != null)
                window.removeSelectListener(clicks);
            if (g != null)
                for (IRaptorLayer l : added)
                    if (l != null)
                        g.removeLayer(l);
        } catch (RuntimeException | LinkageError e) {
            LOG.warn("TFR-TAK's layers did not come off cleanly", e);
        }
        added.clear();
        window = null;
    }

    private IGlobeDelegate globe() {
        try {
            return globe.get();
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    /**
     * The globe's WorldWind window, as WorldWind's own interface (TAK-X's
     * type also extends JOGL types this plugin doesn't compile against).
     */
    private static WorldWindow windowOf(IGlobeDelegate g) {
        Object w = g == null ? null : g.getWorldWindow();
        return w instanceof WorldWindow ? (WorldWindow) w : null;
    }

    private View view() {
        WorldWindow w = window != null ? window : windowOf(globe());
        return w == null ? null : w.getView();
    }

    private void redraw() {
        IGlobeDelegate g = attachedTo;
        if (g == null)
            return;
        try {
            g.redraw();
        } catch (RuntimeException | LinkageError e) {
            LOG.debug("redraw failed", e);
        }
    }

    // ---- MapLayers -------------------------------------------------------

    @Override
    public void tfrs(Overlays.TfrMap map) {
        if (map == null)
            tfrs(Collections.<OverlayShape>emptyList(), Collections.<OverlayLabel>emptyList());
        else
            tfrs(map.shapes, map.labels);
    }

    /** The TFR shapes and labels to show (empty: none). */
    void tfrs(List<OverlayShape> shapes, List<OverlayLabel> newLabels) {
        // larger areas first: the inner DC rings end up on top
        List<OverlayShape> sorted = new ArrayList<>(shapes);
        sorted.sort(Comparator.comparingDouble(TakxMap::boxArea).reversed());
        tfr.set(sorted);
        labels = new ArrayList<>(newLabels);
        updateLabels();
        redraw();
    }

    @Override
    public void notices(Overlays.TfrMap map) {
        notices.set(map.shapes); // the core has the largest first already
        noticeLabels = new ArrayList<>(map.labels);
        updateLabels();
        redraw();
    }

    @Override
    public void zones(Overlays.TfrMap map) {
        zones.set(map.shapes);
        zoneLabels = new ArrayList<>(map.labels);
        updateLabels();
        redraw();
    }

    /** The TFR labels drawn now or when their box is big enough. */
    List<OverlayLabel> tfrLabels() {
        return Collections.unmodifiableList(labels);
    }

    @Override
    public void labelsVisible(boolean on) {
        labelsOn = on;
        updateLabels();
        redraw();
    }

    @Override
    public void airspace(List<OverlayShape> shapes) {
        air.set(shapes);
        redraw();
    }

    @Override
    public void gps(List<OverlayShape> shapes) {
        gps.set(shapes);
        redraw();
    }

    private static double boxArea(OverlayShape sh) {
        int n = sh.pointCount();
        if (n == 0)
            return 0;
        double s = 90, w = 180, nn = -90, e = -180;
        for (int i = 0; i < n; i++) {
            s = Math.min(s, sh.lat(i));
            nn = Math.max(nn, sh.lat(i));
            w = Math.min(w, sh.lon(i));
            e = Math.max(e, sh.lon(i));
        }
        return (nn - s) * (e - w);
    }

    /** One map group: its layer, and its shapes by map id (kept while unchanged). */
    static final class Group {
        final RenderableLayer layer = new RenderableLayer();
        private final Map<String, AbstractSurfaceShape> views = new HashMap<>();
        private final Map<String, String> signatures = new HashMap<>();

        Group(String name) {
            layer.setName(name);
        }

        void set(List<OverlayShape> shapes) {
            Map<String, AbstractSurfaceShape> keep = new HashMap<>();
            Map<String, String> sigs = new HashMap<>();
            layer.removeAllRenderables();
            for (OverlayShape sh : shapes) {
                if (sh.kind == OverlayShape.Kind.CIRCLE || sh.pointCount() < 2)
                    continue; // the core draws no circles: TFR circles come as outlines
                String sig = sh.signature();
                AbstractSurfaceShape v = views.get(sh.id);
                if (v == null || !sig.equals(signatures.get(sh.id)))
                    v = shape(sh);
                keep.put(sh.id, v);
                sigs.put(sh.id, sig);
                layer.addRenderable(v);
            }
            views.clear();
            views.putAll(keep);
            signatures.clear();
            signatures.putAll(sigs);
        }

        int size() {
            return layer.getNumRenderables();
        }
    }

    static AbstractSurfaceShape shape(OverlayShape sh) {
        List<gov.nasa.worldwind.geom.LatLon> pts = new ArrayList<>();
        for (int i = 0; i < sh.pointCount(); i++)
            pts.add(gov.nasa.worldwind.geom.LatLon.fromDegrees(sh.lat(i), sh.lon(i)));
        BasicShapeAttributes a = attributes(sh.style, sh.isClosed());
        AbstractSurfaceShape v = sh.isClosed() ? new SurfacePolygon(a, pts)
                : new SurfacePolyline(a, pts);
        v.setValue(KEY_ID, sh.id);
        v.setValue(AVKey.DISPLAY_NAME, sh.title);
        return v;
    }

    static BasicShapeAttributes attributes(Style st, boolean closed) {
        BasicShapeAttributes a = new BasicShapeAttributes();
        Color stroke = new Color(st.strokeArgb, true);
        a.setOutlineMaterial(new Material(new Color(stroke.getRed(), stroke.getGreen(),
                stroke.getBlue())));
        a.setOutlineOpacity(stroke.getAlpha() / 255.0);
        // ATAK stroke weights (1-10) are about a pixel each on a desktop
        a.setOutlineWidth(Math.max(1, st.width));
        a.setDrawOutline(true);
        boolean fill = closed && !st.noFill();
        a.setDrawInterior(fill);
        if (fill) {
            Color f = new Color(st.fillArgb, true);
            a.setInteriorMaterial(new Material(new Color(f.getRed(), f.getGreen(), f.getBlue())));
            a.setInteriorOpacity(f.getAlpha() / 255.0);
        }
        if (st.line == Style.Line.DASHED) {
            a.setOutlineStipplePattern(DASHED);
            a.setOutlineStippleFactor(2);
        } else if (st.line == Style.Line.DOTTED) {
            a.setOutlineStipplePattern(DOTTED);
            a.setOutlineStippleFactor(2);
        }
        a.setEnableAntialiasing(true);
        return a;
    }

    // ---- labels ------------------------------------------------------------

    /** Shows the labels whose box is big enough on screen now. */
    void updateLabels() {
        labelLayer.removeAllRenderables();
        if (!labelsOn)
            return;
        Map<String, GlobeAnnotation> keep = new HashMap<>();
        List<OverlayLabel> all = new ArrayList<>(noticeLabels);
        all.addAll(labels);
        all.addAll(zoneLabels);
        for (OverlayLabel l : all) {
            GlobeAnnotation a = labelViews.get(l.id + "|" + l.signature());
            if (a == null) {
                a = new GlobeAnnotation(l.text, Position.fromDegrees(l.lat, l.lon, 0),
                        labelStyle);
                a.setAlwaysOnTop(true);
            }
            keep.put(l.id + "|" + l.signature(), a);
            if (labelShown(l))
                labelLayer.addRenderable(a);
        }
        labelViews.clear();
        labelViews.putAll(keep);
    }

    int labelsShown() {
        return labelLayer.getNumRenderables();
    }

    /** As on ATAK: once the box's diagonal spans the label's minimum on screen. */
    boolean labelShown(OverlayLabel l) {
        View v = view();
        Globe g = v == null ? null : v.getGlobe();
        if (g == null)
            return true; // can't tell: show it
        try {
            Vec4 a = v.project(g.computePointFromPosition(Position.fromDegrees(l.south, l.west,
                    0)));
            Vec4 b = v.project(g.computePointFromPosition(Position.fromDegrees(l.north, l.east,
                    0)));
            if (a == null || b == null)
                return false;
            return Math.hypot(a.x - b.x, a.y - b.y) >= l.minSpanDp;
        } catch (RuntimeException e) {
            return true;
        }
    }

    // ---- view and clicks -------------------------------------------------

    /**
     * Called from a timer: puts the layers on the globe once it exists,
     * and when the view has changed since the last look, checks the labels
     * and tells the core.
     */
    void checkView() {
        if (!attach())
            return;
        View v = view();
        String now = null;
        try {
            if (v != null) {
                Position eye = v.getCurrentEyePosition();
                now = eye + "|" + v.getHeading() + "|" + v.getPitch() + "|" + v.getViewport();
            }
        } catch (RuntimeException e) {
            now = null;
        }
        if (now == null || now.equals(lastView))
            return;
        boolean first = lastView == null;
        lastView = now;
        updateLabels();
        redraw();
        if (!first)
            moved.run();
    }

    private void selected(SelectEvent e) {
        try {
            if (!e.isLeftClick() || !e.hasObjects())
                return;
            String id = idOf(e.getTopObject());
            if (id == null)
                return;
            e.consume();
            tapped.accept(id);
        } catch (RuntimeException ex) {
            // never throw into TAK-X's own event handling
            LOG.warn("click on the globe not handled", ex);
        }
    }

    /** The map id of one of TFR-TAK's shapes, else null. */
    static String idOf(Object o) {
        if (!(o instanceof AVList))
            return null;
        Object id = ((AVList) o).getValue(KEY_ID);
        return id instanceof String ? (String) id : null;
    }

    // ---- MapControl ------------------------------------------------------

    /** The visible area as WorldWind last drew it. */
    @Override
    public double[] bounds() {
        WorldWindow w = window != null ? window : windowOf(globe());
        try {
            SceneController sc = w == null ? null : w.getSceneController();
            DrawContext dc = sc == null ? null : sc.getDrawContext();
            Sector s = dc == null ? null : dc.getVisibleSector();
            if (s == null)
                return null;
            return new double[] { s.getMinLatitude().degrees, s.getMinLongitude().degrees,
                    s.getMaxLatitude().degrees, s.getMaxLongitude().degrees };
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    /** Ground metres per pixel at the view's centre; infinite when unknown. */
    @Override
    public double resolution() {
        try {
            View v = view();
            if (v == null)
                return Double.POSITIVE_INFINITY;
            Vec4 eye = v.getCurrentEyePoint();
            Vec4 c = v.getCenterPoint();
            double d = eye != null && c != null ? eye.distanceTo3(c)
                    : v.getCurrentEyePosition().getElevation();
            double mpp = v.computePixelSizeAtDistance(d);
            return mpp > 0 ? mpp : Double.POSITIVE_INFINITY;
        } catch (RuntimeException | LinkageError e) {
            return Double.POSITIVE_INFINITY;
        }
    }

    @Override
    public LatLon center() {
        try {
            IGlobeDelegate g = globe();
            GeoPoint c = g == null ? null : g.getCenterLocation();
            return c == null || !c.isValid() ? null : new LatLon(c.getLatitude(),
                    c.getLongitude());
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    @Override
    public void panTo(double lat, double lon) {
        IGlobeDelegate g = globe();
        if (g == null)
            return;
        try {
            g.centerOn(new RaptorLocation(lat, lon, 0));
        } catch (RuntimeException | LinkageError e) {
            LOG.warn("could not pan", e);
        }
    }

    @Override
    public boolean fit(List<LatLon> points) {
        IGlobeDelegate g = globe();
        if (g == null || points == null || points.isEmpty())
            return false;
        double s = 90, w = 180, n = -90, e = -180;
        for (LatLon p : points) {
            if (p == null || !p.isValid())
                continue;
            s = Math.min(s, p.lat);
            n = Math.max(n, p.lat);
            w = Math.min(w, p.lon);
            e = Math.max(e, p.lon);
        }
        if (s > n || w > e)
            return false;
        try {
            if (e - w > 180) {
                // across 180° (the far Aleutians): centre on it, keeping the zoom
                double w2 = 360, e2 = 0;
                for (LatLon p : points) {
                    if (p == null || !p.isValid())
                        continue;
                    double lon = p.lon < 0 ? p.lon + 360 : p.lon;
                    w2 = Math.min(w2, lon);
                    e2 = Math.max(e2, lon);
                }
                double mid = (w2 + e2) / 2;
                g.centerOn(new RaptorLocation((s + n) / 2, mid > 180 ? mid - 360 : mid, 0));
                return true;
            }
            g.goTo(Sector.fromDegrees(s, n, w, e));
            return true;
        } catch (RuntimeException | LinkageError ex) {
            LOG.warn("could not fit the view", ex);
            return false;
        }
    }
}
