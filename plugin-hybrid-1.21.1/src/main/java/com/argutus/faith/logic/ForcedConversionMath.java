package com.argutus.faith.logic;

/**
 * §F18.3 FORCED CONVERSION — players -> churches, as pure
 * arithmetic. A church carries a pressure ledger per challenger
 * faith. Pressure accrues from adherent PLAYERS of the challenger
 * present in the parish (per accrual tick: the sum of presence
 * weights — faith leader > priest > adherent — times the
 * proselytizing multiplier where the challenger proselytizes), and
 * DECAYS at a fixed per-minute rate whenever a challenger applies
 * none: a drive-by accomplishes nothing; the campaign must be
 * sustained.
 *
 * The forcing THRESHOLD scales with the incumbent's strength:
 *   threshold = base x (1 + congregationShare x congregationWeight)
 *               x holy-site multiplier (a founding/holy-site church
 *               is the hardest target in the system)
 *               x state-backing multiplier (a state-faith church,
 *               doubled down inside a theocracy — the law pushes
 *               back)
 * A church with NO resident congregation skips the scaling: a flat
 * low empty-pulpit threshold (an empty pulpit is easy to take).
 * Every number is a config key (forced-conversion.*).
 */
public final class ForcedConversionMath {
    private ForcedConversionMath() {}

    /** One accrual tick for one challenger: weighted presence, proselytizing faiths accrue faster. Never negative. */
    public static double accrual(double weightedPresence, boolean proselytizing, double proselytizingMultiplier) {
        if (weightedPresence <= 0) return 0;
        return weightedPresence * (proselytizing ? Math.max(1.0, proselytizingMultiplier) : 1.0);
    }

    /** A minute with no pressure applied: the ledger bleeds toward zero, never below it. */
    public static double decay(double pressure, double decayPerMinute) {
        return Math.max(0, pressure - Math.max(0, decayPerMinute));
    }

    /** Pressure after one minute: accrual added, or decay when the challenger applied none. */
    public static double nextPressure(double pressure, double accruedThisMinute, double decayPerMinute) {
        if (accruedThisMinute > 0) return Math.max(0, pressure) + accruedThisMinute;
        return decay(pressure, decayPerMinute);
    }

    /**
     * The forcing threshold for one church. residentCitizens <= 0
     * selects the flat empty-pulpit threshold (no scaling at all).
     * incumbentShare is the incumbent faith's share (0..1) of the
     * resident citizens.
     */
    public static double threshold(double base, double emptyThreshold,
                                   int residentCitizens, double incumbentShare,
                                   double congregationWeight,
                                   boolean holySite, double holySiteMultiplier,
                                   boolean stateBacked, double stateMultiplier,
                                   boolean theocracy, double theocracyMultiplier) {
        if (residentCitizens <= 0) return Math.max(1, emptyThreshold);
        double t = Math.max(1, base);
        t *= 1 + Math.max(0, Math.min(1, incumbentShare)) * Math.max(0, congregationWeight);
        if (holySite) t *= Math.max(1, holySiteMultiplier);
        if (stateBacked) t *= Math.max(1, stateMultiplier);
        if (stateBacked && theocracy) t *= Math.max(1, theocracyMultiplier); // the law pushes back only behind its own church
        return t;
    }

    public static boolean forced(double pressure, double threshold) {
        return threshold > 0 && pressure >= threshold;
    }

    /** The warning band a pressure level has reached: 0, 25, 50 or 75 (percent of threshold). */
    public static int warningBand(double pressure, double threshold) {
        if (threshold <= 0) return 0;
        double pct = pressure / threshold * 100;
        if (pct >= 75) return 75;
        if (pct >= 50) return 50;
        if (pct >= 25) return 25;
        return 0;
    }
}
