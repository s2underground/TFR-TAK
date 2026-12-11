package com.atakmap.android.tfr.plugin.core.json;

import java.util.ArrayList;
import java.util.List;

/**
 * A JSON array with the API and behaviour of Android's org.json.JSONArray,
 * for the parts the core uses (see {@link JSONObject}). An index out of
 * range reads as missing.
 */
public class JSONArray {

    final List<Object> values = new ArrayList<>();

    public JSONArray() {
    }

    /** Parses {@code json}, which must hold an array. */
    public JSONArray(String json) throws JSONException {
        Object v = new Reader(json).value();
        if (!(v instanceof JSONArray))
            throw Values.mismatch(v, "JSONArray");
        values.addAll(((JSONArray) v).values);
    }

    public int length() {
        return values.size();
    }

    /** Appends a value as it is, unchecked, as Android does. */
    public JSONArray put(Object value) {
        values.add(value);
        return this;
    }

    public JSONArray put(boolean value) {
        values.add(value);
        return this;
    }

    public JSONArray put(double value) throws JSONException {
        values.add(Values.checkDouble(value));
        return this;
    }

    public JSONArray put(int value) {
        values.add(value);
        return this;
    }

    public JSONArray put(long value) {
        values.add(value);
        return this;
    }

    public Object opt(int index) {
        return index < 0 || index >= values.size() ? null : values.get(index);
    }

    /** True if the index is out of range or holds null. */
    public boolean isNull(int index) {
        Object v = opt(index);
        return v == null || v == JSONObject.NULL;
    }

    public boolean optBoolean(int index, boolean fallback) {
        Boolean b = Values.toBoolean(opt(index));
        return b != null ? b : fallback;
    }

    public double optDouble(int index) {
        return optDouble(index, Double.NaN);
    }

    public double optDouble(int index, double fallback) {
        Double d = Values.toDouble(opt(index));
        return d != null ? d : fallback;
    }

    public int optInt(int index) {
        return optInt(index, 0);
    }

    public int optInt(int index, int fallback) {
        Integer i = Values.toInteger(opt(index));
        return i != null ? i : fallback;
    }

    public long optLong(int index) {
        return optLong(index, 0L);
    }

    public long optLong(int index, long fallback) {
        Long l = Values.toLong(opt(index));
        return l != null ? l : fallback;
    }

    public String optString(int index) {
        return optString(index, "");
    }

    public String optString(int index, String fallback) {
        String s = Values.toString(opt(index));
        return s != null ? s : fallback;
    }

    public JSONObject optJSONObject(int index) {
        Object v = opt(index);
        return v instanceof JSONObject ? (JSONObject) v : null;
    }

    public JSONArray optJSONArray(int index) {
        Object v = opt(index);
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
