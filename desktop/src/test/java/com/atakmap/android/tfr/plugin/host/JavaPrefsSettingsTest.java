package com.atakmap.android.tfr.plugin.host;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.app.Prefs;
import com.atakmap.android.tfr.plugin.core.watch.Zones;

import java.util.prefs.Preferences;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The core's settings in Java's preferences, under the plugin's own keys. */
public class JavaPrefsSettingsTest {

    private Preferences node;

    @Before
    public void node() {
        node = Preferences.userRoot().node("tfr-tak-test-" + System.nanoTime());
    }

    @After
    public void remove() throws Exception {
        node.removeNode();
    }

    @Test
    public void keepsWhatItIsGiven() {
        JavaPrefsSettings s = new JavaPrefsSettings(node);
        assertTrue(s.getBoolean(Prefs.LABELS_VISIBLE, true));
        s.putBoolean(Prefs.LABELS_VISIBLE, false);
        assertFalse(s.getBoolean(Prefs.LABELS_VISIBLE, true));
        assertEquals(Zones.DEFAULT_NM, s.getInt(Prefs.ALERT_NM, Zones.DEFAULT_NM));
        s.putInt(Prefs.ALERT_NM, 25);
        assertEquals(25, s.getInt(Prefs.ALERT_NM, Zones.DEFAULT_NM));
        s.putString(Prefs.COLLAPSED + "x", "1");
        assertEquals("1", new JavaPrefsSettings(node).getString(Prefs.COLLAPSED + "x", null));
        s.putString(Prefs.COLLAPSED + "x", null);
        assertNull(s.getString(Prefs.COLLAPSED + "x", null));
    }
}
