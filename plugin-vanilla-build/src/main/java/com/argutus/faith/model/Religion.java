package com.argutus.faith.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A religion record (FAITH-SPEC §F1). Pure data + map codec (unit-tested). */
public final class Religion {
    private String id, name, founderType, founderId, parentId, state, holyText;
    private List<String> tenets;
    private boolean proselytizing;
    private boolean marriagePlural;
    private long createdAt;

    public Religion(String id, String name, String founderType, String founderId,
                    List<String> tenets, boolean proselytizing, long createdAt) {
        this.id = id; this.name = name; this.founderType = founderType;
        this.founderId = founderId == null ? "" : founderId;
        this.tenets = new ArrayList<>(tenets); this.proselytizing = proselytizing;
        this.createdAt = createdAt; this.parentId = ""; this.state = "ACTIVE"; this.holyText = "";
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("name", name); m.put("founder-type", founderType);
        m.put("founder-id", founderId); m.put("tenets", new ArrayList<>(tenets));
        m.put("proselytizing", proselytizing); m.put("created-at", createdAt);
        m.put("marriage-plural", marriagePlural);
        m.put("parent-id", parentId); m.put("state", state); m.put("holy-text", holyText);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static Religion fromMap(Map<String, Object> m) {
        Religion r = new Religion(String.valueOf(m.getOrDefault("id", "")),
                String.valueOf(m.getOrDefault("name", "")),
                String.valueOf(m.getOrDefault("founder-type", "SEEDED")),
                String.valueOf(m.getOrDefault("founder-id", "")),
                (List<String>) m.getOrDefault("tenets", List.of()),
                Boolean.TRUE.equals(m.get("proselytizing")),
                m.get("created-at") instanceof Number n ? n.longValue() : 0L);
        r.marriagePlural = Boolean.TRUE.equals(m.get("marriage-plural"));
        r.parentId = String.valueOf(m.getOrDefault("parent-id", ""));
        r.state = String.valueOf(m.getOrDefault("state", "ACTIVE"));
        r.holyText = String.valueOf(m.getOrDefault("holy-text", ""));
        return r;
    }

    public boolean isCult() { return id != null && id.startsWith("CULT_OF_STATE:"); }
    public boolean isHeresy() { return parentId != null && !parentId.isEmpty(); }
    public boolean active() { return "ACTIVE".equals(state); }

    public String id() { return id; } public String name() { return name; }
    public String founderType() { return founderType; } public String founderId() { return founderId; }
    public List<String> tenets() { return tenets; } public boolean proselytizing() { return proselytizing; }
    public boolean marriagePlural() { return marriagePlural; } public void setMarriagePlural(boolean v) { marriagePlural = v; }
    public long createdAt() { return createdAt; }
    public String parentId() { return parentId; } public void setParentId(String v) { parentId = v == null ? "" : v; }
    public String state() { return state; } public void setState(String v) { state = v; }
    public String holyText() { return holyText; } public void setHolyText(String v) { holyText = v == null ? "" : v; }
    public void setName(String v) { name = v; }
}
