package com.s2underground.tfrtak.takx;

import com.atakmap.android.tfr.plugin.host.EngineSet;
import com.atakmap.android.tfr.plugin.host.JavaPrefsSettings;
import com.atakmap.android.tfr.plugin.jvm.SystemClock;

import gov.tak.api.location.ILocationProviderManager;
import gov.takx.api.globe.IGlobeDelegate;
import gov.takx.api.notification.INotificationService;
import gov.takx.api.plugin.annotations.AppPlugin;
import gov.takx.api.plugin.annotations.PluginDescriptor;
import gov.takx.api.plugin.annotations.PluginSpecification;
import gov.takx.api.plugin.app.AAppPlugin;
import gov.takx.api.plugin.support.SupportedPlatformVersion;
import gov.takx.api.ui.IUISpaceManager;

import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;

import javax.swing.SwingUtilities;

/**
 * TFR-TAK for TAK-X: the same core, engines and FAA clients as the ATAK
 * plugin and the same Swing pane as the desktop harness, docked on the
 * right of TAK-X, with TFRs, FAA airspace and GPS-quality squares drawn on
 * the TAK-X globe. Downloads are kept in ~/.tfr-tak/takx for offline use;
 * settings in Java's preferences under the plugin's keys.
 */
@AppPlugin(
        spec = @PluginSpecification(
                family = TfrTakxPlugin.FAMILY,
                type = "TFR-TAK",
                version = TfrTakxPlugin.VERSION,
                iconPath = "tfrtak.png",
                minimumSupportedVersion = SupportedPlatformVersion.V5_8),
        descriptor = @PluginDescriptor(
                name = "TFR-TAK",
                description = "FAA temporary flight restrictions, national airspace "
                        + "status, airspace layers and GPS quality",
                longDescription = "TFRs straight from tfr.faa.gov on the globe, with "
                        + "their NOTAM text; national ground stops and delays from the "
                        + "FAA Command Center and NAS Status; permanent airspace and "
                        + "drone layers from the FAA; and yesterday's worldwide GPS "
                        + "interference from S2 Underground's gps-quality-daily. Kept "
                        + "for offline use. For awareness only: not for navigation or "
                        + "flight planning.",
                vendor = "S2 Underground"))
@SuppressWarnings("UnusedDeclaration")
public class TfrTakxPlugin extends AAppPlugin {

    static final String FAMILY = "com.s2underground.tfrtak";
    static final String VERSION = "0.1.0";

    private static final Logger LOG = LoggerFactory.getLogger(TfrTakxPlugin.class);

    /** TAK-X's services; each optional (absent: that part does nothing). */
    @Inject
    private Instance<ILocationProviderManager> locations;
    @Inject
    private Instance<INotificationService> notifications;

    private TakxHost host;

    @Override
    public void start() {
        SwingUtilities.invokeLater(this::setup);
    }

    @Override
    public void stop() {
        SwingUtilities.invokeLater(this::teardown);
    }

    @Override
    public void shutdown() {
        host = null;
    }

    private void setup() {
        try {
            File cache = new File(System.getProperty("user.home"), ".tfr-tak/takx");
            cache.mkdirs();
            host = new TakxHost(EngineSet.live(cache, VERSION),
                    JavaPrefsSettings.forUser("takx"),
                    new TakxPosition(optional(locations)), new SystemClock(),
                    (message, t) -> LOG.warn(message, t), this::globe, space(),
                    optional(notifications), getClass().getClassLoader()
                            .getResource("tfrtak.png"));
            host.start();
        } catch (RuntimeException | LinkageError e) {
            // LinkageError: a TAK-X version without an API TFR-TAK uses
            LOG.error("TFR-TAK could not start", e);
            if (host != null)
                host.panes.toast("TFR-TAK could not start fully: see takx.log.");
        }
    }

    private void teardown() {
        try {
            if (host != null)
                host.stop();
        } catch (RuntimeException | LinkageError e) {
            LOG.warn("TFR-TAK did not stop cleanly", e);
        }
    }

    private IGlobeDelegate globe() {
        try {
            return delegate.getGlobeManager().getPrimaryGlobeDelegate();
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    private IUISpaceManager space() {
        try {
            return delegate.getUISpaceManager();
        } catch (RuntimeException | LinkageError e) {
            LOG.warn("no UI space from TAK-X: the pane can't be shown", e);
            return null;
        }
    }

    /** An injected service, or null if TAK-X doesn't offer it. */
    private static <T> T optional(Instance<T> i) {
        try {
            return i != null && i.isResolvable() ? i.get() : null;
        } catch (RuntimeException e) {
            LOG.warn("service not available", e);
            return null;
        }
    }
}
