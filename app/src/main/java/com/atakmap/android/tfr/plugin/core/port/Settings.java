package com.atakmap.android.tfr.plugin.core.port;

/**
 * Small saved settings (ATAK: the shared preferences; the keys are
 * TFR-TAK 1.2's, see {@code core.app.Prefs}). Blast-TAK's shared port, plus
 * integers.
 */
public interface Settings {

    String getString(String key, String def);

    void putString(String key, String value);

    boolean getBoolean(String key, boolean def);

    void putBoolean(String key, boolean value);

    int getInt(String key, int def);

    void putInt(String key, int value);
}
