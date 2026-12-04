package org.codirex.trace.viewer.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RateLimiterTest {

    @Test
    public void allowsABurstAndThenStops() {
        RateLimiter limiter = new RateLimiter(1, 5); // refills so slowly that the test never sees it

        for (int i = 0; i < 5; i++) assertTrue("event " + i + " is inside the burst", limiter.tryAcquire());
        assertFalse(limiter.tryAcquire());
    }

    @Test
    public void refillsOverTime() throws Exception {
        RateLimiter limiter = new RateLimiter(1_000, 1);
        assertTrue(limiter.tryAcquire());

        Thread.sleep(20); // 20 ms at 1,000 events per second is plenty for one more

        assertTrue(limiter.tryAcquire());
    }

    @Test
    public void neverStoresMoreThanTheBurst() throws Exception {
        RateLimiter limiter = new RateLimiter(10, 3);

        Thread.sleep(500); // would refill 5, but the bucket only holds 3

        int allowed = 0;
        while (limiter.tryAcquire()) allowed++;
        assertEquals(3, allowed);
    }
}
