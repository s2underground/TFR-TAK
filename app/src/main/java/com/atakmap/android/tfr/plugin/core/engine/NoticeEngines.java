package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.region.Atlas;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Builds the engine of every notice source, each with its own scheduler. */
public final class NoticeEngines {

    /** Where the notices come from: the network, or recorded files. */
    public interface Sources {
        /** For {@link Feed#OVERSEAS} and {@link Feed#EUROPE}: a list and its PDFs. */
        NoticeMonitor.Source documents(Feed f);

        /** For the others. */
        FeedMonitor.Source files(Feed f);
    }

    public interface Schedulers {
        /** A new one, which the host shuts down. */
        Scheduler next();
    }

    private NoticeEngines() {
    }

    /** @param dir for the offline copies, or null for none */
    public static List<NoticeEngine> all(Sources src, Schedulers sched, Atlas atlas, File dir) {
        List<NoticeEngine> out = new ArrayList<>();
        for (Feed f : Feed.values()) {
            NoticeMonitor.Desk desk = f == Feed.OVERSEAS ? Desks.FAA
                    : f == Feed.EUROPE ? Desks.EASA : null;
            out.add(desk != null
                    ? new NoticeMonitor(desk, atlas, sched.next(), src.documents(f), dir)
                    : new FeedMonitor(reader(f, atlas), sched.next(), src.files(f), dir));
        }
        return out;
    }

    private static FeedMonitor.Reader reader(Feed f, Atlas atlas) {
        switch (f) {
            case RANGES:
                return Readers.ranges();
            case GPS_TESTS:
                return Readers.gpsTests();
            case UK:
                return Readers.uk(atlas);
            case WEATHER:
                return Readers.weather();
            default:
                throw new IllegalArgumentException(f.name());
        }
    }
}
