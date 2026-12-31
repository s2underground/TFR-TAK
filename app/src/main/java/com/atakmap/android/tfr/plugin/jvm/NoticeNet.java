package com.atakmap.android.tfr.plugin.jvm;

import com.atakmap.android.tfr.plugin.core.engine.FeedMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngines;
import com.atakmap.android.tfr.plugin.core.engine.NoticeMonitor;
import com.atakmap.android.tfr.plugin.core.notice.Feed;

/** The notice sources over the network, straight from their publishers. */
public final class NoticeNet implements NoticeEngines.Sources {

    private final String version;

    public NoticeNet(String pluginVersion) {
        version = pluginVersion;
    }

    @Override
    public NoticeMonitor.Source documents(Feed f) {
        return f == Feed.OVERSEAS ? new NoticeClient(version) : new ZoneClient(version);
    }

    @Override
    public FeedMonitor.Source files(Feed f) {
        return new FeedClient(f, version);
    }
}
