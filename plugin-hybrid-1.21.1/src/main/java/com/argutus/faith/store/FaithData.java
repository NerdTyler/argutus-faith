package com.argutus.faith.store;

import com.argutus.faith.model.FactionSettlement;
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
        if (m.get("events") instanceof List<?> l) for (Object o : l) d.events.add(String.valueOf(o));
        if (m.get("releases") instanceof List<?> l) for (Object o : l) d.pendingReleases.add(String.valueOf(o));
        if (m.get("remnants") instanceof List<?> l) for (Object o : l) d.remnants.add(String.valueOf(o));
        d.lastDailyDate = String.valueOf(m.getOrDefault("last-daily", ""));
        d.heresySeq = m.get("heresy-seq") instanceof Number n ? n.intValue() : 0;
        return d;
    }
}
