package com.argutus.faith.logic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * §F15 fix wave 2 (targeted re-audit L1c): the pure three-way field merge the
 * save-boundary registry sync uses when BOTH servers dirtied the same record
 * between syncs. Inputs are the record's CONTENT field maps — the same content
 * the sync's serialized forms compare, decomposed per field (registry envelope
 * keys such as revision/writer are NOT fields): baseline = last-synced content,
 * fresh = the registry's current content, local = this server's current content.
 * Values compare by their serialized form (String.valueOf); an absent key reads
 * as null, so a field appearing/disappearing is itself a change.
 *
 * Verdict per field:
 *   UNCHANGED  — neither side moved: merged = baseline value.
 *   LOCAL_ONLY — only local moved (fresh == baseline): merged = local value,
 *                applied onto the fresh record.
 *   FRESH_ONLY — only the registry moved (local == baseline): merged = fresh
 *                value (the standing overlay behaviour).
 *   BOTH_SAME  — both sides moved to the SAME value: merged = that value;
 *                an identical change on both sides is NOT a conflict.
 *   CONFLICT   — both sides moved to DIFFERENT values: merged = the FRESH
 *                (registry) value — the registry version stands — and the
 *                displaced local value is reported in {@link Result#conflicts}
 *                so the caller logs REGISTRY_SYNC_CONFLICT and surfaces it in
 *                the local event log. A displaced change is never silently
 *                dropped by this merge; dropping it without the report would
 *                be a bug in the CALLER, not a verdict available here.
 *
 * The merged map carries the winning side's value OBJECTS (never re-serialized
 * copies), so the caller rebuilds the record through its existing codec — no
 * new persistence format. Pure: no I/O, no Bukkit, deterministic key order
 * (baseline keys, then fresh-only, then local-only).
 */
public final class ThreeWayMerge {
    private ThreeWayMerge() {}

    public enum Verdict { UNCHANGED, LOCAL_ONLY, FRESH_ONLY, BOTH_SAME, CONFLICT }

    /** One both-sides-changed field: the values as serialized strings, for the
     * REGISTRY_SYNC_CONFLICT log line (provenance is the caller's to add — it
     * knows its own server id and the fresh record's writer). */
    public record Conflict(String field, String baselineValue, String freshValue, String localValue) {}

    public record Result(Map<String, Object> merged, Map<String, Verdict> verdicts, List<Conflict> conflicts) {
        public boolean hasConflicts() { return !conflicts.isEmpty(); }
        /** True when the merged content differs from fresh — i.e. a write is
         * needed. LOCAL_ONLY is the only verdict whose winner is not fresh. */
        public boolean differsFromFresh() { return verdicts.containsValue(Verdict.LOCAL_ONLY); }
    }

    public static Result merge(Map<String, Object> baseline, Map<String, Object> fresh, Map<String, Object> local) {
        Map<String, Object> b = baseline == null ? Map.of() : baseline;
        Map<String, Object> f = fresh == null ? Map.of() : fresh;
        Map<String, Object> l = local == null ? Map.of() : local;
        Set<String> keys = new LinkedHashSet<>();
        keys.addAll(b.keySet()); keys.addAll(f.keySet()); keys.addAll(l.keySet());
        Map<String, Object> merged = new LinkedHashMap<>();
        Map<String, Verdict> verdicts = new LinkedHashMap<>();
        List<Conflict> conflicts = new ArrayList<>();
        for (String k : keys) {
            Object bv = b.get(k), fv = f.get(k), lv = l.get(k);
            boolean localMoved = !eq(bv, lv), freshMoved = !eq(bv, fv);
            if (!localMoved && !freshMoved) {
                verdicts.put(k, Verdict.UNCHANGED);
                if (bv != null) merged.put(k, bv);
            } else if (localMoved && !freshMoved) {
                verdicts.put(k, Verdict.LOCAL_ONLY);
                if (lv != null) merged.put(k, lv);
            } else if (!localMoved) {
                verdicts.put(k, Verdict.FRESH_ONLY);
                if (fv != null) merged.put(k, fv);
            } else if (eq(fv, lv)) {
                verdicts.put(k, Verdict.BOTH_SAME);
                if (fv != null) merged.put(k, fv);
            } else {
                verdicts.put(k, Verdict.CONFLICT);
                if (fv != null) merged.put(k, fv); // the registry version stands
                conflicts.add(new Conflict(k, str(bv), str(fv), str(lv)));
            }
        }
        return new Result(merged, verdicts, conflicts);
    }

    private static String str(Object o) { return o == null ? null : String.valueOf(o); }
    private static boolean eq(Object a, Object b) { return Objects.equals(str(a), str(b)); }
}
