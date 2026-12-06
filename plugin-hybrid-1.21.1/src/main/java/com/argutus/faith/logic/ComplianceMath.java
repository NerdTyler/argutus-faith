package com.argutus.faith.logic;

/**
 * §F18 (1.2.15) COMPLIANCE PRESSURE — pure tier + arithmetic.
 * A HELD temple projects compliance over its parish (in the §F8
 * drift machinery's terms: the holding faction's territory, whose
 * first temple sets the drift target). Non-adherents inside it
 * drift toward the holding faith FASTER (the composed §F8 step is
 * multiplied, never replaced — compliance composes on top of temple
 * presence, priest coverage, urging, inspiration and certainty
 * exactly as they already compose), and while unconverted they
 * carry the sim-side compliance debuff published per citizen
 * (FaithManager.ComplianceState).
 *
 * Tiers: NONE — no held temple projects (missionary-only drift is
 * untouched). SLIGHT — an ordinary held temple. BIG — the temple's
 * faith is the faction's STATE faith and the faction is a
 * THEOCRACY: the church is the law, so pressure and debuff run at
 * full strength. Every number is a config key (compliance.*); this
 * class only resolves tiers and applies the configured values.
 */
public final class ComplianceMath {
    private ComplianceMath() {}

    public enum Tier { NONE, SLIGHT, BIG }

    /** The tier a parish projects: BIG only for a state-faith temple under a theocracy. */
    public static Tier tier(boolean templeHeld, boolean stateFaith, boolean theocracy) {
        if (!templeHeld) return Tier.NONE;
        return (stateFaith && theocracy) ? Tier.BIG : Tier.SLIGHT;
    }

    /** The §F8 drift-step multiplier for a tier (1.0 = no compliance pressure). */
    public static double pressureMultiplier(Tier tier, double slightMultiplier, double bigMultiplier) {
        if (tier == null) return 1.0;
        return switch (tier) {
            case NONE -> 1.0;
            case SLIGHT -> Math.max(1.0, slightMultiplier);
            case BIG -> Math.max(1.0, bigMultiplier);
        };
    }

    /** The published sim-side debuff strength for a tier: the fraction of contentment/output lost while unconverted (0 = none). */
    public static double debuffStrength(Tier tier, double slightDebuff, double bigDebuff) {
        if (tier == null) return 0.0;
        return switch (tier) {
            case NONE -> 0.0;
            case SLIGHT -> clampFraction(slightDebuff);
            case BIG -> clampFraction(bigDebuff);
        };
    }

    /** A composed §F8 drift step under compliance: multiplied up, never down, never negative. */
    public static double applyPressure(double step, Tier tier, double slightMultiplier, double bigMultiplier) {
        if (step <= 0) return step;
        return step * pressureMultiplier(tier, slightMultiplier, bigMultiplier);
    }

    private static double clampFraction(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
