package com.atakmap.android.tfr.plugin.atak;

import com.atakmap.android.tfr.plugin.core.port.Notifier;
import com.atakmap.android.util.NotificationUtil;
import com.atakmap.coremap.log.Log;

/** Notifications in ATAK's tray: red or yellow status icon; failures are logged. */
public final class AtakNotifier implements Notifier {

    private static final String TAG = "TfrPlugin";

    @Override
    public void post(int id, boolean red, String title, String message) {
        try {
            NotificationUtil.getInstance().postNotification(id,
                    red ? NotificationUtil.GeneralIcon.STATUS_RED.getID()
                            : NotificationUtil.GeneralIcon.STATUS_YELLOW.getID(),
                    red ? NotificationUtil.RED : NotificationUtil.YELLOW, title,
                    message, message);
        } catch (RuntimeException e) {
            Log.e(TAG, "notification failed", e);
        }
    }
}
