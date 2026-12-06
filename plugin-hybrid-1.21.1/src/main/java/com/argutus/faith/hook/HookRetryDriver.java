package com.argutus.faith.hook;

import com.argutus.faith.logic.HookRetryMath;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * Audit sweep 1.2.2 (MED-6a) \u2014 bounded active retry driver, mirroring
 * ArgutusNpcs' HookRetryDriver: attempts every PENDING hook on an
 * interval (~15s, ~40 attempts by default) until each settles
 * (CONNECTED / FAILED / EXHAUSTED), then self-cancels; stop() on
 * disable. A late connect fires the callback so enable-time work that
 * was deferred (the \u00a7F12 settlement migration) re-runs in the
 * same boot instead of waiting for the next 04:00 daily.
 */
public final class HookRetryDriver {

    private static final class Slot {
        final RetryableHook hook;
        HookRetryMath.State state = HookRetryMath.State.PENDING;
        int attempts = 0;
        long lastAttemptTick = -1;
        Slot(RetryableHook hook) { this.hook = hook; }
    }

    private final JavaPlugin plugin;
    private final Logger logger;
    private final List<Slot> slots = new ArrayList<>();
    private final long intervalTicks;
    private final int maxAttempts;
    private final Consumer<String> onLateConnect;
    private BukkitTask task;
    private long startTick;

    public HookRetryDriver(JavaPlugin plugin, List<RetryableHook> hooks, long intervalTicks,
                           int maxAttempts, Consumer<String> onLateConnect) {
        this.plugin = plugin;
        this.logger = plugin.getLogger();
        this.intervalTicks = Math.max(1, intervalTicks);
        this.maxAttempts = Math.max(1, maxAttempts);
        this.onLateConnect = onLateConnect;
        for (RetryableHook h : hooks) slots.add(new Slot(h));
    }

    public void start(long initialDelayTicks) {
        startTick = currentTick();
        for (Slot s : slots) {
            if (s.hook.isConnected()) s.state = HookRetryMath.State.CONNECTED;
            else if (s.hook.isHardFailed()) s.state = HookRetryMath.State.FAILED;
        }
        if (HookRetryMath.allDone(states())) { stop(); return; }
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::pass,
                Math.max(1, initialDelayTicks), intervalTicks);
    }

    private List<HookRetryMath.State> states() {
        List<HookRetryMath.State> out = new ArrayList<>();
        for (Slot s : slots) out.add(s.state);
        return out;
    }

    public void stop() {
        if (task != null) { task.cancel(); task = null; }
    }

    private long currentTick() { return plugin.getServer().getCurrentTick(); }

    void pass() {
        long now = currentTick();
        for (Slot s : slots) {
            if (!HookRetryMath.attemptDue(s.state, s.lastAttemptTick, now, intervalTicks)) continue;
            s.lastAttemptTick = now;
            s.attempts++;
            boolean connected = s.hook.attemptConnect();
            HookRetryMath.State next = HookRetryMath.afterAttempt(
                    connected, s.hook.isHardFailed(), s.attempts, maxAttempts);
            if (next != s.state) {
                s.state = next;
                switch (next) {
                    case CONNECTED -> {
                        long elapsedTicks = now - startTick;
                        logger.info("Hook retry driver: " + s.hook.hookName()
                                + " connected after " + s.attempts + " attempt(s), ~"
                                + (elapsedTicks / 20) + "s after enable (late connect).");
                        if (onLateConnect != null) {
                            try { onLateConnect.accept(s.hook.hookName()); }
                            catch (RuntimeException e) {
                                logger.warning("Hook late-connect callback failed for "
                                        + s.hook.hookName() + ": " + e.getMessage());
                            }
                        }
                    }
                    case FAILED -> logger.warning("Hook retry driver: " + s.hook.hookName()
                            + " hard-failed (cached genuine failure) - driver stops retrying it.");
                    case EXHAUSTED -> logger.warning("Hook retry driver: " + s.hook.hookName()
                            + " never connected after " + s.attempts + " attempts - driver stops retrying it "
                            + "(target absent or never enabled; the hook stays off).");
                    default -> { }
                }
            }
        }
        Map<String, HookRetryMath.State> states = new LinkedHashMap<>();
        for (Slot s : slots) states.put(s.hook.hookName(), s.state);
        if (HookRetryMath.allDone(states.values())) {
            logger.info("Hook retry driver: all hooks settled " + states + " - driver done.");
            stop();
        }
    }
}
