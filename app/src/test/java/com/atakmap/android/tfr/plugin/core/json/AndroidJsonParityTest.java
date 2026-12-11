package com.atakmap.android.tfr.plugin.core.json;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.golden.GoldenSnapshotTest;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * The core's JSON classes against Android's own org.json, which a device
 * gave 1.2: the same values of the same types, the same coercions, the same
 * text and the same errors, for a corpus of awkward input and for every
 * JSON fixture.
 *
 * <p>The reference is Google's JVM build of Android's org.json
 * (com.vaadin.external.google:android-json, Nov 2013). Android has changed
 * it twice since in ways that matter here, checked against the current AOSP
 * source (libcore/json): objects keep their members in insertion order
 * (LinkedHashMap, was HashMap), and a malformed unicode escape is a
 * JSONException (was an unchecked NumberFormatException). The core does what
 * Android does now, so these tests compare members without regard to order
 * and check the two changes on the core alone.
 */
public class AndroidJsonParityTest {

    /** Awkward input: lenient forms, number edge cases, errors. */
    static final String[] CORPUS = {
            // plain values
            "{}", "[]", "{\"a\":1,\"b\":[true,false,null],\"c\":{\"d\":\"e\"}}",
            "\"text\"", "'single'", "'a\"b'", "\"a'b\"", "true", "TRUE", "False",
            "nUlL", "null", "abc", "a b", "{a:1}", "{'a':'b'}",
            // numbers
            "0", "-0", "-0.0", "0.0", "1", "-1", "+1", "2147483647",
            "2147483648", "-2147483649", "9223372036854775807",
            "9223372036854775808", "-9223372036854775809", "1.0", "1.5",
            "-1.5", "1e3", "1E3", "1e-3", "1e400", "-1e400", "1.5f", "1d",
            ".5", "5.", "00", "012", "08", "0x1F", "0X1f", "0x", "0x1p3",
            "1_000", "NaN", "Infinity", "-Infinity", "[NaN]", "[Infinity]",
            "{\"a\":NaN}", "{\"a\":1e400}", "{\"a\":0x10}", "[012,0x7fffffff]",
            "[0x80000000]", "[1.25,1e20,1e-7,123456789012]",
            // strings and escapes
            "\"\\u00e9\\t\\b\\n\\r\\f\\/\\\\\\\"\\'\\q\"", "\"\\uZZZZ\"",
            "\"\\u12\"", "\"abc", "\"abc\\", "'abc", "\"\u0001raw\ttab\"",
            "\"\u2028\uD83D\uDE00\"",
            // comments and white space
            "/* c */ 1", "// c\n 1", "# c\n 1", "/* never closed", "1 /",
            "/", "[1,/*x*/2]", "[1,#x\n2]", "{\"a\"://x\n1}", "\f1", " \t\r\n1 ",
            "", "   ", "\uFEFF{\"a\":1}", "\uFEFF",
            // separators
            "{\"a\"=1}", "{\"a\"=>1}", "{\"a\":1;\"b\":2}", "[1;2]", "{\"a\" 1}",
            "{\"a\":1,}", "{,}", "{\"a\":1 \"b\":2}", "[,]", "[,1]", "[1,]",
            "[1,,2]", "[1 2]", "[", "{", "{\"a\"", "{\"a\":", "[1,", "]", "}",
            ":", ",",
            // names
            "{1:2}", "{null:1}", "{true:1}", "{{}:1}", "{\"a\":1,\"a\":2}",
            "{\"b\":1,\"a\":2,\"b\":3}", "{\"a\":null}", "{\"\":1}",
            // trailing text is ignored
            "{} junk", "[1] [2]", "1 2", "\"a\"\"b\"",
            // nesting
            "[[[[[[[[[[1]]]]]]]]]]", "{\"a\":{\"b\":{\"c\":[{\"d\":[]}]}}}",
    };

    @Test
    public void parsesLikeAndroid() {
        List<String> bad = new ArrayList<>();
        for (String s : CORPUS) {
            String want = android(s);
            if (want.equals("crash NumberFormatException") && s.contains("\\u"))
                want = "error"; // current Android: see the class comment
            String got = core(s);
            if (!want.equals(got))
                bad.add(show(s) + "\n    android " + want + "\n    core    " + got);
        }
        if (!bad.isEmpty())
            fail(bad.size() + " inputs differ:\n  " + join(bad));
    }

    @Test
    public void constructorsCheckTheTypeLikeAndroid() {
        for (String s : CORPUS) {
            if (android(s).startsWith("crash"))
                continue;
            assertEquals(show(s), androidObject(s), coreObject(s));
            assertEquals(show(s), androidArray(s), coreArray(s));
        }
    }

    /** As Android since it moved to LinkedHashMap; a repeated name keeps its first place. */
    @Test
    public void membersKeepTheirOrder() throws Exception {
        JSONObject o = new JSONObject("{\"b\":1,\"a\":2,\"b\":3,\"c\":4}");
        assertEquals("{\"b\":3,\"a\":2,\"c\":4}", o.toString());
        o.put("a", (Object) null).put("a", 5).put("d", JSONObject.NULL);
        assertEquals("{\"b\":3,\"c\":4,\"a\":5,\"d\":null}", o.toString());
        assertEquals("b", o.keys().next());
    }

    @Test
    public void fixturesParseLikeAndroid() throws Exception {
        List<String> texts = new ArrayList<>();
        for (String p : new String[] { "/fixtures/2026-11-02/list.json",
                "/fixtures/2026-11-03/list.json",
                "/fixtures/nas/2026-11-13/airport-events.json",
                "/fixtures/nas/2026-11-13/airport-events_2249Z.json",
                "/fixtures/nas/2026-11-13/enroute-events.json",
                "/fixtures/nas/2026-11-13/miscellaneous-info.json",
                "/fixtures/nas/2026-11-13/operations-plan.json" })
            texts.add(new String(Fixtures.read(p), StandardCharsets.UTF_8));
        texts.add(new String(gunzip(Fixtures.read("/fixtures/gps/2026-11-12.json.gz")),
                StandardCharsets.UTF_8));
        for (byte[] page : GoldenSnapshotTest.airPages().values())
            texts.add(new String(page, StandardCharsets.UTF_8));
        assertTrue(texts.size() > 10);
        for (String s : texts) {
            String want = android(s);
            assertTrue(want, !want.startsWith("error"));
            assertEquals(want, core(s));
            // ... and writes them back out the same.
            String a = parseAndroid(s).toString();
            String c = parseCore(s).toString();
            assertEquals(android(a), android(c));
            assertEquals(a.length(), c.length());
        }
    }

    /** Values of every kind read through each opt method, with and without a fallback. */
    static final String MEMBERS = "{\"s\":\"abc\",\"n\":\"12.7\",\"neg\":\"-12.7\","
            + "\"big\":\"1e20\",\"huge\":1e20,\"i\":5,\"l\":5000000000,\"d\":2.9,"
            + "\"dneg\":-2.9,\"t\":true,\"ts\":\"TRUE\",\"fs\":\"false\","
            + "\"x\":\"yes\",\"nul\":null,\"o\":{\"k\":1},\"a\":[1],"
            + "\"hex\":\"0x10\",\"sp\":\" 5 \",\"e\":\"\",\"inf\":\"Infinity\","
            + "\"nan\":\"NaN\",\"one\":1,\"zero\":0,\"lmax\":9223372036854775807}";

    @Test
    public void objectsCoerceLikeAndroid() throws Exception {
        org.json.JSONObject a = new org.json.JSONObject(MEMBERS);
        JSONObject c = new JSONObject(MEMBERS);
        assertEquals(a.length(), c.length());
        List<String> names = new ArrayList<>();
        for (Iterator<String> it = c.keys(); it.hasNext();)
            names.add(it.next());
        List<String> androidNames = new ArrayList<>();
        for (Iterator<?> it = a.keys(); it.hasNext();)
            androidNames.add((String) it.next());
        assertEquals("s", names.get(0));
        assertEquals("lmax", names.get(names.size() - 1));
        Collections.sort(names);
        Collections.sort(androidNames);
        assertEquals(androidNames, names);
        names.add("missing");
        names.add(null);
        for (String k : names) {
            String w = "name " + k;
            assertEquals(w, a.optString(k), c.optString(k));
            assertEquals(w, a.optString(k, "fb"), c.optString(k, "fb"));
            assertEquals(w, a.optInt(k), c.optInt(k));
            assertEquals(w, a.optInt(k, -7), c.optInt(k, -7));
            assertEquals(w, a.optLong(k), c.optLong(k));
            assertEquals(w, a.optLong(k, -7), c.optLong(k, -7));
            assertEquals(w, (Object) a.optDouble(k), (Object) c.optDouble(k));
            assertEquals(w, (Object) a.optDouble(k, -7.5), (Object) c.optDouble(k, -7.5));
            assertEquals(w, a.optBoolean(k), c.optBoolean(k));
            assertEquals(w, a.optBoolean(k, true), c.optBoolean(k, true));
            assertEquals(w, describe(a.opt(k)), describe(c.opt(k)));
            assertEquals(w, a.optJSONObject(k) != null, c.optJSONObject(k) != null);
            assertEquals(w, a.optJSONArray(k) != null, c.optJSONArray(k) != null);
            if (k != null) {
                assertEquals(w, a.has(k), c.has(k));
                assertEquals(w, a.isNull(k), c.isNull(k));
            }
        }
    }

    static final String ITEMS = "[\"abc\",\"12.7\",\"-12.7\",5,5000000000,2.9,true,"
            + "\"TRUE\",\"x\",null,{\"k\":1},[1],\" 5 \",\"\",1e20,,]";

    @Test
    public void arraysCoerceLikeAndroid() throws Exception {
        org.json.JSONArray a = new org.json.JSONArray(ITEMS);
        JSONArray c = new JSONArray(ITEMS);
        assertEquals(a.length(), c.length());
        for (int i = -1; i <= c.length() + 1; i++) {
            String w = "index " + i;
            assertEquals(w, describe(a.opt(i)), describe(c.opt(i)));
            assertEquals(w, a.optString(i), c.optString(i));
            assertEquals(w, a.optString(i, "fb"), c.optString(i, "fb"));
            assertEquals(w, a.optInt(i), c.optInt(i));
            assertEquals(w, a.optInt(i, -7), c.optInt(i, -7));
            assertEquals(w, a.optLong(i), c.optLong(i));
            assertEquals(w, a.optLong(i, -7), c.optLong(i, -7));
            assertEquals(w, (Object) a.optDouble(i), (Object) c.optDouble(i));
            assertEquals(w, (Object) a.optDouble(i, -7.5), (Object) c.optDouble(i, -7.5));
            assertEquals(w, a.optBoolean(i, true), c.optBoolean(i, true));
            assertEquals(w, a.isNull(i), c.isNull(i));
            assertEquals(w, a.optJSONObject(i) != null, c.optJSONObject(i) != null);
            assertEquals(w, a.optJSONArray(i) != null, c.optJSONArray(i) != null);
        }
    }

    @Test
    public void writesLikeAndroid() throws Exception {
        StringBuilder all = new StringBuilder();
        for (char ch = 0; ch < 0x30; ch++)
            all.append(ch);
        String[] strings = { all.toString(), "\\ \" / </script>", "\u2028\u2029",
                "\uD83D\uDE00 \u00e9", "" };
        Object[] numbers = { 0, -1, Integer.MAX_VALUE, Long.MAX_VALUE, Long.MIN_VALUE,
                1.0, 1.5, -0.0, 0.0, 1e20, 1e-5, 123456789.25, 1.5f, 3f,
                (short) 2, (byte) -3, Double.MAX_VALUE, Double.MIN_VALUE };

        org.json.JSONObject ao = new org.json.JSONObject();
        JSONObject co = new JSONObject();
        org.json.JSONArray aa = new org.json.JSONArray();
        JSONArray ca = new JSONArray();
        for (int i = 0; i < strings.length; i++) {
            ao.put(strings[i], strings[i]);
            co.put(strings[i], strings[i]);
            aa.put(strings[i]);
            ca.put(strings[i]);
        }
        for (int i = 0; i < numbers.length; i++) {
            ao.put("n" + i, numbers[i]);
            co.put("n" + i, numbers[i]);
            aa.put(numbers[i]);
            ca.put(numbers[i]);
        }
        ao.put("int", 7).put("long", 7L).put("double", 7.0).put("bool", true)
                .put("negzero", -0.0).put("null", org.json.JSONObject.NULL)
                .put("sb", new StringBuilder("built"));
        co.put("int", 7).put("long", 7L).put("double", 7.0).put("bool", true)
                .put("negzero", -0.0).put("null", JSONObject.NULL)
                .put("sb", new StringBuilder("built"));
        aa.put(7).put(7L).put(7.0).put(false).put(org.json.JSONObject.NULL)
                .put((Object) null).put(new org.json.JSONObject())
                .put(new org.json.JSONArray());
        ca.put(7).put(7L).put(7.0).put(false).put(JSONObject.NULL)
                .put((Object) null).put(new JSONObject()).put(new JSONArray());
        ao.put("array", aa);
        co.put("array", ca);
        // Every string and number, in order: exactly the same text.
        assertEquals(aa.toString(), ca.toString());
        // Names are written as strings are.
        org.json.JSONArray an = new org.json.JSONArray();
        JSONArray cn = new JSONArray();
        for (String k : strings) {
            an.put(new org.json.JSONObject().put(k, 1));
            cn.put(new JSONObject().put(k, 1));
        }
        assertEquals(an.toString(), cn.toString());
        // The whole object: the same members.
        assertEquals(android(ao.toString()), android(co.toString()));
        assertEquals(ao.toString().length(), co.toString().length());

        // Removing and replacing.
        ao.put("int", 8).put("bool", (Object) null).remove("long");
        co.put("int", 8).put("bool", (Object) null).remove("long");
        ao.put(null, null);
        co.put(null, null);
        assertEquals(android(ao.toString()), android(co.toString()));
        assertEquals(ao.length(), co.length());
    }

    @Test
    public void refusesWhatAndroidRefuses() throws Exception {
        // Numbers that cannot be written.
        for (Object bad : new Object[] { Double.NaN, Double.POSITIVE_INFINITY,
                Float.NaN, Float.NEGATIVE_INFINITY }) {
            assertEquals(androidPutThrows(bad), corePutThrows(bad));
            assertTrue(corePutThrows(bad));
        }
        assertTrue(threw(() -> new JSONObject().put("a", Double.NaN)));
        assertTrue(threw(() -> new JSONObject().put(null, 1)));
        assertTrue(threw(() -> new JSONObject().put(null, "a")));
        assertTrue(threw(() -> new JSONArray().put(Double.NaN)));
        // put(Object) does not check, so the array cannot be written: null.
        org.json.JSONArray aa = new org.json.JSONArray().put((Object) Double.NaN);
        JSONArray ca = new JSONArray().put((Object) Double.NaN);
        assertNull(aa.toString());
        assertNull(ca.toString());
        org.json.JSONObject ao = new org.json.JSONObject().put("a", aa);
        JSONObject co = new JSONObject().put("a", ca);
        assertNull(ao.toString());
        assertNull(co.toString());
    }

    @Test
    public void nestingIsLimited() {
        StringBuilder ok = new StringBuilder();
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < Reader.MAX_DEPTH; i++)
            ok.append('[');
        for (int i = 0; i < Reader.MAX_DEPTH; i++)
            ok.append(']');
        for (int i = 0; i < 100_000; i++)
            deep.append("{\"a\":[");
        assertTrue(core(ok.toString()).startsWith("["));
        assertTrue(core(deep.toString()), core(deep.toString()).startsWith("error"));
        assertTrue(threw(() -> new JSONObject((String) null)));
    }

    // ---- helpers ----

    interface Step {
        void run() throws Exception;
    }

    static boolean threw(Step s) {
        try {
            s.run();
            return false;
        } catch (JSONException e) {
            return true;
        } catch (Exception e) {
            throw new AssertionError("unexpected " + e, e);
        }
    }

    static boolean androidPutThrows(Object v) {
        try {
            new org.json.JSONObject().put("a", v);
            return false;
        } catch (org.json.JSONException e) {
            return true;
        }
    }

    static boolean corePutThrows(Object v) {
        return threw(() -> new JSONObject().put("a", v));
    }

    static Object parseAndroid(String s) throws org.json.JSONException {
        return new org.json.JSONTokener(s).nextValue();
    }

    static Object parseCore(String s) throws JSONException {
        return new Reader(s).value();
    }

    static String android(String s) {
        try {
            return describe(parseAndroid(s));
        } catch (org.json.JSONException e) {
            return "error";
        } catch (RuntimeException e) {
            return "crash " + e.getClass().getSimpleName();
        }
    }

    static String core(String s) {
        try {
            return describe(parseCore(s));
        } catch (JSONException e) {
            return "error";
        } catch (RuntimeException e) {
            return "crash " + e.getClass().getSimpleName();
        }
    }

    static String androidObject(String s) {
        try {
            return describe(new org.json.JSONObject(s));
        } catch (org.json.JSONException e) {
            return "error";
        }
    }

    static String coreObject(String s) {
        try {
            return describe(new JSONObject(s));
        } catch (JSONException e) {
            return "error";
        }
    }

    static String androidArray(String s) {
        try {
            return describe(new org.json.JSONArray(s));
        } catch (org.json.JSONException e) {
            return "error";
        }
    }

    static String coreArray(String s) {
        try {
            return describe(new JSONArray(s));
        } catch (JSONException e) {
            return "error";
        }
    }

    /** The value tree with each leaf's Java type, for either library; members by name. */
    static String describe(Object v) {
        StringBuilder b = new StringBuilder();
        describe(b, v);
        return b.toString();
    }

    private static void describe(StringBuilder b, Object v) {
        if (v == null) {
            b.append("<none>");
        } else if (v == JSONObject.NULL || v == org.json.JSONObject.NULL) {
            b.append("NULL");
        } else if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            List<String> keys = new ArrayList<>();
            for (Iterator<String> it = o.keys(); it.hasNext();)
                keys.add(it.next());
            Collections.sort(keys);
            b.append('{');
            for (String k : keys) {
                b.append(show(k)).append('=');
                describe(b, o.opt(k));
                b.append(',');
            }
            b.append('}');
        } else if (v instanceof org.json.JSONObject) {
            org.json.JSONObject o = (org.json.JSONObject) v;
            List<String> keys = new ArrayList<>();
            for (Iterator<?> it = o.keys(); it.hasNext();)
                keys.add((String) it.next());
            Collections.sort(keys);
            b.append('{');
            for (String k : keys) {
                b.append(show(k)).append('=');
                describe(b, o.opt(k));
                b.append(',');
            }
            b.append('}');
        } else if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            b.append('[');
            for (int i = 0; i < a.length(); i++) {
                b.append(i == 0 ? "" : ",");
                describe(b, a.opt(i));
            }
            b.append(']');
        } else if (v instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) v;
            b.append('[');
            for (int i = 0; i < a.length(); i++) {
                b.append(i == 0 ? "" : ",");
                describe(b, a.opt(i));
            }
            b.append(']');
        } else {
            b.append(v.getClass().getSimpleName()).append(':').append(show(v.toString()));
        }
    }

    /** Printable form of text that may hold control characters. */
    static String show(String s) {
        if (s == null)
            return "<null>";
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 || c > 0x7e)
                b.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
            else
                b.append(c);
        }
        return b.append('"').toString();
    }

    static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l)
            b.append(b.length() == 0 ? "" : "\n  ").append(s);
        return b.toString();
    }

    static byte[] gunzip(byte[] gz) throws IOException {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0)
                out.write(buf, 0, n);
            return out.toByteArray();
        }
    }
}
