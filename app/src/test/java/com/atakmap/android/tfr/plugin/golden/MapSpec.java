package com.atakmap.android.tfr.plugin.golden;

import com.atakmap.android.tfr.plugin.core.overlay.OverlayLabel;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.overlay.Style;

import java.util.Locale;

/**
 * What the ATAK layer puts on the map, transcribed by hand from
 * atak/MapLayer, atak/LabelLayer and atak/ShapeGroup. Those classes need
 * ATAK to run, so the goldens lock this transcription of them; when the
 * ATAK layer is changed, this file must be changed with it, and the goldens
 * show the effect. Since refactor step 3 the ATAK layer renders only the
 * overlay model (core/overlay), and so does this.
 */
final class MapSpec {

    // ATAK constants (checked against the 5.5.1.8 SDK).
    static final int STYLE_FILLED_MASK = 1, STYLE_STROKE_MASK = 2, STYLE_CLOSED_MASK = 4;
    static final int LINE_SOLID = 0, LINE_DASHED = 1, LINE_DOTTED = 2;

    private MapSpec() {
    }

    static String groups() {
        return "groups: \"" + Overlays.GROUP_TFR + "\" (TFRs, removes old \""
                + Overlays.OLD_GROUP_TFR + "\"), \"" + Overlays.GROUP_AIRSPACE + "\", \""
                + Overlays.GROUP_GPS + "\"; each listed in Overlay Manager with the plugin icon\n";
    }

    /** ShapeGroup.lineStyle(). */
    static int line(Style.Line l) {
        return l == Style.Line.DASHED ? LINE_DASHED
                : l == Style.Line.DOTTED ? LINE_DOTTED : LINE_SOLID;
    }

    static String hex(int c) {
        return String.format(Locale.ROOT, "#%08X", c);
    }

    /** MapLayer.style(): one TFR area polyline. */
    static String tfrShape(OverlayShape s, boolean fallbackLabels, double minPixels) {
        StringBuilder b = new StringBuilder();
        b.append("polyline ").append(s.id).append(" in ").append(Overlays.GROUP_TFR).append('\n');
        b.append("  points ").append(points(s)).append('\n');
        b.append("  style ").append(STYLE_CLOSED_MASK | STYLE_STROKE_MASK | STYLE_FILLED_MASK)
                .append(" stroke ").append(hex(s.style.strokeArgb)).append(" fill ")
                .append(hex(s.style.fillArgb)).append(" weight ")
                .append(Golden.num(s.style.width, 2)).append(" line ")
                .append(line(s.style.line)).append('\n');
        b.append("  height ").append(s.extruded() ? Golden.num(s.heightM, 3) : "unset")
                .append('\n');
        b.append("  title \"").append(s.title).append("\"\n");
        if (fallbackLabels) {
            double coarse = Overlays.labelLevelResolution(s.extentM, minPixels) * 0.999;
            b.append("  centerPointLabel \"").append(s.label).append("\" minLabelRes ")
                    .append(Golden.num(coarse, 6)).append(" maxLabelRes 0 minRenderScale ")
                    .append(Golden.num(0.0254 / (96.0 * coarse), 12)).append('\n');
        } else {
            b.append("  no centerPointLabel\n");
        }
        b.append("  meta tfrtak.id=").append(s.owner)
                .append(" clickable editable=false movable=false ignoreMenu archive=false"
                        + " nevercot removable=false visible=group\n");
        return b.toString();
    }

    /** LabelLayer.apply()/style()/refresh(): one host-drawn label (density 1). */
    static String label(OverlayLabel l) {
        double minPixels = l.minSpanDp;
        StringBuilder b = new StringBuilder();
        b.append("label ").append(l.id).append(" \"").append(l.text.replace("\n", "\\n"))
                .append("\"\n");
        b.append("  at ").append(Golden.num(l.lat, 7)).append(',')
                .append(Golden.num(l.lon, 7))
                .append(" clampToGround lod 0..max white on #99000000 middle standard"
                        + " hints autoSurfaceOffset|weightedFloat|xray hitTestable=false\n");
        b.append("  box ").append(Golden.num(l.south, 7)).append(',').append(Golden.num(l.west, 7))
                .append(' ').append(Golden.num(l.north, 7)).append(',').append(Golden.num(l.east, 7))
                .append(" shapes ").append(l.shapeIds).append('\n');
        b.append("  shown when: labels on, a member shape shown, box diagonal >= ")
                .append(Golden.num(minPixels, 1)).append(" px\n");
        return b.toString();
    }

    /** ShapeGroup.style(): one airspace or GPS outline. */
    static String draw(String group, OverlayShape d) {
        int style = STYLE_CLOSED_MASK | STYLE_STROKE_MASK;
        if (!d.style.noFill())
            style |= STYLE_FILLED_MASK;
        StringBuilder b = new StringBuilder();
        b.append("polyline ").append(d.id).append(" in ").append(group)
                .append(" owner ").append(d.owner).append('\n');
        b.append("  points ").append(points(d)).append('\n');
        b.append("  style ").append(style).append(" stroke ").append(hex(d.style.strokeArgb))
                .append(" fill ").append(hex(d.style.fillArgb)).append(" weight ")
                .append(Golden.num(d.style.width, 2)).append(" line ").append(line(d.style.line))
                .append('\n');
        b.append("  title \"").append(d.title).append("\"\n");
        b.append("  meta clickable editable=false movable=false ignoreMenu archive=false"
                + " nevercot removable=false visible=group\n");
        return b.toString();
    }

    static String points(OverlayShape s) {
        StringBuilder b = new StringBuilder();
        b.append(s.pointCount()).append(':');
        for (int i = 0; i < s.pointCount(); i++)
            b.append(' ').append(Golden.num(s.lat(i), 6)).append(',')
                    .append(Golden.num(s.lon(i), 6));
        return b.toString();
    }
}
