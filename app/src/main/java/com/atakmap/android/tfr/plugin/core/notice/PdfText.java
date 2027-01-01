package com.atakmap.android.tfr.plugin.core.notice;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * The text of a small, plain PDF: what the FAA's overseas security notices
 * are published as. Just enough of the format for those files (checked
 * against every one on the FAA's page on Dec 30, 2026), in plain Java with
 * no library:
 * <ul>
 * <li>objects are found by reading the file through, so a damaged
 * cross-reference table doesn't matter; object streams are unpacked;</li>
 * <li>streams may be plain or FlateDecode; anything else holds no text;</li>
 * <li>characters come from a font's ToUnicode map, else from its Differences
 * over Windows Latin 1. A two-byte font without a map can't be read;</li>
 * <li>a move to another line is a line break. A move along the line is
 * nothing: these files write their spaces as characters.</li>
 * </ul>
 * Pages are read in order, each in the order it was written. Encrypted,
 * oversized or unreadable input is an IOException, never a guess: sizes,
 * nesting and object counts are capped.
 */
public final class PdfText {

    /** Largest file read. */
    public static final int MAX_BYTES = 4 * 1024 * 1024;
    static final int MAX_STREAM = 8 * 1024 * 1024;
    /** All unpacked streams of one file together. */
    static final int MAX_UNPACKED = 32 * 1024 * 1024;
    static final int MAX_OBJECTS = 50_000;
    static final int MAX_PAGES = 20;
    static final int MAX_TEXT = 200_000;
    static final int MAX_DEPTH = 40;
    /** Drawing commands run, and characters a font's map gives: far beyond any notice. */
    static final int MAX_COMMANDS = 2_000_000;
    static final int MAX_MAPPED = 300_000;
    static final int MAX_FORM_DEPTH = 4;

    // ---- the PDF's own types ---------------------------------------------

    private static final class Name {
        final String s;

        Name(String s) {
            this.s = s;
        }
    }

    private static final class Ref {
        final int num;

        Ref(int num) {
            this.num = num;
        }
    }

    private static final class Op {
        final String s;

        Op(String s) {
            this.s = s;
        }
    }

    private static final class Stream {
        final Map<String, Object> dict;
        final byte[] raw;

        Stream(Map<String, Object> dict, byte[] raw) {
            this.dict = dict;
            this.raw = raw;
        }
    }

    private static final Object END = new Object();

    private static final class Font {
        /** Code to text; null when the font has no ToUnicode map. */
        Map<Integer, String> map;
        String[] simple;
        boolean twoByte;
    }

    private final Map<Integer, Object> objects = new HashMap<>();
    private final Map<Object, Font> fonts = new HashMap<>();
    private final StringBuilder out = new StringBuilder();
    private Object root;
    private int unpacked;

    private PdfText() {
    }

    /** The file's text, lines separated by \n. */
    public static String extract(byte[] pdf) throws IOException {
        if (pdf == null || pdf.length < 8 || pdf[0] != '%' || pdf[1] != 'P' || pdf[2] != 'D'
                || pdf[3] != 'F')
            throw new IOException("not a PDF");
        if (pdf.length > MAX_BYTES)
            throw new IOException("PDF too large");
        try {
            PdfText p = new PdfText();
            p.readObjects(pdf);
            p.readPages();
            return p.out.toString();
        } catch (RuntimeException e) {
            throw new IOException("unreadable PDF: " + e.getClass().getSimpleName());
        }
    }

    // ---- objects -----------------------------------------------------------

    private void readObjects(byte[] b) throws IOException {
        Lexer lx = new Lexer(b, 0, b.length);
        List<Stream> packs = new ArrayList<>();
        int i = 0;
        while ((i = indexOf(b, "obj", i)) >= 0) {
            int num = objectNumber(b, i);
            if (num < 0) {
                i += 3;
                continue;
            }
            lx.pos = i + 3;
            Object o = lx.value(0);
            if (o instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> d = (Map<String, Object>) o;
                int s = lx.streamStart();
                if (s >= 0) {
                    int e = streamEnd(b, s, d.get("Length"));
                    byte[] raw = new byte[e - s];
                    System.arraycopy(b, s, raw, 0, raw.length);
                    Stream st = new Stream(d, raw);
                    o = st;
                    lx.pos = e;
                    if (isName(d.get("Type"), "ObjStm"))
                        packs.add(st);
                    if (isName(d.get("Type"), "XRef"))
                        trailer(d);
                }
            }
            put(num, o);
            i = Math.max(i + 3, lx.pos);
        }
        // Later copies of an object replace earlier ones, as an updated file
        // is written; plain trailers are read for the root the same way.
        for (Stream s : packs)
            unpack(s);
        i = 0;
        while ((i = indexOf(b, "trailer", i)) >= 0) {
            i += 7;
            lx.pos = i;
            Object o = lx.value(0);
            if (o instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> d = (Map<String, Object>) o;
                trailer(d);
            }
        }
    }

    private void trailer(Map<String, Object> d) throws IOException {
        if (d.get("Encrypt") != null)
            throw new IOException("encrypted PDF");
        if (d.get("Root") != null)
            root = d.get("Root");
    }

    private void put(int num, Object o) throws IOException {
        if (objects.size() >= MAX_OBJECTS)
            throw new IOException("PDF has too many objects");
        objects.put(num, o);
    }

    /** The number in "12 0 obj" for the "obj" at i, or -1 if it isn't one. */
    private static int objectNumber(byte[] b, int i) {
        int p = i - 1;
        while (p >= 0 && Lexer.white(b[p]))
            p--;
        int genEnd = p;
        while (p >= 0 && digit(b[p]))
            p--;
        if (p == genEnd || p < 0 || !Lexer.white(b[p]))
            return -1;
        while (p >= 0 && Lexer.white(b[p]))
            p--;
        int end = p;
        while (p >= 0 && digit(b[p]) && end - p < 8)
            p--;
        if (p == end)
            return -1;
        int n = 0;
        for (int k = p + 1; k <= end; k++)
            n = n * 10 + (b[k] - '0');
        return n;
    }

    /** The stated length if "endstream" follows it, else where that word is. */
    private int streamEnd(byte[] b, int s, Object length) {
        if (length instanceof Double) {
            double l = (Double) length;
            if (l >= 0 && l <= b.length - s) {
                int e = s + (int) l;
                int w = indexOf(b, "endstream", e);
                if (w >= 0 && w - e <= 4)
                    return e;
            }
        }
        int e = indexOf(b, "endstream", s);
        return e < 0 ? b.length : e;
    }

    private void unpack(Stream s) throws IOException {
        byte[] d = data(s);
        if (d == null)
            return;
        int n = num(s.dict.get("N"), 0), first = num(s.dict.get("First"), 0);
        if (n < 0 || n > MAX_OBJECTS || first < 0 || first > d.length)
            return;
        Lexer head = new Lexer(d, 0, first);
        for (int k = 0; k < n; k++) {
            Object id = head.value(0), at = head.value(0);
            if (!(id instanceof Double) || !(at instanceof Double))
                return;
            int pos = first + ((Double) at).intValue();
            if (pos < first || pos >= d.length)
                continue;
            Lexer lx = new Lexer(d, pos, d.length);
            put(((Double) id).intValue(), lx.value(0));
        }
    }

    private Object get(Object o) {
        for (int i = 0; i < 16 && o instanceof Ref; i++)
            o = objects.get(((Ref) o).num);
        return o instanceof Ref ? null : o;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> dict(Object o) {
        o = get(o);
        if (o instanceof Stream)
            return ((Stream) o).dict;
        return o instanceof Map ? (Map<String, Object>) o : null;
    }

    @SuppressWarnings("unchecked")
    private List<Object> list(Object o) {
        o = get(o);
        return o instanceof List ? (List<Object>) o : null;
    }

    private int num(Object o, int def) {
        o = get(o);
        return o instanceof Double ? ((Double) o).intValue() : def;
    }

    private boolean isName(Object o, String s) {
        o = get(o);
        return o instanceof Name && ((Name) o).s.equals(s);
    }

    /** A stream's bytes, or null if it is packed in a way that holds no text here. */
    private byte[] data(Stream s) throws IOException {
        Object f = get(s.dict.get("Filter"));
        if (f instanceof List) {
            List<?> l = (List<?>) f;
            if (l.size() > 1)
                return null;
            f = l.isEmpty() ? null : get(l.get(0));
        }
        if (f == null)
            return s.raw;
        if (!isName(f, "FlateDecode") && !isName(f, "Fl"))
            return null;
        Object parms = get(s.dict.get("DecodeParms"));
        if (parms instanceof List)
            parms = ((List<?>) parms).isEmpty() ? null : ((List<?>) parms).get(0);
        Map<String, Object> dp = dict(parms);
        if (dp != null && num(dp.get("Predictor"), 1) > 1)
            return null; // only cross-reference tables and images use one
        Inflater inf = new Inflater();
        try {
            inf.setInput(s.raw);
            ByteArrayOutputStream o = new ByteArrayOutputStream(s.raw.length * 3 + 64);
            byte[] buf = new byte[8192];
            while (!inf.finished()) {
                int n;
                try {
                    n = inf.inflate(buf);
                } catch (DataFormatException e) {
                    throw new IOException("damaged PDF stream");
                }
                if (n == 0 && (inf.needsInput() || inf.needsDictionary()))
                    throw new IOException("damaged PDF stream");
                unpacked += n;
                if (o.size() + n > MAX_STREAM || unpacked > MAX_UNPACKED)
                    throw new IOException("PDF stream too large");
                o.write(buf, 0, n);
            }
            return o.toByteArray();
        } finally {
            inf.end();
        }
    }

    // ---- pages -------------------------------------------------------------

    private void readPages() throws IOException {
        Map<String, Object> cat = dict(root);
        if (cat == null || cat.get("Pages") == null)
            throw new IOException("PDF has no pages");
        List<Map<String, Object>> pages = new ArrayList<>();
        List<Map<String, Object>> res = new ArrayList<>();
        collect(cat.get("Pages"), null, pages, res, new HashSet<Object>(), 0);
        if (pages.isEmpty())
            throw new IOException("PDF has no pages");
        for (int i = 0; i < pages.size(); i++) {
            Object c = get(pages.get(i).get("Contents"));
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            List<Object> parts = new ArrayList<>();
            if (c instanceof List)
                parts.addAll((List<?>) c);
            else
                parts.add(c);
            for (Object part : parts) {
                Object s = get(part);
                byte[] d = s instanceof Stream ? data((Stream) s) : null;
                if (d != null) {
                    if (all.size() + d.length > MAX_STREAM)
                        throw new IOException("PDF page too large");
                    all.write(d, 0, d.length);
                    all.write('\n');
                }
            }
            run(all.toByteArray(), res.get(i), 0);
            newline();
        }
    }

    private void collect(Object node, Map<String, Object> inherited,
            List<Map<String, Object>> pages, List<Map<String, Object>> res, Set<Object> seen,
            int depth) throws IOException {
        Map<String, Object> d = dict(node);
        if (d == null || depth > MAX_DEPTH)
            return;
        if (node instanceof Ref && !seen.add(((Ref) node).num))
            return;
        Map<String, Object> r = dict(d.get("Resources"));
        if (r == null)
            r = inherited;
        List<Object> kids = list(d.get("Kids"));
        if (kids != null) {
            for (Object k : kids)
                collect(k, r, pages, res, seen, depth + 1);
            return;
        }
        if (pages.size() >= MAX_PAGES)
            throw new IOException("PDF has too many pages");
        pages.add(d);
        res.add(r);
    }

    private int commands;

    /** Runs a page's (or form's) drawing commands, keeping only the text. */
    private void run(byte[] c, Map<String, Object> res, int depth) throws IOException {
        Lexer lx = new Lexer(c, 0, c.length);
        List<Object> args = new ArrayList<>();
        Font font = null;
        double leading = 0;
        while (true) {
            Object o = lx.value(0);
            if (o == END)
                return;
            if (!(o instanceof Op)) {
                if (args.size() < 64)
                    args.add(o);
                continue;
            }
            if (++commands > MAX_COMMANDS)
                throw new IOException("PDF has too many commands");
            String op = ((Op) o).s;
            int n = args.size();
            if (op.equals("Tf") && n >= 2 && args.get(n - 2) instanceof Name)
                font = font(res, ((Name) args.get(n - 2)).s);
            else if (op.equals("BT")) {
                y = 0;
                scale = 1;
            } else if (op.equals("TL") && n >= 1)
                leading = dbl(args.get(n - 1));
            else if ((op.equals("Td") || op.equals("TD")) && n >= 2) {
                double dy = dbl(args.get(n - 1));
                if (op.equals("TD"))
                    leading = -dy;
                y += dy * scale;
            } else if (op.equals("Tm") && n >= 6) {
                y = dbl(args.get(n - 1));
                scale = dbl(args.get(n - 3));
            } else if (op.equals("T*"))
                y -= leading * scale;
            else if (op.equals("Tj") && n >= 1)
                show(font, args.get(n - 1));
            else if (op.equals("'") && n >= 1 || op.equals("\"") && n >= 3) {
                y -= leading * scale;
                show(font, args.get(n - 1));
            } else if (op.equals("TJ") && n >= 1 && args.get(n - 1) instanceof List) {
                for (Object p : (List<?>) args.get(n - 1)) {
                    if (p instanceof byte[])
                        show(font, p);
                    else if (dbl(p) < WIDE_GAP)
                        space();
                }
            } else if (op.equals("Do") && n >= 1 && args.get(n - 1) instanceof Name
                    && depth < MAX_FORM_DEPTH)
                form(res, ((Name) args.get(n - 1)).s, depth);
            else if (op.equals("ID"))
                lx.skipInlineImage();
            args.clear();
        }
    }

    /** A gap this wide inside a line (thousandths of the text size, negative = right) is a space. */
    private static final double WIDE_GAP = -400;

    /** Where the current line is and the text scale; where text was last shown. */
    private double y, scale = 1, shownY = Double.NaN;

    private void space() {
        int n = out.length();
        if (n > 0 && out.charAt(n - 1) != '\n' && out.charAt(n - 1) != ' ')
            out.append(' ');
    }

    private void form(Map<String, Object> res, String name, int depth) throws IOException {
        Map<String, Object> x = res == null ? null : dict(res.get("XObject"));
        Object o = x == null ? null : get(x.get(name));
        if (!(o instanceof Stream) || !isName(((Stream) o).dict.get("Subtype"), "Form"))
            return;
        Stream s = (Stream) o;
        byte[] d = data(s);
        Map<String, Object> r = dict(s.dict.get("Resources"));
        if (d != null) {
            newline();
            run(d, r == null ? res : r, depth + 1);
            newline();
        }
    }

    private void newline() {
        int n = out.length();
        if (n > 0 && out.charAt(n - 1) != '\n')
            out.append('\n');
    }

    private static double dbl(Object o) {
        return o instanceof Double ? (Double) o : 0;
    }

    // ---- characters ----------------------------------------------------------

    private void show(Font f, Object s) throws IOException {
        if (!(s instanceof byte[]))
            return;
        byte[] b = (byte[]) s;
        if (f == null)
            throw new IOException("PDF text without a font");
        if (out.length() + b.length > MAX_TEXT)
            throw new IOException("PDF text too long");
        // Edited files (these are) start a new text block in the middle of a
        // word: only a real change of height is a new line.
        if (!(Math.abs(y - shownY) < 1.0))
            newline();
        shownY = y;
        int step = f.twoByte ? 2 : 1;
        for (int i = 0; i + step <= b.length; i += step) {
            int c = f.twoByte ? (b[i] & 255) << 8 | b[i + 1] & 255 : b[i] & 255;
            String t = f.map == null ? null : f.map.get(c);
            if (t == null && !f.twoByte)
                t = f.simple[c];
            // Never drop an unknown character silently: a coordinate with a
            // digit missing would be a different place.
            out.append(t == null ? "\uFFFD" : t);
        }
    }

    private Font font(Map<String, Object> res, String name) throws IOException {
        Map<String, Object> fs = res == null ? null : dict(res.get("Font"));
        Object ref = fs == null ? null : fs.get(name);
        Map<String, Object> d = dict(ref);
        if (d == null)
            return null;
        Object key = ref instanceof Ref ? (Object) ((Ref) ref).num : d;
        Font f = fonts.get(key);
        if (f != null)
            return f;
        f = new Font();
        f.twoByte = isName(d.get("Subtype"), "Type0");
        Object tu = get(d.get("ToUnicode"));
        byte[] cm = tu instanceof Stream ? data((Stream) tu) : null;
        if (cm != null)
            f.map = toUnicode(cm);
        if (!f.twoByte)
            f.simple = simple(d.get("Encoding"));
        fonts.put(key, f);
        return f;
    }

    /** One-byte characters: Windows Latin 1 with the font's Differences. */
    private String[] simple(Object enc) {
        String[] t = new String[256];
        for (int i = 32; i < 256; i++) {
            String s = i >= 0x80 && i < 0xA0 ? WIN[i - 0x80] : String.valueOf((char) i);
            t[i] = s;
        }
        Map<String, Object> d = dict(enc);
        List<Object> diff = d == null ? null : list(d.get("Differences"));
        if (diff != null) {
            int at = 0;
            for (Object o : diff) {
                if (o instanceof Double)
                    at = ((Double) o).intValue();
                else if (o instanceof Name && at >= 0 && at < 256)
                    t[at++] = glyph(((Name) o).s);
            }
        }
        return t;
    }

    private static final String[] WIN = { "\u20AC", null, "\u201A", "\u0192", "\u201E",
            "\u2026", "\u2020", "\u2021", "\u02C6", "\u2030", "\u0160", "\u2039", "\u0152",
            null, "\u017D", null, null, "\u2018", "\u2019", "\u201C", "\u201D", "\u2022",
            "\u2013", "\u2014", "\u02DC", "\u2122", "\u0161", "\u203A", "\u0153", null,
            "\u017E", "\u0178" };

    private static final String[][] GLYPHS = { { "space", " " }, { "zero", "0" },
            { "one", "1" }, { "two", "2" }, { "three", "3" }, { "four", "4" },
            { "five", "5" }, { "six", "6" }, { "seven", "7" }, { "eight", "8" },
            { "nine", "9" }, { "period", "." }, { "comma", "," }, { "colon", ":" },
            { "semicolon", ";" }, { "hyphen", "-" }, { "endash", "\u2013" },
            { "emdash", "\u2014" }, { "slash", "/" }, { "parenleft", "(" },
            { "parenright", ")" }, { "plus", "+" }, { "at", "@" }, { "ampersand", "&" },
            { "quotesingle", "'" }, { "quoteright", "\u2019" }, { "quoteleft", "\u2018" },
            { "quotedblleft", "\u201C" }, { "quotedblright", "\u201D" },
            { "ellipsis", "\u2026" }, { "underscore", "_" }, { "bullet", "\u2022" } };

    /** A glyph name's character; null if not known. */
    private static String glyph(String n) {
        if (n.length() == 1)
            return n;
        for (String[] g : GLYPHS)
            if (g[0].equals(n))
                return g[1];
        if (n.startsWith("uni") && n.length() == 7)
            try {
                return String.valueOf((char) Integer.parseInt(n.substring(3), 16));
            } catch (NumberFormatException e) {
                return null;
            }
        return null;
    }

    /** Reads a ToUnicode map's bfchar and bfrange entries. */
    private static Map<Integer, String> toUnicode(byte[] cm) {
        Map<Integer, String> m = new HashMap<>();
        Lexer lx = new Lexer(cm, 0, cm.length);
        List<Object> args = new ArrayList<>();
        int mapped = 0;
        while (true) {
            Object o = lx.value(0);
            if (o == END)
                return m;
            if (!(o instanceof Op)) {
                if (args.size() < 1024)
                    args.add(o);
                continue;
            }
            String op = ((Op) o).s;
            if (op.equals("endbfchar"))
                for (int i = 0; i + 1 < args.size(); i += 2)
                    if (args.get(i) instanceof byte[] && args.get(i + 1) instanceof byte[])
                        m.put(code((byte[]) args.get(i)), utf16((byte[]) args.get(i + 1), 0));
            if (op.equals("endbfrange"))
                for (int i = 0; i + 2 < args.size(); i += 3) {
                    if (!(args.get(i) instanceof byte[]) || !(args.get(i + 1) instanceof byte[]))
                        continue;
                    int lo = code((byte[]) args.get(i)), hi = code((byte[]) args.get(i + 1));
                    Object to = args.get(i + 2);
                    for (int c = lo; c <= hi && c - lo < 65536 && mapped < MAX_MAPPED; c++, mapped++) {
                        if (to instanceof byte[])
                            m.put(c, utf16((byte[]) to, c - lo));
                        else if (to instanceof List && c - lo < ((List<?>) to).size()
                                && ((List<?>) to).get(c - lo) instanceof byte[])
                            m.put(c, utf16((byte[]) ((List<?>) to).get(c - lo), 0));
                    }
                }
            args.clear();
        }
    }

    private static int code(byte[] b) {
        int c = 0;
        for (int i = 0; i < b.length && i < 3; i++)
            c = c << 8 | b[i] & 255;
        return c;
    }

    private static String utf16(byte[] b, int add) {
        String s = new String(b, StandardCharsets.UTF_16BE);
        if (add == 0 || s.isEmpty())
            return s;
        int last = s.length() - 1;
        return s.substring(0, last) + (char) (s.charAt(last) + add);
    }

    // ---- bytes -----------------------------------------------------------------

    private static boolean digit(byte c) {
        return c >= '0' && c <= '9';
    }

    static int indexOf(byte[] b, String word, int from) {
        int n = word.length();
        outer:
        for (int i = Math.max(0, from); i <= b.length - n; i++) {
            for (int k = 0; k < n; k++)
                if (b[i + k] != word.charAt(k))
                    continue outer;
            return i;
        }
        return -1;
    }

    /** Splits PDF syntax into values: Double, Name, Ref, byte[] strings, List, Map, Op. */
    private static final class Lexer {
        final byte[] b;
        final int end;
        int pos;

        Lexer(byte[] b, int pos, int end) {
            this.b = b;
            this.pos = pos;
            this.end = end;
        }

        static boolean white(byte c) {
            return c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\f' || c == 0;
        }

        static boolean delim(byte c) {
            return c == '(' || c == ')' || c == '<' || c == '>' || c == '[' || c == ']'
                    || c == '{' || c == '}' || c == '/' || c == '%';
        }

        void skipWhite() {
            while (pos < end) {
                byte c = b[pos];
                if (c == '%')
                    while (pos < end && b[pos] != '\n' && b[pos] != '\r')
                        pos++;
                else if (white(c))
                    pos++;
                else
                    return;
            }
        }

        /** After an object's dictionary: where its stream's bytes start, or -1. */
        int streamStart() {
            skipWhite();
            if (pos + 6 > end || indexOfHere("stream") != pos)
                return -1;
            int p = pos + 6;
            if (p < end && b[p] == '\r')
                p++;
            if (p < end && b[p] == '\n')
                p++;
            return p;
        }

        private int indexOfHere(String w) {
            for (int k = 0; k < w.length(); k++)
                if (pos + k >= end || b[pos + k] != w.charAt(k))
                    return -1;
            return pos;
        }

        /** Past an inline image's data (ID ... EI). */
        void skipInlineImage() {
            int p = pos;
            while ((p = PdfText.indexOf(b, "EI", p)) >= 0 && p < end) {
                if (p > 0 && white(b[p - 1]) && (p + 2 >= end || white(b[p + 2]))) {
                    pos = p + 2;
                    return;
                }
                p += 2;
            }
            pos = end;
        }

        /** The next value, or END. A stray closing bracket reads as an Op. */
        Object value(int depth) {
            if (depth > MAX_DEPTH)
                throw new IllegalStateException("nested too deeply");
            skipWhite();
            if (pos >= end)
                return END;
            byte c = b[pos];
            if (c == '/') {
                pos++;
                return new Name(name());
            }
            if (c == '(')
                return string();
            if (c == '<') {
                if (pos + 1 < end && b[pos + 1] == '<') {
                    pos += 2;
                    return dictionary(depth);
                }
                return hex();
            }
            if (c == '[') {
                pos++;
                List<Object> l = new ArrayList<>();
                while (true) {
                    Object o = value(depth + 1);
                    if (o == END || o instanceof Op && ((Op) o).s.equals("]"))
                        return l;
                    l.add(o);
                }
            }
            if (c == '>' && pos + 1 < end && b[pos + 1] == '>') {
                pos += 2;
                return new Op(">>");
            }
            if (c == ']' || c == '>' || c == ')' || c == '{' || c == '}') {
                pos++;
                return new Op(String.valueOf((char) c));
            }
            int s = pos;
            while (pos < end && !white(b[pos]) && !delim(b[pos]))
                pos++;
            String w = new String(b, s, pos - s, StandardCharsets.ISO_8859_1);
            Double d = number(w);
            if (d == null)
                return new Op(w);
            // "12 0 R" is a reference
            int save = pos;
            if (d >= 0 && d == Math.rint(d) && d < 1e8) {
                skipWhite();
                int g = pos;
                while (pos < end && digit(b[pos]))
                    pos++;
                if (pos > g) {
                    skipWhite();
                    if (pos < end && b[pos] == 'R' && (pos + 1 >= end || white(b[pos + 1])
                            || delim(b[pos + 1]))) {
                        pos++;
                        return new Ref(d.intValue());
                    }
                }
                pos = save;
            }
            return d;
        }

        private Map<String, Object> dictionary(int depth) {
            Map<String, Object> m = new HashMap<>();
            while (true) {
                Object k = value(depth + 1);
                if (k == END || k instanceof Op && ((Op) k).s.equals(">>"))
                    return m;
                if (!(k instanceof Name))
                    continue;
                Object v = value(depth + 1);
                if (v == END || v instanceof Op && ((Op) v).s.equals(">>"))
                    return m;
                m.put(((Name) k).s, v);
            }
        }

        private static Double number(String w) {
            if (w.isEmpty() || w.length() > 32)
                return null;
            for (int i = 0; i < w.length(); i++) {
                char c = w.charAt(i);
                if (!(c >= '0' && c <= '9' || c == '.' || (c == '-' || c == '+') && i == 0))
                    return null;
            }
            try {
                return Double.valueOf(w);
            } catch (NumberFormatException e) {
                return null;
            }
        }

        private String name() {
            StringBuilder sb = new StringBuilder();
            while (pos < end && !white(b[pos]) && !delim(b[pos])) {
                if (b[pos] == '#' && pos + 2 < end && hexv(b[pos + 1]) >= 0
                        && hexv(b[pos + 2]) >= 0) {
                    sb.append((char) (hexv(b[pos + 1]) * 16 + hexv(b[pos + 2])));
                    pos += 3;
                } else
                    sb.append((char) (b[pos++] & 255));
            }
            return sb.toString();
        }

        private static int hexv(byte c) {
            return c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10
                    : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
        }

        private byte[] hex() {
            pos++;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            int hi = -1;
            while (pos < end && b[pos] != '>') {
                int v = hexv(b[pos++]);
                if (v < 0)
                    continue;
                if (hi < 0)
                    hi = v;
                else {
                    o.write(hi * 16 + v);
                    hi = -1;
                }
            }
            if (hi >= 0)
                o.write(hi * 16);
            pos++;
            return o.toByteArray();
        }

        private byte[] string() {
            pos++;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            int open = 1;
            while (pos < end) {
                int c = b[pos++] & 255;
                if (c == '(')
                    open++;
                else if (c == ')') {
                    if (--open == 0)
                        break;
                } else if (c == '\\' && pos < end) {
                    c = b[pos++] & 255;
                    if (c >= '0' && c <= '7') {
                        int v = c - '0';
                        for (int k = 0; k < 2 && pos < end && b[pos] >= '0' && b[pos] <= '7'; k++)
                            v = v * 8 + b[pos++] - '0';
                        c = v & 255;
                    } else if (c == '\r' || c == '\n') {
                        if (c == '\r' && pos < end && b[pos] == '\n')
                            pos++;
                        continue;
                    } else
                        c = c == 'n' ? '\n' : c == 'r' ? '\r' : c == 't' ? '\t'
                                : c == 'b' ? '\b' : c == 'f' ? '\f' : c;
                }
                o.write(c);
            }
            return o.toByteArray();
        }
    }
}
