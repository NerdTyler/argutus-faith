package com.argutus.faith.logic;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Pure logic for PILGRIMAGE (§F13) and the BLESSING rite (Races SPEC,
 * Door 3 addition — Faith-owned). No Bukkit types — unit-tested
 * (PilgrimageMathTest). All numbers arrive as parameters from config;
 * this class holds the RULES, never the tuning.
 *
 * Covers: destination eligibility (§F13.2), the distance gate (§F13.3),
 * honest-travel displacement classification (R50), cooldown / one-active
 * invariants (§F13.1/§F13.6), Crown ledger counting caps (§F13.6), the
 * confirmation state machine + R49 staged relapse (§F13.7), the R53
 * kindred-faith similarity test (§F13.9), pilgrim protection
 * classification (§F13.8), citizen transit phasing (§F13.4/§F13.5),
 * certainty-modified drift (§F13.6) and blessing duration (Races SPEC).
 */
public final class PilgrimageMath {
    private PilgrimageMath() {}

    // ------------------------------------------------------------ destinations (§F13.2)

    /**
     * A temple is a valid pilgrimage destination for a faith iff it
     * belongs to that faith AND (it is a registered holy site OR a relic
     * of the faith rests there). The tier floor (temple-tier or above)
     * holds by construction for holy sites; a relic overrides the tier
     * floor — a shrine housing a relic IS a destination (§F13.2's
     * deliberate exception).
     */
    public static boolean destinationEligible(String templeFaith, String pilgrimFaith, String tier,
                                              boolean holySite, boolean relicRestsHere) {
        if (templeFaith == null || pilgrimFaith == null || pilgrimFaith.isEmpty()) return false;
        if (!templeFaith.equals(pilgrimFaith)) return false;
        if (relicRestsHere) return true;
        return holySite && CureMath.tierRank(tier) >= CureMath.tierRank(CureMath.TEMPLE);
    }

    /** Straight-line distance gate (§F13.3): at least minBlocks, and never the home temple itself. */
    public static boolean distanceOk(double straightLineBlocks, double minBlocks, boolean sameTemple) {
        return !sameTemple && straightLineBlocks >= Math.max(0, minBlocks);
    }

    // ------------------------------------------------------------ honest travel (R50, §F13.3)

    public enum JumpVerdict { OK, VOID, WARN }

    /**
     * Classify a single movement sample. A displacement beyond
     * jumpBlocks with NO transport-network cause (foot/hoof/hull/road/
     * rail/port transit state) is unexplained displacement: fast travel
     * — waystones, waypoint mods, home/bed teleports, admin teleports —
     * is NEVER a transport cause (R50), so it lands here unexplained
     * and VOIDS the journey under strict enforcement, or WARNs when the
     * server config relaxes the rule (§F13.3).
     */
    public static JumpVerdict classifyJump(double displacementBlocks, double jumpBlocks,
                                           boolean transportCause, boolean strict) {
        if (displacementBlocks <= Math.max(0, jumpBlocks)) return JumpVerdict.OK;
        if (transportCause) return JumpVerdict.OK;
        return strict ? JumpVerdict.VOID : JumpVerdict.WARN;
    }

    /** Any teleport event on an active pilgrim is a displacement with no traversal (R50). */
    public static JumpVerdict classifyTeleport(boolean strict) {
        return strict ? JumpVerdict.VOID : JumpVerdict.WARN;
    }

    // ------------------------------------------------------------ invariants (§F13.1/§F13.6)

    /** One ACTIVE pilgrimage per person, ever. */
    public static boolean mayDeclare(boolean hasActive, long cooldownUntil, long now, boolean confirmationExempt) {
        if (hasActive) return false;
        return confirmationExempt || now >= cooldownUntil;
    }

    // ------------------------------------------------------------ Crown ledger caps (§F13.6)

    /**
     * Whether a completion COUNTS toward the Crown ledger: once per
     * unique person per window, and the faction's counted completions
     * per period are capped. A circuit counts its weight against the
     * SAME caps (§F13.14) — depth, not a second faucet.
     */
    public static boolean countsForLedger(long lastCountedAt, long now, long windowMillis,
                                          int factionCountedThisPeriod, int factionCap, int weight) {
        if (lastCountedAt > 0 && now - lastCountedAt < windowMillis) return false;
        return factionCountedThisPeriod + Math.max(1, weight) <= Math.max(0, factionCap);
    }

    // ------------------------------------------------------------ confirmation + R49 relapse (§F13.7)

    public enum CureState { NONE, UNCONFIRMED, CONFIRMED, LAPSED, VAMPIRE_AGAIN, WEREWOLF_AGAIN } // 1.2.18: WEREWOLF_AGAIN appended LAST — pre-1.2.18 ordinals (NONE=0..VAMPIRE_AGAIN=4) unchanged; the cross-plugin seam is the String name, never the ordinal

    /** The R49 deadline: the provisional cure expires deadlineDays after the cure rite. */
    public static boolean deadlinePassed(long cureAt, long now, long deadlineDays) {
        return cureAt > 0 && now - cureAt >= Math.max(0, deadlineDays) * 86_400_000L;
    }

    /**
     * The staged relapse ladder (R49 as amended): 0 before the deadline,
     * then one stage per stageDays on the daily cycle, capped at
     * maxStages (stage maxStages = FULL RELAPSE). Stage names:
     * 1 THE STIRRING, 2 THE THIRST, 3 THE SHADOW, 4 FULL RELAPSE.
     */
    public static int relapseStageAt(long cureAt, long now, long deadlineDays, long stageDays, int maxStages) {
        if (cureAt <= 0 || maxStages <= 0) return 0;
        long past = now - cureAt - Math.max(0, deadlineDays) * 86_400_000L;
        if (past < 0) return 0;
        long stage = 1 + past / (Math.max(1, stageDays) * 86_400_000L);
        return (int) Math.min(maxStages, stage);
    }

    public static String relapseStageName(int stage) {
        return switch (stage) {
            case 1 -> "THE STIRRING";
            case 2 -> "THE THIRST";
            case 3 -> "THE SHADOW";
            case 4 -> "FULL RELAPSE";
            default -> "";
        };
    }

    /**
     * Confirmation halts the relapse at any point BEFORE the final
     * stage lands (Gord's design read, flagged in §F13.7). Once the
     * final stage has landed there is nothing left to confirm.
     */
    public static boolean confirmationHaltsRelapse(int currentStage, int maxStages) {
        return currentStage < Math.max(1, maxStages);
    }

    // ------------------------------------------------------------ R53 similarity (§F13.9)

    /**
     * Two faiths are SIMILAR (kindred) iff (a) schism kinship — one is
     * a branch of the other, or they share a schism parent — or (b)
     * their tenet sets overlap at or above the threshold fraction OF
     * THE SMALLER SET.
     */
    public static boolean similar(String idA, String parentA, Collection<String> tenetsA,
                                  String idB, String parentB, Collection<String> tenetsB,
                                  double overlapThreshold) {
        if (idA == null || idB == null) return false;
        if (idA.equals(idB)) return true;
        String pa = parentA == null ? "" : parentA, pb = parentB == null ? "" : parentB;
        if (!pa.isEmpty() && pa.equals(idB)) return true;   // A is a branch of B
        if (!pb.isEmpty() && pb.equals(idA)) return true;   // B is a branch of A
        if (!pa.isEmpty() && pa.equals(pb)) return true;    // shared schism parent
        return tenetOverlap(tenetsA, tenetsB) >= overlapThreshold;
    }

    /** |A ∩ B| / min(|A|, |B|), case-insensitive; 0 when either set is empty. */
    public static double tenetOverlap(Collection<String> a, Collection<String> b) {
        if (a == null || b == null) return 0;
        Set<String> sa = new HashSet<>(), sb = new HashSet<>();
        for (String t : a) if (t != null) sa.add(t.trim().toUpperCase());
        for (String t : b) if (t != null) sb.add(t.trim().toUpperCase());
        int smaller = Math.min(sa.size(), sb.size());
        if (smaller == 0) return 0;
        sa.retainAll(sb);
        return (double) sa.size() / smaller;
    }

    // ------------------------------------------------------------ protection (§F13.8)

    public enum Protection { PROTECTED, COMBATANT, ORDINARY }

    /**
     * Protection classification: an ACTIVE pilgrim who has not voided
     * their status is PROTECTED; their hired/assigned escorts are
     * COMBATANTs (killing them is legitimate under the guard rule);
     * everyone else — including a pilgrim who voided protection by
     * their own acts — is ORDINARY.
     */
    public static Protection protection(boolean activePilgrim, boolean voidedByAct, boolean escort) {
        if (escort) return Protection.COMBATANT;
        if (!activePilgrim || voidedByAct) return Protection.ORDINARY;
        return Protection.PROTECTED;
    }

    /**
     * Whether an act voids a pilgrim's protection (§F13.8): attacking
     * (self-defense excepted — for WAR-tenet faiths defense never
     * voids; for others, a genuine first-strike reading decides, here
     * modeled as: self-defense does not void), espionage, carrying war
     * cargo / a mercenary contract, or entering a claim under siege.
     */
    public static boolean voidsProtection(String act, boolean warTenetFaith, boolean selfDefense) {
        if (act == null) return false;
        return switch (act.trim().toUpperCase()) {
            case "ATTACK" -> !selfDefense;
            case "ESPIONAGE", "WAR_CARGO", "MERCENARY", "SIEGE_ENTRY" -> true;
            case "DEFEND" -> false; // defense is not the "attacks anyone" act (War-tenet or not, the ledger reads who struck first)
            default -> false;
        };
    }

    /** Pilgrim-kill atrocity: §13.1 civilian-kill values at the configured multiplier (default 2×). */
    public static double pilgrimKillAtrocity(double civilianKillValue, double mult) {
        return Math.max(0, civilianKillValue) * Math.max(0, mult);
    }

    // ------------------------------------------------------------ citizen transit (§F13.4/§F13.5)

    public enum CitizenPhase { OUTBOUND, STAY, RETURN, DONE }

    /** Whole days of transit for a leg of the given straight-line distance. Minimum 1. */
    public static int transitDays(double distanceBlocks, double blocksPerDay) {
        double rate = Math.max(1, blocksPerDay);
        return Math.max(1, (int) Math.ceil(Math.max(0, distanceBlocks) / rate));
    }

    /**
     * Citizen pilgrimage phase from the departure day: OUTBOUND for the
     * outbound leg, STAY at the destination (the rite lands on arrival;
     * the stay follows), RETURN for the home leg, DONE after. The
     * completion lands on RETURN's end (§F13.5/§F13.6).
     */
    public static CitizenPhase citizenPhase(long daysElapsed, int outboundDays, int stayDays, int returnDays) {
        long d = Math.max(0, daysElapsed);
        if (d < outboundDays) return CitizenPhase.OUTBOUND;
        if (d < (long) outboundDays + Math.max(0, stayDays)) return CitizenPhase.STAY;
        if (d < (long) outboundDays + Math.max(0, stayDays) + returnDays) return CitizenPhase.RETURN;
        return CitizenPhase.DONE;
    }

    // ------------------------------------------------------------ certainty + drift (§F13.6)

    /**
     * Certainty: a completed pilgrim's susceptibility to drift AWAY
     * from their own faith is multiplied down while certainty holds.
     * Drift toward their own faith (or any drift once certainty lapses)
     * is unmodified. The returned-pilgrim inspiration term is a separate
     * additive term in the same composition (FaithCoreMath.dailyDrift).
     */
    public static double driftStepWithCertainty(double step, String citizenFaith, String driftTargetFaith,
                                                double certaintyMult, boolean certaintyActive) {
        if (!certaintyActive) return step;
        if (citizenFaith == null || citizenFaith.isEmpty()) return step;
        if (citizenFaith.equals(driftTargetFaith)) return step;
        return step * Math.max(0, Math.min(1, certaintyMult));
    }

    // ------------------------------------------------------------ blessing (Races SPEC, Door 3)

    /** Blessing expiry from a grant/renewal instant: renewal RESETS the clock. */
    public static long blessingUntil(long now, long days) {
        return now + Math.max(0, days) * 86_400_000L;
    }

    /** While the blessing holds, accidental-transmission chance against the victim is 0. */
    public static boolean blessingActive(long blessingUntil, long now) {
        return blessingUntil > now;
    }

    /** Effective accidental-transmission chance: 0 for the blessed, the rolled chance otherwise. */
    public static double transmissionChance(double rolledChance, long blessingUntil, long now) {
        return blessingActive(blessingUntil, now) ? 0.0 : Math.max(0, rolledChance);
    }

    // ------------------------------------------------------------ the ward (§F14.4)

    /** Ward expiry from a grant/renewal instant: renewal RESETS the clock (refresh, never stack). */
    public static long wardUntil(long now, long minutes) {
        return now + Math.max(0, minutes) * 60_000L;
    }

    /** While the ward holds, the hostile world does not trouble the warded (acquisition suppression lives in VampireChurchMath). */
    public static boolean wardActive(long wardUntil, long now) {
        return wardUntil > now;
    }
}
