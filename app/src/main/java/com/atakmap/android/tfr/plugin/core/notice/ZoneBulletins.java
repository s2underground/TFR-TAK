package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.json.JSONArray;
import com.atakmap.android.tfr.plugin.core.json.JSONException;
import com.atakmap.android.tfr.plugin.core.json.JSONObject;
import com.atakmap.android.tfr.plugin.core.region.AreaReader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads EASA's Conflict Zone Information Bulletins: the list (JSON) and each
 * active bulletin's PDF, whose "Affected Airspace" names flight information
 * regions. The list says when a bulletin last changed.
 */
public final class ZoneBulletins {

    /** The list, on www.easa.europa.eu. */
    public static final String LIST =
            "/en/domains/air-operations/czibs/export-json?page&_format=json";
    /** + number: a bulletin's PDF. */
    static final String PDF = "/en/print/pdf/node/";
    public static final int MAX_BYTES = 1024 * 1024;
    static final int MAX_LINKS = 100;

    private ZoneBulletins() {
    }

    private static final Pattern NODE = Pattern.compile("^\\d{1,9}$");
    private static final Pattern PATH = Pattern.compile("^/en/print/pdf/node/\\d{1,9}$");
    /** Whether this is one of the page's numbers (a bulletin's id here). */
    public static boolean isId(String s) {
        return s != null && NODE.matcher(s).matches();
    }

    /** An entry as saved on the device; its path is checked again. */
    public static NoticeList.Link saved(String id, String country, String title, String path,
            String stamp) {
        return new NoticeList.Link(id, country, title, isPath(path) ? path : null, stamp);
    }

    private static final Pattern STAMP = Pattern.compile("datetime=\"([0-9T:+Z-]{10,30})\"");

    public static boolean isPath(String p) {
        return p != null && PATH.matcher(p).matches();
    }

    /** The active bulletins, each with the time of its last change. */
    public static List<NoticeList.Link> parse(byte[] json) throws IOException {
        if (json == null || json.length == 0)
            throw new IOException("empty list");
        if (json.length > MAX_BYTES)
            throw new IOException("list too large");
        List<NoticeList.Link> out = new ArrayList<>();
        int listed = 0;
        try {
            JSONArray a = new JSONObject(new String(json, StandardCharsets.UTF_8))
                    .optJSONArray("conflict_zones");
            if (a == null)
                throw new IOException("EASA's list has changed form");
            for (int i = 0; i < a.length() && out.size() < MAX_LINKS; i++) {
                JSONObject o = a.optJSONObject(i);
                String node = o == null ? "" : o.optString("Nid").trim();
                if (!NODE.matcher(node).matches())
                    continue;
                listed++;
                if (!"Active".equalsIgnoreCase(o.optString("status").trim()))
                    continue;
                Matcher m = STAMP.matcher(o.optString("updated"));
                out.add(new NoticeList.Link(node, plain(o.optString("country")),
                        plain(o.optString("name")), PDF + node, m.find() ? m.group(1) : ""));
            }
        } catch (JSONException e) {
            throw new IOException("the list could not be read");
        }
        // Withdrawn ones stay on the list, so a list without any has changed form.
        if (listed == 0)
            throw new IOException("no bulletins on EASA's list");
        return out;
    }

    /** Text without HTML codes. */
    static String plain(String s) {
        return s.replace("&#039;", "'").replace("&amp;", "&").replace("&nbsp;", " ")
                .replace('\u2013', '-').replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim();
    }

    public static Notice unread(NoticeList.Link l) {
        return draft(l).build();
    }

    private static Notice.Draft draft(NoticeList.Link l) {
        Notice.Draft d = new Notice.Draft(Feed.EUROPE, l.id, "CZIB");
        d.place = l.country.isEmpty() ? l.title : l.country;
        d.title = l.title;
        d.kind = Notice.Kind.CONFLICT;
        return d;
    }

    private static final Pattern NUMBER = Pattern.compile("CZIB number: (?:CZIB-)?(\\d{4}-\\d{2})[ -]*(R\\d{1,2})?");
    private static final Pattern ISSUED = Pattern.compile(
            "Issue date: (\\d{1,2})/(\\d{1,2})/(\\d{4})");
    private static final Pattern UNTIL = Pattern.compile(
            "Valid until: (\\d{1,2})/(\\d{1,2})/(\\d{4})");
    private static final Pattern WHERE = Pattern.compile("Affected Airspace: (.{3,1500}?)"
            + " (?:Affected Countries:|Applicability|Description:)");
    private static final Pattern BELOW = Pattern.compile("BELOW (?:FLIGHT LEVEL )?\\(?FL\\)? ?(\\d{2,3})");
    private static final Pattern PAGE = Pattern.compile("(?m)^\\s*Page \\d+ of \\d+\\s*$");

    /** The bulletin, from its PDF's text. */
    public static Notice parse(NoticeList.Link l, String pdfText, AreaReader regions)
            throws IOException {
        String text = PAGE.matcher(pdfText).replaceAll("").trim();
        String flat = text.replaceAll("\\s+", " ");
        Matcher m = NUMBER.matcher(flat);
        if (!flat.contains("Conflict Zone Information Bulletin"))
            throw new IOException("EASA's file is not a bulletin");
        Notice.Draft d = draft(l);
        if (m.find())
            d.ref = "CZIB-" + m.group(1) + (m.group(2) == null ? "" : " " + m.group(2));
        d.text = text;
        m = ISSUED.matcher(flat);
        if (m.find())
            d.fromMs = day(m);
        m = UNTIL.matcher(flat);
        if (m.find()) {
            long t = day(m);
            d.toMs = t > 0 ? t + 24 * 3600_000L : 0; // to the end of that day
        }
        if (d.toMs <= 0)
            d.warnings.add("Its end date could not be read, so it is shown as in force.");
        m = WHERE.matcher(flat);
        String where = m.find() ? m.group(1).toUpperCase(Locale.US).replace('\u2013', '-') : "";
        if (where.contains("ALL ALTITUDES"))
            d.vertical = "SFC\u2013UNL";
        else {
            m = BELOW.matcher(where);
            if (m.find()) {
                d.vertical = "SFC\u2013FL" + m.group(1);
                d.ceilingFt = Integer.parseInt(m.group(1)) * 100.0;
            }
        }
        NoticeParser.named(d, regions.read(where, d.place));
        return d.build();
    }

    /** Day, month, year to UTC ms; 0 if there is no such day. */
    private static long day(Matcher m) {
        return utc(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)),
                Integer.parseInt(m.group(1)), 0, 0);
    }

    /** UTC ms; 0 if there is no such time. */
    static long utc(int year, int month, int day, int hour, int min) {
        if (month < 1 || month > 12 || day < 1 || day > 31 || hour < 0 || hour > 24 || min < 0
                || min > 59 || year < 2010 || year > 2100)
            return 0;
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US);
        c.clear();
        c.setLenient(false);
        c.set(year, month - 1, day, 0, 0);
        try {
            return c.getTimeInMillis() + (hour * 60L + min) * 60_000L;
        } catch (IllegalArgumentException e) {
            return 0; // 31 June
        }
    }
}
