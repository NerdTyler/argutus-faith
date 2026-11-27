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
