package com.atakmap.android.tfr.plugin.desktop;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayLabel;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.overlay.Style;
import com.atakmap.android.tfr.plugin.core.port.MapControl;
import com.atakmap.android.tfr.plugin.core.port.MapLayers;
import com.atakmap.android.tfr.plugin.core.port.PositionSource;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import javax.swing.JPanel;

/**
 * The desktop map: a plain latitude/longitude grid on Web Mercator (no map
 * imagery, so it works with no network at all) with TFR-TAK's map
 * groups drawn from the core's overlay model, the same shapes, colours and
 * line kinds the ATAK layer draws: GPS squares at the bottom, FAA airspace
 * above them, TFRs and the alert zones on top, then the labels (shown once a TFR's box
 * spans {@link OverlayLabel#minSpanDp} on screen, as on ATAK) and your
 * position. Drag to pan, wheel or +/- to zoom, click a shape for its
 * details.
 *
 * <p>It is the core's {@link MapLayers}, and its {@link #control()} the
 * core's {@link MapControl} (Component already has a bounds()). The core
 * calls it on the UI thread (the event dispatch thread); so do its own
 * mouse handlers.
 */
final class MapPanel extends JPanel implements MapLayers {

    private static final long serialVersionUID = 1L;
    private static final double MAX_LAT = 85.05112878;
    /** Metres per pixel at the equator at zoom 0 (256-pixel tiles). */
    static final double MPP0 = 156543.03392804097;
    private static final Color LAND = new Color(0x1E2421), GRID = new Color(0x323C36),
            GRID_TEXT = new Color(0x7F8C84), BACK = new Color(0x161A18);
    /** How near a line a click must be, in pixels. */
    private static final double HIT_PX = 6;

    private final PositionSource position;
    private double cLat, cLon, zoom;
    private List<OverlayShape> tfrShapes = Collections.emptyList();
    private List<OverlayLabel> tfrLabels = Collections.emptyList();
    private List<OverlayShape> noticeShapes = Collections.emptyList();
    private List<OverlayLabel> noticeLabels = Collections.emptyList();
    private List<OverlayShape> zoneShapes = Collections.emptyList();
    private List<OverlayLabel> zoneLabels = Collections.emptyList();
    private List<OverlayShape> air = Collections.emptyList();
    private List<OverlayShape> gps = Collections.emptyList();
    private boolean labels = true;
    private int dragX, dragY, mouseX = -1, mouseY = -1;
    private boolean dragged;

    /** A click on a shape: its map id. */
    Consumer<String> tapped = id -> { };
    /** The view moved or zoomed (the core waits for it to settle). */
    Runnable moved = () -> { };
    /** Right-click: the host's menu for a point. */
    Consumer<MouseEvent> menu = e -> { };

    MapPanel(PositionSource position, double lat, double lon, double zoom) {
        this.position = position;
        this.cLat = clampLat(lat);
        this.cLon = wrap(lon);
        this.zoom = clampZoom(zoom);
        setBackground(BACK);
        setFocusable(true);
        setToolTipText("");
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                dragX = e.getX();
                dragY = e.getY();
                dragged = false;
                requestFocusInWindow();
                if (e.isPopupTrigger())
                    menu.accept(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger())
                    menu.accept(e);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (e.getX() == dragX && e.getY() == dragY)
                    return;
                pan(e.getX() - dragX, e.getY() - dragY);
                dragX = e.getX();
                dragY = e.getY();
                dragged = true;
                mouseX = e.getX();
                mouseY = e.getY();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (dragged || e.getButton() != MouseEvent.BUTTON1)
                    return;
                String id = shapeAt(e.getX(), e.getY());
                if (id != null)
                    tapped.accept(id);
                else if (e.getClickCount() == 2)
                    zoomAt(e.getX(), e.getY(), 1);
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                mouseX = e.getX();
                mouseY = e.getY();
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                mouseX = -1;
                repaint();
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                zoomAt(e.getX(), e.getY(), -e.getPreciseWheelRotation() * 0.5);
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                int step = 80;
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_LEFT:
                        pan(step, 0);
                        break;
                    case KeyEvent.VK_RIGHT:
                        pan(-step, 0);
                        break;
                    case KeyEvent.VK_UP:
                        pan(0, step);
                        break;
                    case KeyEvent.VK_DOWN:
                        pan(0, -step);
                        break;
                    case KeyEvent.VK_PLUS:
                    case KeyEvent.VK_EQUALS:
                    case KeyEvent.VK_ADD:
                        zoomBy(1);
                        break;
                    case KeyEvent.VK_MINUS:
                    case KeyEvent.VK_SUBTRACT:
                        zoomBy(-1);
                        break;
                    default:
                        break;
                }
            }
        });
    }

    // ---- MapLayers ------------------------------------------------------

    @Override
    public void tfrs(Overlays.TfrMap map) {
        if (map == null)
            tfrs(Collections.<OverlayShape>emptyList(), Collections.<OverlayLabel>emptyList());
        else
            tfrs(map.shapes, map.labels);
    }

    void tfrs(List<OverlayShape> shapes, List<OverlayLabel> labels) {
        tfrShapes = new ArrayList<>(shapes);
        tfrLabels = new ArrayList<>(labels);
        repaint();
    }

    @Override
    public void notices(Overlays.TfrMap map) {
        noticeShapes = new ArrayList<>(map.shapes);
        noticeLabels = new ArrayList<>(map.labels);
        repaint();
    }

    @Override
    public void zones(Overlays.TfrMap map) {
        zoneShapes = new ArrayList<>(map.shapes);
        zoneLabels = new ArrayList<>(map.labels);
        repaint();
    }

    List<OverlayShape> zoneShapes() {
        return zoneShapes;
    }

    List<OverlayLabel> zoneLabels() {
        return zoneLabels;
    }

    List<OverlayShape> noticeShapes() {
        return noticeShapes;
    }

    List<OverlayLabel> noticeLabels() {
        return noticeLabels;
    }

    @Override
    public void labelsVisible(boolean on) {
        labels = on;
        repaint();
    }

    @Override
    public void airspace(List<OverlayShape> shapes) {
        air = new ArrayList<>(shapes);
        repaint();
    }

    @Override
    public void gps(List<OverlayShape> shapes) {
        gps = new ArrayList<>(shapes);
        repaint();
    }

    List<OverlayShape> tfrShapes() {
        return tfrShapes;
    }

    List<OverlayLabel> tfrLabels() {
        return tfrLabels;
    }

    List<OverlayShape> airShapes() {
        return air;
    }

    List<OverlayShape> gpsShapes() {
        return gps;
    }

    boolean labelsOn() {
        return labels;
    }

    // ---- MapControl -----------------------------------------------------

    /** The core's view of this map. */
    MapControl control() {
        return control;
    }

    private final MapControl control = new MapControl() {
        @Override
        public double[] bounds() {
            return viewBounds();
        }

        @Override
        public double resolution() {
            return MapPanel.this.resolution();
        }

        @Override
        public LatLon center() {
            return MapPanel.this.center();
        }

        @Override
        public void panTo(double lat, double lon) {
            goTo(lat, lon, zoom);
        }

        @Override
        public boolean fit(List<LatLon> points) {
            return MapPanel.this.fit(points);
        }
    };

    /** {south, west, north, east}; west above east across 180°; null before layout. */
    double[] viewBounds() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0)
            return null;
        double[] tl = latLon(0, 0), br = latLon(w, h);
        if (w >= size(zoom))
            return new double[] { br[0], -180, tl[0], 180 };
        return new double[] { br[0], tl[1], tl[0], br[1] };
    }

    /** Metres per pixel at the view's centre. */
    double resolution() {
        return MPP0 * Math.cos(Math.toRadians(cLat)) / Math.pow(2, zoom);
    }

    LatLon center() {
        return new LatLon(cLat, cLon);
    }

    boolean fit(List<LatLon> points) {
        if (points == null || points.isEmpty() || getWidth() <= 0 || getHeight() <= 0)
            return false;
        double s = 90, n = -90;
        double x0 = Double.NaN, minX = 0, maxX = 0;
        for (LatLon p : points) {
            if (p == null || !p.isValid())
                continue;
            s = Math.min(s, p.lat);
            n = Math.max(n, p.lat);
            // longitudes unwrapped around the first point
            double x = wx(p.lon, 0);
            if (Double.isNaN(x0)) {
                x0 = x;
                continue;
            }
            double d = nearest(x - x0, size(0));
            minX = Math.min(minX, d);
            maxX = Math.max(maxX, d);
        }
        if (Double.isNaN(x0))
            return false;
        double lon = (x0 + (minX + maxX) / 2) / size(0) * 360 - 180;
        double dx = Math.max(maxX - minX, 1e-9);
        double dy = Math.max(Math.abs(wy(s, 0) - wy(n, 0)), 1e-9);
        double z = Math.min(Math.log(getWidth() * 0.85 / dx),
                Math.log(getHeight() * 0.85 / dy)) / Math.log(2);
        double midY = (wy(s, 0) + wy(n, 0)) / 2;
        goTo(latOf(midY, 0), lon, Math.min(z, 16));
        return true;
    }

    // ---- view -----------------------------------------------------------

    double zoom() {
        return zoom;
    }

    void goTo(double lat, double lon, double z) {
        cLat = clampLat(lat);
        cLon = wrap(lon);
        if (!Double.isNaN(z))
            zoom = clampZoom(z);
        repaint();
        moved.run();
    }

    void zoomBy(double by) {
        zoomAt(getWidth() / 2, getHeight() / 2, by);
    }

    private void pan(int dx, int dy) {
        double px = wx(cLon, zoom) - dx, py = wy(cLat, zoom) - dy;
        py = Math.max(0, Math.min(size(zoom), py));
        cLat = clampLat(latOf(py, zoom));
        cLon = wrap(px / size(zoom) * 360 - 180);
        repaint();
        moved.run();
    }

    private void zoomAt(int x, int y, double by) {
        double[] before = latLon(x, y);
        zoom = clampZoom(zoom + by);
        // keep the point under the pointer where it was
        double px = wx(before[1], zoom) - (x - getWidth() / 2.0);
        double py = wy(before[0], zoom) - (y - getHeight() / 2.0);
        py = Math.max(0, Math.min(size(zoom), py));
        cLat = clampLat(latOf(py, zoom));
        cLon = wrap(px / size(zoom) * 360 - 180);
        repaint();
        moved.run();
    }

    private static double clampZoom(double z) {
        return Math.max(1, Math.min(z, 18));
    }

    private static double clampLat(double lat) {
        return Math.max(-MAX_LAT, Math.min(MAX_LAT, lat));
    }

    static double wrap(double lon) {
        return ((lon + 180) % 360 + 360) % 360 - 180;
    }

    // ---- projection: Web Mercator world pixels at a zoom -------------------

    private static double size(double z) {
        return 256 * Math.pow(2, z);
    }

    private static double wx(double lon, double z) {
        return (lon + 180) / 360 * size(z);
    }

    private static double wy(double lat, double z) {
        double phi = Math.toRadians(clampLat(lat));
        return (1 - Math.log(Math.tan(phi) + 1 / Math.cos(phi)) / Math.PI) / 2 * size(z);
    }

    private static double latOf(double y, double z) {
        double n = Math.PI * (1 - 2 * y / size(z));
        return Math.toDegrees(Math.atan(Math.sinh(n)));
    }

    /** d moved by whole worlds into [-s/2, s/2]. */
    private static double nearest(double d, double s) {
        d %= s;
        if (d > s / 2)
            d -= s;
        else if (d < -s / 2)
            d += s;
        return d;
    }

    double[] latLon(int x, int y) {
        double px = wx(cLon, zoom) + x - getWidth() / 2.0;
        double py = wy(cLat, zoom) + y - getHeight() / 2.0;
        return new double[] { latOf(py, zoom), wrap(px / size(zoom) * 360 - 180) };
    }

    /** Screen x of a longitude, on the copy of the world nearest the centre. */
    double x(double lon) {
        return getWidth() / 2.0 + nearest(wx(lon, zoom) - wx(cLon, zoom), size(zoom));
    }

    double y(double lat) {
        return getHeight() / 2.0 + wy(lat, zoom) - wy(cLat, zoom);
    }

    /**
     * A shape's outline on screen. Each point follows on from the one
     * before, so a shape across 180° stays in one piece.
     */
    private Path2D.Double path(OverlayShape sh) {
        Path2D.Double p = new Path2D.Double();
        int n = sh.pointCount();
        if (n == 0)
            return p;
        double s = size(zoom);
        double px = x(sh.lon(0));
        double prev = wx(sh.lon(0), zoom);
        p.moveTo(px, y(sh.lat(0)));
        for (int i = 1; i < n; i++) {
            double w = wx(sh.lon(i), zoom);
            px += nearest(w - prev, s);
            prev = w;
            p.lineTo(px, y(sh.lat(i)));
        }
        if (sh.isClosed())
            p.closePath();
        return p;
    }

    // ---- taps -----------------------------------------------------------

    /** The map id of the shape a click at (x, y) is about, or null. */
    String shapeAt(int x, int y) {
        String id = hit(zoneShapes, x, y); // only their lines
        if (id == null)
            id = hit(tfrShapes, x, y);
        if (id == null)
            id = hit(noticeShapes, x, y);
        if (id == null)
            id = hit(air, x, y);
        if (id == null)
            id = hit(gps, x, y);
        return id;
    }

    /** Of the shapes under the point, the smallest (inner DC rings win). */
    private String hit(List<OverlayShape> shapes, int x, int y) {
        String best = null;
        double bestArea = Double.MAX_VALUE;
        for (OverlayShape sh : shapes) {
            if (sh.kind == OverlayShape.Kind.CIRCLE || sh.pointCount() < 2)
                continue;
            Path2D.Double p = path(sh);
            boolean in;
            double area;
            if (sh.isClosed()) {
                // as on ATAK: inside counts only where it is filled
                in = !sh.style.noFill() && p.contains(x, y) || nearLine(sh, p, x, y);
                java.awt.geom.Rectangle2D b = p.getBounds2D();
                area = b.getWidth() * b.getHeight();
            } else {
                in = nearLine(sh, p, x, y);
                area = 0;
            }
            if (in && area < bestArea) {
                best = sh.id;
                bestArea = area;
            }
        }
        return best;
    }

    private static boolean nearLine(OverlayShape sh, Path2D.Double p, int x, int y) {
        java.awt.geom.PathIterator it = p.getPathIterator(null);
        double[] c = new double[6];
        double lx = 0, ly = 0, sx = 0, sy = 0;
        while (!it.isDone()) {
            int t = it.currentSegment(c);
            if (t == java.awt.geom.PathIterator.SEG_MOVETO) {
                lx = sx = c[0];
                ly = sy = c[1];
            } else if (t == java.awt.geom.PathIterator.SEG_LINETO) {
                if (Line2D.ptSegDist(lx, ly, c[0], c[1], x, y) <= HIT_PX)
                    return true;
                lx = c[0];
                ly = c[1];
            } else if (t == java.awt.geom.PathIterator.SEG_CLOSE) {
                if (Line2D.ptSegDist(lx, ly, sx, sy, x, y) <= HIT_PX)
                    return true;
            }
            it.next();
        }
        return false;
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        String id = shapeAt(e.getX(), e.getY());
        if (id == null)
            return null;
        for (List<OverlayShape> l : List.of(zoneShapes, tfrShapes, noticeShapes, air, gps))
            for (OverlayShape sh : l)
                if (sh.id.equals(id))
                    return sh.title;
        return null;
    }

    // ---- drawing --------------------------------------------------------

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(LAND);
            g.fillRect(0, 0, getWidth(), getHeight());
            grid(g);
            for (OverlayShape sh : gps)
                shape(g, sh);
            for (OverlayShape sh : air)
                shape(g, sh);
            for (OverlayShape sh : noticeShapes)
                shape(g, sh);
            for (OverlayShape sh : tfrShapes)
                shape(g, sh);
            for (OverlayShape sh : zoneShapes)
                shape(g, sh);
            if (labels) {
                for (OverlayLabel l : noticeLabels)
                    if (labelShown(l))
                        label(g, l);
                for (OverlayLabel l : tfrLabels)
                    if (labelShown(l))
                        label(g, l);
                for (OverlayLabel l : zoneLabels)
                    if (labelShown(l))
                        label(g, l);
            }
            self(g);
            corner(g);
        } finally {
            g.dispose();
        }
    }

    /** As on ATAK: once the label's box spans its minimum on screen. */
    boolean labelShown(OverlayLabel l) {
        double dx = Math.abs(nearest(wx(l.east, zoom) - wx(l.west, zoom), size(zoom)));
        double dy = Math.abs(wy(l.south, zoom) - wy(l.north, zoom));
        return Math.hypot(dx, dy) >= l.minSpanDp;
    }

    private static Color argb(int c) {
        return new Color(c, true);
    }

    static Stroke stroke(Style st) {
        // ATAK stroke weights (1-10) are about a pixel each on a desktop
        float w = (float) Math.max(1, st.width);
        switch (st.line) {
            case DASHED:
                return new BasicStroke(w, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10,
                        new float[] { 12, 8 }, 0);
            case DOTTED:
                return new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10,
                        new float[] { 1, w + 4 }, 0);
            default:
                return new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        }
    }

    private void shape(Graphics2D g, OverlayShape sh) {
        if (sh.kind == OverlayShape.Kind.CIRCLE || sh.pointCount() < 2)
            return; // the core draws no circles: TFR circles come as outlines
        Path2D.Double p = path(sh);
        if (!p.intersects(-50, -50, getWidth() + 100, getHeight() + 100))
            return;
        Style st = sh.style;
        if (sh.isClosed() && !st.noFill()) {
            g.setColor(argb(st.fillArgb));
            g.fill(p);
        }
        g.setColor(argb(st.strokeArgb));
        g.setStroke(stroke(st));
        g.draw(p);
    }

    private void label(Graphics2D g, OverlayLabel l) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        FontMetrics fm = g.getFontMetrics();
        String[] lines = l.text.split("\n");
        double cx = x(l.lon), cy = y(l.lat);
        int lh = fm.getHeight();
        int top = (int) Math.round(cy - lines.length * lh / 2.0) + fm.getAscent();
        for (int i = 0; i < lines.length; i++) {
            int w = fm.stringWidth(lines[i]);
            outlined(g, lines[i], (int) Math.round(cx - w / 2.0), top + i * lh);
        }
    }

    private void self(Graphics2D g) {
        LatLon me = position.self();
        if (me == null || !me.isValid())
            return;
        double px = x(me.lon), py = y(me.lat);
        g.setColor(new Color(0x2979FF));
        g.fill(new Ellipse2D.Double(px - 7, py - 7, 14, 14));
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2));
        g.draw(new Ellipse2D.Double(px - 7, py - 7, 14, 14));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        String t = "You";
        outlined(g, t, (int) px - g.getFontMetrics().stringWidth(t) / 2, (int) py + 22);
    }

    /** White text with a dark outline: readable over any shape. */
    private static void outlined(Graphics2D g, String t, int x, int y) {
        g.setColor(new Color(0, 0, 0, 200));
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++)
                if (dx != 0 || dy != 0)
                    g.drawString(t, x + dx, y + dy);
        g.setColor(Color.WHITE);
        g.drawString(t, x, y);
    }

    /** Latitude/longitude lines at a round spacing (there is no map image). */
    private void grid(Graphics2D g) {
        double[] tl = latLon(0, 0), br = latLon(getWidth(), getHeight());
        double spanDeg = Math.max(1e-6, tl[0] - br[0]);
        double step = Math.pow(10, Math.floor(Math.log10(spanDeg / 4)));
        if (spanDeg / step > 12)
            step *= 5;
        else if (spanDeg / step > 6)
            step *= 2;
        step = Math.min(step, 30);
        int dec = Math.max(0, Math.min(6, (int) Math.ceil(-Math.log10(step))));
        String fmt = "%." + dec + "f";
        g.setStroke(new BasicStroke(1));
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        for (double la = Math.ceil(br[0] / step) * step; la <= tl[0]; la += step) {
            int yy = (int) y(la);
            g.setColor(GRID);
            g.drawLine(0, yy, getWidth(), yy);
            g.setColor(GRID_TEXT);
            g.drawString(String.format(Locale.US, fmt, la), 4, yy - 2);
        }
        double lonSpan = getWidth() / size(zoom) * 360;
        double lstep = step;
        while (lonSpan / lstep > 40)
            lstep *= 2;
        double west = cLon - lonSpan / 2;
        for (double lo = Math.ceil(west / lstep) * lstep; lo <= west + lonSpan; lo += lstep) {
            int xx = (int) x(lo);
            g.setColor(GRID);
            g.drawLine(xx, 0, xx, getHeight());
            g.setColor(GRID_TEXT);
            g.drawString(String.format(Locale.US, fmt, wrap(lo)), xx + 2, getHeight() - 40);
        }
    }

    /** Bottom left: a scale bar and the position under the pointer. */
    private void corner(Graphics2D g) {
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        FontMetrics fm = g.getFontMetrics();
        double mpp = resolution();
        double target = mpp * 120;
        double nm = target / 1852;
        double unit = Math.pow(10, Math.floor(Math.log10(nm)));
        if (nm / unit >= 5)
            unit *= 5;
        else if (nm / unit >= 2)
            unit *= 2;
        int px = (int) Math.round(unit * 1852 / mpp);
        int x0 = 12, y0 = getHeight() - 32;
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(x0 - 6, y0 - 22, px + 12, 30);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2));
        g.drawLine(x0, y0, x0 + px, y0);
        g.drawLine(x0, y0 - 5, x0, y0 + 5);
        g.drawLine(x0 + px, y0 - 5, x0 + px, y0 + 5);
        g.drawString((unit >= 1 ? String.format(Locale.US, "%.0f", unit)
                : String.format(Locale.US, "%s", unit)) + " NM", x0, y0 - 8);
        if (mouseX >= 0) {
            double[] ll = latLon(mouseX, mouseY);
            String at = String.format(Locale.US, "%.5f, %.5f", ll[0], ll[1]);
            int w = fm.stringWidth(at);
            g.setColor(new Color(0, 0, 0, 170));
            g.fillRect(6, getHeight() - 6 - fm.getAscent() - 3, w + 8, fm.getHeight() + 4);
            g.setColor(Color.WHITE);
            g.drawString(at, 10, getHeight() - 8);
        }
    }
}
