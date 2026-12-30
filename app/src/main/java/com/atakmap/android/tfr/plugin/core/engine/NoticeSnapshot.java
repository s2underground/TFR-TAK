package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.notice.Notice;

import java.util.Collections;
import java.util.List;

/** What the notice monitor knows: the FAA's overseas security notices. */
public final class NoticeSnapshot {

    /** One listed notice. */
    public static final class Item {
        public final Notice notice;
        /** Why it (or its latest version) could not be read; null if it was. */
        public final String error;
        /** No longer on the FAA's page at the last look; dropped after the next. */
        public final boolean possiblyWithdrawn;

        Item(Notice notice, String error, boolean possiblyWithdrawn) {
            this.notice = notice;
            this.error = error;
            this.possiblyWithdrawn = possiblyWithdrawn;
        }
    }

    public final long nowMs;
    /** In the order of the FAA's page. */
    public final List<Item> items;
    /** Last good look at the FAA's page (0 = never). */
    public final long okMs;
    public final String error;
    /** The copy saved on the device, before the first live answer. */
    public final boolean fromCache;

    NoticeSnapshot(long nowMs, List<Item> items, long okMs, String error, boolean fromCache) {
        this.nowMs = nowMs;
        this.items = Collections.unmodifiableList(items);
        this.okMs = okMs;
        this.error = error;
        this.fromCache = fromCache;
    }

    /** Not looked at for an hour (four polls), or never. */
    public boolean stale(long now) {
        return okMs <= 0 || now - okMs > 4 * NoticeMonitor.POLL_MS;
    }

    public Item find(String id) {
        for (Item it : items)
            if (it.notice.id.equals(id))
                return it;
        return null;
    }

    /** Notices of a kind that are in force. */
    public int inForce(Notice.Kind kind, long now) {
        int n = 0;
        for (Item it : items)
            if (it.notice.kind == kind && it.notice.stateAt(now) == Schedule.State.ACTIVE)
                n++;
        return n;
    }
}
