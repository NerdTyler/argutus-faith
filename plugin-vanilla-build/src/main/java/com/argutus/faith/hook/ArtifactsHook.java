package com.argutus.faith.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusArtifacts (softdepend), house pattern \u2014
 * used ONLY for the \u00a7F13.2 relic fact: "a relic of faith X rests at
 * temple Y". The probe is defensive and multi-shaped: the Artifacts
 * manager (via manager() / getArtifactManager() / getManager()) or the
 * plugin main class itself may expose any of relicFaithAtTemple(UUID),
 * relicFaithAt(String locRef) or relicTempleFaith(UUID) returning a
 * religion id ("" / null = no relic).
 *
 * When the hook is absent or exposes none of these, relic facts fall
 * back to Faith's own admin-set registry (FaithData.relicTemples,
 * /faith pilgrimage relic) \u2014 pilgrimage destinations still work.
 *
 * Audit sweep 1.2.2 (MED-6b): the old retry branch was dead code \u2014
 * plugin == null latched resolved=true, and the manager probe
 * initialized `Object mgr = plugin;` so mgr could never be null.
 * Now: plugin absent / not enabled / manager accessor present but
 * returning null are all TRANSIENT (never latched, retried next call
 * and by the HookRetryDriver); only a genuine post-enable signature
 * failure (enabled target, real manager in hand, no relic method)
 * latches.
 */
public final class ArtifactsHook implements RetryableHook {

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned;
    private Object target;
    private Method byTempleId, byLocRef;

    public ArtifactsHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusArtifacts");
        if (plugin == null) {
            if (!absentWarned) {
                absentWarned = true;
                logger.info("ArgutusArtifacts not present (yet) - relic destinations read from Faith's admin registry (\u00a7F13.2 fallback).");
            }
            return false; // transient: do NOT latch
        }
        if (!plugin.isEnabled()) {
            if (!notReadyWarned) {
                notReadyWarned = true;
                logger.info("ArgutusArtifacts present but not enabled yet - relic hook will retry.");
            }
            return false; // transient: do NOT latch
        }
        try {
            // Probe the REAL manager: an accessor that exists but returns
            // null means Artifacts has not finished enabling \u2014 transient.
            Object mgr = null;
            boolean accessorFound = false;
            for (String accessor : new String[]{"manager", "getArtifactManager", "getManager"}) {
                try {
                    Method m = plugin.getClass().getMethod(accessor);
                    accessorFound = true;
                    Object v = m.invoke(plugin);
                    if (v != null) { mgr = v; break; }
                } catch (NoSuchMethodException ignored) {}
            }
            if (mgr == null) {
                if (accessorFound) return false; // manager not built yet; retry next call
                mgr = plugin; // no manager accessor at all: the main class is the API surface
            }
            Method tByTemple = null, tByLoc = null;
            for (String name : new String[]{"relicFaithAtTemple", "relicTempleFaith", "faithOfRelicAtTemple"}) {
                try { tByTemple = mgr.getClass().getMethod(name, UUID.class); break; }
                catch (NoSuchMethodException ignored) {}
            }
            try { tByLoc = mgr.getClass().getMethod("relicFaithAt", String.class); }
            catch (NoSuchMethodException ignored) { tByLoc = null; }
            if (tByTemple == null && tByLoc == null && mgr != plugin) {
                // The main class also answers these (Artifacts API law); try it before failing.
                for (String name : new String[]{"relicFaithAtTemple", "relicTempleFaith", "faithOfRelicAtTemple"}) {
                    try { tByTemple = plugin.getClass().getMethod(name, UUID.class); mgr = plugin; break; }
                    catch (NoSuchMethodException ignored) {}
                }
                if (tByTemple == null) {
                    try { tByLoc = plugin.getClass().getMethod("relicFaithAt", String.class); if (tByLoc != null) mgr = plugin; }
                    catch (NoSuchMethodException ignored) { tByLoc = null; }
                }
            }
            if (tByTemple == null && tByLoc == null) {
                resolved = true;
                logger.info("ArgutusArtifacts present but exposes no relic-fact method - relic destinations read from Faith's admin registry (\u00a7F13.2 fallback).");
                return false;
            }
            byTempleId = tByTemple;
            byLocRef = tByLoc;
            target = mgr;
            ok = true;
            resolved = true;
            logger.info("ArgutusArtifacts hooked - relic destinations live (\u00a7F13.2).");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (!plugin.isEnabled()) return false; // enable-race throw: transient
            logger.warning("ArgutusArtifacts hook failed (" + e.getMessage() + ") - relic facts from admin registry.");
            resolved = true;
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusArtifacts"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    /** Religion id of the relic resting at this temple, or "" when none / hook unavailable. */
    public String relicFaithAt(UUID templeId, String locRef) {
        if (!resolve()) return "";
        try {
            Object r = null;
            if (byTempleId != null && templeId != null) r = byTempleId.invoke(target, templeId);
            else if (byLocRef != null && locRef != null) r = byLocRef.invoke(target, locRef);
            return r == null ? "" : String.valueOf(r);
        } catch (ReflectiveOperationException | RuntimeException e) { return ""; }
    }
}
