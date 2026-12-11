package com.atakmap.android.tfr.plugin.core.screen;

/** The pane's top line: back button, page title, data age, refresh. */
public final class Header extends Item {

    public final boolean back;
    public final String title;
    public final String status;
    public final Tone statusTone;

    public Header(boolean back, String title, String status, Tone statusTone) {
        super(null);
        this.back = back;
        this.title = title;
        this.status = status;
        this.statusTone = statusTone;
    }
}
