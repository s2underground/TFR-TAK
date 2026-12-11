package com.atakmap.android.tfr.plugin.ui;

import android.graphics.drawable.GradientDrawable;

import com.atakmap.android.tfr.plugin.core.screen.Tone;

/** House palette (WX-TAK "C", charcoal instrument panel). */
final class Theme {
    static final int BG = 0xFF111316;
    static final int PANEL = 0xFF16191D;
    static final int BORDER = 0xFF2B3138;
    static final int TEXT = 0xFFE6E9ED;
    static final int DIM = 0xFF8D96A1;
    static final int DIM2 = 0xFFC3CAD2;
    static final int GO = 0xFF5FB37A;
    static final int CAUTION = 0xFFD9A441;
    static final int STOP = 0xFFD9615A;
    /** Unlit stoplight lamp. */
    static final int UNLIT = 0xFF22262B;

    private Theme() {
    }

    /** The colour of a core tone. */
    static int of(Tone t) {
        switch (t) {
            case DIM:
                return DIM;
            case DIM2:
                return DIM2;
            case GO:
                return GO;
            case CAUTION:
                return CAUTION;
            case STOP:
                return STOP;
            case BORDER:
                return BORDER;
            case UNLIT:
                return UNLIT;
            case BG:
                return BG;
            default:
                return TEXT;
        }
    }

    static GradientDrawable fill(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    /** Panel with a 1 px border; a coloured border when topPx > 0. */
    static GradientDrawable panel(int border, int radius, int stroke,
            int topPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(PANEL);
        d.setCornerRadius(radius);
        d.setStroke(topPx > 0 ? Math.max(stroke, topPx / 2) : stroke,
                topPx > 0 ? border : BORDER);
        return d;
    }

    /** Alert panel: tinted background, coloured border. */
    static GradientDrawable alert(int color, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF,
                b = color & 0xFF;
        d.setColor(0xFF000000 | ((0x11 + r / 8) << 16)
                | ((0x13 + g / 10) << 8) | (0x16 + b / 12));
        d.setCornerRadius(radius);
        d.setStroke(Math.max(stroke, 2), color);
        return d;
    }

    /** TFR row: panel, solid (active) or dashed category border. */
    static GradientDrawable leftEdge(int color, boolean solid, int radius,
            int width) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(PANEL);
        d.setCornerRadius(radius);
        if (solid)
            d.setStroke(width / 2, color);
        else
            d.setStroke(width / 2, color, width * 2, width);
        return d;
    }
}
