package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** §F18.1 (1.2.15): compliance-pressure tiers and the §F8 step multiplication. */
class ComplianceMathTest {

    @Test void tiersResolve() {
        assertEquals(ComplianceMath.Tier.NONE, ComplianceMath.tier(false, false, false));
        assertEquals(ComplianceMath.Tier.NONE, ComplianceMath.tier(false, true, true));
        assertEquals(ComplianceMath.Tier.SLIGHT, ComplianceMath.tier(true, false, false));
        assertEquals(ComplianceMath.Tier.SLIGHT, ComplianceMath.tier(true, true, false));  // state faith, not theocracy
        assertEquals(ComplianceMath.Tier.SLIGHT, ComplianceMath.tier(true, false, true));  // theocracy, not state faith
        assertEquals(ComplianceMath.Tier.BIG, ComplianceMath.tier(true, true, true));
    }

    @Test void pressureMultipliesAndNeverShrinks() {
        assertEquals(1.0, ComplianceMath.pressureMultiplier(ComplianceMath.Tier.NONE, 1.5, 3.0));
        assertEquals(1.5, ComplianceMath.pressureMultiplier(ComplianceMath.Tier.SLIGHT, 1.5, 3.0));
        assertEquals(3.0, ComplianceMath.pressureMultiplier(ComplianceMath.Tier.BIG, 1.5, 3.0));
        // A misconfigured multiplier below 1 can never WEAKEN drift.
        assertEquals(1.0, ComplianceMath.pressureMultiplier(ComplianceMath.Tier.SLIGHT, 0.5, 0.5));
        assertEquals(0.30, ComplianceMath.applyPressure(0.20, ComplianceMath.Tier.SLIGHT, 1.5, 3.0), 1e-9);
        assertEquals(0.60, ComplianceMath.applyPressure(0.20, ComplianceMath.Tier.BIG, 1.5, 3.0), 1e-9);
        assertEquals(0.20, ComplianceMath.applyPressure(0.20, ComplianceMath.Tier.NONE, 1.5, 3.0), 1e-9);
        assertEquals(0.0, ComplianceMath.applyPressure(0.0, ComplianceMath.Tier.BIG, 1.5, 3.0), 1e-9);
    }

    @Test void debuffStrengthClampsToFraction() {
        assertEquals(0.0, ComplianceMath.debuffStrength(ComplianceMath.Tier.NONE, 0.25, 0.5));
        assertEquals(0.25, ComplianceMath.debuffStrength(ComplianceMath.Tier.SLIGHT, 0.25, 0.5));
        assertEquals(0.5, ComplianceMath.debuffStrength(ComplianceMath.Tier.BIG, 0.25, 0.5));
        assertEquals(1.0, ComplianceMath.debuffStrength(ComplianceMath.Tier.BIG, 0.25, 7.0));
        assertEquals(0.0, ComplianceMath.debuffStrength(ComplianceMath.Tier.SLIGHT, -1.0, 0.5));
    }
}
