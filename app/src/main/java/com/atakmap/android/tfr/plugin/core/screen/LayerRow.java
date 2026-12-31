package com.atakmap.android.tfr.plugin.core.screen;

/** An airspace layer or notice source: swatch, name, status, ON/OFF. */
public final class LayerRow extends Item {

    public final int fillArgb, strokeArgb;
    public final String title, sub;
    public final Tone subTone;
    public final Button button;
    /** What a tap on the row itself does, or null. */
    public final Act act;

    public LayerRow(int fillArgb, int strokeArgb, String title, String sub, Tone subTone,
            Button button) {
        this(fillArgb, strokeArgb, title, sub, subTone, button, null);
    }

    public LayerRow(int fillArgb, int strokeArgb, String title, String sub, Tone subTone,
            Button button, Act act) {
        super(null);
        this.fillArgb = fillArgb;
        this.strokeArgb = strokeArgb;
        this.title = title;
        this.sub = sub;
        this.subTone = subTone;
        this.button = button;
        this.act = act;
    }
}
