package com.atakmap.android.tfr.plugin.atak;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Refactor step 3: the ATAK map layers (atak/) render only the overlay model
 * (core/overlay), so every drawing rule lives in the core where the goldens
 * and other hosts see it. They may use the model and core.LatLon, nothing
 * else of the plugin's. Since step 5 atak/ also holds the ATAK side of the
 * core's ports (core/port), so it may name those interfaces too.
 */
public class AtakLayerBoundaryTest {

    static final String PLUGIN = "com.atakmap.android.tfr.plugin.";
    static final Pattern REF = Pattern.compile(
            "(?<![\\w.])com\\.atakmap\\.android\\.tfr\\.plugin\\.((?:\\w+\\.)*\\w+)");

    static File atakDir() {
        String rel = "src/main/java/" + (PLUGIN + "atak").replace('.', '/');
        for (String base : new String[] { ".", "app" }) {
            File f = new File(base, rel);
            if (f.isDirectory())
                return f;
        }
        fail("atak source folder not found");
        return null;
    }

    static boolean allowed(String ref) {
        return ref.startsWith("core.overlay.") || ref.equals("core.LatLon")
                || ref.startsWith("core.port.") || ref.startsWith("atak.");
    }

    @Test
    public void atakLayersUseOnlyTheOverlayModel() throws Exception {
        File[] files = atakDir().listFiles();
        assertTrue(files != null && files.length >= 3);
        List<String> bad = new ArrayList<>();
        for (File f : files) {
            if (!f.getName().endsWith(".java"))
                continue;
            String[] lines = new String(Files.readAllBytes(f.toPath()),
                    StandardCharsets.UTF_8).split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (lines[i].trim().startsWith("package ")
                        || lines[i].trim().startsWith("*")
                        || lines[i].trim().startsWith("//"))
                    continue;
                Matcher m = REF.matcher(lines[i]);
                while (m.find())
                    if (!allowed(m.group(1)))
                        bad.add(f.getName() + ":" + (i + 1) + " uses " + m.group(1));
            }
        }
        if (!bad.isEmpty())
            fail("atak/ may use only core/overlay and core/port:\n  " + String.join("\n  ", bad));
    }

    @Test
    public void checkerWorks() {
        assertTrue(allowed("core.overlay.OverlayShape"));
        assertTrue(allowed("core.LatLon"));
        assertTrue(allowed("core.port.Settings"));
        assertTrue(!allowed("core.app.Alerts"));
        assertTrue(!allowed("core.present.MapPlan"));
        assertTrue(!allowed("ui.TfrPane"));
        Matcher m = REF.matcher("import com.atakmap.android.tfr.plugin.core.present.MapPlan;");
        assertTrue(m.find());
        assertTrue(m.group(1).equals("core.present.MapPlan"));
    }
}
