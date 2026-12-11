package com.atakmap.android.tfr.plugin.core.screen;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** A row of big home-page buttons: colour bar, name, status chip, one status line. */
public final class BigButtons extends Item {

    public static final class Big {
        public final String name, status, tag;
        public final Tone tone;
        public final Act act;

        public Big(String name, String status, String tag, Tone tone, Act act) {
            this.name = name;
            this.status = status;
            this.tag = tag;
            this.tone = tone;
            this.act = act;
        }
    }

    public final int padTopDp;
    public final List<Big> buttons;

    public BigButtons(int padTopDp, Big... buttons) {
        super(null);
        this.padTopDp = padTopDp;
        this.buttons = Collections.unmodifiableList(Arrays.asList(buttons));
    }
}
