package com.atakmap.android.tfr.plugin.core.screen;

/** One airport event in the Airspace list. */
public final class AirportRow extends Item {

    public final String airport, tag, what, reason, distance;
    public final Tone tone;
    public final Act act;

    public AirportRow(String airport, String tag, Tone tone, String what, String reason,
            String distance, Act act) {
        super(null);
        this.airport = airport;
        this.tag = tag;
        this.tone = tone;
        this.what = what;
        this.reason = reason;
        this.distance = distance;
        this.act = act;
    }
}
