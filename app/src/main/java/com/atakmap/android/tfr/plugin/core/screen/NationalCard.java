package com.atakmap.android.tfr.plugin.core.screen;

/** A national event's full card on the Airspace page. */
public final class NationalCard extends Item {

    public final String chip, title, window, body, source;
    public final Tone tone;

    public NationalCard(String chip, Tone tone, String title, String window, String body,
            String source) {
        super(null);
        this.chip = chip;
        this.tone = tone;
        this.title = title;
        this.window = window;
        this.body = body;
        this.source = source;
    }
}
