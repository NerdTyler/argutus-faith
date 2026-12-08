package com.argutus.faith.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One person's pilgrimage + cure-confirmation + blessing record
 * (§F13, Races SPEC blessing). Keyed in FaithData by "P:&lt;uuid&gt;"
 * (player) or "C:&lt;uuid&gt;" (citizen). Pure data + map codec
 * (unit-tested) — no Bukkit types.
 *
 * Journey status: IDLE (no active pilgrimage), ACTIVE (road walked,
 * rite not yet performed at the current leg's destination), RITE_DONE
 * (rite performed at the final destination; awaiting a §F13.6 close-out
 * — R48: entering home-faction land OR kneeling at a home altar).
 * A grand circuit (§F13.14) carries a second destination; leg 0 walks
 * to dest, leg 1 to dest2, then RITE_DONE.
 *
 * Citizen journeys (§F13.4) reuse this record with citizenPhase:
 * OUTBOUND / STAY / RETURN advanced by the daily cycle.
 */
public final class PilgrimState {
    private final String key;            // "P:<uuid>" or "C:<uuid>"
    private String displayName = "";
    private String status = "IDLE";      // IDLE | ACTIVE | RITE_DONE
    private String faith = "";           // faith at departure (§F13.1: conversion does not retarget)
    private UUID homeTempleId, destTempleId, dest2TempleId, homeFactionId;
    private long departedAt, riteAt, cooldownUntil, lastCountedAt;
    private int leg = 0;                 // circuit leg index (0 = to dest, 1 = to dest2)
    private boolean circuit, confirmation, riteDoneFirstLeg;
    private int completions, circuitCompletions;
    private final List<String> visited = new ArrayList<>();  // temple ids, in visit order
    private long certaintyUntil; private double certaintyMult = 1.0;
    private long inspirationUntil; private double inspirationMult = 1.0;
    private boolean protectionVoided;
    // Cure confirmation (§F13.7 / R49)
    private String cureState = "NONE";   // NONE | UNCONFIRMED | CONFIRMED | LAPSED | VAMPIRE_AGAIN | WEREWOLF_AGAIN (1.2.18)
    private String cureFaith = "", cureTempleName = "", cureSiteName = "";
    // 1.2.18: WHICH curable subrace the cure lifted ("" | VAMPIRE | WEREWOLF) — the relapse
    // restores THIS subrace and lands in the matching *_AGAIN state. Absent on pre-1.2.18
    // records; a blank stamp on a cured record reads as VAMPIRE (every earlier cure was one).
    private String curedSubrace = "";
    private long cureAt;
    private int relapseStage, relapseToldStage;
    private boolean confirmationLapsed;
    // Blessing (Races SPEC Door 3 — Faith-owned rite)
    private String blessingFaith = "";
    private long blessingUntil;
    // The Ward / Mantle of the Dead (§F14.4 — one rite, two forms; the
    // form is the GRANTING church's, stamped at grant time)
    private String wardFaith = "";
    private long wardUntil;
    private String wardForm = "";        // "" | WARD | MANTLE
    // Citizen transit (§F13.4)
    private String citizenPhase = "";    // "" | OUTBOUND | STAY | RETURN
    private long citizenDepartDay;       // epoch day of departure
    private int citizenOutboundDays, citizenReturnDays;
    private boolean citizenRiteDone;

    public PilgrimState(String key) { this.key = key; }

    public static String playerKey(UUID id) { return "P:" + id; }
    public static String citizenKey(UUID id) { return "C:" + id; }
    public boolean citizen() { return key.startsWith("C:"); }
    public UUID personId() {
        try { return UUID.fromString(key.substring(2)); } catch (RuntimeException e) { return null; }
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key); m.put("name", displayName); m.put("status", status); m.put("faith", faith);
        m.put("home-temple", str(homeTempleId)); m.put("dest", str(destTempleId)); m.put("dest2", str(dest2TempleId));
        m.put("home-faction", str(homeFactionId));
        m.put("departed-at", departedAt); m.put("rite-at", riteAt);
        m.put("cooldown-until", cooldownUntil); m.put("last-counted-at", lastCountedAt);
        m.put("leg", leg); m.put("circuit", circuit); m.put("confirmation", confirmation);
        m.put("rite-first-leg", riteDoneFirstLeg);
        m.put("completions", completions); m.put("circuit-completions", circuitCompletions);
        m.put("visited", new ArrayList<>(visited));
        m.put("certainty-until", certaintyUntil); m.put("certainty-mult", certaintyMult);
        m.put("inspiration-until", inspirationUntil); m.put("inspiration-mult", inspirationMult);
        m.put("protection-voided", protectionVoided);
        m.put("cure-state", cureState); m.put("cure-faith", cureFaith);
        m.put("cure-temple", cureTempleName); m.put("cure-site", cureSiteName); m.put("cure-at", cureAt); m.put("cure-subrace", curedSubrace);
        m.put("relapse-stage", relapseStage); m.put("relapse-told", relapseToldStage);
        m.put("confirmation-lapsed", confirmationLapsed);
        m.put("blessing-faith", blessingFaith); m.put("blessing-until", blessingUntil);
        m.put("ward-faith", wardFaith); m.put("ward-until", wardUntil); m.put("ward-form", wardForm);
        m.put("citizen-phase", citizenPhase); m.put("citizen-depart-day", citizenDepartDay);
        m.put("citizen-out-days", citizenOutboundDays); m.put("citizen-return-days", citizenReturnDays);
        m.put("citizen-rite-done", citizenRiteDone);
        return m;
    }

    @SuppressWarnings("unchecked")
    public static PilgrimState fromMap(Map<String, Object> m) {
        PilgrimState s = new PilgrimState(String.valueOf(m.getOrDefault("key", "")));
        s.displayName = str(m.get("name")); s.status = str(m.getOrDefault("status", "IDLE"));
        s.faith = str(m.get("faith"));
        s.homeTempleId = uuid(m.get("home-temple")); s.destTempleId = uuid(m.get("dest"));
        s.dest2TempleId = uuid(m.get("dest2")); s.homeFactionId = uuid(m.get("home-faction"));
        s.departedAt = num(m.get("departed-at")); s.riteAt = num(m.get("rite-at"));
        s.cooldownUntil = num(m.get("cooldown-until")); s.lastCountedAt = num(m.get("last-counted-at"));
        s.leg = (int) num(m.get("leg")); s.circuit = bool(m.get("circuit")); s.confirmation = bool(m.get("confirmation"));
        s.riteDoneFirstLeg = bool(m.get("rite-first-leg"));
        s.completions = (int) num(m.get("completions")); s.circuitCompletions = (int) num(m.get("circuit-completions"));
        if (m.get("visited") instanceof List<?> l) for (Object o : l) s.visited.add(String.valueOf(o));
        s.certaintyUntil = num(m.get("certainty-until"));
        s.certaintyMult = m.get("certainty-mult") instanceof Number n ? n.doubleValue() : 1.0;
        s.inspirationUntil = num(m.get("inspiration-until"));
        s.inspirationMult = m.get("inspiration-mult") instanceof Number n ? n.doubleValue() : 1.0;
        s.protectionVoided = bool(m.get("protection-voided"));
        s.cureState = str(m.getOrDefault("cure-state", "NONE")); s.cureFaith = str(m.get("cure-faith"));
        s.cureTempleName = str(m.get("cure-temple")); s.cureSiteName = str(m.get("cure-site"));
        s.cureAt = num(m.get("cure-at")); s.curedSubrace = str(m.get("cure-subrace"));
        s.relapseStage = (int) num(m.get("relapse-stage")); s.relapseToldStage = (int) num(m.get("relapse-told"));
        s.confirmationLapsed = bool(m.get("confirmation-lapsed"));
        s.blessingFaith = str(m.get("blessing-faith")); s.blessingUntil = num(m.get("blessing-until"));
        s.wardFaith = str(m.get("ward-faith")); s.wardUntil = num(m.get("ward-until")); s.wardForm = str(m.get("ward-form"));
        s.citizenPhase = str(m.get("citizen-phase")); s.citizenDepartDay = num(m.get("citizen-depart-day"));
        s.citizenOutboundDays = (int) num(m.get("citizen-out-days"));
        s.citizenReturnDays = (int) num(m.get("citizen-return-days"));
        s.citizenRiteDone = bool(m.get("citizen-rite-done"));
        return s;
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }
    private static String str(UUID u) { return u == null ? "" : u.toString(); }
    private static UUID uuid(Object o) {
        String s = str(o); if (s.isEmpty()) return null;
        try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }
    private static long num(Object o) { return o instanceof Number n ? n.longValue() : 0L; }
    private static boolean bool(Object o) { return Boolean.TRUE.equals(o); }

    public String key() { return key; }
    public String displayName() { return displayName; } public void setDisplayName(String v) { displayName = v == null ? "" : v; }
    public String status() { return status; } public void setStatus(String v) { status = v; }
    public boolean active() { return "ACTIVE".equals(status) || "RITE_DONE".equals(status); }
    public String faith() { return faith; } public void setFaith(String v) { faith = v == null ? "" : v; }
    public UUID homeTempleId() { return homeTempleId; } public void setHomeTempleId(UUID v) { homeTempleId = v; }
    public UUID destTempleId() { return destTempleId; } public void setDestTempleId(UUID v) { destTempleId = v; }
    public UUID dest2TempleId() { return dest2TempleId; } public void setDest2TempleId(UUID v) { dest2TempleId = v; }
    public UUID homeFactionId() { return homeFactionId; } public void setHomeFactionId(UUID v) { homeFactionId = v; }
    public long departedAt() { return departedAt; } public void setDepartedAt(long v) { departedAt = v; }
    public long riteAt() { return riteAt; } public void setRiteAt(long v) { riteAt = v; }
    public long cooldownUntil() { return cooldownUntil; } public void setCooldownUntil(long v) { cooldownUntil = v; }
    public long lastCountedAt() { return lastCountedAt; } public void setLastCountedAt(long v) { lastCountedAt = v; }
    public int leg() { return leg; } public void setLeg(int v) { leg = v; }
    public boolean circuit() { return circuit; } public void setCircuit(boolean v) { circuit = v; }
    public boolean confirmation() { return confirmation; } public void setConfirmation(boolean v) { confirmation = v; }
    public boolean riteDoneFirstLeg() { return riteDoneFirstLeg; } public void setRiteDoneFirstLeg(boolean v) { riteDoneFirstLeg = v; }
    public int completions() { return completions; } public void setCompletions(int v) { completions = v; }
    public int circuitCompletions() { return circuitCompletions; } public void setCircuitCompletions(int v) { circuitCompletions = v; }
    public List<String> visited() { return visited; }
    public long certaintyUntil() { return certaintyUntil; } public void setCertaintyUntil(long v) { certaintyUntil = v; }
    public double certaintyMult() { return certaintyMult; } public void setCertaintyMult(double v) { certaintyMult = v; }
    public long inspirationUntil() { return inspirationUntil; } public void setInspirationUntil(long v) { inspirationUntil = v; }
    public double inspirationMult() { return inspirationMult; } public void setInspirationMult(double v) { inspirationMult = v; }
    public boolean protectionVoided() { return protectionVoided; } public void setProtectionVoided(boolean v) { protectionVoided = v; }
    public String cureState() { return cureState; } public void setCureState(String v) { cureState = v; }
    public String cureFaith() { return cureFaith; } public void setCureFaith(String v) { cureFaith = v == null ? "" : v; }
    public String cureTempleName() { return cureTempleName; } public void setCureTempleName(String v) { cureTempleName = v == null ? "" : v; }
    public String cureSiteName() { return cureSiteName; } public void setCureSiteName(String v) { cureSiteName = v == null ? "" : v; }
    public long cureAt() { return cureAt; } public void setCureAt(long v) { cureAt = v; }
    public String curedSubrace() { return curedSubrace; } public void setCuredSubrace(String v) { curedSubrace = v == null ? "" : v; }
    public int relapseStage() { return relapseStage; } public void setRelapseStage(int v) { relapseStage = v; }
    public int relapseToldStage() { return relapseToldStage; } public void setRelapseToldStage(int v) { relapseToldStage = v; }
    public boolean confirmationLapsed() { return confirmationLapsed; } public void setConfirmationLapsed(boolean v) { confirmationLapsed = v; }
    public String blessingFaith() { return blessingFaith; } public void setBlessingFaith(String v) { blessingFaith = v == null ? "" : v; }
    public long blessingUntil() { return blessingUntil; } public void setBlessingUntil(long v) { blessingUntil = v; }
    public String wardFaith() { return wardFaith; } public void setWardFaith(String v) { wardFaith = v == null ? "" : v; }
    public long wardUntil() { return wardUntil; } public void setWardUntil(long v) { wardUntil = v; }
    public String wardForm() { return wardForm; } public void setWardForm(String v) { wardForm = v == null ? "" : v; }
    public String citizenPhase() { return citizenPhase; } public void setCitizenPhase(String v) { citizenPhase = v == null ? "" : v; }
    public long citizenDepartDay() { return citizenDepartDay; } public void setCitizenDepartDay(long v) { citizenDepartDay = v; }
    public int citizenOutboundDays() { return citizenOutboundDays; } public void setCitizenOutboundDays(int v) { citizenOutboundDays = v; }
    public int citizenReturnDays() { return citizenReturnDays; } public void setCitizenReturnDays(int v) { citizenReturnDays = v; }
    public boolean citizenRiteDone() { return citizenRiteDone; } public void setCitizenRiteDone(boolean v) { citizenRiteDone = v; }

    /** The temple the pilgrim is currently walking to (circuit-aware). */
    public UUID currentDest() { return circuit && leg == 1 ? dest2TempleId : destTempleId; }

    /** Clear the journey fields (lapse / abandon / completion close-out). Cure + blessing + record persist. */
    public void clearJourney() {
        status = "IDLE"; faith = ""; homeTempleId = null; destTempleId = null; dest2TempleId = null;
        departedAt = 0; riteAt = 0; leg = 0; circuit = false; confirmation = false;
        riteDoneFirstLeg = false; protectionVoided = false;
        citizenPhase = ""; citizenRiteDone = false;
    }
}
