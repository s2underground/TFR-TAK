package com.atakmap.android.tfr.plugin.core.app;

/**
 * What the host should do after a tap or a page change: redraw the page,
 * scroll it to the top. Blast-TAK's pattern, with only what TFR-TAK needs.
 */
public final class Outcome {

    /** Nothing to redraw (the action went to the map or the network). */
    public static final Outcome NONE = new Outcome(false, false, true);
    /** Redraw the page as it is now. */
    public static final Outcome REDRAW = new Outcome(true, false, true);
    /** A new page: redraw it, then scroll to the top. */
    public static final Outcome NEW_PAGE = new Outcome(true, true, true);
    /** Back was pressed on Home: nothing to go back to. */
    static final Outcome NOT_HANDLED = new Outcome(false, false, false);

    /** Rebuild the page now, even if nothing it shows changed. */
    public final boolean redraw;
    /** Then scroll the page to the top. */
    public final boolean top;
    /** False when a back press had nowhere to go (the host may close). */
    public final boolean handled;

    private Outcome(boolean redraw, boolean top, boolean handled) {
        this.redraw = redraw;
        this.top = top;
        this.handled = handled;
    }
}
