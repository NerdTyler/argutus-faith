package com.argutus.faith.logic;

import java.util.List;

/**
 * Pure logic for the CURE RITE (ArgutusFaith 1.1.0; generalized in
 * 1.2.18): how old an affliction is decides which temple tier can
 * lift it, a faith's tenets decide whether it will cure at all (and
 * at what price), and the oldest afflictions carry a chance the
 * rite simply fails. The rite this math serves is the one whose
 * confirmation interlock FAITH-SPEC §F13.7 builds on. No Bukkit
 * types — unit-tested (CureMathTest).
 *
 * 1.2.18 (WEREWOLF cure parity): the rite lifts a CURABLE SUBRACE —
 * VAMPIRE or WEREWOLF, the two values of Races' single subrace slot
 * (mutually exclusive by construction). Every rule in this class
 * (tiers, posture, price, failure, prestige window) is subrace-blind:
 * it prices and gates the AFFLICTION'S AGE AND THE TEMPLE, never
 * which curse it is. The subrace vocabulary below is the one place
 * the cure names the curse — eligibility, player-facing display,
 * the cured-subrace stamp and the relapse state all read it here.
 */
public final class CureMath {
    private CureMath() {}

    public static final String SHRINE = "SHRINE";
    public static final String TEMPLE = "TEMPLE";
    public static final String CATHEDRAL = "CATHEDRAL";

    /** A temple faith's stance toward curing vampirism. */
    public enum Posture { REFUSE, MISSION, STANDARD }

    /**
     * Required temple tier for a vampirism of the given age:
     * age <= freshMillis -> SHRINE, age <= establishedMillis -> TEMPLE,
     * anything older -> CATHEDRAL. Negative ages clamp to fresh.
     */
    public static String tierForAge(long ageMillis, long freshMillis, long establishedMillis) {
        long age = Math.max(0, ageMillis);
        if (age <= freshMillis) return SHRINE;
        if (age <= establishedMillis) return TEMPLE;
        return CATHEDRAL;
    }

    /**
     * The ONE tier comparison behind the fixed-tier rite gates: a
     * temple meets a rite's fixed tier when its rank is at least the
     * required rank. Every TEMPLE-tier gate (player bestowal quote +
     * perform, the NPC pass) reads this — nobody inlines a second
     * copy of the comparison.
     */
    public static boolean tierAtLeast(String tier, String requiredTier) {
        return tierRank(tier) >= tierRank(requiredTier);
    }

    /** SHRINE=1, TEMPLE=2, CATHEDRAL=3; unknown/null = 0. */
    public static int tierRank(String tier) {
        if (tier == null) return 0;
        return switch (tier.trim().toUpperCase()) {
            case "SHRINE" -> 1;
            case "TEMPLE" -> 2;
            case "CATHEDRAL" -> 3;
            default -> 0;
        };
    }

    /**
     * Posture from a religion's tenets: REFUSE when any tenet is
     * UNDEATH or DEATH (the faith embraces the condition), MISSION
     * when any tenet is SUN (curing is the faith's mission — discounted),
     * otherwise STANDARD. Case-insensitive; null-safe.
     */
    public static Posture posture(List<String> tenets) {
        if (tenets == null) return Posture.STANDARD;
        boolean sun = false;
        for (String t : tenets) {
            if (t == null) continue;
            String u = t.trim().toUpperCase();
            if ("UNDEATH".equals(u) || "DEATH".equals(u)) return Posture.REFUSE;
            if ("SUN".equals(u)) sun = true;
        }
        return sun ? Posture.MISSION : Posture.STANDARD;
    }

    /**
     * Offering price: REFUSE has no price (-1), MISSION applies the
     * mission multiplier, STANDARD (and anything unknown) pays full.
     */
    public static double cost(double baseCost, String posture, double missionMultiplier) {
        if (posture != null) {
            String u = posture.trim().toUpperCase();
            if ("REFUSE".equals(u)) return -1;
            if ("MISSION".equals(u)) return baseCost * missionMultiplier;
        }
        return baseCost;
    }

    public static double cost(double baseCost, Posture posture, double missionMultiplier) {
        return posture == null ? baseCost : cost(baseCost, posture.name(), missionMultiplier);
    }

    /**
     * Base offering for a rite of the given REQUIRED tier, before the
     * posture multiplier (1.2.7, GUI-flow L1): SHRINE / TEMPLE /
     * CATHEDRAL read the three config values; anything unknown prices
     * as TEMPLE, exactly as the manager's base cost always has. This
     * is the number the cure confirm screen prints — the quote and
     * the charge share this one function, so they cannot drift.
     */
    public static double baseCost(String requiredTier, double shrine, double temple, double cathedral) {
        if (requiredTier == null) return temple;
        return switch (requiredTier.trim().toUpperCase()) {
            case "SHRINE" -> shrine;
            case "CATHEDRAL" -> cathedral;
            default -> temple;
        };
    }

    /** Only CATHEDRAL-tier rites can fail; every lesser tier is certain. */
    public static double failureChance(String tier, double cathedralChance) {
        return tier != null && CATHEDRAL.equals(tier.trim().toUpperCase()) ? cathedralChance : 0;
    }

    // ------------------------------------------------------------ curable subraces (1.2.18)

    /** The two curable subrace values (Races' Subrace slot): the cure strips EITHER. */
    public static final String VAMPIRE = "VAMPIRE";
    public static final String WEREWOLF = "WEREWOLF";

    /**
     * Normalize any subrace read (Races' getSubrace enum name, an NPC
     * citizen record's subrace string, a stored stamp) to VAMPIRE /
     * WEREWOLF / "" (no curable subrace). Case-insensitive and
     * tolerant of display forms ("Vampire", "werewolf"); anything
     * else — null, blank, an unknown subrace — reads "".
     */
    public static String normalizeSubrace(String subrace) {
        if (subrace == null) return "";
        String u = subrace.trim().toUpperCase();
        if (u.contains("VAMPIR")) return VAMPIRE;
        if (u.contains("WEREWOLF") || u.contains("WERE-WOLF") || u.contains("LYCAN")) return WEREWOLF;
        return "";
    }

    /** Cure eligibility: does this subrace read carry a curse the rite can lift? */
    public static boolean isCurableSubrace(String subrace) {
        return !normalizeSubrace(subrace).isEmpty();
    }

    /** Lowercase singular name of the curse for player-facing text: "vampire" / "werewolf" / "subrace carrier" (generic fallback). */
    public static String subraceDisplay(String subrace) {
        return switch (normalizeSubrace(subrace)) {
            case VAMPIRE -> "vampire";
            case WEREWOLF -> "werewolf";
            default -> "subrace carrier";
        };
    }

    /** The condition's name for player-facing text: "vampirism" / "lycanthropy" / "the curse" (generic fallback). */
    public static String conditionDisplay(String subrace) {
        return switch (normalizeSubrace(subrace)) {
            case VAMPIRE -> "vampirism";
            case WEREWOLF -> "lycanthropy";
            default -> "the curse";
        };
    }

    /**
     * The FULL-RELAPSE cure state (§F13.7) for the subrace that was
     * cured: a cured vampire who relapses is VAMPIRE_AGAIN; a cured
     * werewolf is WEREWOLF_AGAIN (1.2.18 — the parallel state, added
     * at the END of the vocabulary so every pre-1.2.18 state's
     * position is unchanged). A blank/unknown stamp defaults to
     * VAMPIRE_AGAIN — every cure before 1.2.18 was a vampire cure,
     * and legacy records carry no cured-subrace stamp.
     */
    public static String relapseStateFor(String curedSubrace) {
        return WEREWOLF.equals(normalizeSubrace(curedSubrace)) ? "WEREWOLF_AGAIN" : "VAMPIRE_AGAIN";
    }

    /** The subrace a relapse state restores: VAMPIRE_AGAIN -> VAMPIRE, WEREWOLF_AGAIN -> WEREWOLF, anything else -> "". */
    public static String subraceForRelapseState(String cureState) {
        if (cureState == null) return "";
        return switch (cureState.trim().toUpperCase()) {
            case "VAMPIRE_AGAIN" -> VAMPIRE;
            case "WEREWOLF_AGAIN" -> WEREWOLF;
            default -> "";
        };
    }

    /**
     * THE cure-state contract Races' FaithHook reads (documented for
     * cross-plugin checking, BUILD-NOTES 1.2.18): cureStateOf returns
     * a STRING — NONE | UNCONFIRMED | CONFIRMED | LAPSED |
     * VAMPIRE_AGAIN | WEREWOLF_AGAIN. There is no numeric cure-state
     * code on the seam. The number Races derives is the RELAPSE
     * STAGE: FaithHook.relapseStageOf maps ANY *_AGAIN state to the
     * full-relapse stage 4 (the same 4 VAMPIRE_AGAIN has always read;
     * WEREWOLF_AGAIN is its sibling, not a new stage), a
     * non-UNCONFIRMED state to 0, and UNCONFIRMED to the record's
     * relapseStage (0..4). This helper mirrors that mapping so the
     * Faith side can pin it in tests.
     */
    public static int relapseStageForCureState(String cureState, int recordStage) {
        if (cureState == null) return 0;
        String u = cureState.trim().toUpperCase();
        if ("VAMPIRE_AGAIN".equals(u) || "WEREWOLF_AGAIN".equals(u)) return 4;
        if (!"UNCONFIRMED".equals(u)) return 0;
        return Math.max(0, Math.min(4, recordStage));
    }

    /** Prestige may be granted again once the window has elapsed (or never granted). */
    public static boolean prestigeAllowed(long lastPrestigeMillis, long now, long windowMillis) {
        return lastPrestigeMillis == 0 || now - lastPrestigeMillis >= windowMillis;
    }
}
