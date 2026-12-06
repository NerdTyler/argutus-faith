package com.argutus.faith.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Per-faction religious settlement record (FAITH-SPEC §F9/F12).
 * theocracyPrivilege: AVAILABLE / CONSUMED / NONE. The privilege attaches
 * to "a Theocracy that has never held a state faith".
 */
public final class FactionSettlement {
    private final UUID factionId;
    private String stateFaith = "", previousFaith = "";
    private boolean settlementPending;
    private String theocracyPrivilege = "NONE";
    private boolean neverHeldStateFaith = true;
    private long lastSwitchAt, freedomLockUntil, switchShockUntil;
    private double censurePressure;
    private final List<String> history = new ArrayList<>();
    // §F15 settlement-shard envelope (1.2.16, registry records only; absent from local maps unless set)
    private long registryRevision; private String registryWriter = "";
    /** Epoch millis the pending settlement was resolved at (stamped by MigrationLogic.resolvePending);
     *  0 on records resolved before 1.2.16 — resolutionTimestamp() falls back to the history/signature. */
    private long resolvedAt;

    public FactionSettlement(UUID factionId) { this.factionId = factionId; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("faction", factionId.toString()); m.put("state-faith", stateFaith);
        m.put("previous-faith", previousFaith); m.put("pending", settlementPending);
        m.put("privilege", theocracyPrivilege); m.put("never-held", neverHeldStateFaith);
        m.put("last-switch-at", lastSwitchAt); m.put("freedom-lock-until", freedomLockUntil);
        m.put("shock-until", switchShockUntil); m.put("censure", censurePressure);
        m.put("history", new ArrayList<>(history));
        return m;
    }

    @SuppressWarnings("unchecked")
    public static FactionSettlement fromMap(Map<String, Object> m) {
        FactionSettlement s = new FactionSettlement(UUID.fromString(String.valueOf(m.get("faction"))));
        s.stateFaith = String.valueOf(m.getOrDefault("state-faith", ""));
        s.previousFaith = String.valueOf(m.getOrDefault("previous-faith", ""));
        s.settlementPending = Boolean.TRUE.equals(m.get("pending"));
        s.theocracyPrivilege = String.valueOf(m.getOrDefault("privilege", "NONE"));
        s.neverHeldStateFaith = !Boolean.FALSE.equals(m.get("never-held"));
        s.lastSwitchAt = m.get("last-switch-at") instanceof Number n ? n.longValue() : 0L;
        s.freedomLockUntil = m.get("freedom-lock-until") instanceof Number n ? n.longValue() : 0L;
        s.switchShockUntil = m.get("shock-until") instanceof Number n ? n.longValue() : 0L;
        s.censurePressure = m.get("censure") instanceof Number n ? n.doubleValue() : 0.0;
        if (m.get("history") instanceof List<?> l) for (Object o : l) s.history.add(String.valueOf(o));
        return s;
    }

    // ---- §F15 settlement-shard envelope (1.2.16) ----

    public Map<String, Object> toRegistryMap() {
        Map<String, Object> m = toMap();
        m.put("revision", registryRevision); m.put("writer", registryWriter); m.put("resolved-at", resolvedAt);
        return m;
    }

    public static FactionSettlement fromRegistryMap(Map<String, Object> m) {
        FactionSettlement s = fromMap(m);
        s.registryRevision = m.get("revision") instanceof Number n ? n.longValue() : 1;
        s.registryWriter = String.valueOf(m.getOrDefault("writer", ""));
        s.resolvedAt = m.get("resolved-at") instanceof Number n ? n.longValue() : 0L;
        return s;
    }

    public long registryRevision() { return registryRevision; } public void setRegistryRevision(long v) { registryRevision = v; }
    public String registryWriter() { return registryWriter; } public void setRegistryWriter(String v) { registryWriter = v == null ? "" : v; }
    public long resolvedAt() { return resolvedAt; } public void setResolvedAt(long v) { resolvedAt = v; }

    /** RESOLVED = the §F12 settlement is no longer pending. */
    public boolean resolved() { return !settlementPending; }

    /**
     * When this settlement was resolved, best evidence available: the explicit
     * resolved-at stamp (1.2.16+), else the newest SETTLEMENT_RESOLVED history
     * line's timestamp, else lastSwitchAt for a resolved record (a switch is
     * what resolved the live pre-shard records). 0 = no evidence (PENDING
     * records, or a resolution nothing timestamped).
     */
    public long resolutionTimestamp() {
        if (settlementPending) return 0L;
        if (resolvedAt > 0) return resolvedAt;
        long best = 0;
        for (String line : history) {
            if (line == null || !line.contains("SETTLEMENT_RESOLVED")) continue;
            int bar = line.indexOf('|');
            if (bar > 0) try { best = Math.max(best, Long.parseLong(line.substring(0, bar).trim())); }
            catch (NumberFormatException ignored) {}
        }
        return best > 0 ? best : lastSwitchAt;
    }

    public UUID factionId() { return factionId; }
    public String stateFaith() { return stateFaith; }
    public void setStateFaith(String v) {
        stateFaith = v == null ? "" : v;
        if (!stateFaith.isEmpty()) neverHeldStateFaith = false;
    }
    public String previousFaith() { return previousFaith; } public void setPreviousFaith(String v) { previousFaith = v == null ? "" : v; }
    public boolean settlementPending() { return settlementPending; } public void setSettlementPending(boolean v) { settlementPending = v; }
    public String theocracyPrivilege() { return theocracyPrivilege; } public void setTheocracyPrivilege(String v) { theocracyPrivilege = v; }
    public boolean neverHeldStateFaith() { return neverHeldStateFaith; } public void setNeverHeldStateFaith(boolean v) { neverHeldStateFaith = v; }
    public long lastSwitchAt() { return lastSwitchAt; } public void setLastSwitchAt(long v) { lastSwitchAt = v; }
    public long freedomLockUntil() { return freedomLockUntil; } public void setFreedomLockUntil(long v) { freedomLockUntil = v; }
    public long switchShockUntil() { return switchShockUntil; } public void setSwitchShockUntil(long v) { switchShockUntil = v; }
    public double censurePressure() { return censurePressure; } public void setCensurePressure(double v) { censurePressure = v; }
    public List<String> history() { return history; }
    public void addHistory(String line) { history.add(line); }
}
