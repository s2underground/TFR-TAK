package com.atakmap.android.tfr.plugin.core.screen;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Colour swatches with labels, in one row. */
public final class Legend extends Item {

    public static final class Entry {
        public final Tone tone;
        public final String label;

        Entry(Tone tone, String label) {
            this.tone = tone;
            this.label = label;
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    public Legend() {
        super(null);
    }

    public Legend add(Tone t, String label) {
        entries.add(new Entry(t, label));
        return this;
    }

    public List<Entry> entries() {
        return Collections.unmodifiableList(entries);
    }
}
