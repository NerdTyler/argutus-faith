package com.argutus.faith.logic;

import java.util.List;

/**
 * Pure logic for the vampire CURE RITE (ArgutusFaith 1.1.0): how old a
 * vampirism is decides which temple tier can lift it, a faith's tenets
 * decide whether it will cure at all (and at what price), and the
 * oldest afflictions carry a chance the rite simply fails. The
 * rite this math serves is the one whose confirmation interlock
 * FAITH-SPEC §F13.7 builds on. No Bukkit
 * types — unit-tested (CureMathTest).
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

    /** Prestige may be granted again once the window has elapsed (or never granted). */
    public static boolean prestigeAllowed(long lastPrestigeMillis, long now, long windowMillis) {
        return lastPrestigeMillis == 0 || now - lastPrestigeMillis >= windowMillis;
    }
}
