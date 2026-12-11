package com.atakmap.android.tfr.plugin.swing;

import com.atakmap.android.tfr.plugin.core.screen.Tone;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.font.TextAttribute;
import java.util.HashMap;
import java.util.Map;

/**
 * The ATAK pane's palette and type (ui/Theme, WX-TAK "C", charcoal
 * instrument panel) for Swing. One Android dp or sp is one pixel here.
 */
public final class SwingTheme {

    public static final Color BG = new Color(0x111316);
    public static final Color PANEL = new Color(0x16191D);
    public static final Color BORDER = new Color(0x2B3138);
    public static final Color TEXT = new Color(0xE6E9ED);
    public static final Color DIM = new Color(0x8D96A1);
    public static final Color DIM2 = new Color(0xC3CAD2);
    public static final Color GO = new Color(0x5FB37A);
    public static final Color CAUTION = new Color(0xD9A441);
    public static final Color STOP = new Color(0xD9615A);
    public static final Color UNLIT = new Color(0x22262B);
    /** Background of the national card's advisory text. */
    public static final Color WELL = new Color(0x0C0E10);

    private SwingTheme() {
    }

    /** The colour of a core tone. */
    public static Color of(Tone t) {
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

    /** An ARGB int as a colour, alpha kept. */
    public static Color argb(int argb) {
        return new Color(argb, true);
    }

    /** Alert card background: the colour, darkened into the panel (as ui/Theme.alert). */
    public static Color alertFill(Color c) {
        return new Color(0x11 + c.getRed() / 8, 0x13 + c.getGreen() / 10, 0x16 + c.getBlue() / 12);
    }

    public static Font sans(float size, boolean bold) {
        return new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, 1).deriveFont(size);
    }

    public static Font mono(float size) {
        return new Font(Font.MONOSPACED, Font.BOLD, 1).deriveFont(size);
    }

    /** Letter spacing in ems, as Android's. */
    public static Font spaced(Font f, float em) {
        if (em == 0f)
            return f;
        Map<TextAttribute, Object> a = new HashMap<>();
        a.put(TextAttribute.TRACKING, em);
        return f.deriveFont(a);
    }

    /** Dashed border for upcoming TFR rows (Android: dash 8, gap 4 at width 2). */
    public static BasicStroke dashed(float width) {
        return new BasicStroke(width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                new float[] { width * 4, width * 2 }, 0f);
    }
}
