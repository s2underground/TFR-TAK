package com.s2underground.tfrtak.takx;

import com.atakmap.android.tfr.plugin.core.port.Notifier;

import gov.takx.api.notification.INotificationService;
import gov.takx.api.notification.Notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Consumer;

/**
 * The plugin's notifications (new TFRs near you, national ground stops,
 * airport closures near you) as TAK-X notifications: red ones as errors,
 * yellow ones as warnings, logged in TAK-X's notification list, each as
 * one line ("title - message"). Without TAK-X's notification service,
 * they go to the line under the pane.
 */
final class TakxNotifier implements Notifier {

    private static final Logger LOG = LoggerFactory.getLogger(TakxNotifier.class);

    private final INotificationService service;
    private final Consumer<String> fallback;

    TakxNotifier(INotificationService service, Consumer<String> fallback) {
        this.service = service;
        this.fallback = fallback;
    }

    @Override
    public void post(int id, boolean red, String title, String message) {
        String text = message == null || message.isEmpty() ? title : title + " - " + message;
        if (service != null) {
            try {
                service.show(new Notification(text, red ? Notification.Type.Error
                        : Notification.Type.Warning, true));
                return;
            } catch (RuntimeException | LinkageError e) {
                LOG.warn("TAK-X did not take the notification", e);
            }
        }
        fallback.accept(text);
    }
}
