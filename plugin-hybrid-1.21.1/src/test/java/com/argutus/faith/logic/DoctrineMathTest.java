package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import static com.argutus.faith.logic.DoctrineMath.Standing.*;
import static org.junit.jupiter.api.Assertions.*;

/** §F18.2 (1.2.15): the doctrinal-compliance state machine + discipline verdicts. */
class DoctrineMathTest {

    @Test void causeDegradesOneGradeAtOnceThenDefianceNeedsDays() {
        // COMPLIANT -> LAX on the first cause day.
        assertEquals(LAX, DoctrineMath.dailyStep(COMPLIANT, true, false, 1, 0, false, 3, 2));
        // LAX holds until the consecutive-cause count reaches defiantDays.
        assertEquals(LAX, DoctrineMath.dailyStep(LAX, true, false, 2, 0, false, 3, 2));
        assertEquals(DEFIANT, DoctrineMath.dailyStep(LAX, true, false, 3, 0, false, 3, 2));
        assertEquals(DEFIANT, DoctrineMath.dailyStep(DEFIANT, true, false, 9, 0, false, 3, 2));
    }

    @Test void acuteCauseDefiesAtOnce() {
        // Corruption inside a FORBID faith: LAX -> DEFIANT on day one.
        assertEquals(DEFIANT, DoctrineMath.dailyStep(LAX, true, true, 1, 0, false, 3, 2));
    }

    @Test void recoveryNeedsConsecutiveCleanDays() {
        assertEquals(DEFIANT, DoctrineMath.dailyStep(DEFIANT, false, false, 0, 1, false, 3, 2));
        assertEquals(LAX, DoctrineMath.dailyStep(DEFIANT, false, false, 0, 2, false, 3, 2));
        assertEquals(COMPLIANT, DoctrineMath.dailyStep(LAX, false, false, 0, 2, false, 3, 2));
        assertEquals(COMPLIANT, DoctrineMath.dailyStep(COMPLIANT, false, false, 0, 5, false, 3, 2));
    }

    @Test void admonitionHastensRecovery() {
        // recoverDays 3: unmarked needs 3 clean days; admonished needs 2 (half, rounded up).
        assertEquals(LAX, DoctrineMath.dailyStep(LAX, false, false, 0, 2, false, 3, 3));
        assertEquals(COMPLIANT, DoctrineMath.dailyStep(LAX, false, false, 0, 2, true, 3, 3));
    }

    @Test void escalationOrderIsEnforced() {
        assertFalse(DoctrineMath.canAdmonish(COMPLIANT, false));
        assertTrue(DoctrineMath.canAdmonish(LAX, false));
        assertFalse(DoctrineMath.canAdmonish(LAX, true));            // already admonished
        assertFalse(DoctrineMath.canInterdict(LAX, false, false));   // admonish first
        assertTrue(DoctrineMath.canInterdict(LAX, true, false));
        assertTrue(DoctrineMath.canInterdict(DEFIANT, false, false)); // defiance skips the queue
        assertFalse(DoctrineMath.canInterdict(DEFIANT, true, true));   // already interdicted
    }

    @Test void interdictLiftsOnlyAtCompliantAndSchismNeedsTheWindow() {
        assertTrue(DoctrineMath.interdictLifts(COMPLIANT));
        assertFalse(DoctrineMath.interdictLifts(LAX));
        assertTrue(DoctrineMath.schismDue(DEFIANT, true, 14, 14));
        assertFalse(DoctrineMath.schismDue(DEFIANT, true, 13, 14));
        assertFalse(DoctrineMath.schismDue(DEFIANT, false, 99, 14));
        assertFalse(DoctrineMath.schismDue(LAX, true, 99, 14));
    }

    @Test void byNameDefaultsToCompliant() {
        assertEquals(COMPLIANT, DoctrineMath.byName(null));
        assertEquals(COMPLIANT, DoctrineMath.byName("junk"));
        assertEquals(DEFIANT, DoctrineMath.byName("defiant"));
    }
}
