package com.atakmap.android.tfr.plugin.core.present;

import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.notice.Notice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What to draw for the FAA's overseas security notices: the areas they give
 * as coordinates, styled like the TFRs (solid = in force, dashed = not yet,
 * dotted = gone from the FAA's page) with a fainter fill, since they can be
 * hundreds of miles across.
 */
public final class NoticePlan {

    public static final String UID_PREFIX = "tfrtak-kicz-";

    private NoticePlan() {
    }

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
            boolean strong = active && !it.possiblyWithdrawn
                    && n.kind == Notice.Kind.PROHIBITION;
            int fill = (strong ? 0x30000000 : 0x14000000) | n.kind.color & 0x00FFFFFF;
            // Unlimited has no height to draw: it stays flat.
            double h = Double.isNaN(n.ceilingFt) || n.ceilingFt <= 0 ? Double.NaN
                    : n.ceilingFt * Geo.METERS_PER_FOOT;
            String state = it.possiblyWithdrawn ? "possibly withdrawn"
                    : active ? "ACTIVE" : "not yet active";
            int i = 0;
            for (List<LatLon> a : n.areas) {
                i++;
                out.add(new MapPlan.Shape(UID_PREFIX + n.id.replace('/', '_') + "-" + i, n.id,
                        "", a, n.kind.color, fill, line, h, NoticeRows.head(n),
                        n.vertical.isEmpty() ? "see notice" : n.vertical, state,
                        "KICZ " + n.id + " " + NoticeRows.head(n)));
            }
        }
        return Collections.unmodifiableList(out);
    }

    /** The notice a map item of ours belongs to ("A0062/26"); null if it isn't one. */
    public static String idOf(String uid) {
        if (uid == null || !uid.startsWith(UID_PREFIX))
            return null;
        String rest = uid.substring(UID_PREFIX.length());
        int dash = rest.lastIndexOf('-');
        String id = dash <= 0 ? "" : rest.substring(0, dash).replace('_', '/');
        return Notice.isId(id) ? id : null;
    }
}
