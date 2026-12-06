package com.argutus.faith.logic;

import com.argutus.faith.model.FactionSettlement;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * The settlement-shard merge rule (FAITH-SPEC §F15, 1.2.16): when a LOCAL
 * settlement record and the SHARED shard for the same faction disagree —
 * at the one-time pre-shard migration, or at a save-boundary sync where
 * both servers moved the same record — this pure function decides the
 * surviving record. A faction's state religion is ONE fact on both
 * servers, so the rules prefer the record that carries more law:
 *
 *   - a RESOLVED settlement beats a PENDING one (a faction that has
 *     chosen must never be un-chosen by a stale pending copy);
 *   - both RESOLVED naming DIFFERENT faiths is a CONFLICT: the later
 *     resolution timestamp wins; with no usable timestamp evidence
 *     (tie, or neither side carries one) the existing SHARD stands —
 *     the registry version stands, the §F15 three-way-merge precedent;
 *   - both RESOLVED naming the same faith, or both PENDING: the shard
 *     stands (registry precedent), histories union-merged;
 *   - a record present on only one side carries over whole.
 *
 * Either way the winner's history is the UNION of both sides' histories,
 * deduplicated and sorted by leading timestamp — no side's story of the
 * faction is lost when the other side's law wins. The winner is a COPY;
 * neither input is mutated.
 */
public final class SettlementMerge {
    private SettlementMerge() {}

    public enum Rule {
        CARRY_LOCAL_ONLY, CARRY_SHARD_ONLY, IDENTICAL,
        RESOLVED_BEATS_PENDING,
        BOTH_RESOLVED_SAME_FAITH, BOTH_PENDING_KEEP_SHARD,
        BOTH_RESOLVED_CONFLICT_LATER_RESOLUTION, BOTH_RESOLVED_CONFLICT_KEEP_SHARD
    }

    /** winner: the surviving record (a copy). conflict: true only for the
     *  both-resolved/different-faith case. winnerSide: "LOCAL" or "SHARD". */
    public record Outcome(FactionSettlement winner, Rule rule, boolean conflict, String winnerSide) {}

    public static String describe(FactionSettlement s) {
        if (s == null) return "ABSENT";
        return (s.settlementPending() ? "PENDING" : "RESOLVED")
                + " faith=" + (s.stateFaith() == null || s.stateFaith().isEmpty() ? "<none>" : s.stateFaith())
                + " privilege=" + s.theocracyPrivilege()
                + " resolvedAt=" + s.resolutionTimestamp();
    }

    public static Outcome merge(FactionSettlement local, FactionSettlement shard) {
        if (local == null && shard == null) return null;
        if (shard == null) return new Outcome(copy(local), Rule.CARRY_LOCAL_ONLY, false, "LOCAL");
        if (local == null) return new Outcome(copy(shard), Rule.CARRY_SHARD_ONLY, false, "SHARD");
        if (local.toMap().equals(shard.toMap()))
            return new Outcome(copy(shard), Rule.IDENTICAL, false, "SHARD");

        boolean localResolved = local.resolved(), shardResolved = shard.resolved();
        FactionSettlement winner; Rule rule; boolean conflict = false; String side;
        if (localResolved != shardResolved) {
            winner = localResolved ? local : shard;
            side = localResolved ? "LOCAL" : "SHARD";
            rule = Rule.RESOLVED_BEATS_PENDING;
        } else if (localResolved && !local.stateFaith().equals(shard.stateFaith())) {
            conflict = true;
            long lt = local.resolutionTimestamp(), st = shard.resolutionTimestamp();
            if (lt > st) { winner = local; side = "LOCAL"; rule = Rule.BOTH_RESOLVED_CONFLICT_LATER_RESOLUTION; }
            else { winner = shard; side = "SHARD"; rule = Rule.BOTH_RESOLVED_CONFLICT_KEEP_SHARD; }
        } else if (localResolved) {
            winner = shard; side = "SHARD"; rule = Rule.BOTH_RESOLVED_SAME_FAITH;
        } else {
            winner = shard; side = "SHARD"; rule = Rule.BOTH_PENDING_KEEP_SHARD;
        }
        FactionSettlement out = copy(winner);
        out.history().clear();
        out.history().addAll(unionHistory(local, shard));
        if (localResolved && shardResolved)
            out.setResolvedAt(Math.max(local.resolvedAt(), shard.resolvedAt()));
        return new Outcome(out, rule, conflict, side);
    }

    /** Both sides' history lines, deduplicated, sorted by the leading
     *  epoch-millis prefix (unparseable lines sort last, stably). */
    public static List<String> unionHistory(FactionSettlement a, FactionSettlement b) {
        LinkedHashSet<String> all = new LinkedHashSet<>();
        if (a != null) all.addAll(a.history());
        if (b != null) all.addAll(b.history());
        List<String> out = new ArrayList<>(all);
        out.sort((x, y) -> Long.compare(historyTs(x), historyTs(y))); // List.sort is stable
        return out;
    }

    private static long historyTs(String line) {
        if (line == null) return Long.MAX_VALUE;
        int bar = line.indexOf('|');
        if (bar <= 0) return Long.MAX_VALUE;
        try { return Long.parseLong(line.substring(0, bar).trim()); }
        catch (NumberFormatException e) { return Long.MAX_VALUE; }
    }

    private static FactionSettlement copy(FactionSettlement s) {
        return FactionSettlement.fromRegistryMap(s.toRegistryMap());
    }
}
