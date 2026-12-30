package com.atakmap.android.tfr.plugin.core.notice;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the overseas security notices on the FAA's "Prohibitions,
 * Restrictions and Notices" page: every link that names a KICZ NOTAM, with
 * the country heading above it. The page also links rules, routing
 * requirements and domestic notices; those have no KICZ number and are left
 * out.
 */
public final class NoticeList {

    /** The page, on www.faa.gov. No slash at the end: that answers with a redirect. */
    public static final String PAGE = "/air_traffic/publications/us_restrictions";
    static final String FOLDER = "/air_traffic/publications/";
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    static final int MAX_LINKS = 200;

    /** One notice on the page. */
    public static final class Link {
        /** "A0062/26" */
        public final String id;
        public final String country;
        public final String title;
        /** Path of its PDF on www.faa.gov (not URL-encoded), or null if it isn't one we may read. */
        public final String path;

        Link(String id, String country, String title, String path) {
            this.id = id;
            this.country = country;
            this.title = title;
            this.path = path;
        }
    }

    private NoticeList() {
    }

    /** A link as saved on the device; its path is checked again. */
    public static Link saved(String id, String country, String title, String path) {
        return new Link(id, country, title, isPath(path) ? path : null);
    }

    private static final Pattern ITEM = Pattern.compile(
            "<h2\\b[^>]*>(.*?)</h2>|<a\\b[^>]*?\\bhref\\s*=\\s*\"([^\"]*)\"[^>]*>(.*?)</a>",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBER = Pattern.compile(
            "KICZ\\D{0,12}\\b([A-Z]\\d{4})/(\\d{2})\\b");
    private static final Pattern FILE_NUMBER = Pattern.compile(
            "(?i)KICZ.*?(?<![A-Za-z])([A-Z]\\d{4})[-_](\\d{2})(?!\\d)");
    private static final Pattern PDF_PATH = Pattern.compile(
            "^/air_traffic/publications/[A-Za-z0-9 _.,()&'+=/\u2013\u2014-]{1,300}\\.pdf$",
            Pattern.CASE_INSENSITIVE);

    /**
     * The notices, in page order. None at all is an error, not an empty
     * list: there are always some, so the page must have changed.
     */
    public static List<Link> parse(byte[] html) throws IOException {
        if (html == null || html.length == 0)
            throw new IOException("empty page");
        if (html.length > MAX_BYTES)
            throw new IOException("page too large");
        String s = new String(html, StandardCharsets.UTF_8);
        List<Link> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String country = "";
        Matcher m = ITEM.matcher(s);
        while (m.find() && out.size() < MAX_LINKS) {
            if (m.group(1) != null) {
                country = text(m.group(1));
                continue;
            }
            String title = text(m.group(3));
            String href = percentDecode(unescape(m.group(2)).trim());
            Matcher n = NUMBER.matcher(title);
            if (!n.find()) {
                n = FILE_NUMBER.matcher(href);
                if (!n.find())
                    continue;
            }
            String id = n.group(1).toUpperCase(java.util.Locale.US) + "/" + n.group(2);
            if (seen.add(id))
                out.add(new Link(id, country.length() > 60 ? "" : country, title, path(href)));
        }
        if (out.isEmpty())
            throw new IOException("no notices found on the FAA page (has it changed?)");
        return Collections.unmodifiableList(out);
    }

    /** The path of a link to a PDF in the FAA's publications folder; else null. */
    static String path(String href) {
        String p = href;
        String low = p.toLowerCase(java.util.Locale.US);
        if (low.startsWith("https://www.faa.gov/"))
            p = p.substring("https://www.faa.gov".length());
        else if (low.contains("://") || p.startsWith("//"))
            return null;
        else if (!p.startsWith("/"))
            p = FOLDER + p;
        return isPath(p) ? p : null;
    }

    /** Whether a path is one {@link #path} could have made. */
    public static boolean isPath(String p) {
        return p != null && PDF_PATH.matcher(p).matches() && !p.contains("..")
                && !p.contains("//");
    }

    /** Link or heading text: no tags, one space between words. */
    static String text(String html) {
        return unescape(html.replaceAll("<[^>]*>", "")).replaceAll("[\\s\\u00A0]+", " ").trim();
    }

    private static final Pattern ENTITY = Pattern.compile(
            "&(?:#(\\d{1,6})|#[xX]([0-9a-fA-F]{1,5})|(\\w{2,8}));");
    private static final String[][] NAMED = { { "amp", "&" }, { "lt", "<" }, { "gt", ">" },
            { "quot", "\"" }, { "apos", "'" }, { "nbsp", " " }, { "ndash", "\u2013" },
            { "mdash", "\u2014" }, { "rsquo", "\u2019" }, { "lsquo", "\u2018" } };

    static String unescape(String s) {
        Matcher m = ENTITY.matcher(s);
        StringBuilder b = new StringBuilder();
        int at = 0;
        while (m.find()) {
            b.append(s, at, m.start());
            at = m.end();
            String r = m.group();
            if (m.group(3) != null) {
                for (String[] e : NAMED)
                    if (e[0].equals(m.group(3)))
                        r = e[1];
            } else {
                int c = m.group(1) != null ? Integer.parseInt(m.group(1))
                        : Integer.parseInt(m.group(2), 16);
                if (Character.isValidCodePoint(c) && c >= 32)
                    r = new String(Character.toChars(c));
            }
            b.append(r);
        }
        return b.append(s, at, s.length()).toString();
    }

    private static String percentDecode(String s) {
        if (s.indexOf('%') < 0)
            return s;
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < b.length; i++) {
            int hi = i + 2 < b.length && b[i] == '%' ? Character.digit((char) b[i + 1], 16) : -1;
            int lo = hi >= 0 ? Character.digit((char) b[i + 2], 16) : -1;
            if (lo >= 0) {
                o.write(hi * 16 + lo);
                i += 2;
            } else
                o.write(b[i]);
        }
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }
}
