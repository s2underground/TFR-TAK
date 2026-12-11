package com.atakmap.android.tfr.plugin.core.screen;

/** A labelled ON/OFF switch row. */
public final class Toggle extends Item {

    public final String label;
    public final boolean on, enabled;
    public final Act act;

    public Toggle(String label, boolean on, boolean enabled, Act act) {
        super(null);
        this.label = label;
        this.on = on;
        this.enabled = enabled;
        this.act = act;
    }
}
