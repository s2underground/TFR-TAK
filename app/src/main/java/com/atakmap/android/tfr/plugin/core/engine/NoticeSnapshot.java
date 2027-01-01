package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;

import java.util.Collections;
import java.util.List;

/** What an engine knows of one source of notices. */
public final class NoticeSnapshot {

    /** One listed notice. */
    public static final class Item {
        public final Notice notice;
        /** Why it (or its latest version) could not be read; null if it was. */
        public final String error;
        /** No longer listed at the last look; dropped after the next. */
        public final boolean possiblyWithdrawn;
        /**
         * It was there when its list or file was read for the first time on this
         * device: it may have been published long before.
         */
        public final boolean first;

        Item(Notice notice, String error, boolean possiblyWithdrawn, boolean first) {
            this.notice = notice;
            this.error = error;
            this.possiblyWithdrawn = possiblyWithdrawn;
            this.first = first;
        }
    }

    public final Feed feed;
    public final long nowMs;
    /** In the publisher's order. */
    public final List<Item> items;
    /** Last good look at the source, all of it (0 = never). */
    public final long okMs;
    /** When the publisher made what was read; 0 if it doesn't say. */
    public final long madeMs;
    public final String error;
    /** The copy saved on the device, before the first live answer. */
    public final boolean fromCache;

    NoticeSnapshot(Feed feed, long nowMs, List<Item> items, long okMs, long madeMs, String error,
            boolean fromCache) {
        this.feed = feed;
        this.nowMs = nowMs;
        this.items = Collections.unmodifiableList(items);
        this.okMs = okMs;
        this.madeMs = madeMs;
        this.error = error;
        this.fromCache = fromCache;
    }

    /** Not read for longer than this source may go without, or never. */
    public boolean stale(long now) {
        return okMs <= 0 || now - okMs > feed.staleMs;
    }

    /** It answers, but its publisher has not updated it for days. */
    public boolean dormant(long now) {
        return feed.dormantMs > 0 && madeMs > 0 && now - madeMs > feed.dormantMs;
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

    /** Notices in force or still to come. */
    public int current(long now) {
        int n = 0;
        for (Item it : items)
            if (it.notice.stateAt(now) != Schedule.State.EXPIRED)
                n++;
        return n;
    }
}
