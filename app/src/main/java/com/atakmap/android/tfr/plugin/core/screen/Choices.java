package com.atakmap.android.tfr.plugin.core.screen;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Filter choices sharing one row equally (small buttons). */
public final class Choices extends Item {

    public final List<Button> choices;

    public Choices(Button... choices) {
        super(null);
        this.choices = Collections.unmodifiableList(Arrays.asList(choices));
    }
}
