package com.atakmap.android.tfr.plugin.golden;

import static org.junit.Assert.fail;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;

/**
 * Golden-file helper (as in Blast's refactor). Files live in
 * src/test/resources/golden/. To regenerate after an intended change, run
 * the tests with {@code -Ptfrtak.golden.update=true} and review the diff
 * before committing. The folder is fixed: no path comes from outside.
 */
final class Golden {

    static final String UPDATE = "tfrtak.golden.update";

    private Golden() {
    }

    /** Fixed-precision number, no locale, no negative zero. */
    static String num(double v, int places) {
        if (Double.isNaN(v))
            return "NaN";
        if (Double.isInfinite(v))
            return v > 0 ? "Inf" : "-Inf";
        String s = new BigDecimal(v).setScale(places, RoundingMode.HALF_EVEN)
                .stripTrailingZeros().toPlainString();
        return s.equals("-0") ? "0" : s;
    }

    /** Fixed UTC time text; the bare number for an unset (0 or negative) time. */
    static String iso(long t) {
        if (t <= 0)
            return String.valueOf(t);
        if (t == Long.MAX_VALUE)
            return "forever";
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.ROOT);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(t));
    }

    /** Two runs of the same builder must give the same text. */
    static void same(String what, String expected, String actual) {
        if (expected.equals(actual))
            return;
        String[] e = expected.split("\n", -1), a = actual.split("\n", -1);
        int n = Math.min(e.length, a.length);
        for (int i = 0; i < n; i++)
            if (!e[i].equals(a[i]))
                fail(what + " differs at line " + (i + 1) + "\n  expected: " + e[i]
                        + "\n  actual:   " + a[i]);
        fail(what + " differs in length: " + e.length + " vs " + a.length + " lines");
    }

    static void check(String name, String actual) {
        if (Boolean.getBoolean(UPDATE)) {
            write(new File(goldenDir(), name), actual);
            return;
        }
        String expected = read("/golden/" + name);
        if (expected == null)
            fail("missing golden file " + name + " (run with -P" + UPDATE
                    + "=true to create it)");
        if (expected.equals(actual))
            return;
        String[] e = expected.split("\n", -1), a = actual.split("\n", -1);
        int n = Math.min(e.length, a.length);
        for (int i = 0; i < n; i++)
            if (!e[i].equals(a[i]))
                fail(name + " differs at line " + (i + 1) + "\n  expected: "
                        + e[i] + "\n  actual:   " + a[i]);
        fail(name + " differs in length: expected " + e.length
                + " lines, got " + a.length);
    }

    static String read(String resource) {
        try (InputStream in = Golden.class.getResourceAsStream(resource)) {
            if (in == null)
                return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0)
                bo.write(buf, 0, r);
            // Tolerate CRLF checkouts on Windows.
            return new String(bo.toByteArray(), StandardCharsets.UTF_8)
                    .replace("\r\n", "\n");
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    /** src/test/resources/golden, from the project or the app folder. */
    private static File goldenDir() {
        return new File(resources(), "golden");
    }

    /** src/test/resources, from the project or the app folder. */
    static File resources() {
        // "../app": the desktop harness's build (../desktop) runs these too.
        for (String base : new String[] { ".", "app", "../app" }) {
            File f = new File(base, "src/test/resources");
            if (f.isDirectory())
                return f;
        }
        throw new AssertionError("test resources folder not found");
    }

    private static void write(File f, String s) {
        f.getParentFile().mkdirs();
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }
}
