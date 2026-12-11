package com.atakmap.android.tfr.plugin.core.screen;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** What one page shows, top to bottom. */
public final class Screen {

    private final List<Item> items = new ArrayList<>();

    public Screen add(Item i) {
        if (i != null)
            items.add(i);
        return this;
    }

    public List<Item> items() {
        return Collections.unmodifiableList(items);
    }

    public Item slot(String name) {
        for (Item i : items)
            if (name.equals(i.slot))
                return i;
        return null;
    }
}
