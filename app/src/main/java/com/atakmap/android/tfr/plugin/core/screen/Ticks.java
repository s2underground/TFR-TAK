package com.atakmap.android.tfr.plugin.core.screen;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Axis labels spread evenly under the hour bars. */
public final class Ticks extends Item {

    public final List<String> labels;

    public Ticks(String... labels) {
        super(null);
        this.labels = Collections.unmodifiableList(Arrays.asList(labels));
    }
}
