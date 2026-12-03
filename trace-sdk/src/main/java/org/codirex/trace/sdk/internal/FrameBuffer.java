package org.codirex.trace.sdk.internal;

import java.util.Collection;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The frames waiting to be sent to the viewer. Bounded, and it never blocks the producer (the
 * logcat reader): when it is full the oldest frame is dropped to make room for the newest.
 */
final class FrameBuffer {

    private final BlockingQueue<String> queue;

    FrameBuffer(int capacity) {
        queue = new ArrayBlockingQueue<>(capacity);
    }

    void offer(String frame) {
        while (!queue.offer(frame)) queue.poll();
    }

    /** Waits up to the timeout for a frame; null if there was none. */
    String poll(long timeout, TimeUnit unit) throws InterruptedException {
        return queue.poll(timeout, unit);
    }

    /** Moves up to {@code max} waiting frames into {@code out}, oldest first. */
    int drainTo(Collection<? super String> out, int max) {
        return queue.drainTo(out, max);
    }

    int size() {
        return queue.size();
    }
}
