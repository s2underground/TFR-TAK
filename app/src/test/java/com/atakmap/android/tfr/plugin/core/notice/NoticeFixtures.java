package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.engine.NoticeMonitor;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** The FAA's overseas notices page and its PDFs as downloaded Dec 30, 2026, 02:35Z. */
public final class NoticeFixtures {

    public static final String DIR = "/fixtures/notices/2026-12-30/";
    public static final String CUBA = "A0062/26";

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
        return NoticeParser.parse(l, PdfText.extract(pdf(l.path)));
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

    static List<NoticeList.Link> links() throws IOException {
        return NoticeList.parse(page());
    }
}
