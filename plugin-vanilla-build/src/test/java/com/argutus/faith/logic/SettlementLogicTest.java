package com.argutus.faith.logic;

import com.argutus.faith.model.Temple;
import com.argutus.faith.store.FaithData;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SettlementLogicTest {
    private static final UUID WIN = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    private static final UUID LOS = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
    private static final long NOW = 1_000_000_000L;

    static final class FakeTreasury implements SettlementLogic.Treasury {
        final Map<UUID, Double> bal = new HashMap<>();
        public double balance(UUID f) { return bal.getOrDefault(f, 0.0); }
        public boolean withdraw(UUID f, double a) { if (balance(f) < a) return false; bal.put(f, balance(f) - a); return true; }
        public boolean deposit(UUID f, double a) { bal.put(f, balance(f) + a); return true; }
    }

    private static FaithData base() {
        FaithData d = new FaithData();
        d.settlements.put(WIN, new com.argutus.faith.model.FactionSettlement(WIN));
        d.settlements.put(LOS, new com.argutus.faith.model.FactionSettlement(LOS));
        return d;
    }

    @Test void templeHandoverFlipsCustodianship() {
        FaithData d = base();
        Temple mine = new Temple(UUID.randomUUID(), "faithA", LOS, "world;0;64;0", "TEMPLE");
        Temple other = new Temple(UUID.randomUUID(), "faithB", LOS, "world;9;64;9", "TEMPLE");
        d.temples.put(mine.id(), mine); d.temples.put(other.id(), other);
        String r = SettlementLogic.apply("TEMPLE_HANDOVER", WIN, LOS, "faithA", d, new FakeTreasury(), null,
                new SettlementLogic.Cfg(30, 10), NOW);
        assertTrue(r.contains("1 temple"));
        assertEquals(WIN, mine.custodianFactionId());
        assertEquals(LOS, other.custodianFactionId()); // other faith untouched
    }

    @Test void holySiteCustodianship() {
        FaithData d = base();
        Temple site = new Temple(UUID.randomUUID(), "faithA", LOS, "world;0;64;0", "CATHEDRAL");
        site.setHolySite(true);
        Temple plain = new Temple(UUID.randomUUID(), "faithA", LOS, "world;5;64;5", "SHRINE");
        d.temples.put(site.id(), site); d.temples.put(plain.id(), plain);
        String r = SettlementLogic.apply("HOLY_SITE_CUSTODIANSHIP", WIN, LOS, "faithA", d, new FakeTreasury(), null,
                new SettlementLogic.Cfg(30, 10), NOW);
        assertTrue(r.contains("1 holy site"));
        assertEquals(WIN, site.custodianFactionId());
        assertEquals(LOS, plain.custodianFactionId());
    }

    @Test void forcedFreedomLocks() {
        FaithData d = base();
        d.settlement(LOS).setStateFaith("faithA");
        String r = SettlementLogic.apply("FORCED_FREEDOM", WIN, LOS, "faithA", d, new FakeTreasury(), null,
                new SettlementLogic.Cfg(30, 10), NOW);
        assertTrue(r.startsWith("FORCED_FREEDOM"));
        assertEquals("", d.settlement(LOS).stateFaith());
        assertEquals("faithA", d.settlement(LOS).previousFaith());
        assertEquals(NOW + 30 * 86_400_000L, d.settlement(LOS).freedomLockUntil());
    }

    @Test void forcedConversionRunsSwitchMachinery() {
        FaithData d = base();
        SettlementLogic.SwitchPerformer sp = (f, faith, auth) -> {
            assertEquals("FORCED", auth);
            d.settlement(f).setStateFaith(faith);
            return "OK: switched";
        };
        String r = SettlementLogic.apply("FORCED_CONVERSION", WIN, LOS, "faithA", d, new FakeTreasury(), sp,
                new SettlementLogic.Cfg(30, 10), NOW);
        assertTrue(r.contains("FORCED_CONVERSION"));
        assertEquals("faithA", d.settlement(LOS).stateFaith());
    }

    @Test void reparationsSplitAcrossFaithFactions() {
        FaithData d = base();
        UUID third = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");
        d.settlements.put(third, new com.argutus.faith.model.FactionSettlement(third));
        d.settlement(WIN).setStateFaith("faithA");
        d.settlement(third).setStateFaith("faithA");
        d.settlement(LOS).setStateFaith("faithB");
        FakeTreasury t = new FakeTreasury();
        t.bal.put(LOS, 1000.0);
        String r = SettlementLogic.apply("REPARATIONS", WIN, LOS, "faithA", d, t, null,
                new SettlementLogic.Cfg(30, 10), NOW);
        assertTrue(r.contains("100.0"));                    // 10% of 1000
        assertEquals(900.0, t.balance(LOS), 0.001);
        assertEquals(50.0, t.balance(WIN), 0.001);          // split across the faith's factions
        assertEquals(50.0, t.balance(third), 0.001);
    }

    @Test void reparationsEmptyTreasury() {
        FaithData d = base();
        String r = SettlementLogic.apply("REPARATIONS", WIN, LOS, "faithA", d, new FakeTreasury(), null,
                new SettlementLogic.Cfg(30, 10), NOW);
        assertTrue(r.contains("0.00 due"));
    }

    @Test void prisonerReleaseMarker() {
        FaithData d = base();
        String r = SettlementLogic.apply("PRISONER_RELEASE", WIN, LOS, "faithA", d, new FakeTreasury(), null,
                new SettlementLogic.Cfg(30, 10), NOW);
        assertEquals("RELEASE_CO_RELIGIONIST:faithA", r);
        assertEquals(java.util.List.of("RELEASE_CO_RELIGIONIST:faithA"), d.pendingReleases);
    }

    @Test void unknownTermFails() {
        FaithData d = base();
        String r = SettlementLogic.apply("ANNEX_EVERYTHING", WIN, LOS, "faithA", d, new FakeTreasury(), null,
                new SettlementLogic.Cfg(30, 10), NOW);
        assertTrue(r.startsWith("FAILED"));
    }
}
