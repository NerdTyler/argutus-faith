package com.argutus.faith.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective READ-ONLY hook into ArgutusSorcery (softdepend), house
 * pattern — used ONLY by the §F18.2 doctrinal-compliance beat.
 * Faith reads Sorcery's PUBLISHED state and never writes it:
 *   ArgutusSorcery#shrineStore() -> ShrineStore#all() ->
 *   ShrineRecord PUBLIC FIELDS {id, religionId, corruption,
 *   leaderUuid, stance} — a Faith temple's shrine id is
 *   "faith:<religionId>@<world>:<blockX>:<blockZ>", built by
 *   Sorcery's ShrineManager.syncFromFaith from the temple's locRef
 *   ("world;x;y;z"), so Faith constructs the same key from its own
 *   registry record.
 *   ArgutusSorcery#peekRecord(UUID) -> PlayerRecord#effectiveWarp()
 *   / #stickyWarp (public) — the shrine leader's Warp.
 * Any failure (plugin absent, signature drift) = hook unavailable:
 * the compliance beat then sees NO Sorcery causes and churches hold
 * their recorded standing; the rest of ArgutusFaith is unaffected.
 */
public final class SorceryHook implements RetryableHook {

    private final Logger logger;
    private boolean resolved, ok;
    private boolean absentWarned, notReadyWarned, signatureFailed;
    private Object sorceryPlugin;
    private Method shrineStoreMethod, storeAllMethod, peekRecordMethod;
    private Field recId, recReligionId, recCorruption, recLeaderUuid;
    private Method recEffectiveWarp, recStickyWarp;

    public SorceryHook(Logger logger) { this.logger = logger; }

    private boolean resolve() {
        if (signatureFailed) return false;
        if (resolved) return ok;
        Plugin p = Bukkit.getPluginManager().getPlugin("ArgutusSorcery");
        if (p == null) {
            if (!absentWarned) {
                absentWarned = true;
                logger.info("ArgutusSorcery not present (yet) - doctrinal-compliance Sorcery causes are unseen until it appears (the rest of ArgutusFaith is unaffected).");
            }
            return false;
        }
        if (!p.isEnabled()) {
            if (!notReadyWarned) {
                notReadyWarned = true;
                logger.info("ArgutusSorcery present but not enabled yet - Sorcery hook will retry.");
            }
            return false;
        }
        try {
            Method store = p.getClass().getMethod("shrineStore");
            Object shrineStore = store.invoke(p);
            if (shrineStore == null) return false; // mid-enable: transient, retry
            Method all = shrineStore.getClass().getMethod("all");
            Class<?> recClass = Class.forName("com.argutus.sorcery.model.ShrineRecord");
            Field id = recClass.getField("id");
            Field religionId = recClass.getField("religionId");
            Field corruption = recClass.getField("corruption");
            Field leaderUuid = recClass.getField("leaderUuid");
            Method peek = null;
            try { peek = p.getClass().getMethod("peekRecord", UUID.class); } catch (NoSuchMethodException ignored) {}
            this.sorceryPlugin = p;
            this.shrineStoreMethod = store; this.storeAllMethod = all;
            this.recId = id; this.recReligionId = religionId;
            this.recCorruption = corruption; this.recLeaderUuid = leaderUuid;
            this.peekRecordMethod = peek;
            this.resolved = true; this.ok = true;
            return true;
        } catch (NoSuchMethodException | NoSuchFieldException | ClassNotFoundException e) {
            signatureFailed = true;
            logger.warning("ArgutusSorcery present but its published shrine state was not found - doctrinal-compliance Sorcery causes are OFF.");
            return false;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false; // transient: retry on next use
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusSorcery"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return signatureFailed; }

    /** The shrine id Sorcery's sync builds for a Faith temple: "faith:<religionId>@<world>:<blockX>:<blockZ>" from the temple locRef "world;x;y;z". */
    public static String shrineIdFor(String religionId, String locRef) {
        if (religionId == null || locRef == null) return null;
        String[] parts = locRef.split(";");
        if (parts.length != 4) return null;
        try {
            int x = (int) Double.parseDouble(parts[1]);
            int z = (int) Double.parseDouble(parts[3]);
            return "faith:" + religionId + "@" + parts[0] + ":" + x + ":" + z;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Object shrineRecord(String religionId, String locRef) {
        if (!resolve()) return null;
        String id = shrineIdFor(religionId, locRef);
        if (id == null) return null;
        try {
            Object store = shrineStoreMethod.invoke(sorceryPlugin);
            Object all = storeAllMethod.invoke(store);
            if (!(all instanceof Collection<?> col)) return null;
            for (Object r : col)
                if (id.equals(recId.get(r))) return r;
            return null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** The shrine's recorded corruption (Sorcery's 0-1000 ledger), or null when the seam is dark / no shrine record exists. */
    public Integer shrineCorruption(String religionId, String locRef) {
        Object r = shrineRecord(religionId, locRef);
        if (r == null) return null;
        try { return recCorruption.getInt(r); }
        catch (ReflectiveOperationException | RuntimeException e) { return null; }
    }

    /** The shrine's recorded leader (the top-down rite performer, Sorcery §6.1 door b), or "" when none / seam dark. */
    public String shrineLeaderUuid(String religionId, String locRef) {
        Object r = shrineRecord(religionId, locRef);
        if (r == null) return "";
        try { Object v = recLeaderUuid.get(r); return v == null ? "" : v.toString(); }
        catch (ReflectiveOperationException | RuntimeException e) { return ""; }
    }

    /** A player's Effective Warp via Sorcery's published peekRecord, or null when unreadable (offline-never-loaded or seam dark). */
    public Integer effectiveWarp(UUID playerId) {
        if (!resolve() || peekRecordMethod == null || playerId == null) return null;
        try {
            Object rec = peekRecordMethod.invoke(sorceryPlugin, playerId);
            if (rec == null) return null;
            if (recEffectiveWarp == null) recEffectiveWarp = rec.getClass().getMethod("effectiveWarp");
            Object v = recEffectiveWarp.invoke(rec);
            return v instanceof Number n ? n.intValue() : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
}
