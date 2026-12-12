package com.argutus.faith.store;

import com.argutus.faith.model.FactionSettlement;
import com.argutus.faith.model.PilgrimState;
import com.argutus.faith.model.Religion;
import com.argutus.faith.model.Temple;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The whole Faith state as a pure in-memory model (no Bukkit types) so
 * migration / settlement / codec logic is unit-testable. FaithStore
 * persists it to faith.yml.
 *
 * Persecution ledger entries: "religionId|byFactionUuid|points|epochMillis"
 * (Faith's OWN faith-atrocity ledger — see ArgutusFaith.recordPersecution).
 * Drift progress entries (citizenFaith keyed): npcUuid -> "faithId|progress".
 */
public final class FaithData {
    public final Map<String, Religion> religions = new LinkedHashMap<>();
    public final Map<UUID, FactionSettlement> settlements = new LinkedHashMap<>();
    public final Map<UUID, Temple> temples = new LinkedHashMap<>();
    public final Map<UUID, String> citizenFaith = new LinkedHashMap<>();
    public final Map<UUID, String> driftProgress = new LinkedHashMap<>();
    public final List<String> persecutionLedger = new ArrayList<>();
    public final List<String> events = new ArrayList<>();
    public final List<String> pendingReleases = new ArrayList<>();
    public final List<String> remnants = new ArrayList<>();
    /** Cure rite (1.1.0): Theocracy prestige earned by cures, pending pickup by the Crown plugin — factionUuid -> points. */
    public final Map<UUID, Double> pendingCurePrestige = new LinkedHashMap<>();
    /** Cure rite (1.1.0): last time each patient earned cure prestige (window gate) — patientUuid -> epochMillis. */
    public final Map<UUID, Long> lastCurePrestige = new LinkedHashMap<>();
    /** Player affiliation (§F6): voluntary, self-declared — playerUuid -> religionId. */
    public final Map<UUID, String> playerFaith = new LinkedHashMap<>();
    /** Pilgrimage (§F13) + blessing records, keyed "P:<uuid>" / "C:<uuid>" (see PilgrimState). */
    public final Map<String, PilgrimState> pilgrims = new LinkedHashMap<>();
    /** R51 theater: pending bridge/Gazette posts (consumed by the bridge via ArgutusFaith.pendingTheater). */
    public final List<String> theater = new ArrayList<>();
    /** §F13.6 Crown seam: pending PILGRIMAGE_COMPLETION ledger events "factionUuid|personKey|weight|epochMillis". */
    public final List<String> pilgrimageLedger = new ArrayList<>();
    /** §F13.10: per-faction citizen-pilgrimage policy — factionUuid -> OPEN | LEADER | CLOSED (default LEADER). */
    public final Map<UUID, String> citizenPilgrimagePolicy = new LinkedHashMap<>();
    /** §F13.2 relic facts NOT supplied by the Artifacts hook (admin-set fallback) — templeUuid -> religionId. */
    public final Map<UUID, String> relicTemples = new LinkedHashMap<>();
    /** §F13.4 citizen period cap log — entries "factionUuid|epochMillis", one per citizen completion. */
    public final List<String> citizenCompletions = new ArrayList<>();
    /** §F14.7 NPC officiation: per-priest sire pacing — citizenUuid -> epochMillis of the priest's last NPC bestowal. */
    public final Map<UUID, Long> npcSireBestowalAt = new LinkedHashMap<>();
    /** §F18.3 (1.2.15) forced-conversion pressure ledger — templeUuid -> "challengerFaith=points,challengerFaith=points" (the driftProgress string pattern). Only nonzero entries are kept. */
    public final Map<UUID, String> conversionPressure = new LinkedHashMap<>();
    /** §F18.3 warning bands already sent per ledger entry — "templeUuid|challengerFaith" -> highest band (25/50/75) warned. */
    public final Map<String, Integer> conversionWarnings = new LinkedHashMap<>();
    /** 1.2.20 route-all-sinks: faith endowment purse — religionId -> balance.
     *  Founding / temple-registration / rededication money lands HERE (the
     *  faith's own endowment), never burned. Additive; absent in old saves. */
    public final Map<String, Double> faithEndowment = new LinkedHashMap<>();
    /** 1.2.20: queued payouts whose credit failed — "kind|target|amount|reason|epochMillis".
     *  kind: FACTION (treasury) | PRIEST (citizen purse) | PLAYER (vault).
     *  Retried daily; a queued line is a named liability, never a burn. */
    public final List<String> pendingPayouts = new ArrayList<>();

    public double endowmentOf(String religionId) { return faithEndowment.getOrDefault(religionId, 0.0); }
    public void creditEndowment(String religionId, double amount) {
        if (religionId == null || religionId.isEmpty() || amount <= 0) return;
        faithEndowment.merge(religionId, amount, Double::sum);
    }
    /** §F20: debit the endowment in full or not at all (ChurchCharterMath.debitable). */
    public boolean debitEndowment(String religionId, double amount) {
        if (religionId == null || religionId.isEmpty()
                || !com.argutus.faith.logic.ChurchCharterMath.debitable(endowmentOf(religionId), amount))
            return false;
        faithEndowment.put(religionId, endowmentOf(religionId) - amount);
        return true;
    }
    public void queuePayout(String kind, String target, double amount, String reason, long now) {
        if (amount <= 0) return;
        pendingPayouts.add(kind + "|" + target + "|" + amount + "|" + String.valueOf(reason).replace('|','/') + "|" + now);
    }

    /** 1.2.16 (§F15 settlement shards): true once settlements live in the shared
     *  registry — FaithStore then writes NO settlements section to faith.yml.
     *  Transient runtime state, never part of the codec map. Local-only mode
     *  (registry disabled/degraded) leaves it false and settlements persist
     *  in faith.yml exactly as before. */
    public boolean settlementsSharded;

    public PilgrimState pilgrim(String key) { return pilgrims.get(key); }

    public PilgrimState pilgrimOrCreate(String key) { return pilgrims.computeIfAbsent(key, PilgrimState::new); }
    public String lastDailyDate = "";
    public int heresySeq = 0;

    public FactionSettlement settlement(UUID factionId) { return settlements.get(factionId); }

    public FactionSettlement settlementOrCreate(UUID factionId) {
        return settlements.computeIfAbsent(factionId, FactionSettlement::new);
    }

    public List<Temple> templesOfFaction(UUID factionId) {
        List<Temple> out = new ArrayList<>();
        for (Temple t : temples.values()) if (t.factionId().equals(factionId)) out.add(t);
        return out;
    }

    public List<Temple> templesOfFaith(String religionId) {
        List<Temple> out = new ArrayList<>();
        for (Temple t : temples.values()) if (t.religionId().equals(religionId)) out.add(t);
        return out;
    }

    public List<Temple> templesOfFactionAndFaith(UUID factionId, String religionId) {
        List<Temple> out = new ArrayList<>();
        for (Temple t : temples.values())
            if (t.factionId().equals(factionId) && t.religionId().equals(religionId)) out.add(t);
        return out;
    }

    public List<Temple> holySitesOf(String religionId) {
        List<Temple> out = new ArrayList<>();
        for (Temple t : temples.values()) if (t.religionId().equals(religionId) && t.holySite()) out.add(t);
        return out;
    }

    public void addEvent(String line) {
        events.add(line);
        while (events.size() > 200) events.remove(0);
    }

    // ---- map codec (round-trip tested) ----

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> rel = new ArrayList<>();
        religions.values().forEach(r -> rel.add(r.toMap())); m.put("religions", rel);
        List<Map<String, Object>> set = new ArrayList<>();
        settlements.values().forEach(s -> set.add(s.toMap())); m.put("settlements", set);
        List<Map<String, Object>> tem = new ArrayList<>();
        temples.values().forEach(t -> tem.add(t.toMap())); m.put("temples", tem);
        List<String> cf = new ArrayList<>();
        citizenFaith.forEach((k, v) -> cf.add(k + "|" + v)); m.put("citizen-faith", cf);
        List<String> dp = new ArrayList<>();
        driftProgress.forEach((k, v) -> dp.add(k + "|" + v)); m.put("drift", dp);
        m.put("persecution", new ArrayList<>(persecutionLedger));
        m.put("events", new ArrayList<>(events));
        m.put("releases", new ArrayList<>(pendingReleases));
        m.put("remnants", new ArrayList<>(remnants));
        List<String> cp = new ArrayList<>();
        pendingCurePrestige.forEach((k, v) -> cp.add(k + "|" + v)); m.put("cure-prestige", cp);
        List<String> cl = new ArrayList<>();
        lastCurePrestige.forEach((k, v) -> cl.add(k + "|" + v)); m.put("cure-prestige-last", cl);
        List<String> pf = new ArrayList<>();
        playerFaith.forEach((k, v) -> pf.add(k + "|" + v)); m.put("player-faith", pf);
        List<Map<String, Object>> pg = new ArrayList<>();
        pilgrims.values().forEach(s -> pg.add(s.toMap())); m.put("pilgrims", pg);
        m.put("theater", new ArrayList<>(theater));
        m.put("pilgrimage-ledger", new ArrayList<>(pilgrimageLedger));
        List<String> pol = new ArrayList<>();
        citizenPilgrimagePolicy.forEach((k, v) -> pol.add(k + "|" + v)); m.put("citizen-policy", pol);
        List<String> rt = new ArrayList<>();
        relicTemples.forEach((k, v) -> rt.add(k + "|" + v)); m.put("relic-temples", rt);
        m.put("citizen-completions", new ArrayList<>(citizenCompletions));
        List<String> nsb = new ArrayList<>();
        npcSireBestowalAt.forEach((k, v) -> nsb.add(k + "|" + v)); m.put("npc-sire-bestowal-at", nsb);
        List<String> cvp = new ArrayList<>();
        conversionPressure.forEach((k, v) -> cvp.add(k + "|" + v)); m.put("conversion-pressure", cvp);
        List<String> cvw = new ArrayList<>();
        conversionWarnings.forEach((k, v) -> cvw.add(k + "|" + v)); m.put("conversion-warnings", cvw);
        List<String> fe = new ArrayList<>();
        faithEndowment.forEach((k, v) -> fe.add(k + "|" + v)); m.put("faith-endowment", fe);
        m.put("pending-payouts", new ArrayList<>(pendingPayouts));
        m.put("last-daily", lastDailyDate); m.put("heresy-seq", heresySeq);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static FaithData fromMap(Map<String, Object> m) {
        FaithData d = new FaithData();
        if (m == null) return d;
        if (m.get("religions") instanceof List<?> l) for (Object o : l)
            if (o instanceof Map<?, ?> mm) { Religion r = Religion.fromMap((Map<String, Object>) mm); d.religions.put(r.id(), r); }
        if (m.get("settlements") instanceof List<?> l) for (Object o : l)
            if (o instanceof Map<?, ?> mm) { FactionSettlement s = FactionSettlement.fromMap((Map<String, Object>) mm); d.settlements.put(s.factionId(), s); }
        if (m.get("temples") instanceof List<?> l) for (Object o : l)
            if (o instanceof Map<?, ?> mm) { Temple t = Temple.fromMap((Map<String, Object>) mm); d.temples.put(t.id(), t); }
        if (m.get("citizen-faith") instanceof List<?> l) for (Object o : l) {
            String[] p = String.valueOf(o).split("\\|", 2); if (p.length == 2) d.citizenFaith.put(UUID.fromString(p[0]), p[1]);
        }
        if (m.get("drift") instanceof List<?> l) for (Object o : l) {
            String s = String.valueOf(o); int i = s.indexOf('|'); if (i > 0) d.driftProgress.put(UUID.fromString(s.substring(0, i)), s.substring(i + 1));
        }
        if (m.get("persecution") instanceof List<?> l) for (Object o : l) d.persecutionLedger.add(String.valueOf(o));
        if (m.get("conversion-pressure") instanceof List<?> l) for (Object o : l) {
            String s = String.valueOf(o); int i = s.indexOf('|'); if (i > 0) d.conversionPressure.put(UUID.fromString(s.substring(0, i)), s.substring(i + 1));
        }
        if (m.get("conversion-warnings") instanceof List<?> l) for (Object o : l) {
            String s = String.valueOf(o); int i = s.lastIndexOf('|'); if (i > 0) try { d.conversionWarnings.put(s.substring(0, i), Integer.parseInt(s.substring(i + 1))); } catch (NumberFormatException ignored) {}
        }
        if (m.get("events") instanceof List<?> l) for (Object o : l) d.events.add(String.valueOf(o));
        if (m.get("releases") instanceof List<?> l) for (Object o : l) d.pendingReleases.add(String.valueOf(o));
        if (m.get("remnants") instanceof List<?> l) for (Object o : l) d.remnants.add(String.valueOf(o));
        if (m.get("cure-prestige") instanceof List<?> l) for (Object o : l) {
            String[] p = String.valueOf(o).split("\\|", 2);
            if (p.length == 2) try { d.pendingCurePrestige.put(UUID.fromString(p[0]), Double.parseDouble(p[1])); }
            catch (IllegalArgumentException ignored) {}
        }
        if (m.get("cure-prestige-last") instanceof List<?> l) for (Object o : l) {
            String[] p = String.valueOf(o).split("\\|", 2);
            if (p.length == 2) try { d.lastCurePrestige.put(UUID.fromString(p[0]), Long.parseLong(p[1])); }
            catch (IllegalArgumentException ignored) {}
        }
        if (m.get("player-faith") instanceof List<?> l) for (Object o : l) {
            String[] p = String.valueOf(o).split("\\|", 2); if (p.length == 2) d.playerFaith.put(UUID.fromString(p[0]), p[1]);
        }
        if (m.get("pilgrims") instanceof List<?> l) for (Object o : l)
            if (o instanceof Map<?, ?> mm) { PilgrimState s = PilgrimState.fromMap((Map<String, Object>) mm); if (!s.key().isEmpty()) d.pilgrims.put(s.key(), s); }
        if (m.get("theater") instanceof List<?> l) for (Object o : l) d.theater.add(String.valueOf(o));
        if (m.get("pilgrimage-ledger") instanceof List<?> l) for (Object o : l) d.pilgrimageLedger.add(String.valueOf(o));
        if (m.get("citizen-policy") instanceof List<?> l) for (Object o : l) {
            String[] p = String.valueOf(o).split("\\|", 2); if (p.length == 2) d.citizenPilgrimagePolicy.put(UUID.fromString(p[0]), p[1]);
        }
        if (m.get("relic-temples") instanceof List<?> l) for (Object o : l) {
            String[] p = String.valueOf(o).split("\\|", 2); if (p.length == 2) d.relicTemples.put(UUID.fromString(p[0]), p[1]);
        }
        if (m.get("citizen-completions") instanceof List<?> l) for (Object o : l) d.citizenCompletions.add(String.valueOf(o));
        if (m.get("npc-sire-bestowal-at") instanceof List<?> l) for (Object o : l) {
            String[] p = String.valueOf(o).split("\\|", 2);
            if (p.length == 2) try { d.npcSireBestowalAt.put(UUID.fromString(p[0]), Long.parseLong(p[1])); }
            catch (IllegalArgumentException ignored) {}
        }
        if (m.get("faith-endowment") instanceof List<?> l) for (Object o : l) {
            String s = String.valueOf(o); int i = s.lastIndexOf('|');
            if (i > 0) try { d.faithEndowment.put(s.substring(0, i), Double.parseDouble(s.substring(i + 1))); }
            catch (NumberFormatException ignored) {}
        }
        if (m.get("pending-payouts") instanceof List<?> l) for (Object o : l) d.pendingPayouts.add(String.valueOf(o));
        d.lastDailyDate = String.valueOf(m.getOrDefault("last-daily", ""));
        d.heresySeq = m.get("heresy-seq") instanceof Number n ? n.intValue() : 0;
        return d;
    }
}
