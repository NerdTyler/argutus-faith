package com.argutus.faith.hook;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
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
public final class NpcsHook implements RetryableHook {

    /**
     * Citizen census row. name/race/subrace/entityRef are OPTIONAL record
     * reads (cure rite, ArgutusFaith 1.1.0): when the NPCs record does not
     * expose them they read as "" and citizen cure simply stays disabled.
     * subrace is the ArgutusNPCs record's own subrace field (e.g. VAMPIRE),
     * written back through setCitizenSubrace for the citizen cure.
     */
    public record CitizenInfo(UUID id, UUID ownerFactionId, String role, String anchorRef, String kind, String state,
                              String name, String race, String subrace, String entityRef, boolean injured) {
        public CitizenInfo(UUID id, UUID ownerFactionId, String role, String anchorRef, String kind, String state) {
            this(id, ownerFactionId, role, anchorRef, kind, state, "", "", "", "", false);
        }
        public CitizenInfo(UUID id, UUID ownerFactionId, String role, String anchorRef, String kind, String state,
                           String name, String race, String subrace, String entityRef) {
            this(id, ownerFactionId, role, anchorRef, kind, state, name, race, subrace, entityRef, false);
        }
        /** THE aliveness rule lives in ParityRules.citizenAlive (1.2.5, PD-1/2/3) — this delegates so GUI pickers and manager acts can never drift apart. */
        public boolean alive() { return com.argutus.faith.logic.ParityRules.citizenAlive(state); }
        public boolean priest() { return "PRIEST".equalsIgnoreCase(role); }
        public boolean vampire() { return subrace != null && subrace.toLowerCase().contains("vampir"); }
        public boolean werewolf() { return com.argutus.faith.logic.CureMath.WEREWOLF.equals(curableSubrace()); }
        /** 1.2.18: the citizen's curable subrace ("" | VAMPIRE | WEREWOLF) — the cure rite's eligibility read. */
        public String curableSubrace() { return com.argutus.faith.logic.CureMath.normalizeSubrace(subrace); }
        /** 1.2.18: cure eligibility — the citizen carries EITHER curable subrace. */
        public boolean carriesCurableSubrace() { return !curableSubrace().isEmpty(); }
    }

    private final Logger logger;
    private boolean resolved, ok;
    private Object manager;
    private Method recordsMethod;
    private Method rId, rKind, rRole, rOwnerType, rOwnerId, rAnchor, rState;
    private Method rName, rRace, rSubrace, rEntityRef;
    /** §F14.7 (1.2.12): the citizen injury read (NPCs §66 record injured()) — OPTIONAL like the other enrichment reads; its ABSENCE is load-bearing (NPC officiation stays OFF — Faith will not guess at a priest's fitness). */
    private Method rInjured;

    public NpcsHook(Logger logger) { this.logger = logger; }

    private boolean absentWarned;
    private boolean notReadyWarned;
    private boolean managerObtained;

    private boolean resolve() {
        if (resolved) return ok;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusNpcs");
            if (plugin == null) {
                // Transient (plugin load order) until proven absent: do NOT cache
                // this outcome - a later call must retry. Log once only.
                if (!absentWarned) {
                    absentWarned = true;
                    logger.info("ArgutusNpcs not present (yet) - citizen-level faith effects are OFF (factions-only mode, FAITH-SPEC §F12).");
                }
                return false;
            }
            Object mgrObj = null;
            if (plugin.isEnabled()) {
                try { mgrObj = plugin.getClass().getMethod("manager").invoke(plugin); }
                catch (NoSuchMethodException e) {
                    Field f = plugin.getClass().getDeclaredField("manager");
                    f.setAccessible(true);
                    mgrObj = f.get(plugin);
                }
            }
            if (mgrObj == null) {
                // Enable-order race: ArgutusNpcs loaded but not yet enabled (its
                // manager is built in its onEnable) - TRANSIENT, not a hook
                // failure: return false WITHOUT setting resolved so the next call
                // retries. (1.2.1 fix: 1.2.0 latched this permanently, the same
                // load-order trap as the Factions hook.)
                if (!notReadyWarned) {
                    notReadyWarned = true;
                    logger.info("ArgutusNpcs present but not enabled yet - citizen census hook will retry.");
                }
                return false;
            }
            manager = mgrObj;
            managerObtained = true;
            recordsMethod = manager.getClass().getMethod("records");
            Object probe = recordsMethod.invoke(manager);
            if (!(probe instanceof Collection<?> col)) {
                // Manager live but its census shape is wrong - a genuine
                // signature problem; this outcome IS cached.
                logger.warning("ArgutusNpcs records() did not return a Collection - citizen-level effects OFF (factions-only mode).");
                resolved = true;
                ok = false;
                return false;
            }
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
            try { rName = recClass.getMethod("name"); } catch (NoSuchMethodException ignored) { rName = null; }
            try { rRace = recClass.getMethod("race"); } catch (NoSuchMethodException ignored) { rRace = null; }
            try { rSubrace = recClass.getMethod("subrace"); } catch (NoSuchMethodException ignored) { rSubrace = null; }
            try { rEntityRef = recClass.getMethod("entityRef"); } catch (NoSuchMethodException ignored) { rEntityRef = null; }
            try { rInjured = recClass.getMethod("injured"); } catch (NoSuchMethodException ignored) { rInjured = null; }
            resolved = true;
            ok = true;
            logger.info("ArgutusNpcs hooked - citizen faith census live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (!managerObtained) return false; // raced the enable; transient (audit 1.2.2 census)
            // Genuine failure with a non-null manager in hand (real signature
            // problem) - this outcome IS cached.
            logger.warning("ArgutusNpcs hook failed (" + e.getMessage() + ") - citizen-level effects OFF (factions-only mode).");
            resolved = true;
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusNpcs"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    private static String str(Method m, Object rec) {
        if (m == null || rec == null) return "";
        try {
            Object v = m.invoke(rec);
            return v == null ? "" : String.valueOf(v);
        } catch (ReflectiveOperationException | RuntimeException e) { return ""; }
    }

    private static boolean bool(Method m, Object rec) {
        if (m == null || rec == null) return false;
        try {
            Object v = m.invoke(rec);
            return v instanceof Boolean b && b;
        } catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    /**
     * §F14.7: true when the NPCs build EXPOSES the citizen injury
     * read. NPC officiation requires it — an unexposed read leaves
     * officiation OFF entirely (the manager logs the note), because
     * an injured priest must never be guessed fit to officiate.
     */
    public boolean injuryReadExposed() { return resolve() && rInjured != null; }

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
                        kind, rState != null ? String.valueOf(rState.invoke(rec)) : "ACTIVE",
                        str(rName, rec), str(rRace, rec), str(rSubrace, rec), str(rEntityRef, rec),
                        bool(rInjured, rec)));
            }
        } catch (ReflectiveOperationException ignored) {}
        return out;
    }

    /** One citizen by id (enriched census row), or null when absent / hook unavailable. */
    public CitizenInfo citizenById(UUID id) {
        if (id == null) return null;
        for (CitizenInfo c : citizens()) if (c.id().equals(id)) return c;
        return null;
    }

    private Object rawRecord(UUID id) {
        if (!resolve() || id == null) return null;
        try {
            Object all = recordsMethod.invoke(manager);
            if (!(all instanceof Collection<?> col)) return null;
            for (Object rec : col) {
                if (rec == null) continue;
                if (id.equals(rId.invoke(rec))) return rec;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
        return null;
    }

    /**
     * Write a citizen's subrace on the NPCs record (reflective
     * setSubrace(String)) and persist via the NPCs manager's save()
     * when it exposes one. False on ANY failure — e.g. an NPCs build
     * without the subrace field — which disables citizen cure.
     */
    public boolean setCitizenSubrace(UUID id, String subrace) {
        if (!resolve() || id == null) return false;
        try {
            Object rec = rawRecord(id);
            if (rec == null) return false;
            Method setter;
            try { setter = rec.getClass().getMethod("setSubrace", String.class); }
            catch (NoSuchMethodException e) { return false; }
            setter.invoke(rec, subrace == null ? "" : subrace);
            try { manager.getClass().getMethod("save").invoke(manager); }
            catch (NoSuchMethodException ignored) { /* record mutated in memory; NPCs saves on its own cadence */ }
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    private Method depositPurseMethod; private boolean depositPurseProbed;
    /** 1.2.20: credit a citizen's purse (NPCs depositCitizenPurse). False when absent/refused — caller queues. */
    public boolean depositCitizenPurse(UUID id, double amount) {
        if (!resolve() || id == null || amount <= 0) return false;
        try {
            if (!depositPurseProbed) { depositPurseProbed = true;
                try { depositPurseMethod = manager.getClass().getMethod("depositCitizenPurse", UUID.class, double.class); }
                catch (NoSuchMethodException e) { depositPurseMethod = null; } }
            if (depositPurseMethod == null) return false;
            Object v = depositPurseMethod.invoke(manager, id, amount);
            return Boolean.TRUE.equals(v);
        } catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    /**
     * §F20 (1.2.21): forward a church charter to the NPCs sovereign-
     * founding engine, reflectively —
     * NpcManager.charterTownFaction(UUID, String, String, boolean, boolean)
     * returning a house OK:/FAILED: string. Null = the engine is not
     * present in this NPCs build (or NPCs is absent): the caller
     * refuses honestly and nothing has moved. An invocation failure
     * reads as FAILED with the cause, never as success.
     */
    public String charterTownFaction(UUID actor, String townIdOrName, String govId,
                                     boolean secede, boolean dissolveCompany) {
        if (!resolve() || actor == null) return null;
        try {
            Method m;
            try {
                m = manager.getClass().getMethod("charterTownFaction",
                        UUID.class, String.class, String.class, boolean.class, boolean.class);
            } catch (NoSuchMethodException e) { return null; }
            Object v = m.invoke(manager, actor, townIdOrName, govId, secede, dissolveCompany);
            return v == null ? "FAILED: the NPCs charter engine returned no verdict." : String.valueOf(v);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Throwable cause = e instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null
                    ? ite.getCause() : e;
            logger.warning("ArgutusNpcs charterTownFaction failed: " + cause);
            return "FAILED: the NPCs charter engine errored (" + cause.getMessage() + ") — check the server log; "
                    + "any endowment debit is the engine's to refund via faithCreditEndowment.";
        }
    }

    /**
     * Live location of a citizen: the spawned entity (entityRef parsed
     * as an entity UUID) when present, else the anchorRef location.
     * Null when neither resolves.
     */
    public Location citizenLocation(UUID id) {
        CitizenInfo c = citizenById(id);
        if (c == null) return null;
        if (c.entityRef() != null && !c.entityRef().isBlank()) {
            try {
                Entity e = Bukkit.getEntity(UUID.fromString(c.entityRef().trim()));
                if (e != null) return e.getLocation();
            } catch (IllegalArgumentException ignored) {}
        }
        return parseLocRef(c.anchorRef());
    }

    /** Parse a "world;x;y;z" location ref (temple locRefs and citizen anchors share the format). */
    public static Location parseLocRef(String ref) {
        if (ref == null || ref.isBlank()) return null;
        String[] p = ref.split(";");
        if (p.length < 4) return null;
        World w = Bukkit.getWorld(p[0].trim());
        if (w == null) return null;
        try {
            return new Location(w, Double.parseDouble(p[1].trim()),
                    Double.parseDouble(p[2].trim()), Double.parseDouble(p[3].trim()));
        } catch (NumberFormatException e) { return null; }
    }
}
