package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** §F13.13 build-time tests for the pilgrimage + blessing pure logic. */
class PilgrimageMathTest {
    private static final long DAY = 86_400_000L;

    // ------------------------------------------------------------ destinations (§F13.2)

    @Test void destinationEligibility() {
        // Holy site of the faith at temple tier: eligible.
        assertTrue(PilgrimageMath.destinationEligible("f1", "f1", "TEMPLE", true, false));
        assertTrue(PilgrimageMath.destinationEligible("f1", "f1", "CATHEDRAL", true, false));
        // Another faith's site: never.
        assertFalse(PilgrimageMath.destinationEligible("f2", "f1", "CATHEDRAL", true, false));
        // A plain temple (not holy, no relic) is NOT a destination.
        assertFalse(PilgrimageMath.destinationEligible("f1", "f1", "TEMPLE", false, false));
        // A shrine is never a destination by tier...
        assertFalse(PilgrimageMath.destinationEligible("f1", "f1", "SHRINE", false, false));
        // ...UNLESS a relic rests there — the relic outranks the tier (§F13.2 exception).
        assertTrue(PilgrimageMath.destinationEligible("f1", "f1", "SHRINE", false, true));
        // A relic temple of the faith at any tier is a destination.
        assertTrue(PilgrimageMath.destinationEligible("f1", "f1", "TEMPLE", false, true));
        // The faithless have no destinations.
        assertFalse(PilgrimageMath.destinationEligible("f1", "", "CATHEDRAL", true, true));
        assertFalse(PilgrimageMath.destinationEligible("f1", null, "CATHEDRAL", true, true));
    }

    @Test void distanceGateAtDeclareAndRite() {
        assertTrue(PilgrimageMath.distanceOk(600, 600, false));   // exactly the minimum counts
        assertTrue(PilgrimageMath.distanceOk(5000, 600, false));
        assertFalse(PilgrimageMath.distanceOk(599.9, 600, false));
        assertFalse(PilgrimageMath.distanceOk(10000, 600, true)); // the home temple itself never counts
        assertFalse(PilgrimageMath.distanceOk(-1, 600, false));   // unprovable distance fails the gate
    }

    // ------------------------------------------------------------ honest travel (R50)

    @Test void displacementVoidClassification() {
        // Ordinary traversal never voids.
        assertEquals(PilgrimageMath.JumpVerdict.OK, PilgrimageMath.classifyJump(50, 100, false, true));
        assertEquals(PilgrimageMath.JumpVerdict.OK, PilgrimageMath.classifyJump(100, 100, false, true));
        // A transport-network cause (port/ship/rail transit state) legitimizes a jump.
        assertEquals(PilgrimageMath.JumpVerdict.OK, PilgrimageMath.classifyJump(5000, 100, true, true));
        // Unexplained displacement — waystones, home teleports, admin TPs — VOIDS under strict (R50).
        assertEquals(PilgrimageMath.JumpVerdict.VOID, PilgrimageMath.classifyJump(101, 100, false, true));
        assertEquals(PilgrimageMath.JumpVerdict.VOID, PilgrimageMath.classifyJump(100000, 100, false, true));
        // Relaxed config: warning only (§F13.3).
        assertEquals(PilgrimageMath.JumpVerdict.WARN, PilgrimageMath.classifyJump(101, 100, false, false));
        assertEquals(PilgrimageMath.JumpVerdict.VOID, PilgrimageMath.classifyTeleport(true));
        assertEquals(PilgrimageMath.JumpVerdict.WARN, PilgrimageMath.classifyTeleport(false));
    }

    // ------------------------------------------------------------ invariants

    @Test void oneActiveAndCooldown() {
        long now = 100 * DAY;
        assertFalse(PilgrimageMath.mayDeclare(true, 0, now, false));        // one at a time (§F13.1)
        assertFalse(PilgrimageMath.mayDeclare(false, now + DAY, now, false)); // cooldown running
        assertTrue(PilgrimageMath.mayDeclare(false, now, now, false));        // cooldown lapsed exactly
        assertTrue(PilgrimageMath.mayDeclare(false, 0, now, false));
        // The confirmation pilgrimage is exempt from the cooldown as a FIRST pilgrimage (§F13.6).
        assertTrue(PilgrimageMath.mayDeclare(false, now + DAY, now, true));
        assertFalse(PilgrimageMath.mayDeclare(true, 0, now, true));           // ...but never two at once
    }

    @Test void ledgerCountingCaps() {
        long now = 200 * DAY, window = 90 * DAY;
        // First completion inside the window counts.
        assertTrue(PilgrimageMath.countsForLedger(0, now, window, 0, 10, 1));
        // A second road inside the per-person window records but does NOT count (§F13.6).
        assertFalse(PilgrimageMath.countsForLedger(now - 10 * DAY, now, window, 0, 10, 1));
        // After the window it counts again.
        assertTrue(PilgrimageMath.countsForLedger(now - 91 * DAY, now, window, 0, 10, 1));
        // The faction period cap binds.
        assertFalse(PilgrimageMath.countsForLedger(0, now, window, 10, 10, 1));
        assertTrue(PilgrimageMath.countsForLedger(0, now, window, 9, 10, 1));
        // A circuit's weight counts against the SAME caps (§F13.14).
        assertFalse(PilgrimageMath.countsForLedger(0, now, window, 9, 10, 2));
        assertTrue(PilgrimageMath.countsForLedger(0, now, window, 8, 10, 2));
    }

    // ------------------------------------------------------------ R49 deadline + staged relapse

    @Test void deadlineClock() {
        long cure = 1000 * DAY;
        assertFalse(PilgrimageMath.deadlinePassed(cure, cure + 29 * DAY, 30));
        assertTrue(PilgrimageMath.deadlinePassed(cure, cure + 30 * DAY, 30));  // the deadline day itself
        assertTrue(PilgrimageMath.deadlinePassed(cure, cure + 90 * DAY, 30));
        assertFalse(PilgrimageMath.deadlinePassed(0, cure + 90 * DAY, 30));    // no cure, no deadline
    }

    @Test void relapseStageCadence() {
        long cure = 1000 * DAY;
        // Before the deadline: no relapse.
        assertEquals(0, PilgrimageMath.relapseStageAt(cure, cure + 29 * DAY, 30, 7, 4));
        // Stage 1 lands the day the deadline passes, then one stage per 7 days.
        assertEquals(1, PilgrimageMath.relapseStageAt(cure, cure + 30 * DAY, 30, 7, 4));
        assertEquals(1, PilgrimageMath.relapseStageAt(cure, cure + 36 * DAY, 30, 7, 4));
        assertEquals(2, PilgrimageMath.relapseStageAt(cure, cure + 37 * DAY, 30, 7, 4));
        assertEquals(3, PilgrimageMath.relapseStageAt(cure, cure + 44 * DAY, 30, 7, 4));
        assertEquals(4, PilgrimageMath.relapseStageAt(cure, cure + 51 * DAY, 30, 7, 4));
        // Capped at FULL RELAPSE forever after.
        assertEquals(4, PilgrimageMath.relapseStageAt(cure, cure + 900 * DAY, 30, 7, 4));
        assertEquals("THE STIRRING", PilgrimageMath.relapseStageName(1));
        assertEquals("THE THIRST", PilgrimageMath.relapseStageName(2));
        assertEquals("THE SHADOW", PilgrimageMath.relapseStageName(3));
        assertEquals("FULL RELAPSE", PilgrimageMath.relapseStageName(4));
    }

    @Test void confirmationHaltsRelapseBeforeFinalStageOnly() {
        assertTrue(PilgrimageMath.confirmationHaltsRelapse(0, 4));
        assertTrue(PilgrimageMath.confirmationHaltsRelapse(1, 4));
        assertTrue(PilgrimageMath.confirmationHaltsRelapse(3, 4));
        // Once FULL RELAPSE has landed there is nothing left to confirm — only a fresh cure (§F13.7).
        assertFalse(PilgrimageMath.confirmationHaltsRelapse(4, 4));
    }

    // ------------------------------------------------------------ R53 similarity

    @Test void similarityRule() {
        // Schism kinship: a branch is similar to its parent, and siblings share a parent.
        assertTrue(PilgrimageMath.similar("parent_heresy_1", "parent", List.of("SEA"), "parent", "", List.of("WAR"), 0.75));
        assertTrue(PilgrimageMath.similar("parent", "", List.of("WAR"), "parent_heresy_1", "parent", List.of("SEA"), 0.75));
        assertTrue(PilgrimageMath.similar("h1", "parent", List.of("SEA"), "h2", "parent", List.of("WAR"), 0.75));
        // Same faith is trivially similar.
        assertTrue(PilgrimageMath.similar("f", "", List.of("SUN"), "f", "", List.of("MOON"), 0.75));
        // Tenet overlap is measured OF THE SMALLER SET: 2 shared of a 2-tenet faith = 1.0.
        assertEquals(1.0, PilgrimageMath.tenetOverlap(List.of("SUN", "HARVEST"), List.of("SUN", "HARVEST", "WAR")), 1e-9);
        assertTrue(PilgrimageMath.similar("a", "", List.of("SUN", "HARVEST"), "b", "", List.of("SUN", "HARVEST"), 0.75));
        // 1 shared of 2 = 0.5 < 0.75: NOT similar.
        assertEquals(0.5, PilgrimageMath.tenetOverlap(List.of("SUN", "HARVEST"), List.of("SUN", "WAR")), 1e-9);
        assertFalse(PilgrimageMath.similar("a", "", List.of("SUN", "HARVEST"), "b", "", List.of("SUN", "WAR"), 0.75));
        // Disjoint tenets: not similar.
        assertFalse(PilgrimageMath.similar("a", "", List.of("SUN", "HARVEST"), "b", "", List.of("SEA", "DARKNESS"), 0.75));
        // Case-insensitive; empty sets never similar by tenets.
        assertTrue(PilgrimageMath.similar("a", "", List.of("sun", "harvest"), "b", "", List.of("SUN", "HARVEST"), 0.75));
        assertEquals(0.0, PilgrimageMath.tenetOverlap(List.of(), List.of("SUN")), 1e-9);
        assertEquals(0.0, PilgrimageMath.tenetOverlap(null, Set.of("SUN")), 1e-9);
    }

    // ------------------------------------------------------------ protection (§F13.8)

    @Test void protectionClassification() {
        assertEquals(PilgrimageMath.Protection.PROTECTED, PilgrimageMath.protection(true, false, false));
        assertEquals(PilgrimageMath.Protection.ORDINARY, PilgrimageMath.protection(false, false, false));
        assertEquals(PilgrimageMath.Protection.ORDINARY, PilgrimageMath.protection(true, true, false));  // voided by own act
        assertEquals(PilgrimageMath.Protection.COMBATANT, PilgrimageMath.protection(true, false, true)); // escorts are combatants
        // Voiding acts.
        assertTrue(PilgrimageMath.voidsProtection("ATTACK", false, false));
        assertFalse(PilgrimageMath.voidsProtection("ATTACK", false, true));   // self-defense is not the act
        assertFalse(PilgrimageMath.voidsProtection("DEFEND", true, true));    // War-tenet defense never voids
        assertTrue(PilgrimageMath.voidsProtection("ESPIONAGE", false, false));
        assertTrue(PilgrimageMath.voidsProtection("WAR_CARGO", false, false));
        assertTrue(PilgrimageMath.voidsProtection("MERCENARY", false, false));
        assertTrue(PilgrimageMath.voidsProtection("SIEGE_ENTRY", false, false));
        assertFalse(PilgrimageMath.voidsProtection("PRAY", false, false));
        // Pilgrim kill: 2x the civilian values by default.
        assertEquals(200.0, PilgrimageMath.pilgrimKillAtrocity(100, 2.0), 1e-9);
        assertEquals(0.0, PilgrimageMath.pilgrimKillAtrocity(-5, 2.0), 1e-9);
    }

    // ------------------------------------------------------------ citizen transit (§F13.4/§F13.5)

    @Test void citizenPhases() {
        assertEquals(2, PilgrimageMath.transitDays(1000, 500));
        assertEquals(1, PilgrimageMath.transitDays(1, 500));      // minimum one day on the road
        assertEquals(3, PilgrimageMath.transitDays(1200, 500));
        // out 2, stay 1, back 2 -> DONE on day 5; completion lands on RETURN's end.
        assertEquals(PilgrimageMath.CitizenPhase.OUTBOUND, PilgrimageMath.citizenPhase(0, 2, 1, 2));
        assertEquals(PilgrimageMath.CitizenPhase.OUTBOUND, PilgrimageMath.citizenPhase(1, 2, 1, 2));
        assertEquals(PilgrimageMath.CitizenPhase.STAY, PilgrimageMath.citizenPhase(2, 2, 1, 2));
        assertEquals(PilgrimageMath.CitizenPhase.RETURN, PilgrimageMath.citizenPhase(3, 2, 1, 2));
        assertEquals(PilgrimageMath.CitizenPhase.RETURN, PilgrimageMath.citizenPhase(4, 2, 1, 2));
        assertEquals(PilgrimageMath.CitizenPhase.DONE, PilgrimageMath.citizenPhase(5, 2, 1, 2));
    }

    // ------------------------------------------------------------ certainty drift (§F13.6)

    @Test void certaintyDriftComposition() {
        // Certainty multiplies drift AWAY from the pilgrim's own faith...
        assertEquals(5.0, PilgrimageMath.driftStepWithCertainty(10, "f1", "f2", 0.5, true), 1e-9);
        // ...never drift TOWARD it, and never when certainty has lapsed.
        assertEquals(10.0, PilgrimageMath.driftStepWithCertainty(10, "f1", "f1", 0.5, true), 1e-9);
        assertEquals(10.0, PilgrimageMath.driftStepWithCertainty(10, "f1", "f2", 0.5, false), 1e-9);
        // The faithless have no certainty to apply.
        assertEquals(10.0, PilgrimageMath.driftStepWithCertainty(10, "", "f2", 0.5, true), 1e-9);
        // Circuit certainty is deeper (0.35).
        assertEquals(3.5, PilgrimageMath.driftStepWithCertainty(10, "f1", "f2", 0.35, true), 1e-9);
    }

    // ------------------------------------------------------------ blessing (Races SPEC Door 3)

    @Test void blessingDurationAndTransmissionGate() {
        long now = 500 * DAY;
        long until = PilgrimageMath.blessingUntil(now, 30);
        assertEquals(now + 30 * DAY, until);
        assertTrue(PilgrimageMath.blessingActive(until, now));
        assertTrue(PilgrimageMath.blessingActive(until, until - 1));
        assertFalse(PilgrimageMath.blessingActive(until, until));   // lapsed at expiry — simply gone
        assertFalse(PilgrimageMath.blessingActive(0, now));          // never blessed
        // While it holds, the transmission chance is ZERO — the sickness cannot take root.
        assertEquals(0.0, PilgrimageMath.transmissionChance(0.02, until, now), 1e-12);
        // After the lapse, feedings roll at full risk.
        assertEquals(0.02, PilgrimageMath.transmissionChance(0.02, until, until), 1e-12);
        // Renewal resets the clock from the renewal instant.
        assertEquals(now + 10 * DAY + 30 * DAY, PilgrimageMath.blessingUntil(now + 10 * DAY, 30));
    }
}
