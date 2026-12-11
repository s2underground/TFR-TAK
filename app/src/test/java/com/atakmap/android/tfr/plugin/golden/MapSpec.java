package com.atakmap.android.tfr.plugin.golden;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.present.MapPlan;
import com.atakmap.android.tfr.plugin.core.present.OverlayPlan;

import java.util.List;
import java.util.Locale;

/**
 * What the ATAK layer puts on the map, transcribed by hand from
 * atak/MapLayer, atak/LabelLayer and atak/ShapeGroup (1.2). Those classes
 * need ATAK to run, so the goldens lock this transcription of them; when
 * the ATAK layer is changed, this file must be changed with it, and the
 * goldens show the effect.
 */
final class MapSpec {

    // ATAK constants (checked against the 5.5.1.8 SDK).
    static final int STYLE_FILLED_MASK = 1, STYLE_STROKE_MASK = 2, STYLE_CLOSED_MASK = 4;
    static final int LINE_SOLID = 0, LINE_DASHED = 1, LINE_DOTTED = 2;

    private MapSpec() {
    }

    static String groups() {
        return "groups: \"TFR-TAK\" (TFRs, removes old \"TFRs (TFR-TAK)\"), "
                + "\"FAA airspace (TFR-TAK)\", \"GPS quality (TFR-TAK)\"; "
                + "each listed in Overlay Manager with the plugin icon\n";
    }

    static int line(MapPlan.Line l) {
        return l == MapPlan.Line.DASHED ? LINE_DASHED
                : l == MapPlan.Line.DOTTED ? LINE_DOTTED : LINE_SOLID;
    }

    static String hex(int c) {
        return String.format(Locale.ROOT, "#%08X", c);
    }

    /** MapLayer.style(): one TFR area polyline. */
    static String tfrShape(MapPlan.Shape s, boolean fallbackLabels, double minPixels) {
        StringBuilder b = new StringBuilder();
        b.append("polyline ").append(s.uid).append(" in TFR-TAK\n");
        b.append("  points ").append(points(s.outline)).append('\n');
        b.append("  style ").append(STYLE_CLOSED_MASK | STYLE_STROKE_MASK | STYLE_FILLED_MASK)
                .append(" stroke ").append(hex(s.stroke)).append(" fill ").append(hex(s.fill))
                .append(" weight 3 line ").append(line(s.line)).append('\n');
        b.append("  height ").append(Double.isNaN(s.heightM) ? "unset"
                : Golden.num(s.heightM, 3)).append('\n');
        b.append("  title \"").append(s.title).append("\"\n");
        if (fallbackLabels) {
            double coarse = MapPlan.levelResolution(MapPlan.labelLevel(s.extentM, minPixels)) * 0.999;
            b.append("  centerPointLabel \"").append(s.label).append("\" minLabelRes ")
                    .append(Golden.num(coarse, 6)).append(" maxLabelRes 0 minRenderScale ")
                    .append(Golden.num(0.0254 / (96.0 * coarse), 12)).append('\n');
        } else {
            b.append("  no centerPointLabel\n");
        }
        b.append("  meta tfrtak.id=").append(s.tfrId)
                .append(" clickable editable=false movable=false ignoreMenu archive=false"
                        + " nevercot removable=false visible=group\n");
        return b.toString();
    }

    /** LabelLayer.apply()/style(): one host-drawn label. */
    static String label(MapPlan.Label l, double minPixels) {
        StringBuilder b = new StringBuilder();
        b.append("label ").append(l.uid).append(" \"").append(l.text.replace("\n", "\\n"))
                .append("\"\n");
        b.append("  at ").append(Golden.num(l.anchor.lat, 7)).append(',')
                .append(Golden.num(l.anchor.lon, 7))
                .append(" clampToGround lod 0..max white on #99000000 middle standard"
                        + " hints autoSurfaceOffset|weightedFloat|xray hitTestable=false\n");
        b.append("  box ").append(Golden.num(l.sw.lat, 7)).append(',').append(Golden.num(l.sw.lon, 7))
                .append(' ').append(Golden.num(l.ne.lat, 7)).append(',').append(Golden.num(l.ne.lon, 7))
                .append(" shapes ").append(l.shapeUids).append('\n');
        b.append("  shown when: labels on, a member shape shown, box diagonal >= ")
                .append(Golden.num(minPixels, 1)).append(" px\n");
        return b.toString();
    }

    /** ShapeGroup.style(): one airspace or GPS outline. */
    static String draw(String group, OverlayPlan.Draw d) {
        int style = STYLE_CLOSED_MASK | STYLE_STROKE_MASK;
        if ((d.fill >>> 24) != 0)
            style |= STYLE_FILLED_MASK;
        StringBuilder b = new StringBuilder();
        b.append("polyline ").append(d.uid).append(" in ").append(group)
                .append(" owner ").append(d.owner).append('\n');
        b.append("  points ").append(points(d.points)).append('\n');
        b.append("  style ").append(style).append(" stroke ").append(hex(d.stroke))
                .append(" fill ").append(hex(d.fill)).append(" weight ")
                .append(Golden.num(d.weight, 2)).append(" line ").append(line(d.line)).append('\n');
        b.append("  title \"").append(d.title).append("\"\n");
        b.append("  meta clickable editable=false movable=false ignoreMenu archive=false"
                + " nevercot removable=false visible=group\n");
        return b.toString();
    }

    static String points(List<LatLon> pts) {
        StringBuilder b = new StringBuilder();
        b.append(pts.size()).append(':');
        for (LatLon p : pts)
            b.append(' ').append(Golden.num(p.lat, 6)).append(',').append(Golden.num(p.lon, 6));
        return b.toString();
    }
}
