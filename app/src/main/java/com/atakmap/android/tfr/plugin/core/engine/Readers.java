package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.GpsTests;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.notice.PdfText;
import com.atakmap.android.tfr.plugin.core.notice.SeaWarnings;
import com.atakmap.android.tfr.plugin.core.notice.UkNotams;
import com.atakmap.android.tfr.plugin.core.notice.WeatherWarnings;
import com.atakmap.android.tfr.plugin.core.region.Atlas;

import java.io.IOException;
import java.util.List;

/** The sources {@link FeedMonitor} can read. */
public final class Readers {

    private Readers() {
    }

    private abstract static class Base implements FeedMonitor.Reader {
        private final Feed feed;
        private final String[] parts;
        private final int max;

        Base(Feed feed, String[] parts, int max) {
            this.feed = feed;
            this.parts = parts;
            this.max = max;
        }

        @Override
        public Feed feed() {
            return feed;
        }

        @Override
        public String[] parts() {
            return parts;
        }

        @Override
        public int maxBytes() {
            return max;
        }
    }

    /** Rocket, missile and firing areas: the NGA's five daily memorandums. */
    public static FeedMonitor.Reader ranges() {
        return new Base(Feed.RANGES, SeaWarnings.NAMES, SeaWarnings.MAX_BYTES) {
            @Override
            public List<Notice> read(int part, byte[] file, long now) throws IOException {
                return SeaWarnings.parse(file, now);
            }

            @Override
            public long madeMs(int part, byte[] file, long now) {
                return SeaWarnings.madeMs(file, now);
            }
        };
    }

    /** The UK's NOTAM list. */
    public static FeedMonitor.Reader uk(final Atlas atlas) {
        return new Base(Feed.UK, new String[] { "NOTAM list" }, UkNotams.MAX_BYTES) {
            @Override
            public List<Notice> read(int part, byte[] file, long now) throws IOException {
                return UkNotams.parse(file, atlas.reader());
            }

            @Override
            public long madeMs(int part, byte[] file, long now) {
                return UkNotams.madeMs(file);
            }
        };
    }

    /** SIGMETs, AIRMETs and center weather advisories. */
    public static FeedMonitor.Reader weather() {
        return new Base(Feed.WEATHER, WeatherWarnings.NAMES, WeatherWarnings.MAX_BYTES) {
            @Override
            public List<Notice> read(int part, byte[] file, long now) throws IOException {
                return WeatherWarnings.parse(part, file);
            }

            @Override
            public long madeMs(int part, byte[] file, long now) {
                return 0;
            }
        };
    }

    /** The GPS interference test schedule. */
    public static FeedMonitor.Reader gpsTests() {
        return new Base(Feed.GPS_TESTS, new String[] { "schedule" }, PdfText.MAX_BYTES) {
            @Override
            public List<Notice> read(int part, byte[] file, long now) throws IOException {
                return GpsTests.parse(PdfText.extract(file));
            }

            @Override
            public long madeMs(int part, byte[] file, long now) throws IOException {
                return GpsTests.madeMs(PdfText.extract(file));
            }
        };
    }
}
