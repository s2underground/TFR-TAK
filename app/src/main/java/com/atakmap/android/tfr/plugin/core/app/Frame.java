package com.atakmap.android.tfr.plugin.core.app;

import com.atakmap.android.tfr.plugin.core.screen.Header;
import com.atakmap.android.tfr.plugin.core.screen.NationalBar;
import com.atakmap.android.tfr.plugin.core.screen.Screen;

import java.util.Collections;
import java.util.List;

/** What the pane shows now: header, national bar and, when it changed, the page. */
public final class Frame {

    public final Header header;
    public final List<NationalBar> national;
    /** The page to show, or null to keep the one shown. */
    public final Screen content;
    /**
     * The page could not be built (a host question failed): show
     * {@link com.atakmap.android.tfr.plugin.core.screen.Pages#displayError}
     * in its place. Header and national bar are still current.
     */
    public final RuntimeException failure;

    Frame(Header header, List<NationalBar> national, Screen content,
            RuntimeException failure) {
        this.header = header;
        this.national = Collections.unmodifiableList(national);
        this.content = content;
        this.failure = failure;
    }
}
