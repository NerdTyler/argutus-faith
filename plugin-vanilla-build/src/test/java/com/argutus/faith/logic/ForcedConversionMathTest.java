package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** §F18.3 (1.2.15): pressure accrual, decay, and the incumbent-scaled forcing threshold. */
class ForcedConversionMathTest {

    @Test void accrualWeightsPresenceAndProselytizing() {
        assertEquals(4.0, ForcedConversionMath.accrual(4.0, false, 1.5), 1e-9);
        assertEquals(6.0, ForcedConversionMath.accrual(4.0, true, 1.5), 1e-9);
        assertEquals(0.0, ForcedConversionMath.accrual(0.0, true, 1.5), 1e-9);
        assertEquals(0.0, ForcedConversionMath.accrual(-2.0, true, 1.5), 1e-9);
        // A sub-1 proselytizing multiplier can never slow a challenger below base.
        assertEquals(4.0, ForcedConversionMath.accrual(4.0, true, 0.5), 1e-9);
    }

    @Test void decayBleedsUnappliedPressureToZero() {
        assertEquals(9.5, ForcedConversionMath.decay(10.0, 0.5), 1e-9);
        assertEquals(0.0, ForcedConversionMath.decay(0.25, 0.5), 1e-9);
        // A minute WITH pressure applied accrues instead of decaying.
        assertEquals(14.0, ForcedConversionMath.nextPressure(10.0, 4.0, 0.5), 1e-9);
        assertEquals(9.5, ForcedConversionMath.nextPressure(10.0, 0.0, 0.5), 1e-9);
    }

    @Test void emptyPulpitUsesTheFlatLowThreshold() {
        double t = ForcedConversionMath.threshold(100, 25, 0, 0.0, 2.0, true, 3.0, true, 1.5, true, 2.0);
        assertEquals(25.0, t, 1e-9); // no scaling at all — not even holy-site/state multipliers
    }

    @Test void thresholdScalesWithIncumbentStrength() {
        // Bare church, no congregation strength, no backing: the base.
        assertEquals(100.0, ForcedConversionMath.threshold(100, 25, 10, 0.0, 2.0, false, 3.0, false, 1.5, false, 2.0), 1e-9);
        // Full congregation: x(1 + 1.0 x 2.0) = x3.
        assertEquals(300.0, ForcedConversionMath.threshold(100, 25, 10, 1.0, 2.0, false, 3.0, false, 1.5, false, 2.0), 1e-9);
        // Holy site on top: x3 more.
        assertEquals(900.0, ForcedConversionMath.threshold(100, 25, 10, 1.0, 2.0, true, 3.0, false, 1.5, false, 2.0), 1e-9);
        // State backing x1.5, and inside a theocracy x2 on top of that — the hardest ordinary case.
        assertEquals(2700.0, ForcedConversionMath.threshold(100, 25, 10, 1.0, 2.0, true, 3.0, true, 1.5, true, 2.0), 1e-9);
        // Theocracy alone (not state-backed) does not fortify.
        assertEquals(300.0, ForcedConversionMath.threshold(100, 25, 10, 1.0, 2.0, false, 3.0, false, 1.5, true, 2.0), 1e-9);
    }

    @Test void forcingAndWarningBands() {
        assertTrue(ForcedConversionMath.forced(100, 100));
        assertFalse(ForcedConversionMath.forced(99.9, 100));
        assertEquals(0, ForcedConversionMath.warningBand(24, 100));
        assertEquals(25, ForcedConversionMath.warningBand(25, 100));
        assertEquals(50, ForcedConversionMath.warningBand(60, 100));
        assertEquals(75, ForcedConversionMath.warningBand(80, 100));
        assertEquals(75, ForcedConversionMath.warningBand(500, 100));
    }
}
