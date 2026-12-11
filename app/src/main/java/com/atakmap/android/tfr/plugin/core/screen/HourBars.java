package com.atakmap.android.tfr.plugin.core.screen;

/** 24 hourly bars, UTC: tall in the tone where the hour is flagged. */
public final class HourBars extends Item {

    private final boolean[] hours;
    public final Tone tone;

    public HourBars(boolean[] hours, Tone tone) {
        super(null);
        this.hours = hours.clone();
        this.tone = tone;
    }

    public int count() {
        return hours.length;
    }

    public boolean on(int hour) {
        return hours[hour];
    }
}
