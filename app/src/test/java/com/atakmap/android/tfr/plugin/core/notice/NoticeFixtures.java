package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.engine.FeedMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngines;
import com.atakmap.android.tfr.plugin.core.engine.NoticeMonitor;
import com.atakmap.android.tfr.plugin.core.region.AreaReader;
import com.atakmap.android.tfr.plugin.core.region.Atlas;
import com.atakmap.android.tfr.plugin.core.region.Regions;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The FAA's overseas notices page and its PDFs as downloaded Dec 30, 2026,
 * 02:35Z, and the other notice sources as of Dec 31, 01:00Z (the UK's made up:
 * see fixtures/notices/2026-12-31/README.md).
 */
public final class NoticeFixtures {

    public static final String DIR = "/fixtures/notices/2026-12-30/";
    public static final String FEEDS = "/fixtures/notices/2026-12-31/";
    public static final String CUBA = "A0062/26";
    private static AreaReader areas;

    private NoticeFixtures() {
    }

    public static byte[] page() {
        return Fixtures.read(DIR + "page.html");
    }

    /** The PDF at a path of the page (file names there have no spaces or parentheses here). */
    public static byte[] pdf(String path) {
        return Fixtures.read(DIR + path.substring(path.lastIndexOf('/') + 1)
                .replaceAll("[ ()]", "_"));
    }

    public static NoticeList.Link link(String id) throws IOException {
        for (NoticeList.Link l : NoticeList.parse(page()))
            if (l.id.equals(id))
                return l;
        throw new AssertionError("not on the page: " + id);
    }

    public static Notice notice(String id) throws IOException {
        NoticeList.Link l = link(id);
        return NoticeParser.parse(l, PdfText.extract(pdf(l.path)), areas());
    }

    /** Every overseas notice, read. */
    public static List<Notice> all() throws IOException {
        List<Notice> out = new ArrayList<>();
        for (NoticeList.Link l : links())
            out.add(NoticeParser.parse(l, PdfText.extract(pdf(l.path)), areas()));
        return out;
    }

    /** The bundled region outlines: the app's asset, or a desktop build's resource. */
    public static InputStream regions() throws IOException {
        InputStream in = NoticeFixtures.class.getResourceAsStream("/regions.bin");
        return in != null ? in : new FileInputStream("src/main/assets/regions.bin");
    }

    public static synchronized AreaReader areas() throws IOException {
        if (areas == null)
            try (InputStream in = regions()) {
                areas = new AreaReader(Regions.read(in));
            }
        return areas;
    }

    public static Atlas atlas() {
        return new Atlas(new Regions.Opener() {
            @Override
            public InputStream open() throws IOException {
                return regions();
            }
        });
    }

    /** A file of a source, by its place in the reader's parts. */
    public static byte[] part(Feed f, int part) {
        return Fixtures.read(FEEDS + (f == Feed.RANGES ? "nga/mem" + SeaWarnings.PARTS[part]
                + ".txt" : f == Feed.WEATHER ? "weather/" + WeatherWarnings.PARTS[part] + ".json"
                : f == Feed.UK ? "uk/PIB.xml" : "gps/schedule.pdf"));
    }

    /** EASA's list; its PDFs: {@link #bulletin}. */
    public static byte[] bulletins() {
        return Fixtures.read(FEEDS + "easa/list.json");
    }

    public static byte[] bulletin(String path) {
        return Fixtures.read(FEEDS + "easa" + path.substring(path.lastIndexOf('/')) + ".pdf");
    }

    /** Every source as recorded; those in {@link #down} don't answer. */
    public static final class All implements NoticeEngines.Sources {
        public final Set<Feed> down = EnumSet.noneOf(Feed.class);
        public final Site faa = new Site();

        private void check(Feed f) throws IOException {
            if (down.contains(f))
                throw new IOException("HTTP 503");
        }

        @Override
        public NoticeMonitor.Source documents(final Feed f) {
            return new NoticeMonitor.Source() {
                @Override
                public byte[] page() throws IOException {
                    check(f);
                    return f == Feed.OVERSEAS ? faa.page() : bulletins();
                }

                @Override
                public byte[] pdf(String path) throws IOException {
                    check(f);
                    return f == Feed.OVERSEAS ? faa.pdf(path) : bulletin(path);
                }
            };
        }

        @Override
        public FeedMonitor.Source files(final Feed f) {
            return new FeedMonitor.Source() {
                @Override
                public byte[] part(int part) throws IOException {
                    check(f);
                    return NoticeFixtures.part(f, part);
                }
            };
        }
    }

    /** The FAA's site as it was, with failures and changes a test asks for. */
    public static final class Site implements NoticeMonitor.Source {
        public boolean down, pdfsDown;
        /** The page to serve; null = the FAA's. */
        public String html;
        /** Requests since the last {@link #take}: "page", or a PDF's file name. */
        private final List<String> log = new ArrayList<>();

        @Override
        public byte[] page() throws IOException {
            log.add("page");
            if (down)
                throw new IOException("HTTP 503");
            return html == null ? NoticeFixtures.page()
                    : html.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        }

        @Override
        public byte[] pdf(String path) throws IOException {
            log.add(path.substring(path.lastIndexOf('/') + 1));
            if (down || pdfsDown)
                throw new IOException("HTTP 503");
            return NoticeFixtures.pdf(path);
        }

        public List<String> take() {
            List<String> l = new ArrayList<>(log);
            log.clear();
            return l;
        }
    }

    public static List<NoticeList.Link> links() throws IOException {
        return NoticeList.parse(page());
    }
}
