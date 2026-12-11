package com.atakmap.android.tfr.plugin.core.screen;

/** A button in the house style: outlined, or filled when selected. */
public final class Button {

    public final String label;
    public final boolean selected;
    public final Act act;
    public final boolean enabled;
    /** Minimum width, 0 for none. */
    public final int minWidthDp;
    /** Spoken description, or null. */
    public final String description;

    private Button(String label, boolean selected, Act act, boolean enabled, int minWidthDp,
            String description) {
        this.label = label;
        this.selected = selected;
        this.act = act;
        this.enabled = enabled;
        this.minWidthDp = minWidthDp;
        this.description = description;
    }

    public static Button of(String label, boolean selected, Act act) {
        return new Button(label, selected, act, true, 0, null);
    }

    public Button enabled(boolean on) {
        return new Button(label, selected, act, on, minWidthDp, description);
    }

    public Button minWidth(int dp) {
        return new Button(label, selected, act, enabled, dp, description);
    }

    public Button described(String d) {
        return new Button(label, selected, act, enabled, minWidthDp, d);
    }
}
