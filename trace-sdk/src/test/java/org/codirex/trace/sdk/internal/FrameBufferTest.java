package org.codirex.trace.sdk.internal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class FrameBufferTest {

    @Test
    public void framesComeOutOldestFirst() {
        FrameBuffer buffer = new FrameBuffer(10);
        buffer.offer("a");
        buffer.offer("b");
        buffer.offer("c");

        List<String> out = new ArrayList<>();
        assertEquals(3, buffer.drainTo(out, 10));
        assertEquals(Arrays.asList("a", "b", "c"), out);
    }

    @Test
    public void whenFullTheOldestFramesAreDropped() {
        FrameBuffer buffer = new FrameBuffer(3);
        for (int i = 1; i <= 5; i++) buffer.offer("f" + i);

        assertEquals(3, buffer.size());
        List<String> out = new ArrayList<>();
        buffer.drainTo(out, 10);
        assertEquals(Arrays.asList("f3", "f4", "f5"), out);
    }

    @Test
    public void drainingStopsAtTheLimit() {
        FrameBuffer buffer = new FrameBuffer(10);
        for (int i = 0; i < 5; i++) buffer.offer("f" + i);

        List<String> out = new ArrayList<>();
        assertEquals(2, buffer.drainTo(out, 2));
        assertEquals(Arrays.asList("f0", "f1"), out);
        assertEquals(3, buffer.size());
    }

    @Test
    public void pollingAnEmptyBufferTimesOut() throws Exception {
        assertNull(new FrameBuffer(1).poll(10, TimeUnit.MILLISECONDS));
    }
}
