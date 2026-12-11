package com.atakmap.android.tfr.plugin.core.screen;

/**
 * Colour roles of the S2 "instrument panel" look; each host maps them to its
 * own palette (the ATAK pane: charcoal panel, light text, go/caution/stop).
 */
public enum Tone {
    /** Main text. */
    TEXT,
    /** Labels, section titles, quiet status. */
    DIM,
    /** Secondary text. */
    DIM2,
    /** Good. */
    GO,
    /** Caution, warnings. */
    CAUTION,
    /** Stop, danger, active. */
    STOP,
    /** Panel borders, empty bars. */
    BORDER,
    /** Unlit stoplight lamp. */
    UNLIT,
    /** The background colour (text on a coloured chip). */
    BG
}
