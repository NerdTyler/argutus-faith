package com.argutus.faith.logic;

import java.util.Collection;

/**
 * Audit sweep 1.2.2 (MED-6a) \u2014 the hook retry driver's decision logic
 * (the machinery behind FAITH-SPEC \u00a7F12's graceful degradation),
 * pure and tested. Copied in semantics from ArgutusNpcs 1.4.2
 * (HookRetryMath / RetryableHook / HookRetryDriver): a TRANSIENT outcome
 * (target plugin absent, present but not yet enabled, manager/provider
 * still null) is NEVER cached; the driver re-attempts each PENDING hook
 * on an interval until it reaches a terminal state:
 *   CONNECTED \u2014 resolve() succeeded;
 *   FAILED     \u2014 resolve() cached a genuine failure (real signature
 *                problem against an enabled target): never retried;
 *   EXHAUSTED  \u2014 the attempt budget ran out: never retried.
 * When every tracked hook is terminal, the driver cancels itself.
 */
public final class HookRetryMath {

    public enum State { PENDING, CONNECTED, FAILED, EXHAUSTED }

    private HookRetryMath() {}

    public static boolean isDone(State s) { return s != State.PENDING; }

    public static State afterAttempt(boolean connected, boolean hardFailed, int attemptsMade, int maxAttempts) {
        if (connected) return State.CONNECTED;
        if (hardFailed) return State.FAILED;
        if (attemptsMade >= Math.max(1, maxAttempts)) return State.EXHAUSTED;
        return State.PENDING;
    }

    public static boolean attemptDue(State s, long lastAttemptTick, long nowTick, long intervalTicks) {
        if (s != State.PENDING) return false;
        if (lastAttemptTick < 0) return true;
        return nowTick - lastAttemptTick >= Math.max(1, intervalTicks);
    }

    public static boolean allDone(Collection<State> states) {
        for (State s : states) if (!isDone(s)) return false;
        return true;
    }
}
