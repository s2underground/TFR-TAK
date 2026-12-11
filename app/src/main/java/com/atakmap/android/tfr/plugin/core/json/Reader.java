package com.atakmap.android.tfr.plugin.core.json;

/**
 * Reads JSON text by the rules of Android's org.json tokener, so the core
 * parses the same on a device, on a desktop and in tests: comments
 * (slash-star, slash-slash, #) are skipped, strings may use single quotes,
 * '=' or "=>" may separate a name from its value, ';' may separate
 * members, and a missing array value is null. Numbers without '.', 'e' or
 * 'E' become Integer or Long (a leading "0x" is hex, a leading 0 octal),
 * others Double; any other bare word is a string. Text after the first
 * value is ignored.
 *
 * <p>Two additions: nesting deeper than {@link #MAX_DEPTH} is an error, where
 * Android would run out of stack, and null input is a JSONException, where
 * Android throws NullPointerException.
 */
final class Reader {

    static final int MAX_DEPTH = 512;

    private final String in;
    private int pos;
    private int depth;

    Reader(String in) throws JSONException {
        if (in == null)
            throw new JSONException("no input");
        // A byte order mark is not part of the value.
        this.in = !in.isEmpty() && in.charAt(0) == '\ufeff' ? in.substring(1) : in;
    }

    private JSONException error(String m) {
        // The position only: the input can be large and may not be ours.
        return new JSONException(m + " at character " + pos);
    }

    Object value() throws JSONException {
        int c = nextClean();
        switch (c) {
            case -1:
                throw error("End of input");
            case '{':
                return object();
            case '[':
                return array();
            case '"':
            case '\'':
                return string((char) c);
            default:
                pos--;
                return literal();
        }
    }

    /** Next character that is not white space or inside a comment; -1 at the end. */
    private int nextClean() throws JSONException {
        while (pos < in.length()) {
            char c = in.charAt(pos++);
            switch (c) {
                case '\t':
                case '\n':
                case '\r':
                case ' ':
                    continue;
                case '#':
                    skipLine();
                    continue;
                case '/':
                    if (pos == in.length())
                        return c;
                    char next = in.charAt(pos);
                    if (next == '*') {
                        int end = in.indexOf("*/", pos + 1);
                        if (end == -1)
                            throw error("Unterminated comment");
                        pos = end + 2;
                        continue;
                    }
                    if (next == '/') {
                        pos++;
                        skipLine();
                        continue;
                    }
                    return c;
                default:
                    return c;
            }
        }
        return -1;
    }

    private void skipLine() {
        while (pos < in.length()) {
            char c = in.charAt(pos++);
            if (c == '\r' || c == '\n')
                return;
        }
    }

    private String string(char quote) throws JSONException {
        StringBuilder b = null;
        int start = pos;
        while (pos < in.length()) {
            char c = in.charAt(pos++);
            if (c == quote) {
                if (b == null)
                    return in.substring(start, pos - 1);
                b.append(in, start, pos - 1);
                return b.toString();
            }
            if (c == '\\') {
                if (pos == in.length())
                    throw error("Unterminated escape sequence");
                if (b == null)
                    b = new StringBuilder();
                b.append(in, start, pos - 1);
                b.append(escape());
                start = pos;
            }
        }
        throw error("Unterminated string");
    }

    private char escape() throws JSONException {
        char e = in.charAt(pos++);
        switch (e) {
            case 'u':
                if (pos + 4 > in.length())
                    throw error("Unterminated escape sequence");
                String hex = in.substring(pos, pos + 4);
                pos += 4;
                try {
                    return (char) Integer.parseInt(hex, 16);
                } catch (NumberFormatException ex) {
                    throw error("Invalid escape sequence");
                }
            case 't':
                return '\t';
            case 'b':
                return '\b';
            case 'n':
                return '\n';
            case 'r':
                return '\r';
            case 'f':
                return '\f';
            default:
                // \' \" \\ \/ and any other character stand for themselves.
                return e;
        }
    }

    private Object literal() throws JSONException {
        String s = until("{}[]/\\:,=;# \t\f");
        if (s.isEmpty())
            throw error("Expected literal value");
        if ("null".equalsIgnoreCase(s))
            return JSONObject.NULL;
        if ("true".equalsIgnoreCase(s))
            return Boolean.TRUE;
        if ("false".equalsIgnoreCase(s))
            return Boolean.FALSE;
        if (s.indexOf('.') == -1) {
            int base = 10;
            String digits = s;
            if (digits.startsWith("0x") || digits.startsWith("0X")) {
                digits = digits.substring(2);
                base = 16;
            } else if (digits.startsWith("0") && digits.length() > 1) {
                digits = digits.substring(1);
                base = 8;
            }
            try {
                long v = Long.parseLong(digits, base);
                if (v <= Integer.MAX_VALUE && v >= Integer.MIN_VALUE)
                    return (int) v;
                return v;
            } catch (NumberFormatException e) {
                // Too large for a long, an exponent, or a bare word.
            }
        }
        try {
            return Double.valueOf(s);
        } catch (NumberFormatException e) {
            return s; // a bare word
        }
    }

    /** Text up to (not including) one of the stop characters or a line end. */
    private String until(String stops) {
        int start = pos;
        for (; pos < in.length(); pos++) {
            char c = in.charAt(pos);
            if (c == '\r' || c == '\n' || stops.indexOf(c) != -1)
                return in.substring(start, pos);
        }
        return in.substring(start);
    }

    private JSONObject object() throws JSONException {
        enter();
        JSONObject o = new JSONObject();
        int first = nextClean();
        if (first == '}') {
            depth--;
            return o;
        }
        if (first != -1)
            pos--;
        while (true) {
            Object name = value();
            if (!(name instanceof String)) {
                throw error(name == JSONObject.NULL ? "Names cannot be null"
                        : "Names must be strings");
            }
            int sep = nextClean();
            if (sep != ':' && sep != '=')
                throw error("Expected ':' after a name");
            if (pos < in.length() && in.charAt(pos) == '>')
                pos++;
            o.put((String) name, value());
            switch (nextClean()) {
                case '}':
                    depth--;
                    return o;
                case ',':
                case ';':
                    continue;
                default:
                    throw error("Unterminated object");
            }
        }
    }

    private JSONArray array() throws JSONException {
        enter();
        JSONArray a = new JSONArray();
        boolean afterSeparator = false;
        while (true) {
            switch (nextClean()) {
                case -1:
                    throw error("Unterminated array");
                case ']':
                    if (afterSeparator)
                        a.put((Object) null);
                    depth--;
                    return a;
                case ',':
                case ';':
                    // A separator with no value before it stands for null.
                    a.put((Object) null);
                    afterSeparator = true;
                    continue;
                default:
                    pos--;
            }
            a.put(value());
            switch (nextClean()) {
                case ']':
                    depth--;
                    return a;
                case ',':
                case ';':
                    afterSeparator = true;
                    continue;
                default:
                    throw error("Unterminated array");
            }
        }
    }

    private void enter() throws JSONException {
        if (++depth > MAX_DEPTH)
            throw error("Too deeply nested");
    }
}
