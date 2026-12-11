package com.atakmap.android.tfr.plugin.core.screen;

/** A row that opens another page, with a short status on the right. */
public final class Link extends Item {

    public final String label, right;
    public final Act act;

    public Link(String label, String right, Act act) {
        super(null);
        this.label = label;
        this.right = right;
        this.act = act;
    }
}
