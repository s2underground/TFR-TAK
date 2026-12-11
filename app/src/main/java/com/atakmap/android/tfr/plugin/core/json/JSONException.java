package com.atakmap.android.tfr.plugin.core.json;

/** Thrown for malformed JSON or a value of the wrong type (as org.json). */
public class JSONException extends Exception {

    public JSONException(String message) {
        super(message);
    }
}
