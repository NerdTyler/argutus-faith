package com.argutus.faith.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusNpcs (softdepend), house pattern. Faith
 * needs only the citizen census: id, kind, role (string — the PRIEST
 * role may not exist in NPCs 1.1 yet; unknown roles read as plain
 * strings and simply never match), owner (faction citizens only) and
 * anchor location ref. Citizen FAITH itself lives in ArgutusFaith's
 * own store — NPCs reads it back via ArgutusFaith#faithOfNpc(UUID),
 * so this hook never mutates NPC records.
 *
 * Resolution is defensive: ArgutusNpcs#manager() if present, else the
 * manager field; NpcManager#records() -> Collection of records with
 * id()/kind()/role()/ownerType()/ownerId()/anchorRef()/state().
 * Any failure = hook unavailable, citizen-level effects no-op (§F12).
 */
public final class NpcsHook {

    public record CitizenInfo(UUID id, UUID ownerFactionId, String role, String anchorRef, String kind, String state) {
        public boolean alive() { return !"DEAD".equals(state) && !"QUIT".equals(state); }
        public boolean priest() { return "PRIEST".equalsIgnoreCase(role); }
    }

    private final Logger logger;
    private boolean resolved, ok;
    private Object manager;
    private Method recordsMethod;
    private Method rId, rKind, rRole, rOwnerType, rOwnerId, rAnchor, rState;

    public NpcsHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        resolved = true;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusNpcs");
            if (plugin == null) {
                logger.info("ArgutusNpcs not present - citizen-level faith effects are OFF (factions-only mode, FAITH-SPEC §F12).");
                return false;
            }
            try { manager = plugin.getClass().getMethod("manager").invoke(plugin); }
            catch (NoSuchMethodException e) {
                Field f = plugin.getClass().getDeclaredField("manager");
                f.setAccessible(true);
                manager = f.get(plugin);
            }
            if (manager == null) return false;
            recordsMethod = manager.getClass().getMethod("records");
            Object probe = recordsMethod.invoke(manager);
            if (!(probe instanceof Collection<?> col)) return false;
            Class<?> recClass = null;
            for (Object o : col) { if (o != null) { recClass = o.getClass(); break; } }
            if (recClass == null) { // empty census: resolve record class by name
                recClass = Class.forName("com.argutus.npcs.model.NpcRecord");
            }
            rId = recClass.getMethod("id");
            rKind = recClass.getMethod("kind");
            rRole = recClass.getMethod("role");
            rOwnerType = recClass.getMethod("ownerType");
            rOwnerId = recClass.getMethod("ownerId");
            try { rAnchor = recClass.getMethod("anchorRef"); } catch (NoSuchMethodException ignored) { rAnchor = null; }
            try { rState = recClass.getMethod("state"); } catch (NoSuchMethodException ignored) { rState = null; }
            ok = true;
            logger.info("ArgutusNpcs hooked - citizen faith census live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warning("ArgutusNpcs hook failed (" + e.getMessage() + ") - citizen-level effects OFF (factions-only mode).");
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    /** All citizen records (CITIZEN kind only), empty when the hook is unavailable. */
    public List<CitizenInfo> citizens() {
        List<CitizenInfo> out = new ArrayList<>();
        if (!resolve()) return out;
        try {
            Object all = recordsMethod.invoke(manager);
            if (!(all instanceof Collection<?> col)) return out;
            for (Object rec : col) {
                if (rec == null) continue;
                String kind = String.valueOf(rKind.invoke(rec));
                if (!"CITIZEN".equalsIgnoreCase(kind)) continue;
                UUID ownerFaction = null;
                String ownerType = String.valueOf(rOwnerType.invoke(rec));
                if ("FACTION".equalsIgnoreCase(ownerType)) {
                    try { ownerFaction = UUID.fromString(String.valueOf(rOwnerId.invoke(rec))); }
                    catch (IllegalArgumentException ignored) {}
                }
                out.add(new CitizenInfo((UUID) rId.invoke(rec), ownerFaction,
                        String.valueOf(rRole.invoke(rec)),
                        rAnchor != null ? String.valueOf(rAnchor.invoke(rec)) : "",
                        kind, rState != null ? String.valueOf(rState.invoke(rec)) : "ACTIVE"));
            }
        } catch (ReflectiveOperationException ignored) {}
        return out;
    }
}
