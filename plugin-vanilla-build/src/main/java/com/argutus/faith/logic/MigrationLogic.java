package com.argutus.faith.logic;

import com.argutus.faith.model.FactionSettlement;
import com.argutus.faith.store.FaithData;

import java.util.UUID;

/**
 * First-run / first-sight migration (FAITH-SPEC §F12, Tyler requirement).
 * Any faction seen with no settlement record becomes settlementPending;
 * a Theocracy that has NEVER held a state faith carries the founding
 * privilege (AVAILABLE) — this one rule unifies pre-patch factions,
 * government conversions and fresh creations. Idempotent by construction.
 */
public final class MigrationLogic {
    private MigrationLogic() {}

    /** Returns true when a NEW record was created. Safe to call repeatedly. */
    public static boolean ensureRecord(FaithData data, UUID factionId, String governmentId, long now) {
        FactionSettlement existing = data.settlement(factionId);
        if (existing == null) {
            FactionSettlement s = new FactionSettlement(factionId);
            s.setSettlementPending(true);
            s.setTheocracyPrivilege(SwitchGate.isTheocracy(governmentId) ? "AVAILABLE" : "NONE");
            s.addHistory(now + "|SETTLEMENT_PENDING (first seen; government=" + (governmentId == null ? "?" : governmentId) + ")");
            data.settlements.put(factionId, s);
            return true;
        }
        // Conversion case: an existing record, now a Theocracy, never held a faith -> privilege appears.
        if (SwitchGate.isTheocracy(governmentId) && existing.neverHeldStateFaith()
                && "NONE".equals(existing.theocracyPrivilege())) {
            existing.setTheocracyPrivilege("AVAILABLE");
            existing.addHistory(now + "|THEOCRACY_PRIVILEGE_GRANTED (converted; never held a state faith)");
        }
        return false;
    }

    /** Choosing adopt / none / found resolves the pending settlement (§F12). */
    public static void resolvePending(FactionSettlement s, String how, long now) {
        if (s == null) return;
        s.setSettlementPending(false);
        s.setResolvedAt(now); // 1.2.16: the shard merge's both-resolved rule reads this stamp
        s.addHistory(now + "|SETTLEMENT_RESOLVED via " + how);
    }

    /** Using the privilege (found free, or adopt) consumes it exactly once. */
    public static boolean consumePrivilege(FactionSettlement s, long now) {
        if (s == null || !"AVAILABLE".equals(s.theocracyPrivilege())) return false;
        s.setTheocracyPrivilege("CONSUMED");
        s.addHistory(now + "|THEOCRACY_PRIVILEGE_CONSUMED");
        return true;
    }

    public static boolean privilegeUsable(FactionSettlement s, String governmentId) {
        return s != null && SwitchGate.isTheocracy(governmentId)
                && "AVAILABLE".equals(s.theocracyPrivilege()) && s.neverHeldStateFaith();
    }
}
