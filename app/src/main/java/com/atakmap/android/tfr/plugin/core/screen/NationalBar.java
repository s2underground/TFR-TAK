package com.atakmap.android.tfr.plugin.core.screen;

/** A national event in force, shown above every page but Airspace. */
public final class NationalBar extends Item {

    public final String title;
    public final Tone tone;
    public final String sub;
    public final Act act;

    public NationalBar(String title, Tone tone, String sub, Act act) {
        super(null);
        this.title = title;
        this.tone = tone;
        this.sub = sub;
        this.act = act;
    }
}
