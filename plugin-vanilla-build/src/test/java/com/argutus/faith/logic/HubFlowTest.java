package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pins for the GUI-flow fix wave (1.2.7): the routing rules the
 * FaithHub consults — the Directory click's meaning (L2), Back
 * targets (S4), and which acts must pass a confirm screen before
 * money or state moves (L1/S1).
 */
class HubFlowTest {

    // L2: a plain Directory click DECLARES the faith (§F6); only a
    // shift-click selects it for temple registration. The pre-1.2.7
    // hub routed EVERY click to registration, so the "I want this
    // one" gesture never joined anything.
    @Test void directoryClickDeclaresUnlessShifted() {
        assertEquals("DECLARE", HubFlow.directoryClick(false));
        assertEquals("SELECT", HubFlow.directoryClick(true));
    }

    // NEW-1 (1.2.8): a non-choosable row (cult / inactive —
    // ParityRules.choosable false) can never DECLARE, because
    // setPlayerFaith refuses it; either gesture SELECTS for
    // temple registration instead. A choosable row keeps the
    // L2 routing exactly.
    @Test void directoryClickSelectsNonChoosableRows() {
        assertEquals("DECLARE", HubFlow.directoryClick(false, true));
        assertEquals("SELECT", HubFlow.directoryClick(true, true));
        assertEquals("SELECT", HubFlow.directoryClick(false, false));
        assertEquals("SELECT", HubFlow.directoryClick(true, false));
    }

    // S4: nested flows return to their true parent, top-level
    // screens to the hub; unknown views fall back to the hub.
    @Test void backTargetsFollowTheFlowGraph() {
        assertEquals("PILGRIMAGE", HubFlow.backTarget("DECLARE"));
        assertEquals("PILGRIMAGE", HubFlow.backTarget("SEND"));
        assertEquals("SEND", HubFlow.backTarget("SEND_DEST"));
        assertEquals("SEND_DEST", HubFlow.backTarget("SEND_CONFIRM"));
        assertEquals("CURE", HubFlow.backTarget("CURE_CONFIRM"));
        assertEquals("SETTLEMENT", HubFlow.backTarget("SETTLEMENT_CONFIRM"));
        assertEquals("SETTLEMENT", HubFlow.backTarget("HISTORY"));
        assertEquals("WARS", HubFlow.backTarget("WAR_CBS"));
        assertEquals("HUB", HubFlow.backTarget("HUB"));
        assertEquals("HUB", HubFlow.backTarget("DIRECTORY"));
        assertEquals("HUB", HubFlow.backTarget("CURE"));
        assertEquals("HUB", HubFlow.backTarget("SETTLEMENT"));
        assertEquals("HUB", HubFlow.backTarget("NOPE"));
        assertEquals("HUB", HubFlow.backTarget(null));
    }

    // S1: the three faction-defining settlement acts confirm first.
    @Test void settlementActsNeedConfirm() {
        assertTrue(HubFlow.settlementNeedsConfirm("ADOPT"));
        assertTrue(HubFlow.settlementNeedsConfirm("DECLARE_NONE"));
        assertTrue(HubFlow.settlementNeedsConfirm("CULT"));
        assertFalse(HubFlow.settlementNeedsConfirm("HISTORY"));
        assertFalse(HubFlow.settlementNeedsConfirm(null));
    }

    // L1: a performable cure (quote refusal == null) ALWAYS passes
    // the confirm screen before the offering moves; a refused quote
    // never reaches one.
    @Test void performableCureMustConfirm() {
        assertTrue(HubFlow.cureMustConfirm(null));
        assertFalse(HubFlow.cureMustConfirm("no temple is near the patient"));
        assertFalse(HubFlow.cureMustConfirm("the faith will not cure vampirism"));
    }
}
