package com.atakmap.android.tfr.plugin.core.screen;

/** A flagged GPS square near you: level chip and one line; a tap pans to it. */
public final class SquareRow extends Item {

    public final String chip, text;
    public final Tone tone;
    public final Act act;

    public SquareRow(String chip, Tone tone, String text, Act act) {
        super(null);
        this.chip = chip;
        this.tone = tone;
        this.text = text;
        this.act = act;
    }
}
