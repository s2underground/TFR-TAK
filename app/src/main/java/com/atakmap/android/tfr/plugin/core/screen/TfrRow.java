package com.atakmap.android.tfr.plugin.core.screen;

import java.util.Collections;
import java.util.List;

/** One TFR in the list: category edge, title, status, subtitle, notes, distance, MAP. */
public final class TfrRow extends Item {

    public final String title, status, subtitle, distance;
    public final Tone statusTone;
    public final List<String> notes;
    /** Category colour of the edge (ARGB); solid when active, else dashed. */
    public final int edgeArgb;
    public final boolean solid;
    /** The MAP button, or null when the TFR has no map graphic. */
    public final Button map;
    public final Act act;

    public TfrRow(String title, String status, Tone statusTone, String subtitle,
            List<String> notes, String distance, int edgeArgb, boolean solid, Button map,
            Act act) {
        super(null);
        this.title = title;
        this.status = status;
        this.statusTone = statusTone;
        this.subtitle = subtitle;
        this.notes = Collections.unmodifiableList(notes);
        this.distance = distance;
        this.edgeArgb = edgeArgb;
        this.solid = solid;
        this.map = map;
        this.act = act;
    }
}
