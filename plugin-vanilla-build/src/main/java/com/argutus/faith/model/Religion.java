package com.argutus.faith.model;

import com.argutus.faith.logic.CorruptionStance;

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
    /**
     * §F17 (1.2.15): the faith's corruption stance. Never null in
     * memory — a record with no stance recorded carries the DEFAULT
     * (TOLERATE), and the codec writes the key ONLY for a non-default
     * stance (the founder-vampire absent-key precedent, §F14), so a
     * pre-1.2.15 record and a TOLERATE record are the same bytes.
     */
    private CorruptionStance corruptionStance = CorruptionStance.DEFAULT;
    private long createdAt;
    /**
     * §F14 founder stamp: was the founder a vampire AT the founding?
     * null = the record predates the stamp and derivation (§F14.2) has
     * not run yet — ABSENT is distinguishable from FALSE in the codec,
     * and no code path ever recomputes a carried stamp.
     */
    private Boolean founderVampire;
    // §F15 registry envelope (shared records only; absent from local maps unless set)
    private long registryRevision; private String registryWriter="", ownerServer="";
    /** §F15 fix wave: consecutive templeless+priestless days as judged by the owner-run
     * religion beat (§F6 fade counter). Registry-map ONLY — never in the local codec,
     * so local-only mode's faith.yml stays bit-for-bit 1.2.12. */
    private int templelessDays;
    /**
     * §F20 (1.2.21): the faction this church chartered, "" until a
     * charter SUCCEEDS. Additive codec: written only when non-empty,
     * so a pre-1.2.21 record and an unchartered record are same bytes.
     */
    private String stateFaithFactionId = "";
    private final java.util.List<HolySiteRef> holySites=new java.util.ArrayList<>();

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
        // §F17: written ONLY when non-default — an absent key is the TOLERATE default, not a missing record.
        if (corruptionStance != CorruptionStance.DEFAULT) m.put("corruption-stance", corruptionStance.name());
        m.put("parent-id", parentId); m.put("state", state); m.put("holy-text", holyText);
        // §F14: the stamp key is written ONLY when derived/stamped —
        // an absent key is the not-yet-derived state, not false.
        if (founderVampire != null) m.put("founder-vampire", founderVampire);
        if (stateFaithFactionId != null && !stateFaithFactionId.isEmpty())
            m.put("state-faith-faction-id", stateFaithFactionId); // §F20, additive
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
        r.corruptionStance = CorruptionStance.byName(m.get("corruption-stance") instanceof String s ? s : null);
        r.founderVampire = m.containsKey("founder-vampire") ? Boolean.TRUE.equals(m.get("founder-vampire")) : null;
        r.parentId = String.valueOf(m.getOrDefault("parent-id", ""));
        r.state = String.valueOf(m.getOrDefault("state", "ACTIVE"));
        r.holyText = String.valueOf(m.getOrDefault("holy-text", ""));
        r.stateFaithFactionId = String.valueOf(m.getOrDefault("state-faith-faction-id", ""));
        return r;
    }

    public boolean isCult() { return id != null && id.startsWith("CULT_OF_STATE:"); }
    public boolean isHeresy() { return parentId != null && !parentId.isEmpty(); }
    public boolean active() { return "ACTIVE".equals(state); }

    public String id() { return id; } public String name() { return name; }
    public String founderType() { return founderType; } public String founderId() { return founderId; }
    public List<String> tenets() { return tenets; } public boolean proselytizing() { return proselytizing; }
    public boolean marriagePlural() { return marriagePlural; } public void setMarriagePlural(boolean v) { marriagePlural = v; }
    /** §F17: the recorded corruption stance — the DEFAULT (TOLERATE) when none was ever recorded. */
    public CorruptionStance corruptionStance() { return corruptionStance; }
    public void setCorruptionStance(CorruptionStance v) { corruptionStance = v == null ? CorruptionStance.DEFAULT : v; }
    /**
     * §F17 PUBLISHED READ (the Sorcery seam): the faith's tenet names
     * PLUS the corruption stance as its synthetic tenet name
     * ("CORRUPTION_FORBID" / "CORRUPTION_TOLERATE" /
     * "CORRUPTION_EMBRACE"), stance last. tenets() itself is
     * unchanged — it still returns exactly the founding pair.
     */
    public List<String> publishedTenets() {
        List<String> out = new ArrayList<>(tenets);
        out.add(corruptionStance.tenetName());
        return out;
    }
    public long createdAt() { return createdAt; }
    /** §F14 founder stamp: TRUE / FALSE once carried, null while not yet derived. */
    public Boolean founderVampire() { return founderVampire; }
    public void setFounderVampire(Boolean v) { founderVampire = v; }
    /** The gate read: only a carried TRUE stamps the faith. An un-derived record reads as not-stamped (derivation, not the gate, owns the gap). */
    public boolean founderStamped() { return Boolean.TRUE.equals(founderVampire); }
    public String parentId() { return parentId; } public void setParentId(String v) { parentId = v == null ? "" : v; }
    public String state() { return state; } public void setState(String v) { state = v; }
    public String holyText() { return holyText; } public void setHolyText(String v) { holyText = v == null ? "" : v; }
    /** §F20: faction this church chartered ("" = none); set ONLY on a successful charter. */
    public String stateFaithFactionId() { return stateFaithFactionId == null ? "" : stateFaithFactionId; }
    public void setStateFaithFactionId(String v) { stateFaithFactionId = v == null ? "" : v; }
    public void setName(String v) { name = v; }
    public void setId(String v) { id = v; }
    // §F15 envelope + holy-site references
    public long registryRevision(){return registryRevision;} public void setRegistryRevision(long v){registryRevision=v;}
    public String registryWriter(){return registryWriter;} public void setRegistryWriter(String v){registryWriter=v==null?"":v;}
    public String ownerServer(){return ownerServer;} public void setOwnerServer(String v){ownerServer=v==null?"":v;}
    public java.util.List<HolySiteRef> holySites(){return holySites;}
    /** Registry codec: toMap PLUS envelope + holy-sites, always present (a shared record missing founder-vampire is CORRUPT for gates, §F15 JC-3). */
    public int templelessDays(){return templelessDays;} public void setTemplelessDays(int v){templelessDays=Math.max(0,v);}
    public Map<String,Object> toRegistryMap(){Map<String,Object> m=toMap();m.put("revision",registryRevision);m.put("writer",registryWriter);m.put("owner-server",ownerServer);m.put("templeless-days",templelessDays);java.util.List<Map<String,Object>> hs=new java.util.ArrayList<>();holySites.forEach(x->hs.add(x.toMap()));m.put("holy-sites",hs);return m;}
    @SuppressWarnings("unchecked") public static Religion fromRegistryMap(Map<String,Object> m){Religion r=fromMap(m);r.registryRevision=m.get("revision") instanceof Number n?n.longValue():1;r.registryWriter=String.valueOf(m.getOrDefault("writer",""));r.ownerServer=String.valueOf(m.getOrDefault("owner-server",""));r.templelessDays=m.get("templeless-days") instanceof Number n?n.intValue():0;if(m.get("holy-sites") instanceof java.util.List<?> l)for(Object o:l)if(o instanceof Map<?,?> mm)r.holySites.add(HolySiteRef.fromMap((Map<String,Object>)mm));return r;}
}
