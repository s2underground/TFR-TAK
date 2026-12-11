package com.atakmap.android.tfr.plugin.swing;

import com.atakmap.android.tfr.plugin.core.port.UiThread;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.HashSet;
import java.util.Set;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

/** The core's UI thread on Swing: the event dispatch thread. */
public final class EdtThread implements UiThread {

    private final Set<Timer> timers = new HashSet<>();
    private volatile boolean cancelled;

    @Override
    public void post(final Runnable r) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                if (!cancelled)
                    r.run();
            }
        });
    }

    @Override
    public void postDelayed(final Runnable r, long delayMs) {
        post(new Runnable() {
            @Override
            public void run() {
                final Timer[] t = new Timer[1];
                t[0] = new Timer((int) Math.max(0, Math.min(Integer.MAX_VALUE, delayMs)),
                        new ActionListener() {
                            @Override
                            public void actionPerformed(ActionEvent e) {
                                timers.remove(t[0]);
                                if (!cancelled)
                                    r.run();
                            }
                        });
                t[0].setRepeats(false);
                timers.add(t[0]);
                t[0].start();
            }
        });
    }

    /** Drops everything still queued (the host is shutting down). */
    public void cancelAll() {
        cancelled = true;
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                for (Timer t : timers)
                    t.stop();
                timers.clear();
            }
        });
    }
}
