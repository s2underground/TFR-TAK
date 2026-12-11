package com.atakmap.android.tfr.plugin.core.screen;

/** A line or block of text; tappable when it has an action. */
public final class Text extends Item {

    public final String text;
    public final float size;
    public final Tone tone;
    public final Font font;
    /** Extra letter spacing in ems, 0 for none. */
    public final float letterSpacing;
    public final int padTopDp, padBottomDp;
    public final boolean selectable;
    /** What a tap does, or null. */
    public final Act act;

    private Text(String text, float size, Tone tone, Font font, float letterSpacing,
            int padTopDp, int padBottomDp, boolean selectable, Act act) {
        super(null);
        this.text = text == null ? "" : text;
        this.size = size;
        this.tone = tone;
        this.font = font;
        this.letterSpacing = letterSpacing;
        this.padTopDp = padTopDp;
        this.padBottomDp = padBottomDp;
        this.selectable = selectable;
        this.act = act;
    }

    public static Text of(String text, float size, Tone tone, Font font) {
        return new Text(text, size, tone, font, 0f, 0, 0, false, null);
    }

    /** Section title: small, spaced capitals. */
    public static Text section(String s) {
        return of(s, 11, Tone.DIM, Font.BOLD).spaced(0.15f).padded(14, 6);
    }

    /** Quiet explanatory line. */
    public static Text dim(String s) {
        return of(s, 13, Tone.DIM2, Font.SANS).padded(4, 4);
    }

    /** Warning line. */
    public static Text warn(String s) {
        return of(s, 13, Tone.CAUTION, Font.SANS).padded(2, 2);
    }

    /** Full text of a detail page, selectable. */
    public static Text detail(String s) {
        return of(s, 14, Tone.TEXT, Font.SANS).padded(10, 0).selectable();
    }

    public Text padded(int topDp, int bottomDp) {
        return new Text(text, size, tone, font, letterSpacing, topDp, bottomDp, selectable,
                act);
    }

    public Text spaced(float ems) {
        return new Text(text, size, tone, font, ems, padTopDp, padBottomDp, selectable, act);
    }

    public Text selectable() {
        return new Text(text, size, tone, font, letterSpacing, padTopDp, padBottomDp, true,
                act);
    }

    public Text onTap(Act a) {
        return new Text(text, size, tone, font, letterSpacing, padTopDp, padBottomDp,
                selectable, a);
    }
}
