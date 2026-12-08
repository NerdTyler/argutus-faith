package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CureMathTest {
    private static final long DAY = 86_400_000L;

    @Test void tierForAgeBoundaries() {
        long fresh = DAY, established = 30 * DAY;
        assertEquals("SHRINE", CureMath.tierForAge(0, fresh, established));
        assertEquals("SHRINE", CureMath.tierForAge(fresh, fresh, established));       // exactly fresh -> SHRINE
        assertEquals("TEMPLE", CureMath.tierForAge(fresh + 1, fresh, established));
        assertEquals("TEMPLE", CureMath.tierForAge(established, fresh, established)); // exactly established -> TEMPLE
        assertEquals("CATHEDRAL", CureMath.tierForAge(established + 1, fresh, established));
        assertEquals("CATHEDRAL", CureMath.tierForAge(365 * DAY, fresh, established));
        assertEquals("SHRINE", CureMath.tierForAge(-5000, fresh, established));       // negative clamps to fresh
    }

    @Test void tierRankValues() {
        assertEquals(1, CureMath.tierRank("SHRINE"));
        assertEquals(2, CureMath.tierRank("TEMPLE"));
        assertEquals(3, CureMath.tierRank("CATHEDRAL"));
        assertEquals(3, CureMath.tierRank("cathedral")); // case-insensitive
        assertEquals(0, CureMath.tierRank("CHAPEL"));
        assertEquals(0, CureMath.tierRank(""));
        assertEquals(0, CureMath.tierRank(null));
        assertTrue(CureMath.tierRank("SHRINE") < CureMath.tierRank("TEMPLE"));
        assertTrue(CureMath.tierRank("TEMPLE") < CureMath.tierRank("CATHEDRAL"));
    }

    // 1.2.12 audit-fix (LARGE-1): tierAtLeast is the ONE comparison
    // behind every fixed-TEMPLE-tier gate (player bestowal quote +
    // perform, the NPC pass) — pin its boundary here.
    @Test void tierAtLeastMeetsOrExceeds() {
        assertFalse(CureMath.tierAtLeast("SHRINE", "TEMPLE"));   // below the fixed bestowal tier: refused
        assertTrue(CureMath.tierAtLeast("TEMPLE", "TEMPLE"));    // exactly at the tier: allowed
        assertTrue(CureMath.tierAtLeast("CATHEDRAL", "TEMPLE")); // above: allowed
        assertTrue(CureMath.tierAtLeast("temple", "TEMPLE"));    // case-insensitive, like tierRank
        assertFalse(CureMath.tierAtLeast("CHAPEL", "TEMPLE"));   // unknown tier ranks 0: refused
        assertFalse(CureMath.tierAtLeast(null, "TEMPLE"));
        assertTrue(CureMath.tierAtLeast("SHRINE", "SHRINE"));
        assertFalse(CureMath.tierAtLeast("TEMPLE", "CATHEDRAL"));
    }

    @Test void postureFromTenets() {
        assertEquals(CureMath.Posture.REFUSE, CureMath.posture(List.of("UNDEATH", "HARVEST")));
        assertEquals(CureMath.Posture.REFUSE, CureMath.posture(List.of("HARVEST", "DEATH")));
        assertEquals(CureMath.Posture.REFUSE, CureMath.posture(List.of("SUN", "UNDEATH"))); // refusal wins over mission
        assertEquals(CureMath.Posture.REFUSE, CureMath.posture(List.of("undeath")));        // case-insensitive
        assertEquals(CureMath.Posture.MISSION, CureMath.posture(List.of("SUN", "HARVEST")));
        assertEquals(CureMath.Posture.MISSION, CureMath.posture(List.of("sun")));
        assertEquals(CureMath.Posture.STANDARD, CureMath.posture(List.of("HARVEST", "CRAFT")));
        assertEquals(CureMath.Posture.STANDARD, CureMath.posture(List.of()));
        assertEquals(CureMath.Posture.STANDARD, CureMath.posture(null));
    }

    @Test void costByPosture() {
        assertEquals(-1, CureMath.cost(100, "REFUSE", 0.5), 0.001);
        assertEquals(-1, CureMath.cost(100, CureMath.Posture.REFUSE, 0.5), 0.001);
        assertEquals(50, CureMath.cost(100, "MISSION", 0.5), 0.001);
        assertEquals(200, CureMath.cost(400, CureMath.Posture.MISSION, 0.5), 0.001);
        assertEquals(100, CureMath.cost(100, "STANDARD", 0.5), 0.001);
        assertEquals(25, CureMath.cost(25, "WHATEVER", 0.5), 0.001); // unknown posture pays full
        assertEquals(25, CureMath.cost(25, (String) null, 0.5), 0.001);
    }

    // 1.2.7 (GUI-flow L1): the confirm screen's printed price IS
    // baseCost(required) through cost(posture) — pin the audit's
    // figures at the shipped config defaults (25 / 100 / 400).
    @Test void baseCostByTier() {
        assertEquals(25, CureMath.baseCost("SHRINE", 25, 100, 400), 0.001);
        assertEquals(100, CureMath.baseCost("TEMPLE", 25, 100, 400), 0.001);
        assertEquals(400, CureMath.baseCost("CATHEDRAL", 25, 100, 400), 0.001);
        assertEquals(400, CureMath.baseCost("cathedral", 25, 100, 400), 0.001); // case-insensitive
        assertEquals(100, CureMath.baseCost("CHAPEL", 25, 100, 400), 0.001);    // unknown prices as TEMPLE
        assertEquals(100, CureMath.baseCost(null, 25, 100, 400), 0.001);
        // The exact confirm figures: tier base x posture.
        assertEquals(25, CureMath.cost(CureMath.baseCost("SHRINE", 25, 100, 400), "STANDARD", 0.5), 0.001);
        assertEquals(50, CureMath.cost(CureMath.baseCost("TEMPLE", 25, 100, 400), "MISSION", 0.5), 0.001);
        assertEquals(400, CureMath.cost(CureMath.baseCost("CATHEDRAL", 25, 100, 400), "STANDARD", 0.5), 0.001);
        assertEquals(200, CureMath.cost(CureMath.baseCost("CATHEDRAL", 25, 100, 400), "MISSION", 0.5), 0.001);
    }

    @Test void failureChanceOnlyCathedral() {
        assertEquals(0.25, CureMath.failureChance("CATHEDRAL", 0.25), 0.001);
        assertEquals(0.25, CureMath.failureChance("cathedral", 0.25), 0.001);
        assertEquals(0.0, CureMath.failureChance("TEMPLE", 0.25), 0.001);
        assertEquals(0.0, CureMath.failureChance("SHRINE", 0.25), 0.001);
        assertEquals(0.0, CureMath.failureChance(null, 0.25), 0.001);
        assertEquals(0.0, CureMath.failureChance("CATHEDRAL", 0.0), 0.001);
    }

    // 1.2.18: the curable-subrace vocabulary — eligibility is EITHER curse.
    @Test void curableSubraceVocabulary() {
        assertEquals("VAMPIRE", CureMath.normalizeSubrace("VAMPIRE"));
        assertEquals("VAMPIRE", CureMath.normalizeSubrace("Vampire"));
        assertEquals("WEREWOLF", CureMath.normalizeSubrace("WEREWOLF"));
        assertEquals("WEREWOLF", CureMath.normalizeSubrace("werewolf"));
        assertEquals("", CureMath.normalizeSubrace(""));
        assertEquals("", CureMath.normalizeSubrace(null));
        assertEquals("", CureMath.normalizeSubrace("ELF"));
        assertTrue(CureMath.isCurableSubrace("VAMPIRE"));
        assertTrue(CureMath.isCurableSubrace("WEREWOLF"));
        assertFalse(CureMath.isCurableSubrace(""));
        assertFalse(CureMath.isCurableSubrace(null));
        assertEquals("vampire", CureMath.subraceDisplay("VAMPIRE"));
        assertEquals("werewolf", CureMath.subraceDisplay("WEREWOLF"));
        assertEquals("vampirism", CureMath.conditionDisplay("VAMPIRE"));
        assertEquals("lycanthropy", CureMath.conditionDisplay("WEREWOLF"));
    }

    // 1.2.18: the relapse-state mapping — WEREWOLF_AGAIN is the parallel
    // state; every pre-1.2.18 mapping is unchanged, and any *_AGAIN state
    // reads as the full-relapse stage 4 on the Races FaithHook contract.
    @Test void relapseStateMapping() {
        assertEquals("VAMPIRE_AGAIN", CureMath.relapseStateFor("VAMPIRE"));
        assertEquals("WEREWOLF_AGAIN", CureMath.relapseStateFor("WEREWOLF"));
        assertEquals("VAMPIRE_AGAIN", CureMath.relapseStateFor(""));   // legacy unstamped cure = vampire
        assertEquals("VAMPIRE_AGAIN", CureMath.relapseStateFor(null));
        assertEquals("VAMPIRE", CureMath.subraceForRelapseState("VAMPIRE_AGAIN"));
        assertEquals("WEREWOLF", CureMath.subraceForRelapseState("WEREWOLF_AGAIN"));
        assertEquals("", CureMath.subraceForRelapseState("CONFIRMED"));
        assertEquals(4, CureMath.relapseStageForCureState("VAMPIRE_AGAIN", 0));
        assertEquals(4, CureMath.relapseStageForCureState("WEREWOLF_AGAIN", 0));
        assertEquals(0, CureMath.relapseStageForCureState("CONFIRMED", 3));
        assertEquals(0, CureMath.relapseStageForCureState("NONE", 0));
        assertEquals(2, CureMath.relapseStageForCureState("UNCONFIRMED", 2));
        // The enum vocabulary appends WEREWOLF_AGAIN LAST: old ordinals unchanged.
        assertEquals(0, PilgrimageMath.CureState.NONE.ordinal());
        assertEquals(4, PilgrimageMath.CureState.VAMPIRE_AGAIN.ordinal());
        assertEquals(5, PilgrimageMath.CureState.WEREWOLF_AGAIN.ordinal());
    }

    @Test void prestigeWindow() {
        long now = 100 * DAY, window = 30 * DAY;
        assertTrue(CureMath.prestigeAllowed(0, now, window));                 // never granted
        assertTrue(CureMath.prestigeAllowed(now - window, now, window));      // exactly at the window edge
        assertTrue(CureMath.prestigeAllowed(now - window - 1, now, window));
        assertFalse(CureMath.prestigeAllowed(now - window + 1, now, window)); // still inside the window
        assertFalse(CureMath.prestigeAllowed(now, now, window));
    }
}
