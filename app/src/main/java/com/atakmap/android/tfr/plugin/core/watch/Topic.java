package com.atakmap.android.tfr.plugin.core.watch;

import com.atakmap.android.tfr.plugin.core.notice.Feed;

/** What the user can be alerted to, each with its own switch. */
public enum Topic {

    TFR("New TFRs", null, true),
    NATIONAL("National ground stops and events", null, true),
    AIRPORT("Airport ground stops and closures", null, true),
    OVERSEAS(Feed.OVERSEAS, true),
    EUROPE(Feed.EUROPE, true),
    RANGES(Feed.RANGES, true),
    GPS_TESTS(Feed.GPS_TESTS, true),
    UK(Feed.UK, true),
    /** Off at first: a storm is published anew every hour or so. */
    WEATHER(Feed.WEATHER, false);

    public final String title;
    /** The source of notices it stands for, or null. */
    public final Feed feed;
    public final boolean onAtFirst;

    Topic(String title, Feed feed, boolean onAtFirst) {
        this.title = title;
        this.feed = feed;
        this.onAtFirst = onAtFirst;
    }

    Topic(Feed feed, boolean onAtFirst) {
        this(feed.title, feed, onAtFirst);
    }

    public static Topic of(Feed f) {
        for (Topic t : values())
            if (t.feed == f)
                return t;
        throw new IllegalArgumentException("no topic for " + f);
    }

    /** By name; null if there is none. */
    public static Topic of(String name) {
        for (Topic t : values())
            if (t.name().equals(name))
                return t;
        return null;
    }
}
