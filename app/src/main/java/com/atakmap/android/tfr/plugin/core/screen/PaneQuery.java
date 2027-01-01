package com.atakmap.android.tfr.plugin.core.screen;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.android.tfr.plugin.core.watch.Topic;
import com.atakmap.android.tfr.plugin.core.watch.Zone;

import java.util.List;

/**
 * What the pages ask the host while they are built. Asked at the moment a
 * page needs it, as 1.2 did, so a failing position source shows the same
 * display error at the same point.
 */
public interface PaneQuery {

    /** Current self position, or null if unknown. */
    LatLon self();

    /** Where the GPS page looks: self, else the map centre; may be null. */
    LatLon where();

    boolean isCollapsed(Rows.Box box);

    /** Whether a source of notices is switched on. */
    boolean feedOn(Feed f);

    /** How far out "near you" goes, nautical miles. */
    int nearNm();

    /** Whether new things near you are alerted to. */
    boolean nearAlerts();

    /** Whether this kind of thing is alerted to, near you and in the zones. */
    boolean alertsTo(Topic t);

    /** The user's alert zones, oldest first. */
    List<Zone> zones();

    /** Whether the zones are drawn on the map. */
    boolean zonesOnMap();
}
