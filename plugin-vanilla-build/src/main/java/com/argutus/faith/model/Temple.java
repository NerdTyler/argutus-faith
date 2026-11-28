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
}
