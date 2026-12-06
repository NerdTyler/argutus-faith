package com.argutus.faith.hook;

/**
 * Audit sweep 1.2.2 (MED-6a) \u2014 the contract the hook retry driver
 * (FAITH-SPEC \u00a7F12 graceful-degradation machinery)
 * drives, copied in semantics from ArgutusNpcs 1.4.2's RetryableHook:
 * transients are never cached, genuine post-enable reflective failures
 * are cached and terminal, success is cached and terminal.
 * attemptConnect() is the hook's existing available(); isConnected()
 * and isHardFailed() read cached state WITHOUT a new attempt.
 */
public interface RetryableHook {
    String hookName();
    boolean attemptConnect();
    boolean isConnected();
    boolean isHardFailed();
}
