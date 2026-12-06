package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FaithCoreMathTest {

    @Test void compositionBands() {
        assertEquals(FaithCoreMath.Band.HOLY_STATE, FaithCoreMath.compositionBand(95));
        assertEquals(FaithCoreMath.Band.HOLY_STATE, FaithCoreMath.compositionBand(90));
        assertEquals(FaithCoreMath.Band.DOMINANT, FaithCoreMath.compositionBand(80));
        assertEquals(FaithCoreMath.Band.DOMINANT, FaithCoreMath.compositionBand(75));
        assertEquals(FaithCoreMath.Band.FREE, FaithCoreMath.compositionBand(40));
        assertEquals(FaithCoreMath.Band.FREE, FaithCoreMath.compositionBand(10));
        assertEquals(FaithCoreMath.Band.NONE, FaithCoreMath.compositionBand(60));
    }

    @Test void majorityAndShare() {
        Map<String, Integer> counts = Map.of("a", 3, "b", 7, "c", 2);
        assertEquals("b", FaithCoreMath.majorityFaith(counts));
        assertEquals("", FaithCoreMath.majorityFaith(Map.of()));
        assertEquals("", FaithCoreMath.majorityFaith(Map.of("a", 0)));
        assertEquals(58.333, FaithCoreMath.sharePercent(counts, "b"), 0.01);
        assertEquals(0.0, FaithCoreMath.sharePercent(counts, "zzz"), 0.001);
        assertEquals(0.0, FaithCoreMath.sharePercent(Map.of(), "a"), 0.001);
    }

    @Test void presenceRules() {
        assertTrue(FaithCoreMath.presenceSatisfied(10, false, false, false, 10));
        assertTrue(FaithCoreMath.presenceSatisfied(2, true, false, false, 10));
        assertFalse(FaithCoreMath.presenceSatisfied(9.9, false, false, false, 10));
        assertTrue(FaithCoreMath.presenceSatisfied(0, false, true, false, 10));   // secularization waived
        assertTrue(FaithCoreMath.presenceSatisfied(0, false, false, true, 10));  // privilege waived
    }

    @Test void driftMath() {
        assertEquals(0.15, FaithCoreMath.dailyDrift(0.15, false, 0), 0.0001);
        assertEquals(0.30, FaithCoreMath.dailyDrift(0.15, true, 0), 0.0001);   // priest doubles
        assertEquals(0.17, FaithCoreMath.dailyDrift(0.15, false, 0.02), 0.0001);
        assertEquals(0.0, FaithCoreMath.dailyDrift(-5, false, -1), 0.0001);    // negatives clamped
        assertTrue(FaithCoreMath.driftConverts(100));
        assertFalse(FaithCoreMath.driftConverts(99.9));
        assertTrue(FaithCoreMath.loyalistRemnantForms(50));
        assertFalse(FaithCoreMath.loyalistRemnantForms(49.9));
    }

    @Test void synergyFlags() {
        assertTrue(FaithCoreMath.synergyFlags("oligarchy", Set.of("WEALTH"), true, "", null).contains("MERCHANT_CHURCH"));
        assertTrue(FaithCoreMath.synergyFlags("collective", Set.of("HARVEST"), true, "", null).contains("HARVEST_COMMUNION"));
        assertTrue(FaithCoreMath.synergyFlags("monarchy", Set.of("UNDEATH"), true, "ETHNOSTATE", "UNDEAD").contains("DEATH_SANCTIFIED"));
        assertTrue(FaithCoreMath.synergyFlags("oligarchy", Set.of("WEALTH"), false, "", null).isEmpty()); // not state faith
        assertTrue(FaithCoreMath.synergyFlags("monarchy", Set.of("UNDEATH"), true, "ETHNOSTATE", "VAMPIRE").isEmpty()); // not undead race
        assertTrue(FaithCoreMath.synergyFlags("republic", Set.of("WAR"), true, "", null).isEmpty());
    }

    @Test void censureOnlyTheocracyHarvestAtWar() {
        assertEquals(5.0, FaithCoreMath.censureAccrual(true, true, Set.of("HARVEST", "SUN"), 5), 0.001);
        assertEquals(0.0, FaithCoreMath.censureAccrual(false, true, Set.of("HARVEST"), 5), 0.001); // fascist: no censure, schism instead
        assertEquals(0.0, FaithCoreMath.censureAccrual(true, false, Set.of("HARVEST"), 5), 0.001); // at peace
        assertEquals(0.0, FaithCoreMath.censureAccrual(true, true, Set.of("WAR"), 5), 0.001);      // tenet not violated
    }

    @Test void fascistConflict() {
        assertTrue(FaithCoreMath.fascistTenetConflict(true, true, Set.of("HARVEST", "SUN")));
        assertFalse(FaithCoreMath.fascistTenetConflict(true, true, Set.of("WAR", "SUN")));
        assertFalse(FaithCoreMath.fascistTenetConflict(false, true, Set.of("HARVEST")));
        assertFalse(FaithCoreMath.fascistTenetConflict(true, false, Set.of("HARVEST")));
    }

    @Test void persecutionWindow() {
        long now = 1_000_000_000L; long day = 86_400_000L;
        List<String> ledger = List.of(
                "faithA|" + "11111111-1111-1111-1111-111111111111" + "|40|" + (now - day),
                "faithA|" + "11111111-1111-1111-1111-111111111111" + "|70|" + (now - 40 * day), // outside 30d window
                "faithB|" + "11111111-1111-1111-1111-111111111111" + "|999|" + now,               // other faith
                "faithA|" + "22222222-2222-2222-2222-222222222222" + "|999|" + now,               // other faction
                "garbage");
        assertEquals(40.0, FaithCoreMath.persecutionWithinWindow(ledger, "faithA",
                "11111111-1111-1111-1111-111111111111", now, 30 * day), 0.001);
    }

    @Test void apostasyWindow() {
        long now = 1_000_000_000L; long day = 86_400_000L;
        assertTrue(FaithCoreMath.apostasyActive("faithA", "faithA", now - 5 * day, now, 30 * day));
        assertFalse(FaithCoreMath.apostasyActive("faithA", "faithA", now - 31 * day, now, 30 * day));
        assertFalse(FaithCoreMath.apostasyActive("faithB", "faithA", now - day, now, 30 * day));
        assertFalse(FaithCoreMath.apostasyActive("", "faithA", now - day, now, 30 * day));
        assertFalse(FaithCoreMath.apostasyActive("faithA", "faithA", 0, now, 30 * day));
    }

    @Test void splitEvenlyRounding() {
        List<Double> s = FaithCoreMath.splitEvenly(100, 3);
        assertEquals(3, s.size());
        assertEquals(100.0, s.stream().mapToDouble(Double::doubleValue).sum(), 0.001);
        assertEquals(List.of(50.0, 50.0), FaithCoreMath.splitEvenly(100, 2));
        assertTrue(FaithCoreMath.splitEvenly(100, 0).isEmpty());
        assertTrue(FaithCoreMath.splitEvenly(0, 3).isEmpty());
    }

    @Test void prophetEligibility() {
        assertTrue(FaithCoreMath.prophetEligible(5, 5));
        assertFalse(FaithCoreMath.prophetEligible(4, 5));
    }

    @Test void tenetValidation() {
        assertTrue(Tenets.validPair(List.of("HARVEST", "SUN"), false));
        assertFalse(Tenets.validPair(List.of("HARVEST", "HARVEST"), false));
        assertFalse(Tenets.validPair(List.of("HARVEST"), false));
        assertFalse(Tenets.validPair(List.of("HARVEST", "SUN", "SEA"), false));
        assertFalse(Tenets.validPair(List.of("LEADER", "NATION"), false)); // reserved: cult only
        assertTrue(Tenets.validPair(List.of("LEADER", "NATION"), true));
        assertFalse(Tenets.validPair(List.of("BOGUS", "SUN"), false));
        assertTrue(Tenets.isDark(List.of("DEATH", "CRAFT")));
        assertFalse(Tenets.isDark(List.of("SUN", "CRAFT")));
    }
}
