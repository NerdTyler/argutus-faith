package com.argutus.faith.logic;

import com.argutus.faith.model.FactionSettlement;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 1.2.16 (§F15 settlement shards): the SettlementMerge arbitration rules. */
class SettlementMergeTest {
    private static final UUID F = UUID.fromString("d9787768-e078-4fbb-bbe0-6082dcfc892f");

    private static FactionSettlement pending(UUID f, String... history) {
        FactionSettlement s = new FactionSettlement(f);
        s.setSettlementPending(true);
        for (String h : history) s.addHistory(h);
        return s;
    }

    private static FactionSettlement resolved(UUID f, String faith, long resolvedAt, String... history) {
        FactionSettlement s = new FactionSettlement(f);
        s.setSettlementPending(false);
        s.setStateFaith(faith);
        s.setResolvedAt(resolvedAt);
        for (String h : history) s.addHistory(h);
        return s;
    }

    @Test void carryOverLocalOnlyAndShardOnly() {
        FactionSettlement local = pending(F, "100|SETTLEMENT_PENDING (first seen)");
        var out = SettlementMerge.merge(local, null);
        assertEquals(SettlementMerge.Rule.CARRY_LOCAL_ONLY, out.rule());
        assertEquals("LOCAL", out.winnerSide());
        assertTrue(out.winner().settlementPending());
        var out2 = SettlementMerge.merge(null, local);
        assertEquals(SettlementMerge.Rule.CARRY_SHARD_ONLY, out2.rule());
        assertEquals("SHARD", out2.winnerSide());
    }

    @Test void resolvedBeatsPending_localResolved() {
        // The live d9787768 shape: vanilla RESOLVED via ADOPT, hybrid stale PENDING.
        FactionSettlement local = resolved(F, "CULT_OF_STATE:d9787768-e078-4fbb-bbe0-6082dcfc892f", 0,
                "100|SETTLEMENT_PENDING (first seen)", "5000|SETTLEMENT_RESOLVED via ADOPT");
        local.setLastSwitchAt(5000);
        FactionSettlement shard = pending(F, "100|SETTLEMENT_PENDING (first seen)");
        var out = SettlementMerge.merge(local, shard);
        assertEquals(SettlementMerge.Rule.RESOLVED_BEATS_PENDING, out.rule());
        assertFalse(out.conflict());
        assertEquals("LOCAL", out.winnerSide());
        assertFalse(out.winner().settlementPending());
        assertEquals("CULT_OF_STATE:d9787768-e078-4fbb-bbe0-6082dcfc892f", out.winner().stateFaith());
    }

    @Test void resolvedBeatsPending_shardResolved() {
        FactionSettlement local = pending(F, "100|SETTLEMENT_PENDING (first seen)");
        FactionSettlement shard = resolved(F, "the_church_of_resurection", 9000,
                "100|SETTLEMENT_PENDING (first seen)", "9000|SETTLEMENT_RESOLVED via ADOPT");
        var out = SettlementMerge.merge(local, shard);
        assertEquals(SettlementMerge.Rule.RESOLVED_BEATS_PENDING, out.rule());
        assertEquals("SHARD", out.winnerSide());
        assertEquals("the_church_of_resurection", out.winner().stateFaith());
    }

    @Test void bothResolvedConflict_laterResolutionWins() {
        FactionSettlement local = resolved(F, "faith_a", 9000, "9000|SETTLEMENT_RESOLVED via ADOPT");
        FactionSettlement shard = resolved(F, "faith_b", 5000, "5000|SETTLEMENT_RESOLVED via ADOPT");
        var out = SettlementMerge.merge(local, shard);
        assertTrue(out.conflict());
        assertEquals(SettlementMerge.Rule.BOTH_RESOLVED_CONFLICT_LATER_RESOLUTION, out.rule());
        assertEquals("faith_a", out.winner().stateFaith());
        // Reversed: the shard's resolution is the later one.
        var out2 = SettlementMerge.merge(shard, local);
        assertTrue(out2.conflict());
        assertEquals("SHARD", out2.winnerSide());
        assertEquals("faith_a", out2.winner().stateFaith());
    }

    @Test void bothResolvedConflict_noTimestampEvidence_shardStands() {
        FactionSettlement local = resolved(F, "faith_a", 0);
        FactionSettlement shard = resolved(F, "faith_b", 0);
        var out = SettlementMerge.merge(local, shard);
        assertTrue(out.conflict());
        assertEquals(SettlementMerge.Rule.BOTH_RESOLVED_CONFLICT_KEEP_SHARD, out.rule());
        assertEquals("faith_b", out.winner().stateFaith());
    }

    @Test void bothResolvedConflict_timestampFromHistoryWhenNoStamp() {
        // Pre-1.2.16 records carry no resolved-at stamp: the SETTLEMENT_RESOLVED
        // history line is the evidence (the live vanilla d9787768 shape).
        FactionSettlement local = resolved(F, "faith_a", 0, "7000|SETTLEMENT_RESOLVED via ADOPT");
        FactionSettlement shard = resolved(F, "faith_b", 0, "3000|SETTLEMENT_RESOLVED via FOUND");
        assertEquals(7000, local.resolutionTimestamp());
        var out = SettlementMerge.merge(local, shard);
        assertTrue(out.conflict());
        assertEquals("faith_a", out.winner().stateFaith());
    }

    @Test void bothPending_shardStands() {
        FactionSettlement local = pending(F, "100|SETTLEMENT_PENDING (first seen; government=fascist)");
        FactionSettlement shard = pending(F, "100|SETTLEMENT_PENDING (first seen; government=fascist)");
        shard.setTheocracyPrivilege("AVAILABLE");
        var out = SettlementMerge.merge(local, shard);
        assertEquals(SettlementMerge.Rule.BOTH_PENDING_KEEP_SHARD, out.rule());
        assertEquals("AVAILABLE", out.winner().theocracyPrivilege());
        assertTrue(out.winner().settlementPending());
    }

    @Test void historyUnion_sortedAndDeduped() {
        FactionSettlement local = resolved(F, "faith_a", 5000,
                "100|SETTLEMENT_PENDING (first seen)", "5000|SETTLEMENT_RESOLVED via ADOPT", "6000|SWITCH <none> -> faith_a via ADOPT");
        FactionSettlement shard = pending(F,
                "100|SETTLEMENT_PENDING (first seen)", "200|THEOCRACY_PRIVILEGE_GRANTED (converted)");
        var out = SettlementMerge.merge(local, shard);
        assertEquals(List.of(
                "100|SETTLEMENT_PENDING (first seen)",
                "200|THEOCRACY_PRIVILEGE_GRANTED (converted)",
                "5000|SETTLEMENT_RESOLVED via ADOPT",
                "6000|SWITCH <none> -> faith_a via ADOPT"), out.winner().history());
        // Inputs are not mutated by the merge.
        assertEquals(3, local.history().size());
        assertEquals(2, shard.history().size());
    }

    @Test void identicalRecords_shortCircuit() {
        FactionSettlement a = resolved(F, "faith_a", 5000, "5000|SETTLEMENT_RESOLVED via ADOPT");
        FactionSettlement b = resolved(F, "faith_a", 5000, "5000|SETTLEMENT_RESOLVED via ADOPT");
        // resolved-at is envelope-adjacent (not in toMap) — set both via registry maps to be identical there too.
        var out = SettlementMerge.merge(a, b);
        assertEquals(SettlementMerge.Rule.IDENTICAL, out.rule());
        assertFalse(out.conflict());
    }

    @Test void resolutionTimestamp_fallbacks() {
        FactionSettlement stamped = resolved(F, "faith_a", 4242);
        assertEquals(4242, stamped.resolutionTimestamp());
        FactionSettlement switched = resolved(F, "faith_a", 0);
        switched.setLastSwitchAt(777);
        assertEquals(777, switched.resolutionTimestamp()); // resolved + switch stamp, no history evidence
        assertEquals(0, pending(F).resolutionTimestamp()); // pending never carries a resolution time
    }
}
