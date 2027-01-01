package com.atakmap.android.tfr.plugin.host;

import com.atakmap.android.tfr.plugin.core.port.Settings;

import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/**
 * The core's settings in Java's own preferences store (the registry on
 * Windows, a file in the home folder elsewhere), under the same keys the
 * ATAK plugin keeps in ATAK's shared preferences ({@code core/app/Prefs}).
 */
public final class JavaPrefsSettings implements Settings {

    private final Preferences node;

    public JavaPrefsSettings(Preferences node) {
        this.node = node;
    }

    /** The user's own TFR-TAK node (one per host, such as "desktop" or "takx"). */
    public static JavaPrefsSettings forUser(String host) {
        return new JavaPrefsSettings(Preferences.userRoot().node("tfr-tak").node(host));
    }

    @Override
    public String getString(String key, String def) {
        return node.get(key, def);
    }

    @Override
    public void putString(String key, String value) {
        if (value == null)
            node.remove(key);
        else
            node.put(key, value);
        flush();
    }

    @Override
    public boolean getBoolean(String key, boolean def) {
        return node.getBoolean(key, def);
    }

    @Override
    public void putBoolean(String key, boolean value) {
        node.putBoolean(key, value);
        flush();
    }

    @Override
    public int getInt(String key, int def) {
        return node.getInt(key, def);
    }

    @Override
    public void putInt(String key, int value) {
        node.putInt(key, value);
        flush();
    }

    /** The store, for a host's own keys (window size, own position). */
    public Preferences node() {
        return node;
    }

    private void flush() {
        try {
            node.flush();
        } catch (BackingStoreException e) {
            // kept in memory; Java writes it out later or at exit
        }
    }
}
