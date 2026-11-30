package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Chat-capture pins (1.2.10, shipped-code audit NEW-1): the Found
 * name capture is an armed state with a window — inside it the
 * next message is the answer; past it the capture is dead and
 * the message is ordinary chat again. A regression here means
 * the capture can once more eat a message hours after it was
 * armed (or survive in spirit past its window).
 */
class ChatCaptureTest {

    /** NEW-1: a capture armed just now is live; the window is the suite's 60 s. */
    @Test void freshCaptureIsLive() {
        long now = 1_000_000L;
        assertFalse(ChatCapture.expired(now, now));
        assertFalse(ChatCapture.expired(now, now + ChatCapture.TTL_MILLIS - 1));
        assertEquals(60_000L, ChatCapture.TTL_MILLIS);
    }

    /** NEW-1: at the window's edge the capture lapses — the next message must NOT be consumed. */
    @Test void captureExpiresAtTheWindow() {
        long armedAt = 1_000_000L;
        assertTrue(ChatCapture.expired(armedAt, armedAt + ChatCapture.TTL_MILLIS));
        assertTrue(ChatCapture.expired(armedAt, armedAt + 86_400_000L)); // a day later: long dead
    }

    /** A never-armed stamp (0 / negative) reads as expired, so a missing entry can never consume. */
    @Test void neverArmedCountsAsExpired() {
        assertTrue(ChatCapture.expired(0L, 1_000_000L));
        assertTrue(ChatCapture.expired(-5L, 1_000_000L));
    }

    /** The cancel word is whole-message and case-insensitive; anything else is a name. */
    @Test void cancelWordIsExact() {
        assertTrue(ChatCapture.isCancel("cancel"));
        assertTrue(ChatCapture.isCancel("  Cancel "));
        assertFalse(ChatCapture.isCancel("cancel the festival"));
        assertFalse(ChatCapture.isCancel(""));
        assertFalse(ChatCapture.isCancel(null));
    }
}
