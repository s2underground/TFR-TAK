package com.atakmap.android.tfr.plugin.core.screen;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The home page's alert strip: count tiles sharing one row. */
public final class Tiles extends Item {

    public static final class Tile {
        public final String label, value, sub;
        public final Tone tone;

        public Tile(String label, String value, String sub, Tone tone) {
            this.label = label;
            this.value = value;
            this.sub = sub;
            this.tone = tone;
        }
    }

    public final List<Tile> tiles;

    public Tiles(Tile... tiles) {
        super(null);
        this.tiles = Collections.unmodifiableList(Arrays.asList(tiles));
    }
}
