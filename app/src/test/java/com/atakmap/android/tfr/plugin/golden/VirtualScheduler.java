package com.atakmap.android.tfr.plugin.golden;

import com.atakmap.android.tfr.plugin.core.engine.Scheduler;

import java.util.PriorityQueue;

/** Virtual-time single-thread scheduler for the golden sessions. */
final class VirtualScheduler implements Scheduler {

    long now;
    private long seq;
    private boolean shut;

    VirtualScheduler(long now) {
        this.now = now;
    }

    private final class Task implements Comparable<Task> {
        final long at, order;
        final Runnable r;

        Task(long at, Runnable r) {
            this.at = at;
            this.order = seq++;
            this.r = r;
        }

        @Override
        public int compareTo(Task o) {
            return at != o.at ? Long.compare(at, o.at) : Long.compare(order, o.order);
        }
    }

    private final PriorityQueue<Task> q = new PriorityQueue<>();

    @Override
    public long now() {
        return now;
    }

    @Override
    public void execute(Runnable r) {
        schedule(r, 0);
    }

    @Override
    public void schedule(Runnable r, long delayMs) {
        if (!shut)
            q.add(new Task(now + Math.max(0, delayMs), r));
    }

    @Override
    public void pause(long ms) {
        now += ms;
    }

    @Override
    public void shutdown() {
        shut = true;
        q.clear();
    }

    /** Run everything due up to now + ms. */
    void advance(long ms) {
        long end = now + ms;
        while (!q.isEmpty() && q.peek().at <= end) {
            Task t = q.poll();
            now = Math.max(now, t.at);
            t.r.run();
        }
        now = Math.max(now, end);
    }
}
