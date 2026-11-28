package com.argutus.faith.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusArtifacts (softdepend), house pattern —
 * used ONLY for the §F13.2 relic fact: "a relic of faith X rests at
 * temple Y". Artifacts supplies the single fact through its hook;
 * Faith reads it. The probe is defensive and multi-shaped: the
 * Artifacts plugin main class (or its manager via getArtifactManager()
 * / manager() / artifactManager field) may expose any of
 * relicFaithAtTemple(UUID), relicFaithAt(String locRef) or
 * relicTempleFaith(UUID) returning a religion id ("" / null = no relic).
 *
 * When the hook is absent or exposes none of these, relic facts fall
 * back to Faith's own admin-set registry (FaithData.relicTemples,
 * /faith pilgrimage relic) — pilgrimage destinations still work, and
 * the Artifacts build can take over the fact the day it ships the
 * method. Resolution does NOT latch on a null manager (enable-order
 * race, same lesson as RacesHook).
 */
public final class ArtifactsHook {

    private final Logger logger;
    private boolean resolved, ok;
    private Object target;
    private Method byTempleId, byLocRef;

    public ArtifactsHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusArtifacts");
            if (plugin == null) {
                resolved = true;
                logger.info("ArgutusArtifacts not present - relic destinations read from Faith's admin registry (§F13.2 fallback).");
                return false;
            }
            Object mgr = plugin;
            for (String accessor : new String[]{"getArtifactManager", "manager", "getManager"}) {
                try { Object v = plugin.getClass().getMethod(accessor).invoke(plugin); if (v != null) { mgr = v; break; } }
                catch (NoSuchMethodException ignored) {}
            }
            if (mgr == null) return false; // not finished enabling; retry next call
            for (String name : new String[]{"relicFaithAtTemple", "relicTempleFaith", "faithOfRelicAtTemple"}) {
                try { byTempleId = mgr.getClass().getMethod(name, UUID.class); break; }
                catch (NoSuchMethodException ignored) {}
            }
            try { byLocRef = mgr.getClass().getMethod("relicFaithAt", String.class); }
            catch (NoSuchMethodException ignored) { byLocRef = null; }
            if (byTempleId == null && byLocRef == null) {
                resolved = true;
                logger.info("ArgutusArtifacts present but exposes no relic-fact method - relic destinations read from Faith's admin registry (§F13.2 fallback).");
                return false;
            }
            target = mgr;
            ok = true;
            resolved = true;
            logger.info("ArgutusArtifacts hooked - relic destinations live (§F13.2).");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusArtifacts hook failed (" + e.getMessage() + ") - relic facts from admin registry.");
            resolved = true;
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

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
