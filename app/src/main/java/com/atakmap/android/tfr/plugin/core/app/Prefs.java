package com.atakmap.android.tfr.plugin.core.app;

import com.atakmap.android.tfr.plugin.core.notice.Feed;

/**
 * TFR-TAK's saved settings: 1.2's preference keys and defaults (kept, so an
 * update keeps the user's choices).
 */
public final class Prefs {

    public static final String SECURITY_ONLY = "tfrtak.securityOnly";
    public static final String SHOW_ENDED = "tfrtak.showEnded";
    public static final String MAP_VISIBLE = "tfrtak.mapVisible";
    public static final String LABELS_VISIBLE = "tfrtak.labelsVisible";
    /** + section name ({@code Rows.Box}): a TFR list section is collapsed. */
    public static final String COLLAPSED = "tfrtak.collapsed.";
    /** How far out "near you" goes, in lists and for alerts, NM. */
    public static final String ALERT_NM = "tfrtak.alertNm";
    public static final String GPS_LAYER = "tfrtak.gpsLayer";
    /** The FAA's overseas security notices are on (default on). */
    public static final String NOTICES_VISIBLE = "tfrtak.noticesVisible";
    /** + source name ({@code Feed}): another source of notices is on (default on). */
    public static final String NOTICES = "tfrtak.notices.";
    /** + layer name: an airspace layer is on. */
    public static final String AIR = "tfrtak.air.";
    /** New things near you are alerted to (default on). */
    public static final String NEAR_ALERTS = "tfrtak.nearAlerts";
    /** + topic name ({@code Topic}): new ones are alerted to, near you and in the zones. */
    public static final String ALERT_TO = "tfrtak.alertTo.";
    /** The alert zones ({@code Zones.write}). */
    public static final String ZONES = "tfrtak.zones";
    public static final String ZONES_VISIBLE = "tfrtak.zonesVisible";

    private Prefs() {
    }

    /** The switch of a source of notices. */
    public static String notices(Feed f) {
        return f == Feed.OVERSEAS ? NOTICES_VISIBLE : NOTICES + f.name();
    }
}
