package com.dzc.keyboard.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class KeyDebouncerTest {
    @Test
    public void firstPressAcceptedThenSameKeyBlockedForFortyMilliseconds() {
        KeyDebouncer debouncer = new KeyDebouncer();
        assertTrue(debouncer.allowDown("home_A", 1000L));
        assertFalse(debouncer.allowDown("home_A", 1001L));
        assertFalse(debouncer.allowDown("home_A", 1039L));
        assertTrue("at exactly 40 ms a new press is allowed", debouncer.allowDown("home_A", 1040L));
    }

    @Test
    public void repeatedDownWithinIntervalIsMeasuredFromLastAcceptedDown() {
        KeyDebouncer debouncer = new KeyDebouncer();
        assertTrue(debouncer.allowDown("space", 0L));
        assertFalse(debouncer.allowDown("space", 20L));
        assertFalse(debouncer.allowDown("space", 39L));
        assertTrue(debouncer.allowDown("space", 40L));
        assertFalse(debouncer.allowDown("space", 41L));
    }

    @Test
    public void eachKeyHasAnIndependentTimerSoCombinationsAreNotBlocked() {
        KeyDebouncer debouncer = new KeyDebouncer();
        assertTrue(debouncer.allowDown("lctrl", 500L));
        assertTrue(debouncer.allowDown("bottom_C", 502L));
        assertTrue(debouncer.allowDown("lshift", 504L));
        assertTrue(debouncer.allowDown("esc", 506L));
        assertFalse(debouncer.allowDown("lctrl", 520L));
        assertFalse(debouncer.allowDown("bottom_C", 530L));
    }

    @Test
    public void resetClearsAllKeyTimers() {
        KeyDebouncer debouncer = new KeyDebouncer(40L);
        assertTrue(debouncer.allowDown("tab", 100L));
        assertFalse(debouncer.allowDown("tab", 110L));
        debouncer.reset();
        assertTrue(debouncer.allowDown("tab", 110L));
    }
}
