package com.atakmap.android.tfr.plugin.core.region;

import java.io.IOException;
import java.io.InputStream;

/**
 * The bundled region outlines, read when first needed (off the UI thread)
 * and shared by all notice engines.
 */
public final class Atlas {

    private final Regions.Opener opener;
    private AreaReader reader;
    private boolean failed;

    public Atlas(Regions.Opener opener) {
        this.opener = opener;
    }

    /** Never null: without outlines it finds no areas, and {@link #failed} says why. */
    public synchronized AreaReader reader() {
        if (reader == null) {
            Regions r = Regions.NONE;
            try (InputStream in = opener.open()) {
                if (in == null)
                    throw new IOException("no region file");
                r = Regions.read(in);
            } catch (IOException | RuntimeException e) {
                failed = true;
            }
            reader = new AreaReader(r);
        }
        return reader;
    }

    /** The outlines could not be read, so notices in words can't be drawn. */
    public synchronized boolean failed() {
        return failed;
    }
}
