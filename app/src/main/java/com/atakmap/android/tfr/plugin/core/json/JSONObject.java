package com.atakmap.android.tfr.plugin.core.json;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A JSON object with the API and behaviour of Android's org.json.JSONObject,
 * for the parts the core uses, so the core needs no Android class and reads
 * the same everywhere. Members keep their insertion order.
 *
 * <p>As on Android: {@code put(name, null)} removes the name, a number put
 * must be finite, optString of a JSON null is "null", strings are coerced
 * to numbers and booleans by the opt methods, and toString() writes compact
 * JSON with '/' escaped (null if a value cannot be written).
 */
public class JSONObject {

    /** JSON null. Equal to itself and to Java null, as on Android. */
    public static final Object NULL = new Object() {
        @Override
        public boolean equals(Object o) {
            return o == this || o == null;
        }

        @Override
        public int hashCode() {
            return 0;
        }

        @Override
        public String toString() {
            return "null";
        }
    };

    final Map<String, Object> values = new LinkedHashMap<>();

    public JSONObject() {
    }

    /** Parses {@code json}, which must hold an object. */
    public JSONObject(String json) throws JSONException {
        Object v = new Reader(json).value();
        if (!(v instanceof JSONObject))
            throw Values.mismatch(v, "JSONObject");
        values.putAll(((JSONObject) v).values);
    }

    public int length() {
        return values.size();
    }

    public boolean has(String name) {
        return values.containsKey(name);
    }

    /** True if the name is missing or holds JSON null. */
    public boolean isNull(String name) {
        Object v = values.get(name);
        return v == null || v == NULL;
    }

    public Iterator<String> keys() {
        return values.keySet().iterator();
    }

    public Object opt(String name) {
        return name == null ? null : values.get(name);
    }

    public Object remove(String name) {
        return values.remove(name);
    }

    /**
     * Sets {@code name}; a null value removes it. Numbers must be finite.
     * Values should be JSONObject, JSONArray, String, Boolean, a Number or
     * {@link #NULL}.
     */
    public JSONObject put(String name, Object value) throws JSONException {
        if (value == null) {
            values.remove(name);
            return this;
        }
        if (value instanceof Number)
            Values.checkDouble(((Number) value).doubleValue());
        values.put(checkName(name), value);
        return this;
    }

    public JSONObject put(String name, boolean value) throws JSONException {
        values.put(checkName(name), value);
        return this;
    }

    public JSONObject put(String name, double value) throws JSONException {
        values.put(checkName(name), Values.checkDouble(value));
        return this;
    }

    public JSONObject put(String name, int value) throws JSONException {
        values.put(checkName(name), value);
        return this;
    }

    public JSONObject put(String name, long value) throws JSONException {
        values.put(checkName(name), value);
        return this;
    }

    private static String checkName(String name) throws JSONException {
        if (name == null)
            throw new JSONException("Names must be non-null");
        return name;
    }

    public boolean optBoolean(String name) {
        return optBoolean(name, false);
    }

    public boolean optBoolean(String name, boolean fallback) {
        Boolean b = Values.toBoolean(opt(name));
        return b != null ? b : fallback;
    }

    public double optDouble(String name) {
        return optDouble(name, Double.NaN);
    }

    public double optDouble(String name, double fallback) {
        Double d = Values.toDouble(opt(name));
        return d != null ? d : fallback;
    }

    public int optInt(String name) {
        return optInt(name, 0);
    }

    public int optInt(String name, int fallback) {
        Integer i = Values.toInteger(opt(name));
        return i != null ? i : fallback;
    }

    public long optLong(String name) {
        return optLong(name, 0L);
    }

    public long optLong(String name, long fallback) {
        Long l = Values.toLong(opt(name));
        return l != null ? l : fallback;
    }

    public String optString(String name) {
        return optString(name, "");
    }

    public String optString(String name, String fallback) {
        String s = Values.toString(opt(name));
        return s != null ? s : fallback;
    }

    public JSONObject optJSONObject(String name) {
        Object v = opt(name);
        return v instanceof JSONObject ? (JSONObject) v : null;
    }

    public JSONArray optJSONArray(String name) {
        Object v = opt(name);
        return v instanceof JSONArray ? (JSONArray) v : null;
    }

    /** Compact JSON, or null if a value cannot be written. */
    @Override
    public String toString() {
        StringBuilder b = new StringBuilder();
        try {
            Values.write(b, this);
        } catch (JSONException e) {
            return null;
        }
        return b.toString();
    }
}
