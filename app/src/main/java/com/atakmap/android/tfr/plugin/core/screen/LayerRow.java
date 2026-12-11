package com.atakmap.android.tfr.plugin.core.screen;

/** An airspace layer on the Map layers page: swatch, name, status, ON/OFF. */
public final class LayerRow extends Item {

    public final int fillArgb, strokeArgb;
    public final String title, sub;
    public final Tone subTone;
    public final Button button;

    public LayerRow(int fillArgb, int strokeArgb, String title, String sub, Tone subTone,
            Button button) {
        super(null);
        this.fillArgb = fillArgb;
        this.strokeArgb = strokeArgb;
        this.title = title;
        this.sub = sub;
        this.subTone = subTone;
        this.button = button;
    }
}
