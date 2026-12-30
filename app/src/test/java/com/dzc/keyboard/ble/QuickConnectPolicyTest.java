package com.dzc.keyboard.ble;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class QuickConnectPolicyTest {
    @Test
    public void windowAllowsRetriesForNinetySeconds() {
        long started = 5_000L;
        assertTrue(QuickConnectPolicy.isWithinWindow(started, started));
        assertTrue(QuickConnectPolicy.isWithinWindow(started, started + 89_999L));
        assertFalse(QuickConnectPolicy.isWithinWindow(started, started + 90_000L));
        assertFalse(QuickConnectPolicy.isWithinWindow(started, started + 100_000L));
        assertEquals(1L, QuickConnectPolicy.remainingMs(started, started + 89_999L));
        assertEquals(0L, QuickConnectPolicy.remainingMs(started, started + 90_000L));
    }

    @Test
    public void unsetWindowIsNeverActive() {
        assertFalse(QuickConnectPolicy.isWithinWindow(0L, 100L));
        assertEquals(QuickConnectPolicy.WINDOW_MS,
                QuickConnectPolicy.remainingMs(0L, 100L));
    }

    @Test
    public void flashStartsRedThenAlternatesAtFixedHalfPeriod() {
        long started = 1_000L;
        assertFalse(QuickConnectPolicy.isGreenPhase(started, started));
        assertFalse(QuickConnectPolicy.isGreenPhase(started, started + 179L));
        assertTrue(QuickConnectPolicy.isGreenPhase(started, started + 180L));
        assertTrue(QuickConnectPolicy.isGreenPhase(started, started + 359L));
        assertFalse(QuickConnectPolicy.isGreenPhase(started, started + 360L));
        assertFalse(QuickConnectPolicy.isGreenPhase(started, started + 539L));
        assertTrue(QuickConnectPolicy.isGreenPhase(started, started + 540L));
        assertFalse(QuickConnectPolicy.isGreenPhase(started, started + 720L));
    }

    @Test
    public void retryPolicyIsAggressiveButBounded() {
        assertTrue(QuickConnectPolicy.RETRY_DELAY_MS <= 200L);
        assertTrue(QuickConnectPolicy.ATTEMPT_TIMEOUT_MS
                + QuickConnectPolicy.RETRY_DELAY_MS <= 2_000L);
        assertTrue(QuickConnectPolicy.ESTABLISH_TIMEOUT_MS
                + QuickConnectPolicy.RETRY_DELAY_MS <= 4_000L);
        assertTrue(QuickConnectPolicy.FLASH_INTERVAL_MS * 2L
                < QuickConnectPolicy.ATTEMPT_TIMEOUT_MS);
    }
}
