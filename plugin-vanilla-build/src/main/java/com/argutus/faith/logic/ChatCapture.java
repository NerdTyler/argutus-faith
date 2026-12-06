package com.argutus.faith.logic;

/**
 * Chat-capture rules for the Found flow's name prompt (1.2.10,
 * shipped-code audit NEW-1; recorded in FAITH-SPEC's 1.2.10
 * changelog) — pure logic, no Bukkit. Mirrors the
 * Schemes ChatPrompt standard the suite settled on:
 *
 * A chat capture is an ARMED state, and armed states obey three
 * laws here: they are VISIBLE (the arming message states the
 * window and the cancel word, and that the next message will be
 * taken as the answer instead of posting), they EXPIRE (after
 * {@link #TTL_MILLIS} the next chat message is ordinary chat
 * again — it is never consumed by a prompt the player armed
 * hours ago and forgot), and they are CLEARED on quit (the hub
 * drops every session map on PlayerQuitEvent, so nothing
 * survives a relog armed). Pre-1.2.10 the Found name capture
 * obeyed none of the three: no timestamp, no expiry, no quit
 * handler anywhere in the plugin — a player who clicked Found
 * and logged off was still armed next week, and their first
 * chat message was silently swallowed as a religion name.
 */
public final class ChatCapture {
    private ChatCapture() {}

    /** How long the Found name capture stays armed, in milliseconds. */
    public static final long TTL_MILLIS = 60_000L;

    /** True when an armed capture has outlived its window (a never-armed stamp counts as expired). */
    public static boolean expired(long armedAtMillis, long nowMillis) {
        return armedAtMillis <= 0 || nowMillis - armedAtMillis >= TTL_MILLIS;
    }

    /** The one cancel word, case-insensitive, whole-message. */
    public static boolean isCancel(String raw) {
        return raw != null && raw.trim().equalsIgnoreCase("cancel");
    }
}
