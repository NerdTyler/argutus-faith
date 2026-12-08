package com.argutus.faith.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusRaces (softdepend), house pattern — used
 * for the CURE RITE. Resolution is defensive: the plugin
 * main class exposes getRaceManager() -> RaceManager with
 * isVampire(UUID) / vampireSinceMillis(UUID) / cureVampire(UUID) /
 * noteFailedCure(UUID). Any failure (plugin absent, manager missing,
 * required methods missing) = hook unavailable and the cure feature
 * is OFF with a console note; the rest of ArgutusFaith runs unchanged.
 * Optional methods (vampireSinceMillis / noteFailedCure) degrade
 * individually: no onset read = age unknown, no note = no softening.
 */
public final class RacesHook implements RetryableHook {

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned;
    private Object raceManager;
    private Method isVampireMethod, vampireSinceMethod, cureVampireMethod, noteFailedMethod;
    private Method restoreVampireMethod, setBlessingMethod;
    // §F14 (1.2.12) additive seams — EACH resolved in its own try/catch
    // like restoreVampire, each degrading alone: no history seam ->
    // backfill rung 4 falls to the rung-5 fallback; no hasRace -> the
    // bestowal pre-check is skipped and the seam decides; no
    // bestowVampire -> bestowal is OFF (console note) with the cure
    // gates and everything else unaffected.
    private Method hasHistoryMethod, hasRaceMethod, bestowMethod, lineageTurningMethod, raceNameMethod;
    // 1.2.18 WEREWOLF cure parity — additive generic-subrace seams, EACH
    // resolved in its own try/catch and degrading alone (the §F14 pattern):
    // getSubrace(UUID) already exists on shipped Races (returns its Subrace
    // enum; String.valueOf gives VAMPIRE / WEREWOLF) and is the primary
    // eligibility read. The werewolf-specific and generic cure/since/restore
    // seams are OPTIONAL: a Races build without them still cures vampires
    // through the legacy seams, and a werewolf cure on such a build fails
    // clean (refund + refusal) rather than stripping the wrong thing.
    private Method getSubraceMethod, subraceSinceMethod, cureSubraceMethod;
    private Method isWerewolfMethod, werewolfSinceMethod, cureWerewolfMethod, restoreWerewolfMethod, restoreSubraceMethod;
    private boolean werewolfSeamAbsenceNoted;
    private boolean bestowAbsenceNoted;

    public RacesHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (resolved) return ok;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusRaces");
            if (plugin == null) {
                // Transient until proven absent (audit 1.2.2, HIGH-1 census):
                // do NOT latch \u2014 a later call / the retry driver retries.
                if (!absentWarned) {
                    absentWarned = true;
                    logger.info("ArgutusRaces not present (yet) - vampire CURE RITE is OFF until it appears (the rest of ArgutusFaith is unaffected).");
                }
                return false;
            }
            if (!plugin.isEnabled()) {
                // MED-6c: still enabling \u2014 probing now can throw out of a
                // half-built main class. TRANSIENT: never latch, never probe.
                if (!notReadyWarned) {
                    notReadyWarned = true;
                    logger.info("ArgutusRaces present but not enabled yet - cure hook will retry.");
                }
                return false;
            }
            Object mgr = null;
            try { mgr = plugin.getClass().getMethod("getRaceManager").invoke(plugin); }
            catch (NoSuchMethodException e) {
                try { mgr = plugin.getClass().getMethod("manager").invoke(plugin); }
                catch (NoSuchMethodException e2) {
                    Field f = plugin.getClass().getDeclaredField("raceManager");
                    f.setAccessible(true);
                    mgr = f.get(plugin);
                }
            }
            if (mgr == null) {
                // Enable-order race: ArgutusRaces exists but has not finished
                // enabling (its manager is built in onEnable). Do NOT latch —
                // the next call retries, and by then the manager exists.
                logger.fine("ArgutusRaces RaceManager not ready yet - cure hook retries on next use.");
                return false;
            }
            raceManager = mgr;
            Class<?> mc = mgr.getClass();
            isVampireMethod = mc.getMethod("isVampire", UUID.class);
            cureVampireMethod = mc.getMethod("cureVampire", UUID.class);
            try { vampireSinceMethod = mc.getMethod("vampireSinceMillis", UUID.class); }
            catch (NoSuchMethodException ignored) { vampireSinceMethod = null; }
            try { noteFailedMethod = mc.getMethod("noteFailedCure", UUID.class); }
            catch (NoSuchMethodException ignored) { noteFailedMethod = null; }
            // §F13.7 R49 FULL RELAPSE seam (Races pass): restore the VAMPIRE subrace in full.
            try { restoreVampireMethod = mc.getMethod("restoreVampire", UUID.class); }
            catch (NoSuchMethodException ignored) { restoreVampireMethod = null; }
            // Blessing seam (Races SPEC Door 3): Races may mirror the blessing state itself;
            // Faith remains the owner — this optional push keeps a Races-side cache honest.
            try { setBlessingMethod = mc.getMethod("setBlessedUntil", UUID.class, long.class); }
            catch (NoSuchMethodException ignored) { setBlessingMethod = null; }
            // §F14 seams (1.2.12) — additive only, own try/catch each.
            try { hasHistoryMethod = mc.getMethod("hasVampireHistory", UUID.class); }
            catch (NoSuchMethodException ignored) { hasHistoryMethod = null; }
            try { hasRaceMethod = mc.getMethod("hasRace", UUID.class); }
            catch (NoSuchMethodException ignored) { hasRaceMethod = null; }
            try { bestowMethod = mc.getMethod("bestowVampire", UUID.class, UUID.class); }
            catch (NoSuchMethodException ignored) { bestowMethod = null; }
            try { lineageTurningMethod = mc.getMethod("lineageTurningMillis", UUID.class); }
            catch (NoSuchMethodException ignored) { lineageTurningMethod = null; }
            try { raceNameMethod = mc.getMethod("raceName", UUID.class); }
            catch (NoSuchMethodException ignored) { raceNameMethod = null; }
            // 1.2.18 generic-subrace seams — additive only, own try/catch each.
            try { getSubraceMethod = mc.getMethod("getSubrace", UUID.class); }
            catch (NoSuchMethodException ignored) { getSubraceMethod = null; }
            try { subraceSinceMethod = mc.getMethod("subraceSinceMillis", UUID.class); }
            catch (NoSuchMethodException ignored) { subraceSinceMethod = null; }
            try { cureSubraceMethod = mc.getMethod("cureSubrace", UUID.class); }
            catch (NoSuchMethodException ignored) { cureSubraceMethod = null; }
            try { isWerewolfMethod = mc.getMethod("isWerewolf", UUID.class); }
            catch (NoSuchMethodException ignored) { isWerewolfMethod = null; }
            try { werewolfSinceMethod = mc.getMethod("werewolfSinceMillis", UUID.class); }
            catch (NoSuchMethodException ignored) { werewolfSinceMethod = null; }
            try { cureWerewolfMethod = mc.getMethod("cureWerewolf", UUID.class); }
            catch (NoSuchMethodException ignored) { cureWerewolfMethod = null; }
            try { restoreWerewolfMethod = mc.getMethod("restoreWerewolf", UUID.class); }
            catch (NoSuchMethodException ignored) { restoreWerewolfMethod = null; }
            try { restoreSubraceMethod = mc.getMethod("restoreSubrace", UUID.class, String.class); }
            catch (NoSuchMethodException ignored) { restoreSubraceMethod = null; }
            if (getSubraceMethod != null && cureWerewolfMethod == null && cureSubraceMethod == null && !werewolfSeamAbsenceNoted) {
                werewolfSeamAbsenceNoted = true;
                logger.info("ArgutusRaces exposes getSubrace but no cureWerewolf(UUID)/cureSubrace(UUID) - WEREWOLF cures will "
                        + "refuse clean (offering refunded) until the Races cure seam lands; vampire cures are unaffected.");
            }
            if (bestowMethod == null && !bestowAbsenceNoted) {
                bestowAbsenceNoted = true;
                logger.info("ArgutusRaces does not expose bestowVampire(UUID, UUID) - BESTOWAL is OFF "
                        + "(the §F14 cure gates, blessing law, ward and urging are unaffected).");
            }
            ok = true;
            resolved = true;
            logger.info("ArgutusRaces hooked - cure rite live (vampire + werewolf, 1.2.18).");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            // MED-6c: an exception while Races is still enabling is
            // TRANSIENT (no latch); only a failure against an ENABLED
            // Races with its manager in hand is a genuine failure.
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusRaces");
            if (plugin == null || !plugin.isEnabled()) {
                logger.fine("ArgutusRaces hook probe raced its enable (" + e.getMessage() + ") - retries on next use.");
                return false;
            }
            logger.warning("ArgutusRaces hook failed (" + e.getMessage() + ") - vampire CURE RITE is OFF.");
            resolved = true;
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusRaces"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    public boolean isVampire(UUID uuid) {
        if (!resolve() || uuid == null) return false;
        try {
            Object r = isVampireMethod.invoke(raceManager, uuid);
            return r instanceof Boolean b && b;
        } catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    /** Epoch millis the player became a vampire; 0 when not a vampire or the read is unavailable. */
    public long vampireSinceMillis(UUID uuid) {
        if (!resolve() || uuid == null || vampireSinceMethod == null) return 0;
        try {
            Object r = vampireSinceMethod.invoke(raceManager, uuid);
            return r instanceof Number n ? n.longValue() : 0;
        } catch (ReflectiveOperationException | RuntimeException e) { return 0; }
    }

    /** Removes the vampire subrace server-side; false when not a vampire or the call failed. */
    public boolean cureVampire(UUID uuid) {
        if (!resolve() || uuid == null) return false;
        try {
            Object r = cureVampireMethod.invoke(raceManager, uuid);
            return r instanceof Boolean b && b;
        } catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    /** Races-side partial effect of a failed rite (sunlight softens for a time). No-op when unsupported. */
    public void noteFailedCure(UUID uuid) {
        if (!resolve() || uuid == null || noteFailedMethod == null) return;
        try { noteFailedMethod.invoke(raceManager, uuid); }
        catch (ReflectiveOperationException | RuntimeException ignored) {}
    }

    /** True when the Races build exposes the FULL RELAPSE restore seam (restoreVampire). */
    public boolean relapseRestoreSupported() { return resolve() && restoreVampireMethod != null; }

    /**
     * R49 FULL RELAPSE: restore the VAMPIRE subrace in full (§F13.7 stage 4).
     * False when the Races build does not (yet) expose restoreVampire(UUID) —
     * the caller records the relapse as landed-pending so the Races pass can
     * apply it; Faith never fakes the subrace itself.
     */
    public boolean restoreVampire(UUID uuid) {
        if (!resolve() || uuid == null || restoreVampireMethod == null) return false;
        try {
            Object r = restoreVampireMethod.invoke(raceManager, uuid);
            return !(r instanceof Boolean b) || b;
        } catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    /**
     * §F14 backfill rung 4: does the person carry a vampire LINEAGE
     * record (the sire-line history Races keeps, surviving a cure)?
     * null when the seam is unavailable — the ladder then falls to
     * the rung-5 fallback; it never guesses.
     */
    public Boolean hasVampireHistory(UUID uuid) {
        if (!resolve() || uuid == null || hasHistoryMethod == null) return null;
        try {
            Object r = hasHistoryMethod.invoke(raceManager, uuid);
            return r instanceof Boolean b ? b : null;
        } catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }

    /** §F14 backfill rung 4: the lineage's datable turning instant (epoch millis); 0 when none is datable or the read is unavailable. */
    public long lineageTurningMillis(UUID uuid) {
        if (!resolve() || uuid == null || lineageTurningMethod == null) return 0;
        try {
            Object r = lineageTurningMethod.invoke(raceManager, uuid);
            return r instanceof Number n ? n.longValue() : 0;
        } catch (ReflectiveOperationException | RuntimeException e) { return 0; }
    }

    /**
     * §F14 bestowal pre-check (optional): does the recipient carry a
     * base race at all? null when the seam is unavailable — the
     * pre-check is then skipped and the bestow seam itself decides.
     */
    public Boolean hasRace(UUID uuid) {
        if (!resolve() || uuid == null || hasRaceMethod == null) return null;
        try {
            Object r = hasRaceMethod.invoke(raceManager, uuid);
            return r instanceof Boolean b ? b : null;
        } catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }

    /** True when the Races build exposes the §F14 bestowal seam. False = bestowal OFF, everything else unaffected. */
    public boolean bestowalSupported() { return resolve() && bestowMethod != null; }

    /**
     * §F14 BESTOWAL: the Races-side grant door for the temple rite —
     * the seam refuses (false) for an already-vampire / raceless /
     * mid-turning / blessed recipient or a sire who cannot pay, and
     * otherwise pays the sire's costs and grants through the one
     * door with the officiant recorded as sire. False when the seam
     * is absent — the caller refunds and reports the rite failed.
     */
    public boolean bestowVampire(UUID recipient, UUID sire) {
        if (!resolve() || recipient == null || sire == null || bestowMethod == null) return false;
        try {
            Object r = bestowMethod.invoke(raceManager, recipient, sire);
            return r instanceof Boolean b && b;
        } catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    /** The recipient's base race display name for the consent disclosure; "" when the read is unavailable (the disclosure then speaks generically). */
    public String raceDisplayName(UUID uuid) {
        if (!resolve() || uuid == null || raceNameMethod == null) return "";
        try {
            Object r = raceNameMethod.invoke(raceManager, uuid);
            return r == null ? "" : String.valueOf(r);
        } catch (ReflectiveOperationException | RuntimeException e) { return ""; }
    }

    // ------------------------------------------------------------ 1.2.18: curable-subrace API

    /**
     * The player's curable subrace as Races reports it: "VAMPIRE",
     * "WEREWOLF", or "" (none / unreadable). Primary read is the
     * shipped getSubrace(UUID) seam (its Subrace enum name); the
     * legacy isVampire and the optional isWerewolf seams are the
     * fallbacks, in that order — a Races build predating getSubrace
     * still reports vampires exactly as before.
     */
    public String curableSubraceOf(UUID uuid) {
        if (!resolve() || uuid == null) return "";
        if (getSubraceMethod != null) {
            try {
                Object r = getSubraceMethod.invoke(raceManager, uuid);
                String n = com.argutus.faith.logic.CureMath.normalizeSubrace(r == null ? null : String.valueOf(r));
                if (!n.isEmpty()) return n;
                // An explicit non-curable read from the primary seam is authoritative
                // only when the enum read succeeded; fall through to the legacy
                // checks so a null subrace + legacy vampire flag can never disagree.
                if (r != null) return "";
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        }
        if (isVampire(uuid)) return com.argutus.faith.logic.CureMath.VAMPIRE;
        if (isWerewolfMethod != null) {
            try {
                Object r = isWerewolfMethod.invoke(raceManager, uuid);
                if (r instanceof Boolean b && b) return com.argutus.faith.logic.CureMath.WEREWOLF;
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        }
        return "";
    }

    /** Cure eligibility (1.2.18): the player carries EITHER curable subrace. */
    public boolean carriesCurableSubrace(UUID uuid) { return !curableSubraceOf(uuid).isEmpty(); }

    public boolean isWerewolf(UUID uuid) {
        return com.argutus.faith.logic.CureMath.WEREWOLF.equals(curableSubraceOf(uuid));
    }

    /**
     * Epoch millis the player took on the given curable subrace; 0 when
     * unknown / not carried / unreadable. Generic seam first, then the
     * per-subrace seam (vampireSinceMillis / werewolfSinceMillis). A
     * werewolf on a Races build without a since seam reads 0 — the
     * manager's standing rule treats an unknown onset as ancient
     * (CATHEDRAL tier), exactly as it always has for vampires.
     */
    public long curableSubraceSinceMillis(UUID uuid, String subrace) {
        if (!resolve() || uuid == null) return 0;
        if (subraceSinceMethod != null) {
            try {
                Object r = subraceSinceMethod.invoke(raceManager, uuid);
                if (r instanceof Number n) return n.longValue();
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        }
        if (com.argutus.faith.logic.CureMath.WEREWOLF.equals(subrace)) {
            if (werewolfSinceMethod == null) return 0;
            try {
                Object r = werewolfSinceMethod.invoke(raceManager, uuid);
                return r instanceof Number n ? n.longValue() : 0;
            } catch (ReflectiveOperationException | RuntimeException e) { return 0; }
        }
        return vampireSinceMillis(uuid);
    }

    /**
     * Strip the player's curable subrace, reverting them to their base
     * race — the 1.2.18 generalization of cureVampire. Generic
     * cureSubrace(UUID) seam first; then the per-subrace seam
     * (cureVampire for VAMPIRE, cureWerewolf for WEREWOLF). False when
     * the target carries no curable subrace, the needed seam is absent,
     * or the call failed — the manager refunds and reports the rite
     * could not lift the curse.
     */
    public boolean cureCurableSubrace(UUID uuid) {
        String subrace = curableSubraceOf(uuid);
        if (subrace.isEmpty()) return false;
        if (cureSubraceMethod != null) {
            try {
                Object r = cureSubraceMethod.invoke(raceManager, uuid);
                return r instanceof Boolean b && b;
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        }
        if (com.argutus.faith.logic.CureMath.VAMPIRE.equals(subrace)) return cureVampire(uuid);
        if (cureWerewolfMethod == null) return false;
        try {
            Object r = cureWerewolfMethod.invoke(raceManager, uuid);
            return r instanceof Boolean b && b;
        } catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    /** True when the Races build can restore the given subrace after a FULL RELAPSE (generic or per-subrace seam). */
    public boolean relapseRestoreSupportedFor(String subrace) {
        if (!resolve()) return false;
        if (restoreSubraceMethod != null) return true;
        return com.argutus.faith.logic.CureMath.WEREWOLF.equals(
                com.argutus.faith.logic.CureMath.normalizeSubrace(subrace))
                ? restoreWerewolfMethod != null : restoreVampireMethod != null;
    }

    /**
     * FULL RELAPSE restore for the subrace that was cured (1.2.18):
     * generic restoreSubrace(UUID, String) first, then restoreWerewolf
     * / restoreVampire per subrace. False when the seam is absent —
     * the caller records the relapse as landed-pending, exactly as a
     * vampire relapse on a seam-less build always has.
     */
    public boolean restoreCurableSubrace(UUID uuid, String subrace) {
        if (!resolve() || uuid == null) return false;
        String n = com.argutus.faith.logic.CureMath.normalizeSubrace(subrace);
        if (restoreSubraceMethod != null) {
            try {
                Object r = restoreSubraceMethod.invoke(raceManager, uuid, n);
                return !(r instanceof Boolean b) || b;
            } catch (ReflectiveOperationException | RuntimeException ignored) {}
        }
        if (com.argutus.faith.logic.CureMath.WEREWOLF.equals(n)) {
            if (restoreWerewolfMethod == null) return false;
            try {
                Object r = restoreWerewolfMethod.invoke(raceManager, uuid);
                return !(r instanceof Boolean b) || b;
            } catch (ReflectiveOperationException | RuntimeException e) { return false; }
        }
        return restoreVampire(uuid);
    }

    /** Optional push of the blessing state to a Races-side cache. No-op when unsupported. */
    public void setBlessedUntil(UUID uuid, long untilMillis) {
        if (!resolve() || uuid == null || setBlessingMethod == null) return;
        try { setBlessingMethod.invoke(raceManager, uuid, untilMillis); }
        catch (ReflectiveOperationException | RuntimeException ignored) {}
    }
}
