package com.argutus.faith.hook;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflective hook into ArgutusFactions (softdepend) — the house pattern
 * copied from ArgutusNpcs/ArgutusCompanies. If Factions is absent,
 * available() is false and every faction-dependent system stays off;
 * ArgutusFaith itself still loads (registry + player faith still work).
 * Resolved API (same as ArgutusNpcs' hook, verified against Factions 1.2.x):
 *   ArgutusFactions#manager() -> FactionManager: factionOf(UUID), byId(UUID),
 *   claimOwnerAt(Location), wars(), factions()
 *   Faction: id(), name(), governmentId(), leader(), claims(), treasury(), ...
 *   TreasuryLedger: balance(), deposit(double), withdraw(double)
 */
public final class FactionsHook implements RetryableHook {

    public record FactionInfo(UUID id, String name, String governmentId, String doctrineId,
                              UUID leader, double treasuryBalance, int claimCount,
                              String compositionStatus, String compositionRace, boolean cursed) {
        public boolean ethnostate() { return "ETHNOSTATE".equalsIgnoreCase(compositionStatus); }
    }

    private final Logger logger;
    private boolean resolved, ok;
    private Object manager;
    private Method factionOfMethod, byIdMethod, claimOwnerAtMethod, warsMethod, allFactionsMethod;
    private Method fId, fName, fGov, fDoctrine, fLeader, fClaims, fTreasury;
    private Method fCompositionStatus, fCompositionRace, fCursedActive;
    private Method tBalance, tDeposit, tWithdraw;

    public FactionsHook(Logger logger) { this.logger = logger; }

    private boolean absentWarned;
    private boolean notReadyWarned;
    private boolean managerObtained;

    private boolean resolve() {
        if (resolved) return ok;
        try {
            Plugin plugin = Bukkit.getPluginManager().getPlugin("ArgutusFactions");
            if (plugin == null) {
                // Transient (plugin load order) until proven absent: do NOT cache
                // this outcome - a later call must retry. Log once only.
                if (!absentWarned) {
                    absentWarned = true;
                    logger.warning("ArgutusFactions not present (yet) - ArgutusFaith faction-dependent systems are OFF "
                            + "(settlement, temples-by-claim, wars). Install ArgutusFactions to enable them.");
                }
                return false;
            }
            // Load-order race (circular softdepend): Factions may be loaded but
            // not yet enabled, so its manager is still null. That is TRANSIENT,
            // not a hook failure - return false WITHOUT setting resolved, so the
            // next call retries once Factions has enabled. (1.2.1 fix, mirroring
            // ArgutusNpcs 1.3.3: 1.2.0 and earlier cached this NPE permanently -
            // "this.manager is null" at Faith's enable, Factions enabling ~1s
            // later - and the hook never recovered for the whole session.)
            Object mgrObj = plugin.isEnabled() ? plugin.getClass().getMethod("manager").invoke(plugin) : null;
            if (mgrObj == null) {
                if (!notReadyWarned) {
                    notReadyWarned = true;
                    logger.info("ArgutusFactions present but not enabled yet - faction hook will retry.");
                }
                return false;
            }
            manager = mgrObj;
            managerObtained = true;
            Class<?> mgr = manager.getClass();
            factionOfMethod = mgr.getMethod("factionOf", UUID.class);
            byIdMethod = mgr.getMethod("byId", UUID.class);
            claimOwnerAtMethod = mgr.getMethod("claimOwnerAt", Location.class);
            try { warsMethod = mgr.getMethod("wars"); } catch (NoSuchMethodException ignored) { warsMethod = null; }
            try { allFactionsMethod = mgr.getMethod("factions"); } catch (NoSuchMethodException ignored) { allFactionsMethod = null; }
            Class<?> factionClass = Class.forName("com.argutus.factions.model.Faction");
            fId = factionClass.getMethod("id");
            fName = factionClass.getMethod("name");
            fGov = factionClass.getMethod("governmentId");
            fDoctrine = factionClass.getMethod("doctrineId");
            fLeader = factionClass.getMethod("leader");
            fClaims = factionClass.getMethod("claims");
            fTreasury = factionClass.getMethod("treasury");
            try { fCompositionStatus = factionClass.getMethod("compositionStatus"); } catch (NoSuchMethodException ignored) {}
            try { fCompositionRace = factionClass.getMethod("compositionRace"); } catch (NoSuchMethodException ignored) {}
            try { fCursedActive = factionClass.getMethod("cursedActive"); } catch (NoSuchMethodException ignored) {}
            resolved = true;
            ok = true;
            logger.info("ArgutusFactions hooked - claims/government/treasury layer live.");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (!managerObtained) return false; // raced the enable; transient (audit 1.2.2 census)
            // Genuine failure with a non-null manager in hand (real signature
            // problem) - this outcome IS cached.
            logger.warning("ArgutusFactions hook failed (" + e.getMessage() + ") - faction-dependent systems OFF.");
            resolved = true;
            ok = false;
            return false;
        }
    }

    public boolean available() { return resolve(); }

    @Override public String hookName() { return "ArgutusFactions"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return resolved && ok; }
    @Override public boolean isHardFailed() { return resolved && !ok; }

    private boolean resolveTreasury(Object faction) {
        if (tBalance != null) return true;
        try {
            Object treasury = fTreasury.invoke(faction);
            if (treasury == null) return false;
            Class<?> ledger = treasury.getClass();
            tBalance = ledger.getMethod("balance");
            tDeposit = ledger.getMethod("deposit", double.class);
            tWithdraw = ledger.getMethod("withdraw", double.class);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }

    private FactionInfo info(Object faction) {
        if (faction == null) return null;
        try {
            double bal = 0;
            if (resolveTreasury(faction)) {
                Object t = fTreasury.invoke(faction);
                bal = ((Number) tBalance.invoke(t)).doubleValue();
            }
            Set<?> claims = (Set<?>) fClaims.invoke(faction);
            return new FactionInfo(
                    (UUID) fId.invoke(faction), (String) fName.invoke(faction),
                    (String) fGov.invoke(faction), (String) fDoctrine.invoke(faction),
                    (UUID) fLeader.invoke(faction), bal, claims == null ? 0 : claims.size(),
                    fCompositionStatus != null ? (String) fCompositionStatus.invoke(faction) : "",
                    fCompositionRace != null ? (String) fCompositionRace.invoke(faction) : null,
                    fCursedActive != null && (Boolean) fCursedActive.invoke(faction));
        } catch (ReflectiveOperationException e) { return null; }
    }

    public FactionInfo factionOf(UUID player) {
        if (!resolve()) return null;
        try { return info(factionOfMethod.invoke(manager, player)); }
        catch (ReflectiveOperationException e) { return null; }
    }

    public FactionInfo byId(UUID factionId) {
        if (!resolve() || factionId == null) return null;
        try { return info(byIdMethod.invoke(manager, factionId)); }
        catch (ReflectiveOperationException e) { return null; }
    }

    public List<FactionInfo> allFactions() {
        if (!available() || allFactionsMethod == null) return List.of();
        try {
            Object all = allFactionsMethod.invoke(manager);
            List<FactionInfo> out = new ArrayList<>();
            if (all instanceof Map<?, ?> map) for (Object f : map.values()) { var i = info(f); if (i != null) out.add(i); }
            else if (all instanceof Collection<?> col) for (Object f : col) { var i = info(f); if (i != null) out.add(i); }
            return out;
        } catch (ReflectiveOperationException e) { return List.of(); }
    }

    public boolean atWarBetween(UUID a, UUID b) {
        if (!available() || warsMethod == null || a == null || b == null) return false;
        try {
            Object wars = warsMethod.invoke(manager);
            if (!(wars instanceof Map<?, ?> map)) return false;
            String x = a.toString(), y = b.toString();
            String key = x.compareTo(y) <= 0 ? x + "|" + y : y + "|" + x;
            return map.containsKey(key);
        } catch (ReflectiveOperationException e) { return false; }
    }

    /** True when the faction is at war with ANY other faction (wars map, pair-keyed). */
    public boolean isAtWar(UUID factionId) {
        if (!available() || warsMethod == null || factionId == null) return false;
        try {
            Object wars = warsMethod.invoke(manager);
            if (!(wars instanceof Map<?, ?> map)) return false;
            String me = factionId.toString();
            for (Object k : map.keySet()) if (String.valueOf(k).contains(me)) return true;
            return false;
        } catch (ReflectiveOperationException e) { return false; }
    }

    public FactionInfo claimOwnerAt(Location loc) {
        if (!resolve() || loc == null) return null;
        try { return info(claimOwnerAtMethod.invoke(manager, loc)); }
        catch (ReflectiveOperationException e) { return null; }
    }

    public double treasuryBalance(UUID factionId) {
        FactionInfo i = byId(factionId);
        return i == null ? 0 : i.treasuryBalance();
    }

    public boolean treasuryDeposit(UUID factionId, double amount) {
        if (!resolve() || amount <= 0) return false;
        try {
            Object faction = byIdMethod.invoke(manager, factionId);
            if (faction == null || !resolveTreasury(faction)) return false;
            tDeposit.invoke(fTreasury.invoke(faction), amount);
            return true;
        } catch (ReflectiveOperationException e) { return false; }
    }

    public boolean treasuryWithdraw(UUID factionId, double amount) {
        if (!resolve() || amount <= 0) return false;
        try {
            Object faction = byIdMethod.invoke(manager, factionId);
            if (faction == null || !resolveTreasury(faction)) return false;
            Object t = fTreasury.invoke(faction);
            if (((Number) tBalance.invoke(t)).doubleValue() < amount) return false;
            Object result = tWithdraw.invoke(t, amount);
            return !(result instanceof Boolean b) || b;
        } catch (ReflectiveOperationException e) { return false; }
    }
}
