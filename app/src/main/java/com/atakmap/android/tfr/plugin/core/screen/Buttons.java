package com.atakmap.android.tfr.plugin.core.screen;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** A row of buttons, left to right (detail-page bars, "Update now"). */
public final class Buttons extends Item {

    public final int padTopDp;
    public final List<Button> buttons;

    public Buttons(int padTopDp, Button... buttons) {
        super(null);
        this.padTopDp = padTopDp;
        this.buttons = Collections.unmodifiableList(Arrays.asList(buttons));
    }
}
