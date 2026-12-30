package com.atakmap.android.tfr.plugin.core.app;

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
    /** Alert distance for new TFRs and airport closures, NM; 0 = no alerts. */
    public static final String ALERT_NM = "tfrtak.alertNm";
    public static final String GPS_LAYER = "tfrtak.gpsLayer";
    /** The FAA's overseas security notices are on the map (default on). */
    public static final String NOTICES_VISIBLE = "tfrtak.noticesVisible";
    /** + layer name: an airspace layer is on. */
    public static final String AIR = "tfrtak.air.";
    public static final int DEFAULT_ALERT_NM = 50;

    private Prefs() {
    }
}
