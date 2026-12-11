package com.atakmap.android.tfr.plugin.core.screen;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The GPS page's card: three lamps and a word, then the headline and status. */
public final class Stoplight extends Item {

    /** Top to bottom (bad, degraded, good): the lit lamp's tone, null when unlit. */
    public final List<Tone> lamps;
    public final String word;
    public final Tone tone;
    /** Tinted alert card (an area is known), else a plain panel. */
    public final boolean alert;
    /** Headline and sentence for a known area, else null. */
    public final String headline, sentence;
    /** Shown instead of the headline when no area is known, else null. */
    public final String waiting;
    public final String status;
    public final Tone statusTone;

    public Stoplight(Tone[] lamps, String word, Tone tone, boolean alert, String headline,
            String sentence, String waiting, String status, Tone statusTone) {
        super(null);
        this.lamps = Collections.unmodifiableList(Arrays.asList(lamps.clone()));
        this.word = word;
        this.tone = tone;
        this.alert = alert;
        this.headline = headline;
        this.sentence = sentence;
        this.waiting = waiting;
        this.status = status;
        this.statusTone = statusTone;
    }
}
