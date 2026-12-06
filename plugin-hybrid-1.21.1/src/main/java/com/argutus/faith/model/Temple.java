package com.argutus.faith.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Temple registry entry (FAITH-SPEC §F3/F11.1): the FAITH layer over the
 * physical Factions altar — registry only, never a second altar system.
 * locRef is "world;x;y;z".
 */
public final class Temple {
    private final UUID id;
    private String religionId;
    private UUID factionId, custodianFactionId;
    private String locRef, tier;
    private boolean holySite, contested;
    /** R53 (§F13.9): a rededicated holy site of a KINDRED faith stays in the ORIGINAL faith's registry, marked OCCUPIED. */
    private boolean occupied;
    /** §F13.5: pilgrim arrivals recorded per temple (the traffic count in the /faith temple view). */
    private int pilgrimTraffic;
    /**
     * §F18.2 (1.2.15): doctrinal-compliance standing with the
     * temple's faith + the discipline marks. compliance is a
     * DoctrineMath.Standing name; absent keys in pre-1.2.15 records
     * read as the defaults (COMPLIANT, unmarked, counters 0).
     * compelledReconsecration is the Faith-side mark of the forced
     * §5.4 path (Sorcery owns the rite; see FAITH-SPEC §F18.2).
     * forcedFaith/forcedUntil are the §F18.3 forced-conversion
     * interval (the §F9 contested state plus its deadline).
     */
    private String compliance = "COMPLIANT";
    private boolean admonished, interdicted, compelledReconsecration;
    private int complianceCauseDays, complianceCleanDays, interdictDays;
    private String forcedFaith = "";
    private long forcedUntil;
    private String forcedBy = "";

    public Temple(UUID id, String religionId, UUID factionId, String locRef, String tier) {
        this.id = id; this.religionId = religionId; this.factionId = factionId;
        this.custodianFactionId = factionId; this.locRef = locRef; this.tier = tier;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id.toString()); m.put("religion", religionId);
        m.put("faction", factionId.toString()); m.put("custodian", custodianFactionId.toString());
        m.put("loc", locRef); m.put("tier", tier); m.put("holy-site", holySite); m.put("contested", contested);
        m.put("occupied", occupied); m.put("pilgrim-traffic", pilgrimTraffic);
        m.put("compliance", compliance); m.put("admonished", admonished);
        m.put("interdicted", interdicted); m.put("compelled-reconsecration", compelledReconsecration);
        m.put("compliance-cause-days", complianceCauseDays); m.put("compliance-clean-days", complianceCleanDays);
        m.put("interdict-days", interdictDays);
        m.put("forced-faith", forcedFaith); m.put("forced-until", forcedUntil); m.put("forced-by", forcedBy);
        return m;
    }

    public static Temple fromMap(Map<String, Object> m) {
        Temple t = new Temple(UUID.fromString(String.valueOf(m.get("id"))),
                String.valueOf(m.getOrDefault("religion", "")),
                UUID.fromString(String.valueOf(m.get("faction"))),
                String.valueOf(m.getOrDefault("loc", "")), String.valueOf(m.getOrDefault("tier", "SHRINE")));
        t.custodianFactionId = UUID.fromString(String.valueOf(m.getOrDefault("custodian", String.valueOf(m.get("faction")))));
        t.holySite = Boolean.TRUE.equals(m.get("holy-site"));
        t.contested = Boolean.TRUE.equals(m.get("contested"));
        t.occupied = Boolean.TRUE.equals(m.get("occupied"));
        t.pilgrimTraffic = m.get("pilgrim-traffic") instanceof Number n ? n.intValue() : 0;
        t.compliance = String.valueOf(m.getOrDefault("compliance", "COMPLIANT"));
        t.admonished = Boolean.TRUE.equals(m.get("admonished"));
        t.interdicted = Boolean.TRUE.equals(m.get("interdicted"));
        t.compelledReconsecration = Boolean.TRUE.equals(m.get("compelled-reconsecration"));
        t.complianceCauseDays = m.get("compliance-cause-days") instanceof Number n ? n.intValue() : 0;
        t.complianceCleanDays = m.get("compliance-clean-days") instanceof Number n ? n.intValue() : 0;
        t.interdictDays = m.get("interdict-days") instanceof Number n ? n.intValue() : 0;
        t.forcedFaith = String.valueOf(m.getOrDefault("forced-faith", ""));
        t.forcedUntil = m.get("forced-until") instanceof Number n ? n.longValue() : 0L;
        t.forcedBy = String.valueOf(m.getOrDefault("forced-by", ""));
        return t;
    }

    public UUID id() { return id; }
    public String religionId() { return religionId; } public void setReligionId(String v) { religionId = v; }
    public UUID factionId() { return factionId; } public void setFactionId(UUID v) { factionId = v; }
    public UUID custodianFactionId() { return custodianFactionId; } public void setCustodianFactionId(UUID v) { custodianFactionId = v; }
    public String locRef() { return locRef; } public String tier() { return tier; }
    public boolean holySite() { return holySite; } public void setHolySite(boolean v) { holySite = v; }
    public boolean contested() { return contested; } public void setContested(boolean v) { contested = v; }
    public boolean occupied() { return occupied; } public void setOccupied(boolean v) { occupied = v; }
    public int pilgrimTraffic() { return pilgrimTraffic; } public void addPilgrimTraffic(int n) { pilgrimTraffic += n; }
    // §F18.2 doctrinal compliance + discipline marks
    public String compliance() { return compliance; } public void setCompliance(String v) { compliance = v == null ? "COMPLIANT" : v; }
    public boolean admonished() { return admonished; } public void setAdmonished(boolean v) { admonished = v; }
    public boolean interdicted() { return interdicted; } public void setInterdicted(boolean v) { interdicted = v; }
    public boolean compelledReconsecration() { return compelledReconsecration; } public void setCompelledReconsecration(boolean v) { compelledReconsecration = v; }
    public int complianceCauseDays() { return complianceCauseDays; } public void setComplianceCauseDays(int v) { complianceCauseDays = Math.max(0, v); }
    public int complianceCleanDays() { return complianceCleanDays; } public void setComplianceCleanDays(int v) { complianceCleanDays = Math.max(0, v); }
    public int interdictDays() { return interdictDays; } public void setInterdictDays(int v) { interdictDays = Math.max(0, v); }
    // §F18.3 forced-conversion interval (rides the §F9 contested state)
    public String forcedFaith() { return forcedFaith; } public void setForcedFaith(String v) { forcedFaith = v == null ? "" : v; }
    public long forcedUntil() { return forcedUntil; } public void setForcedUntil(long v) { forcedUntil = v; }
    public String forcedBy() { return forcedBy; } public void setForcedBy(String v) { forcedBy = v == null ? "" : v; }
    public boolean forcedPending() { return !forcedFaith.isEmpty(); }
}
