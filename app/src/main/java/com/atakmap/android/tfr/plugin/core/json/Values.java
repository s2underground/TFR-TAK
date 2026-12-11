package com.atakmap.android.tfr.plugin.core.json;

import java.util.Locale;
import java.util.Map;

/** Coercion and writing rules shared by JSONObject and JSONArray (Android's). */
final class Values {

    private static final Double NEGATIVE_ZERO = -0d;

    private Values() {
    }

    static double checkDouble(double d) throws JSONException {
        if (Double.isInfinite(d) || Double.isNaN(d))
            throw new JSONException("Forbidden numeric value: " + d);
        return d;
    }

    static JSONException mismatch(Object v, String want) {
        return new JSONException(v == null ? "Value is null"
                : "Value of type " + v.getClass().getSimpleName()
                        + " cannot be converted to " + want);
    }

    static Boolean toBoolean(Object v) {
        if (v instanceof Boolean)
            return (Boolean) v;
        if (v instanceof String) {
            String s = (String) v;
            if ("true".equalsIgnoreCase(s))
                return Boolean.TRUE;
            if ("false".equalsIgnoreCase(s))
                return Boolean.FALSE;
        }
        return null;
    }

    static Double toDouble(Object v) {
        if (v instanceof Double)
            return (Double) v;
        if (v instanceof Number)
            return ((Number) v).doubleValue();
        if (v instanceof String) {
            try {
                return Double.valueOf((String) v);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    static Integer toInteger(Object v) {
        if (v instanceof Integer)
            return (Integer) v;
        if (v instanceof Number)
            return ((Number) v).intValue();
        if (v instanceof String) {
            try {
                return (int) Double.parseDouble((String) v);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    static Long toLong(Object v) {
        if (v instanceof Long)
            return (Long) v;
        if (v instanceof Number)
            return ((Number) v).longValue();
        if (v instanceof String) {
            try {
                return (long) Double.parseDouble((String) v);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /** As String.valueOf, so JSON null reads "null"; Java null stays null. */
    static String toString(Object v) {
        if (v instanceof String)
            return (String) v;
        return v == null ? null : String.valueOf(v);
    }

    /** Whole numbers without ".0", negative zero as "-0". */
    static String number(Number n) throws JSONException {
        double d = checkDouble(n.doubleValue());
        if (n.equals(NEGATIVE_ZERO))
            return "-0";
        long l = n.longValue();
        if (d == (double) l)
            return Long.toString(l);
        return n.toString();
    }

    static void write(StringBuilder b, Object v) throws JSONException {
        if (v instanceof JSONObject) {
            b.append('{');
            boolean first = true;
            for (Map.Entry<String, Object> e : ((JSONObject) v).values.entrySet()) {
                if (!first)
                    b.append(',');
                first = false;
                string(b, e.getKey());
                b.append(':');
                write(b, e.getValue());
            }
            b.append('}');
        } else if (v instanceof JSONArray) {
            b.append('[');
            boolean first = true;
            for (Object o : ((JSONArray) v).values) {
                if (!first)
                    b.append(',');
                first = false;
                write(b, o);
            }
            b.append(']');
        } else if (v == null || v == JSONObject.NULL || v instanceof Boolean) {
            b.append(v);
        } else if (v instanceof Number) {
            b.append(number((Number) v));
        } else {
            string(b, v.toString());
        }
    }

    static void string(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                case '\\':
                case '/':
                    b.append('\\').append(c);
                    break;
                case '\t':
                    b.append("\\t");
                    break;
                case '\b':
                    b.append("\\b");
                    break;
                case '\n':
                    b.append("\\n");
                    break;
                case '\r':
                    b.append("\\r");
                    break;
                case '\f':
                    b.append("\\f");
                    break;
                default:
                    if (c <= 0x1F)
                        b.append(String.format(Locale.US, "\\u%04x", (int) c));
                    else
                        b.append(c);
                    break;
            }
        }
        b.append('"');
    }
}
