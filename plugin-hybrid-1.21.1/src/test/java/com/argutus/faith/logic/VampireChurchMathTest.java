package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * §F14 pins (1.2.12): the vampire-church law's pure core — the
 * founder-stamp derivation ladder, the ONE availability compositions,
 * citizen bestowal willingness, the ward's form + suppression rules,
 * urging, and the NPC-officiation predicates. The manager composes
 * these from live hook reads; the pins hold the compositions.
 */
class VampireChurchMathTest {

    private static final long FOUNDED = 1_000_000L;

    // ------------------------------------------------------------ derivation ladder (§F14.2)

    @Test void rung1NoFounderPersonStampsFalse() {
        // SEEDED / blank founderId / cult: nobody who could have been a vampire.
        assertEquals(VampireChurchMath.StampResult.FALSE,
                VampireChurchMath.derivePlayerStamp(false, false, null, 0, FOUNDED, null, 0));
        assertEquals(VampireChurchMath.StampResult.FALSE,
                VampireChurchMath.derivePlayerStamp(false, true, Boolean.TRUE, 1, FOUNDED, Boolean.TRUE, 1));
    }

    @Test void missingRacesHookDefersNeverGuesses() {
        // Races absent at this boot: the record stays un-derived.
        assertEquals(VampireChurchMath.StampResult.DEFER,
                VampireChurchMath.derivePlayerStamp(true, false, null, 0, FOUNDED, null, 0));
    }

    @Test void rung2TurnedBeforeFoundingStampsTrue() {
        // Tyler's own religion: turned 2026-11-27, founded 2026-11-29.
        assertEquals(VampireChurchMath.StampResult.TRUE,
                VampireChurchMath.derivePlayerStamp(true, true, Boolean.TRUE, FOUNDED - 2 * 86_400_000L, FOUNDED, null, 0));
        // Turned exactly AT the founding instant counts (<= createdAt).
        assertEquals(VampireChurchMath.StampResult.TRUE,
                VampireChurchMath.derivePlayerStamp(true, true, Boolean.TRUE, FOUNDED, FOUNDED, null, 0));
    }

    @Test void rung3TurnedAfterFoundingNoHistoryStampsFalse() {
        assertEquals(VampireChurchMath.StampResult.FALSE,
                VampireChurchMath.derivePlayerStamp(true, true, Boolean.TRUE, FOUNDED + 1000, FOUNDED, Boolean.FALSE, 0));
    }

    @Test void rung4ReTurnShadowProvenByLineage() {
        // Vampire at founding, cured, re-turned after: presents as
        // rung 3 (current since > createdAt) but the lineage turning
        // predates the founding -> TRUE.
        assertEquals(VampireChurchMath.StampResult.TRUE,
                VampireChurchMath.derivePlayerStamp(true, true, Boolean.TRUE, FOUNDED + 5000, FOUNDED,
                        Boolean.TRUE, FOUNDED - 5000));
    }

    @Test void rung4CuredFounderProvenByLineage() {
        // Not currently a vampire at all, but the lineage turning predates the founding.
        assertEquals(VampireChurchMath.StampResult.TRUE,
                VampireChurchMath.derivePlayerStamp(true, true, Boolean.FALSE, 0, FOUNDED,
                        Boolean.TRUE, FOUNDED - 1));
    }

    @Test void rung5UnknowableFallsBackFalseAndUnresolved() {
        // History exists but nothing datable before the founding.
        assertEquals(VampireChurchMath.StampResult.UNRESOLVED_FALSE,
                VampireChurchMath.derivePlayerStamp(true, true, Boolean.FALSE, 0, FOUNDED, Boolean.TRUE, 0));
        assertEquals(VampireChurchMath.StampResult.UNRESOLVED_FALSE,
                VampireChurchMath.derivePlayerStamp(true, true, Boolean.TRUE, FOUNDED + 9, FOUNDED, Boolean.TRUE, FOUNDED + 9));
        // The history seam itself is unavailable.
        assertEquals(VampireChurchMath.StampResult.UNRESOLVED_FALSE,
                VampireChurchMath.derivePlayerStamp(true, true, Boolean.FALSE, 0, FOUNDED, null, 0));
        // Never of the blood at all: proven FALSE, not unresolved.
        assertEquals(VampireChurchMath.StampResult.FALSE,
                VampireChurchMath.derivePlayerStamp(true, true, Boolean.FALSE, 0, FOUNDED, Boolean.FALSE, 0));
    }

    @Test void citizenDerivationCollapsesToCurrentRead() {
        assertEquals(VampireChurchMath.StampResult.TRUE,
                VampireChurchMath.deriveCitizenStamp(true, Boolean.TRUE));
        // A citizen founder who is not a vampire now is UNKNOWABLE
        // (citizens keep no history) -> the rung-5 fallback.
        assertEquals(VampireChurchMath.StampResult.UNRESOLVED_FALSE,
                VampireChurchMath.deriveCitizenStamp(true, Boolean.FALSE));
        assertEquals(VampireChurchMath.StampResult.DEFER,
                VampireChurchMath.deriveCitizenStamp(false, null));
    }

    // ------------------------------------------------------------ availability compositions (§F14.1 / §F14.4)

    @Test void cureAvailabilityMatrix() {
        // The stamp governs over tenets: a stamped REFUSE faith BESTOWS (the founder reason is the truer one).
        assertEquals(VampireChurchMath.RiteStanding.BESTOWS,
                VampireChurchMath.cureAvailability(CureMath.Posture.REFUSE, true, false));
        assertEquals(VampireChurchMath.RiteStanding.BESTOWS,
                VampireChurchMath.cureAvailability(CureMath.Posture.STANDARD, true, true));
        // The leader gate precedes posture.
        assertEquals(VampireChurchMath.RiteStanding.SUSPENDED_LEADER,
                VampireChurchMath.cureAvailability(CureMath.Posture.REFUSE, false, true));
        assertEquals(VampireChurchMath.RiteStanding.SUSPENDED_LEADER,
                VampireChurchMath.cureAvailability(CureMath.Posture.MISSION, false, true));
        assertEquals(VampireChurchMath.RiteStanding.REFUSES_TENETS,
                VampireChurchMath.cureAvailability(CureMath.Posture.REFUSE, false, false));
        assertEquals(VampireChurchMath.RiteStanding.CURES,
                VampireChurchMath.cureAvailability(CureMath.Posture.STANDARD, false, false));
        assertEquals(VampireChurchMath.RiteStanding.CURES,
                VampireChurchMath.cureAvailability(CureMath.Posture.MISSION, false, false));
    }

    @Test void leaderFlipLiftsSuspension() {
        // The gate is LIVE: the same temple, the day a mortal leads, cures again.
        assertEquals(VampireChurchMath.RiteStanding.SUSPENDED_LEADER,
                VampireChurchMath.cureAvailability(CureMath.Posture.STANDARD, false, true));
        assertEquals(VampireChurchMath.RiteStanding.CURES,
                VampireChurchMath.cureAvailability(CureMath.Posture.STANDARD, false, false));
    }

    @Test void blessingAvailabilityMatrix() {
        assertEquals(VampireChurchMath.BlessingStanding.REMOVED_FOUNDER,
                VampireChurchMath.blessingAvailability(CureMath.Posture.REFUSE, true, false));
        assertEquals(VampireChurchMath.BlessingStanding.REMOVED_FOUNDER,
                VampireChurchMath.blessingAvailability(CureMath.Posture.STANDARD, true, true));
        assertEquals(VampireChurchMath.BlessingStanding.SUSPENDED_LEADER,
                VampireChurchMath.blessingAvailability(CureMath.Posture.STANDARD, false, true));
        assertEquals(VampireChurchMath.BlessingStanding.REFUSES_TENETS,
                VampireChurchMath.blessingAvailability(CureMath.Posture.REFUSE, false, false));
        assertEquals(VampireChurchMath.BlessingStanding.BLESSES,
                VampireChurchMath.blessingAvailability(CureMath.Posture.MISSION, false, false));
        // Leader flip lifts the blessing suspension exactly as it lifts the cure's.
        assertEquals(VampireChurchMath.BlessingStanding.BLESSES,
                VampireChurchMath.blessingAvailability(CureMath.Posture.STANDARD, false, false));
    }

    @Test void directoryLinesPerReligion() {
        assertEquals("Rites: BESTOWS vampirism — a vampire's church; never cures",
                VampireChurchMath.religionRitesLine(CureMath.Posture.STANDARD, true));
        assertEquals("Rites: does not cure (tenets)",
                VampireChurchMath.religionRitesLine(CureMath.Posture.REFUSE, false));
        assertEquals("Rites: cures vampirism and lycanthropy",
                VampireChurchMath.religionRitesLine(CureMath.Posture.MISSION, false));
        assertEquals("Blessing: removed — a vampire's church",
                VampireChurchMath.religionBlessingLine(CureMath.Posture.STANDARD, true));
        assertEquals("Blessing: blesses against the sickness",
                VampireChurchMath.religionBlessingLine(CureMath.Posture.STANDARD, false));
        assertEquals("Blessing: does not bless (tenets)",
                VampireChurchMath.religionBlessingLine(CureMath.Posture.REFUSE, false));
    }

    // ------------------------------------------------------------ bestowal (§F14.3)

    @Test void citizenWillingnessMirror() {
        // Own faith IS the bestowing faith -> accepts (even a MISSION-posture own faith: it IS this church).
        assertEquals(VampireChurchMath.Willingness.ACCEPTS,
                VampireChurchMath.citizenBestowalWillingness(CureMath.Posture.MISSION, true, false));
        // REFUSE-class own faith embraces the condition -> accepts.
        assertEquals(VampireChurchMath.Willingness.ACCEPTS,
                VampireChurchMath.citizenBestowalWillingness(CureMath.Posture.REFUSE, false, false));
        // MISSION (SUN) own faith -> refuses: their faith exists to cure this.
        assertEquals(VampireChurchMath.Willingness.REFUSES_MISSION,
                VampireChurchMath.citizenBestowalWillingness(CureMath.Posture.MISSION, false, false));
        // STANDARD / faithless -> brought willingly.
        assertEquals(VampireChurchMath.Willingness.ACCEPTS,
                VampireChurchMath.citizenBestowalWillingness(CureMath.Posture.STANDARD, false, false));
        // The blessing bars it outright, ahead of every axis.
        assertEquals(VampireChurchMath.Willingness.REFUSES_BLESSED,
                VampireChurchMath.citizenBestowalWillingness(CureMath.Posture.REFUSE, true, true));
    }

    @Test void convertThenWillingEndToEnd() {
        // §F14.6(b): a MISSION adherent refuses while the faith is
        // held; after urging converts them, the SAME evaluation —
        // reading current faith — returns own-faith acceptance.
        assertEquals(VampireChurchMath.Willingness.REFUSES_MISSION,
                VampireChurchMath.citizenBestowalWillingness(CureMath.Posture.MISSION, false, false));
        assertEquals(VampireChurchMath.Willingness.ACCEPTS,
                VampireChurchMath.citizenBestowalWillingness(CureMath.Posture.STANDARD, true, false));
        // ...but converted-and-still-blessed is refused on the blessing bar.
        assertEquals(VampireChurchMath.Willingness.REFUSES_BLESSED,
                VampireChurchMath.citizenBestowalWillingness(CureMath.Posture.STANDARD, true, true));
    }

    @Test void openCureStateBarsBestowal() {
        assertTrue(VampireChurchMath.openCureState("UNCONFIRMED")); // relapse stages live under this state too
        assertFalse(VampireChurchMath.openCureState("CONFIRMED"));  // a confirmed cure may be re-turned
        assertFalse(VampireChurchMath.openCureState("NONE"));
        assertFalse(VampireChurchMath.openCureState("VAMPIRE_AGAIN")); // closed record; refused separately as already-a-vampire
        assertFalse(VampireChurchMath.openCureState(null));
    }

    @Test void pendingBestowalExpiryChargesNothing() {
        // The pending record's whole lifecycle is its expiry read:
        // live before, dead at/after — and expiry is the only
        // difference between a chargeable accept and no record at all.
        assertTrue(VampireChurchMath.pendingLive(61_000L, 60_999L));
        assertFalse(VampireChurchMath.pendingLive(61_000L, 61_000L));
        assertFalse(VampireChurchMath.pendingLive(61_000L, 999_999L));
    }

    @Test void bestowalPricesOnTheMissionRow() {
        assertEquals(50.0, VampireChurchMath.bestowalCost(100, 0.5), 1e-9); // the shipped defaults: 100 x 0.5
        assertEquals(100.0, VampireChurchMath.bestowalCost(100, 1.0), 1e-9);
    }

    // ------------------------------------------------------------ the ward (§F14.4)

    @Test void wardFormSelectionIsPure() {
        assertEquals(VampireChurchMath.WardForm.MANTLE, VampireChurchMath.wardForm(true, false));
        assertEquals(VampireChurchMath.WardForm.MANTLE, VampireChurchMath.wardForm(false, true));
        assertEquals(VampireChurchMath.WardForm.MANTLE, VampireChurchMath.wardForm(true, true));
        assertEquals(VampireChurchMath.WardForm.WARD, VampireChurchMath.wardForm(false, false));
    }

    @Test void wardDurationMathAndBoundary() {
        long now = 1_700_000_000_000L;
        long until = PilgrimageMath.wardUntil(now, 30);
        assertEquals(now + 30 * 60_000L, until);
        assertTrue(PilgrimageMath.wardActive(until, now));
        assertTrue(PilgrimageMath.wardActive(until, until - 1));
        assertFalse(PilgrimageMath.wardActive(until, until)); // the window closes ON the boundary
        // Refresh, never stack: a second grant recomputes from ITS now.
        long later = now + 10 * 60_000L;
        assertEquals(later + 30 * 60_000L, PilgrimageMath.wardUntil(later, 30));
    }

    @Test void targetSuppressionPredicate() {
        // Acquisition is suppressed for the warded...
        assertTrue(VampireChurchMath.targetSuppressed(true, "CLOSEST_PLAYER"));
        assertTrue(VampireChurchMath.targetSuppressed(true, "CLOSEST_ENTITY"));
        assertTrue(VampireChurchMath.targetSuppressed(true, "RANDOM_TARGET"));
        assertTrue(VampireChurchMath.targetSuppressed(true, null));
        // ...retaliation NEVER is (provocation is not covered)...
        assertFalse(VampireChurchMath.targetSuppressed(true, "TARGET_ATTACKED_ENTITY"));
        assertFalse(VampireChurchMath.targetSuppressed(true, "TARGET_ATTACKED_NEARBY_ENTITY"));
        // ...and the unwarded are never suppressed.
        assertFalse(VampireChurchMath.targetSuppressed(false, "CLOSEST_PLAYER"));
        assertFalse(VampireChurchMath.targetSuppressed(false, "RANDOM_TARGET"));
    }

    // 1.2.12 audit-fix (SMALL-2): the grant-time sweep is a true
    // 32-block RADIUS (§F14.4), not the ±32 box the candidate fetch
    // returns — a hostile on a box diagonal is out of range.
    @Test void wardSweepRadiusIsTrueDistanceNotBox() {
        assertTrue(VampireChurchMath.wardSweepInRange(0.0));
        assertTrue(VampireChurchMath.wardSweepInRange(31.9));
        assertTrue(VampireChurchMath.wardSweepInRange(32.0));  // at the radius counts (house convention)
        assertFalse(VampireChurchMath.wardSweepInRange(32.1)); // just past it: not swept
        // Inside the ±32 box fetch, outside the radius: 24/24 on a
        // diagonal is ~33.9 blocks out; the box corner is ~55.4.
        assertFalse(VampireChurchMath.wardSweepInRange(Math.hypot(24, 24)));
        assertFalse(VampireChurchMath.wardSweepInRange(Math.hypot(32, 32)));
    }

    @Test void citizenEntityMatching() {
        UUID entity = UUID.randomUUID();
        assertTrue(VampireChurchMath.entityRefMatches(entity.toString(), entity));
        assertFalse(VampireChurchMath.entityRefMatches(UUID.randomUUID().toString(), entity));
        // A blank entityRef is unmatched, not an error.
        assertFalse(VampireChurchMath.entityRefMatches("", entity));
        assertFalse(VampireChurchMath.entityRefMatches(null, entity));
        assertFalse(VampireChurchMath.entityRefMatches("not-a-uuid", entity));
    }

    // ------------------------------------------------------------ urging (§F14.6)

    @Test void urgingPredicateAndRates() {
        assertTrue(VampireChurchMath.urgingApplies(true, true));
        assertFalse(VampireChurchMath.urgingApplies(true, false));  // a faded faith has no living church to preach
        assertFalse(VampireChurchMath.urgingApplies(false, true)); // unstamped: ordinary temple drift
        assertFalse(VampireChurchMath.urgingApplies(false, false));
        // The composed steps the manager builds: urging 0.5, priest-doubled 1.0; unstamped temple rate 0.15.
        assertEquals(0.5, FaithCoreMath.dailyDrift(0.5, false, 0), 1e-9);
        assertEquals(1.0, FaithCoreMath.dailyDrift(0.5, true, 0), 1e-9);
        assertEquals(0.15, FaithCoreMath.dailyDrift(0.15, false, 0), 1e-9);
        // No stacking is structural: the rate is SELECTED once per
        // citizen-target — two temples compose the identical step as one.
        assertEquals(FaithCoreMath.dailyDrift(0.5, true, 0), FaithCoreMath.dailyDrift(0.5, true, 0), 1e-9);
    }

    @Test void urgingReadoutCounts() {
        List<String> faiths = List.of("blood_court", "blood_court", "sun_court", "", "sun_court");
        List<String> drifts = List.of("", "blood_court|40", "blood_court|25", "blood_court|10", "");
        int[] counts = VampireChurchMath.urgingCounts(faiths, drifts, "blood_court");
        assertArrayEquals(new int[]{2, 2, 5}, counts); // 2 adherents; the sun adherent + the faithless are drifting; total 5
        // Zero-point progress is not drifting.
        int[] zero = VampireChurchMath.urgingCounts(List.of("sun_court"), List.of("blood_court|0"), "blood_court");
        assertArrayEquals(new int[]{0, 0, 1}, zero);
        // An adherent with stale progress counts once, as an adherent.
        int[] adherent = VampireChurchMath.urgingCounts(List.of("blood_court"), List.of("blood_court|80"), "blood_court");
        assertArrayEquals(new int[]{1, 0, 1}, adherent);
    }

    // ------------------------------------------------------------ NPC officiation (§F14.7)

    @Test void npcModeBindsHandsToStandings() {
        // A stamped temple bestows and NEVER cures — whatever the cure composition would say.
        assertEquals(VampireChurchMath.NpcMode.BESTOW, VampireChurchMath.npcMode(true, VampireChurchMath.RiteStanding.BESTOWS));
        assertEquals(VampireChurchMath.NpcMode.CURE, VampireChurchMath.npcMode(false, VampireChurchMath.RiteStanding.CURES));
        // Suspended / tenet-refusing temples work nothing; a mortal temple in a vampire-led faction is idle under both gates.
        assertEquals(VampireChurchMath.NpcMode.IDLE, VampireChurchMath.npcMode(false, VampireChurchMath.RiteStanding.SUSPENDED_LEADER));
        assertEquals(VampireChurchMath.NpcMode.IDLE, VampireChurchMath.npcMode(false, VampireChurchMath.RiteStanding.REFUSES_TENETS));
        assertEquals(VampireChurchMath.NpcMode.IDLE, VampireChurchMath.npcMode(false, VampireChurchMath.RiteStanding.REFUSES_FOUNDER));
    }

    // 1.2.12 audit-fix (LARGE-1): the NPC pass enforces the SAME
    // TEMPLE-tier gate the player bestowal paths enforce (§F14.3) —
    // a founder-stamped SHRINE with an eligible vampire priest and a
    // funded treasury bestows NOTHING in the pass.
    @Test void npcTierGateBindsBestowBelowTemple() {
        assertFalse(VampireChurchMath.npcRiteTierOk(VampireChurchMath.NpcMode.BESTOW, CureMath.SHRINE));
        assertFalse(VampireChurchMath.npcRiteTierOk(VampireChurchMath.NpcMode.BESTOW, "CHAPEL")); // unknown tier ranks 0
        assertFalse(VampireChurchMath.npcRiteTierOk(VampireChurchMath.NpcMode.BESTOW, null));
    }

    @Test void npcTierGatePositivePathsStillWork() {
        // TEMPLE tier and above: both NPC rites proceed (the shipped positive paths).
        assertTrue(VampireChurchMath.npcRiteTierOk(VampireChurchMath.NpcMode.BESTOW, CureMath.TEMPLE));
        assertTrue(VampireChurchMath.npcRiteTierOk(VampireChurchMath.NpcMode.BESTOW, CureMath.CATHEDRAL));
        assertTrue(VampireChurchMath.npcRiteTierOk(VampireChurchMath.NpcMode.CURE, CureMath.TEMPLE));
        assertTrue(VampireChurchMath.npcRiteTierOk(VampireChurchMath.NpcMode.CURE, CureMath.CATHEDRAL));
        // The cure's pre-existing SHRINE refusal is unmoved, and IDLE works nothing at any tier.
        assertFalse(VampireChurchMath.npcRiteTierOk(VampireChurchMath.NpcMode.CURE, CureMath.SHRINE));
        assertFalse(VampireChurchMath.npcRiteTierOk(VampireChurchMath.NpcMode.IDLE, CureMath.CATHEDRAL));
    }

    @Test void presenceBoundaries() {
        double radius = 48;
        // At the radius counts as present (<= stands the temple down).
        assertTrue(VampireChurchMath.anyPlayerPresent(
                List.of(new VampireChurchMath.PresenceSample(true, 48.0)), radius));
        // One block beyond: the pass proceeds.
        assertFalse(VampireChurchMath.anyPlayerPresent(
                List.of(new VampireChurchMath.PresenceSample(true, 49.0)), radius));
        // Another world at the temple's coordinates does not count.
        assertFalse(VampireChurchMath.anyPlayerPresent(
                List.of(new VampireChurchMath.PresenceSample(false, 0.0)), radius));
        // Nobody online: proceeds.
        assertFalse(VampireChurchMath.anyPlayerPresent(List.of(), radius));
        // Present at temple A, far from temple B: B still works (the predicate is per-temple).
        assertFalse(VampireChurchMath.anyPlayerPresent(
                List.of(new VampireChurchMath.PresenceSample(true, 200.0)), radius));
        assertTrue(VampireChurchMath.anyPlayerPresent(List.of(
                new VampireChurchMath.PresenceSample(true, 200.0),
                new VampireChurchMath.PresenceSample(true, 3.0)), radius));
    }

    @Test void sireCooldownDayBoundary() {
        long day = 86_400_000L;
        long stamped = 1_000_000_000L;
        assertFalse(VampireChurchMath.sireCooldownElapsed(stamped, stamped + 6 * day, 7)); // day 6: no
        assertTrue(VampireChurchMath.sireCooldownElapsed(stamped, stamped + 7 * day, 7));  // day 7: yes
        assertTrue(VampireChurchMath.sireCooldownElapsed(0, stamped, 7));                   // never bestowed: eligible
    }

    // ------------------------------------------------------------ state cults (§F16)

    @Test void stateCultDerivesFromCurrentLeader() {
        // §F16 (Tyler's law, 2026-12-03): the cult has no founder —
        // its carried stamp (FALSE from the §F14 rung-1 derivation)
        // does NOT govern while a live leader read exists.
        assertTrue(VampireChurchMath.effectiveVampireChurch(true, Boolean.TRUE, false));
        // The leadership flip unmakes it on the next read — nothing stored, nothing stale.
        assertFalse(VampireChurchMath.effectiveVampireChurch(true, Boolean.FALSE, false));
        // The leader read outranks even a TRUE carried stamp: a mortal
        // successor ends the vampire cult until the blood returns.
        assertFalse(VampireChurchMath.effectiveVampireChurch(true, Boolean.FALSE, true));
        assertTrue(VampireChurchMath.effectiveVampireChurch(true, Boolean.TRUE, true));
    }

    @Test void stateCultFallsBackToStampWhenLeaderUnreadable() {
        // Hook dark / faction gone / leaderless: degrade to §F14, never guess.
        assertTrue(VampireChurchMath.effectiveVampireChurch(true, null, true));
        assertFalse(VampireChurchMath.effectiveVampireChurch(true, null, false));
    }

    @Test void nonCultFaithsIgnoreTheLeaderRead() {
        // §F14 untouched for ordinary faiths: the founder stamp is
        // the whole law, whatever any faction leader happens to be.
        assertTrue(VampireChurchMath.effectiveVampireChurch(false, Boolean.FALSE, true));
        assertFalse(VampireChurchMath.effectiveVampireChurch(false, Boolean.TRUE, false));
        assertFalse(VampireChurchMath.effectiveVampireChurch(false, null, false));
    }

    @Test void cultVerdictComposesIntoTheAvailabilityLaw() {
        // End-to-end at the pure layer: a vampire-led cult BESTOWS
        // (never SUSPENDED — the stamp slot is filled by the
        // derivation, so the leader gate never sees it), and a
        // mortal-led cult cures under the ordinary composition.
        boolean vampCult = VampireChurchMath.effectiveVampireChurch(true, Boolean.TRUE, false);
        assertEquals(VampireChurchMath.RiteStanding.BESTOWS,
                VampireChurchMath.cureAvailability(CureMath.Posture.STANDARD, vampCult, false));
        assertEquals(VampireChurchMath.BlessingStanding.REMOVED_FOUNDER,
                VampireChurchMath.blessingAvailability(CureMath.Posture.STANDARD, vampCult, false));
        assertEquals(VampireChurchMath.WardForm.MANTLE,
                VampireChurchMath.wardForm(vampCult, false));
        boolean mortalCult = VampireChurchMath.effectiveVampireChurch(true, Boolean.FALSE, false);
        assertEquals(VampireChurchMath.RiteStanding.CURES,
                VampireChurchMath.cureAvailability(CureMath.Posture.STANDARD, mortalCult, false));
    }
}
