package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Test access to snapshot parts the engines normally make. */
public final class PaneFixtures {

    private PaneFixtures() {
    }

    public static AirspaceSnapshot.Status status(boolean on, int count, long okMs,
            String error, String note) {
        return new AirspaceSnapshot.Status(on, count, okMs, error, note);
    }

    /** A source read at {@code now}; {@code first}: for the first time on this device. */
    public static NoticeSnapshot notices(Feed f, long now, boolean fromCache, boolean first,
            Notice... all) {
        List<NoticeSnapshot.Item> items = new ArrayList<>();
        for (Notice n : all)
            items.add(new NoticeSnapshot.Item(n, null, false, first));
        return new NoticeSnapshot(f, now, items, now, 0, null, fromCache);
    }

    public static NasSnapshot airports(long now, List<AirportEvent> l) {
        return new NasSnapshot(now, l, now, null,
                Collections.<com.atakmap.android.tfr.plugin.core.nas.National.Event>emptyList(),
                now, null,
                Collections.<com.atakmap.android.tfr.plugin.core.nas.National.Event>emptyList());
    }
}
