package com.atakmap.android.tfr.plugin.core.screen;

/** The NOTAMs page card: what is coming, then how to get a key. */
public final class NotamCard extends Item {

    public final String text, how;

    public NotamCard(String text, String how) {
        super(null);
        this.text = text;
        this.how = how;
    }
}
