package com.atakmap.android.tfr.plugin.core.screen;

/**
 * One element of a screen. Blast-TAK's shared vocabulary: the core says what
 * is shown and what a tap does; each host (ATAK pane, desktop, TAK-X) draws
 * it in its own toolkit.
 */
public abstract class Item {

    /** Name a host can look the item up by, or null. */
    public final String slot;

    Item(String slot) {
        this.slot = slot;
    }
}
