package com.atakmap.android.tfr.plugin.core.overlay;

/**
 * One shape TFR-TAK draws on the map, described without any map API: a TFR
 * area (closed, maybe extruded, with its one-line label), an airspace
 * outline or a GPS square. A host (ATAK, later a desktop map or TAK-X)
 * renders it. The fields shared with Blast-TAK's core come first; owner,
 * height, label and extent are TFR-TAK's.
 */
public final class OverlayShape {

    public enum Kind {
        CIRCLE, POLYGON, POLYLINE
    }

    public final Kind kind;
    /** The map id (unique on the map, stable between redraws). */
    public final String id;
    /**
     * What a tap on it is about: the TFR's NOTAM id, the airspace feature's
     * id or the GPS square's key. May be null.
     */
    public final String owner;
    public final String title;
    public final Style style;
    /** Circle radius in metres (NaN for other kinds). */
    public final double radiusM;
    /** Extrusion height above ground in metres; NaN = flat. */
    public final double heightM;
    /**
     * Label for a host that can only label the shape itself (ATAK's center
     * label); null for none. Hosts that can, draw {@link OverlayLabel}s.
     */
    public final String label;
    /** Bounding-box diagonal in metres, for that label's zoom; NaN if unused. */
    public final double extentM;
    /** Polygon/polyline points as {lat, lon} (null for circles). */
    private final double[][] points;
    /** {@link #signature}, once worked out: big outlines are compared often. */
    private String signature;

    private OverlayShape(Kind kind, String id, String owner, String title,
            Style style, double radiusM, double heightM, String label,
            double extentM, double[][] points) {
        this.kind = kind;
        this.id = id;
        this.owner = owner;
        this.title = title;
        this.style = style;
        this.radiusM = radiusM;
        this.heightM = heightM;
        this.label = label;
        this.extentM = extentM;
        this.points = points;
    }

    public static OverlayShape circle(String id, double radiusM, String title,
            Style style) {
        return new OverlayShape(Kind.CIRCLE, id, null, title, style, radiusM,
                Double.NaN, null, Double.NaN, null);
    }

    /** A closed outline ({@code closed}) or an open line. */
    public static OverlayShape outline(String id, double[][] latLon,
            boolean closed, String title, Style style) {
        return area(id, null, latLon, closed, title, style, Double.NaN, null,
                Double.NaN);
    }

    /** An outline with TFR-TAK's extras (see the fields). */
    public static OverlayShape area(String id, String owner, double[][] latLon,
            boolean closed, String title, Style style, double heightM,
            String label, double extentM) {
        double[][] copy = new double[latLon.length][];
        for (int i = 0; i < latLon.length; i++)
            copy[i] = new double[] { latLon[i][0], latLon[i][1] };
        return new OverlayShape(closed ? Kind.POLYGON : Kind.POLYLINE, id,
                owner, title, style, Double.NaN, heightM, label, extentM, copy);
    }

    public boolean isClosed() {
        return kind == Kind.POLYGON;
    }

    /** True if the host should raise it as a 3D box of {@link #heightM}. */
    public boolean extruded() {
        return !Double.isNaN(heightM);
    }

    public int pointCount() {
        return points == null ? 0 : points.length;
    }

    public double lat(int i) {
        return points[i][0];
    }

    public double lon(int i) {
        return points[i][1];
    }

    /**
     * Changes when anything a host draws changes (every point counts), so a
     * host can leave an unchanged shape alone.
     */
    public String signature() {
        if (signature != null)
            return signature;
        long h = 17;
        for (int i = 0; i < pointCount(); i++) {
            h = h * 31 + Double.doubleToLongBits(points[i][0]);
            h = h * 31 + Double.doubleToLongBits(points[i][1]);
        }
        signature = kind + "|" + pointCount() + "|" + h + "|" + radiusM + "|"
                + style.strokeArgb + "|" + style.fillArgb + "|" + style.width
                + "|" + style.line + "|" + heightM + "|" + label + "|" + title
                + "|" + owner;
        return signature;
    }
}
