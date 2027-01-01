package com.atakmap.android.tfr.plugin.atak;

import android.content.SharedPreferences;

import com.atakmap.android.tfr.plugin.core.port.Settings;

/** Settings in ATAK's shared preferences (the keys are 1.2's). */
public final class AtakSettings implements Settings {

    private final SharedPreferences prefs;

    public AtakSettings(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    @Override
    public String getString(String key, String def) {
        return prefs.getString(key, def);
    }

    @Override
    public void putString(String key, String value) {
        prefs.edit().putString(key, value).apply();
    }

    @Override
    public boolean getBoolean(String key, boolean def) {
        return prefs.getBoolean(key, def);
    }

    @Override
    public void putBoolean(String key, boolean value) {
        prefs.edit().putBoolean(key, value).apply();
    }

    @Override
    public int getInt(String key, int def) {
        return prefs.getInt(key, def);
    }

    @Override
    public void putInt(String key, int value) {
        prefs.edit().putInt(key, value).apply();
    }
}
