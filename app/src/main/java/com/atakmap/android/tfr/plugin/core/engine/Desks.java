package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.notice.NoticeList;
import com.atakmap.android.tfr.plugin.core.notice.NoticeParser;
import com.atakmap.android.tfr.plugin.core.notice.ZoneBulletins;
import com.atakmap.android.tfr.plugin.core.region.AreaReader;

import java.io.IOException;
import java.util.List;

/** The publishers {@link NoticeMonitor} can read. */
public final class Desks {

    private Desks() {
    }

    /** The FAA's "Prohibitions, Restrictions and Notices" page. */
    public static final NoticeMonitor.Desk FAA = new NoticeMonitor.Desk() {
        @Override
        public Feed feed() {
            return Feed.OVERSEAS;
        }

        @Override
        public String file() {
            return "notices.json";
        }

        @Override
        public boolean isId(String id) {
            return Notice.isId(id);
        }

        /** "26/0062/A": sorts by year, then number. */
        @Override
        public String order(String id) {
            return id.substring(6) + "/" + id.substring(1, 5) + "/" + id.charAt(0);
        }

        @Override
        public List<NoticeList.Link> list(byte[] page) throws IOException {
            return NoticeList.parse(page);
        }

        @Override
        public NoticeList.Link saved(String id, String country, String title, String path,
                String stamp) {
            return NoticeList.saved(id, country, title, path);
        }

        @Override
        public Notice unread(NoticeList.Link l) {
            return NoticeParser.unread(l);
        }

        @Override
        public Notice parse(NoticeList.Link l, String text, AreaReader regions)
                throws IOException {
            return NoticeParser.parse(l, text, regions);
        }
    };

    /** EASA's Conflict Zone Information Bulletins. */
    public static final NoticeMonitor.Desk EASA = new NoticeMonitor.Desk() {
        @Override
        public Feed feed() {
            return Feed.EUROPE;
        }

        @Override
        public String file() {
            return "conflict-zones.json";
        }

        @Override
        public boolean isId(String id) {
            return ZoneBulletins.isId(id);
        }

        @Override
        public String order(String id) {
            return ("000000000" + id).substring(id.length());
        }

        @Override
        public List<NoticeList.Link> list(byte[] page) throws IOException {
            return ZoneBulletins.parse(page);
        }

        @Override
        public NoticeList.Link saved(String id, String country, String title, String path,
                String stamp) {
            return ZoneBulletins.saved(id, country, title, path, stamp);
        }

        @Override
        public Notice unread(NoticeList.Link l) {
            return ZoneBulletins.unread(l);
        }

        @Override
        public Notice parse(NoticeList.Link l, String text, AreaReader regions)
                throws IOException {
            return ZoneBulletins.parse(l, text, regions);
        }
    };
}
