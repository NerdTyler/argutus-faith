package com.argutus.faith.logic;

import java.util.List;
import java.util.UUID;

/**
 * Pure logic for the VAMPIRE CHURCH law (FAITH-SPEC §F14, ArgutusFaith
 * 1.2.12): the founder-stamp derivation ladder, the ONE cure/blessing
 * availability compositions every surface reads, the ward's form and
 * target-suppression rules, citizen bestowal willingness, the urging
 * predicate, and the NPC-officiation presence / sire-pacing predicates.
 * No Bukkit types — unit-tested (VampireChurchMathTest). The manager
 * composes these from live hook reads; nobody re-derives a gate.
 */
public final class VampireChurchMath {
    private VampireChurchMath() {}

    // ------------------------------------------------------------ standings

    /** A temple's CURE standing (§F14.1): the one read behind both cure methods, the directory and the hub panels. */
    public enum RiteStanding { CURES, REFUSES_TENETS, REFUSES_FOUNDER, SUSPENDED_LEADER, BESTOWS }

    /** A temple's BLESSING standing (§F14.4): the anti-vampirism blessing under vampire law. */
    public enum BlessingStanding { BLESSES, REFUSES_TENETS, REMOVED_FOUNDER, SUSPENDED_LEADER }

    /** The ward's two forms (§F14.4): one rite — the form follows the granting church, never the recipient. */
    public enum WardForm { WARD, MANTLE }

    /**
     * The cure availability composition. Check order is the law's own:
     * founder stamp first (a stamped faith BESTOWS — it never cures,
     * whatever its tenets say, and the refusal reports the FOUNDER
     * reason), then the live leader gate, then tenet posture.
     */
    public static RiteStanding cureAvailability(CureMath.Posture posture, boolean founderStamp,
                                                boolean holderLeaderVampire) {
        if (founderStamp) return RiteStanding.BESTOWS;
        if (holderLeaderVampire) return RiteStanding.SUSPENDED_LEADER;
        if (posture == CureMath.Posture.REFUSE) return RiteStanding.REFUSES_TENETS;
        return RiteStanding.CURES;
    }

    /** The blessing availability composition — the cure's rails, the blessing's outcomes. */
    public static BlessingStanding blessingAvailability(CureMath.Posture posture, boolean founderStamp,
                                                        boolean holderLeaderVampire) {
        if (founderStamp) return BlessingStanding.REMOVED_FOUNDER;
        if (holderLeaderVampire) return BlessingStanding.SUSPENDED_LEADER;
        if (posture == CureMath.Posture.REFUSE) return BlessingStanding.REFUSES_TENETS;
        return BlessingStanding.BLESSES;
    }

    /** The ward's form at a temple: founder-stamped faith OR vampire-led holder → the Mantle; otherwise the plain Ward. */
    public static WardForm wardForm(boolean founderStamp, boolean holderLeaderVampire) {
        return (founderStamp || holderLeaderVampire) ? WardForm.MANTLE : WardForm.WARD;
    }

    // ------------------------------------------------------------ state cults (§F16)

    /**
     * The EFFECTIVE vampire-church verdict (FAITH-SPEC §F16, Tyler's
     * law, 2026-12-03: "update state cults based on the leader"). A
     * STATE cult (CULT_OF_STATE:*) has no founder of its own — the
     * record is raised by the state with a blank founder — so its
     * nature derives from its faction's CURRENT leader, read live:
     * a vampire leader makes the cult a vampire church, a mortal
     * leader unmakes it, and a leadership change re-derives the cult
     * on the next read (nothing is stored, so nothing can go stale).
     * When the live read is unavailable (null — a hook is dark, the
     * faction is gone, or it stands leaderless), the carried founder
     * stamp is the fallback, so the gate degrades to §F14 behaviour
     * rather than guessing. Every non-cult faith reads its founder
     * stamp exactly as §F14 wrote it — the leader derivation governs
     * state cults only. The manager composes the inputs; every §F14
     * gate consumes this verdict through FaithManager.vampireChurch.
     */
    public static boolean effectiveVampireChurch(boolean stateCult, Boolean cultLeaderVampire,
                                                 boolean founderStamp) {
        if (!stateCult) return founderStamp;
        return cultLeaderVampire != null ? cultLeaderVampire : founderStamp;
    }

    // ------------------------------------------------------------ directory lines (religion level)

    /** Per-religion rites line (§F14.5): the leader gate is per-temple and never appears at religion level. */
    public static String religionRitesLine(CureMath.Posture posture, boolean founderStamp) {
        if (founderStamp) return "Rites: BESTOWS vampirism — a vampire's church; never cures";
        if (posture == CureMath.Posture.REFUSE) return "Rites: does not cure (tenets)";
        return "Rites: cures vampirism and lycanthropy";
    }

    /** Per-religion blessing line (§F14.5). REFUSE-posture faiths decline to bless on tenets — the line says so rather than claim a blessing they refuse. */
    public static String religionBlessingLine(CureMath.Posture posture, boolean founderStamp) {
        if (founderStamp) return "Blessing: removed — a vampire's church";
        if (posture == CureMath.Posture.REFUSE) return "Blessing: does not bless (tenets)";
        return "Blessing: blesses against the sickness";
    }

    // ------------------------------------------------------------ founder-stamp derivation (§F14.2)

    /** The backfill ladder's verdict for one un-derived record. */
    public enum StampResult {
        /** Stamp TRUE — proven vampire-founded. */
        TRUE,
        /** Stamp FALSE — proven not vampire-founded. */
        FALSE,
        /** Stamp FALSE and list UNRESOLVED — the fallback toward false (never brand on suspicion). */
        UNRESOLVED_FALSE,
        /** Do not stamp — the hook a rung needs is unavailable this boot; derivation retries on a later boot. */
        DEFER
    }

    /**
     * The derivation ladder for a PLAYER-founded record (§F14.2 rungs
     * 1–5). Inputs are the manager's live reads; null Booleans mean the
     * seam that would answer is unavailable.
     *
     * @param hasFounderPerson  false for SEEDED / blank founderId / cult records (rung 1)
     * @param racesAvailable    the Races hook as a whole; absent → DEFER (never guess false out of a missing hook)
     * @param currentlyVampire  isVampire(founder) — non-null whenever racesAvailable
     * @param vampireSince      vampireSinceMillis(founder); 0 = no datable onset read
     * @param createdAt         the religion's founding instant
     * @param hasHistory        hasVampireHistory(founder); null = the history seam is unavailable
     * @param lineageTurningAt  the lineage's datable turning instant; 0 = none datable
     */
    public static StampResult derivePlayerStamp(boolean hasFounderPerson, boolean racesAvailable,
                                                Boolean currentlyVampire, long vampireSince, long createdAt,
                                                Boolean hasHistory, long lineageTurningAt) {
        if (!hasFounderPerson) return StampResult.FALSE;                       // rung 1
        if (!racesAvailable || currentlyVampire == null) return StampResult.DEFER;
        if (currentlyVampire) {
            if (vampireSince <= createdAt) return StampResult.TRUE;            // rung 2 (Tyler's own faith lands here)
            // rung 3 presents here — but the re-turn shadow (vampire at
            // founding, cured, re-turned after) presents identically, so
            // rung 4 gets its say before any verdict.
            if (hasHistory == null) return StampResult.UNRESOLVED_FALSE;       // rung 5: history seam unavailable
            if (!hasHistory) return StampResult.FALSE;                         // rung 3 proven: no shadow exists
            return lineageTurningAt > 0 && lineageTurningAt < createdAt
                    ? StampResult.TRUE                                         // rung 4: the lineage proves it
                    : StampResult.UNRESOLVED_FALSE;                            // rung 5: history, but nothing datable before the founding
        }
        // Founder not currently a vampire: only the lineage can prove a founding-time turning.
        if (hasHistory == null) return StampResult.UNRESOLVED_FALSE;           // rung 5
        if (!hasHistory) return StampResult.FALSE;                             // never of the blood — proven
        return lineageTurningAt > 0 && lineageTurningAt < createdAt
                ? StampResult.TRUE                                             // rung 4: a cured founder, proven by the lineage
                : StampResult.UNRESOLVED_FALSE;                                // rung 5
    }

    /**
     * The derivation for a CITIZEN-founded record (prophet heresies):
     * citizens keep no vampireSince and no lineage, so the ladder
     * collapses to the citizen's CURRENT subrace read — vampire now →
     * TRUE; otherwise unknowable → the rung-5 fallback. NPCs absent →
     * DEFER.
     */
    public static StampResult deriveCitizenStamp(boolean npcsAvailable, Boolean citizenVampire) {
        if (!npcsAvailable || citizenVampire == null) return StampResult.DEFER;
        return citizenVampire ? StampResult.TRUE : StampResult.UNRESOLVED_FALSE;
    }

    // ------------------------------------------------------------ bestowal (§F14.3)

    /** Citizen bestowal willingness — the cure's own axis, mirrored (§F14.3). */
    public enum Willingness { ACCEPTS, REFUSES_MISSION, REFUSES_BLESSED }

    /**
     * A citizen's answer to the gift: the blessing bars it outright;
     * a citizen whose own faith IS the bestowing faith, or whose faith
     * embraces the condition (REFUSE posture), accepts; a MISSION
     * (SUN) faith's adherent refuses — their faith exists to cure
     * this; STANDARD and faithless citizens are brought willingly.
     */
    public static Willingness citizenBestowalWillingness(CureMath.Posture ownPosture,
                                                         boolean ownFaithIsBestowing, boolean blessed) {
        if (blessed) return Willingness.REFUSES_BLESSED;
        if (ownFaithIsBestowing || ownPosture == CureMath.Posture.REFUSE) return Willingness.ACCEPTS;
        if (ownPosture == CureMath.Posture.MISSION) return Willingness.REFUSES_MISSION;
        return Willingness.ACCEPTS;
    }

    /**
     * An OPEN cure state bars bestowal (§F14.3): CURED-UNCONFIRMED —
     * which is also the state every relapse stage lives under, so the
     * staged relapse is covered by the same read. CURED-CONFIRMED (and
     * a completed relapse, VAMPIRE_AGAIN — refused separately as
     * already-a-vampire) carry no open state.
     */
    public static boolean openCureState(String cureState) {
        return "UNCONFIRMED".equals(cureState);
    }

    /** A pending bestowal lives until its expiry instant (the TurningOffer shape: 60 seconds). */
    public static boolean pendingLive(long expiresAt, long now) {
        return expiresAt > now;
    }

    /** The bestowal's price: the cure table's MISSION row — base × mission multiplier (§F14.3). */
    public static double bestowalCost(double baseCost, double missionMultiplier) {
        return CureMath.cost(baseCost, CureMath.Posture.MISSION, missionMultiplier);
    }

    // ------------------------------------------------------------ the ward (§F14.4)

    /**
     * Target suppression, as a pure predicate: a warded person's
     * hostiles are calmed on ACQUISITION only. Retaliation reasons
     * (TARGET_ATTACKED_ENTITY / TARGET_ATTACKED_NEARBY_ENTITY) are
     * NEVER suppressed — provocation is not covered, by the game's
     * own targeting. An unwarded target is never suppressed.
     */
    public static boolean targetSuppressed(boolean warded, String targetReason) {
        if (!warded) return false;
        if ("TARGET_ATTACKED_ENTITY".equals(targetReason)
                || "TARGET_ATTACKED_NEARBY_ENTITY".equals(targetReason)) return false;
        return true;
    }

    /** The grant-time ward sweep's reach (§F14.4): "within 32 blocks" — a true radius, not a box. */
    public static final double WARD_SWEEP_RADIUS = 32.0;

    /**
     * Ward-sweep range judgement, as a pure predicate over the
     * candidate's TRUE (Euclidean) distance from the grant centre:
     * at the radius counts; a candidate the ±32 box fetch returns on
     * a diagonal (~34–55 blocks out) does NOT. The manager fetches
     * candidates with the box query and filters through this.
     */
    public static boolean wardSweepInRange(double distance) {
        return distance <= WARD_SWEEP_RADIUS;
    }

    /**
     * Citizen embodiment matching: a targeting event's entity UUID
     * matches a citizen when the census entityRef parses to exactly
     * that UUID. A blank/unparseable entityRef is UNMATCHED, never an
     * error (the honest limit of citizen embodiment, §F14.4).
     */
    public static boolean entityRefMatches(String entityRef, UUID entityId) {
        if (entityRef == null || entityRef.isBlank() || entityId == null) return false;
        try { return UUID.fromString(entityRef.trim()).equals(entityId); }
        catch (IllegalArgumentException e) { return false; }
    }

    // ------------------------------------------------------------ urging (§F14.6)

    /** Urging applies exactly where the drift target faith is founder-stamped AND active. Nothing else is consulted. */
    public static boolean urgingApplies(boolean founderStamp, boolean active) {
        return founderStamp && active;
    }

    /**
     * The urging readout's counting (§F14.6), pure over the manager's
     * census snapshot: for the temple faction's living citizens —
     * adherents (citizenFaith = the faith), drifting (drift progress
     * target = the faith, points &gt; 0, not adherent), total.
     * driftEntries are the store's "faithId|points" strings ("" = none).
     * Returns [adherents, drifting, total].
     */
    public static int[] urgingCounts(List<String> citizenFaiths, List<String> driftEntries, String faithId) {
        int adherents = 0, drifting = 0, total = 0;
        int n = Math.min(citizenFaiths.size(), driftEntries.size());
        for (int i = 0; i < n; i++) {
            total++;
            String f = citizenFaiths.get(i);
            if (faithId != null && faithId.equals(f)) { adherents++; continue; }
            String prog = driftEntries.get(i);
            if (prog == null || prog.isEmpty()) continue;
            int bar = prog.indexOf('|');
            if (bar <= 0) continue;
            String target = prog.substring(0, bar);
            double points;
            try { points = Double.parseDouble(prog.substring(bar + 1)); }
            catch (NumberFormatException e) { continue; }
            if (faithId != null && faithId.equals(target) && points > 0) drifting++;
        }
        return new int[]{adherents, drifting, total};
    }

    // ------------------------------------------------------------ NPC officiation (§F14.7)

    /** What an NPC pass may work at one temple: bestowals at a stamped faith, cures at a CURES temple, nothing otherwise. */
    public enum NpcMode { BESTOW, CURE, IDLE }

    public static NpcMode npcMode(boolean founderStamp, RiteStanding standing) {
        if (founderStamp) return NpcMode.BESTOW;
        return standing == RiteStanding.CURES ? NpcMode.CURE : NpcMode.IDLE;
    }

    /**
     * The tier gate on NPC hands (§F14.7 binds them identically to
     * player hands): BOTH rites the pass works are TEMPLE rites —
     * bestowal's tier is fixed at TEMPLE by §F14.3, and the NPC cure
     * is priced and recorded at the TEMPLE row — so a SHRINE works
     * neither, however eligible its priest and funded its treasury.
     * Judged through the same CureMath.tierAtLeast read the player
     * bestowal paths use; IDLE works nothing, at any tier.
     */
    public static boolean npcRiteTierOk(NpcMode mode, String templeTier) {
        if (mode == null || mode == NpcMode.IDLE) return false;
        return CureMath.tierAtLeast(templeTier, CureMath.TEMPLE);
    }

    /** One presence sample: a player online, judged against one temple (same world? distance to the anchor). */
    public record PresenceSample(boolean sameWorld, double distance) {}

    /**
     * "No players present" (§F14.7): a temple stands down when ANY
     * player is in its world within the presence radius — at the
     * radius counts as present (the house radius convention).
     */
    public static boolean anyPlayerPresent(List<PresenceSample> samples, double radius) {
        if (samples == null) return false;
        for (PresenceSample s : samples)
            if (s != null && s.sameWorld() && s.distance() <= radius) return true;
        return false;
    }

    /** Sire pacing: a priest may bestow again once the cooldown has fully lapsed (day 6 no, day 7 yes at the default). */
    public static boolean sireCooldownElapsed(long lastBestowalAt, long now, long cooldownDays) {
        return lastBestowalAt <= 0 || now - lastBestowalAt >= Math.max(0, cooldownDays) * 86_400_000L;
    }
}
