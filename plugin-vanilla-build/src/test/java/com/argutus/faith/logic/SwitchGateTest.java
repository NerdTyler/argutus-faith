package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SwitchGateTest {

    private static SwitchGate.GateInput in(String gov, long days, boolean war, boolean forced, boolean priv,
                                           long lockUntil, long now, double share, boolean temple, boolean toNone) {
        return new SwitchGate.GateInput(gov, days, 30, 14, war, forced, priv, lockUntil, now, share, temple, toNone, 10);
    }

    @Test void authorityMatrix() {
        assertEquals(SwitchGate.Authority.DECREE, SwitchGate.authorityFor("fascist"));
        assertEquals(SwitchGate.Authority.DECREE, SwitchGate.authorityFor("monarchy"));
        assertEquals(SwitchGate.Authority.DECREE_WITH_COUNCIL, SwitchGate.authorityFor("junta")); // junta treated as decree (v1 lock)
        assertEquals(SwitchGate.Authority.MEMBER_VOTE, SwitchGate.authorityFor("republic"));
        assertEquals(SwitchGate.Authority.MEMBER_VOTE, SwitchGate.authorityFor("collective"));
        assertEquals(SwitchGate.Authority.CONCLAVE, SwitchGate.authorityFor("theocracy"));
        assertEquals(SwitchGate.Authority.FIEF_ASSENT, SwitchGate.authorityFor("feudal"));
        assertEquals(SwitchGate.Authority.TRIBUNAL, SwitchGate.authorityFor("technocracy"));
        assertEquals(SwitchGate.Authority.CHARTER_AMENDMENT, SwitchGate.authorityFor("oligarchy"));
        assertEquals(SwitchGate.Authority.CONSENSUS, SwitchGate.authorityFor("anarchist"));
        assertEquals(SwitchGate.Authority.GLORY_DEED, SwitchGate.authorityFor("warband"));
        assertEquals(SwitchGate.Authority.DECREE, SwitchGate.authorityFor(null));
    }

    @Test void effectiveCooldowns() {
        assertEquals(30, SwitchGate.effectiveCooldownDays("monarchy", 30, 14));
        assertEquals(14, SwitchGate.effectiveCooldownDays("fascist", 30, 14));   // §F10 override
        assertEquals(45, SwitchGate.effectiveCooldownDays("republic", 30, 14));  // vote govs pay x1.5 (v1 simplification)
        assertEquals(45, SwitchGate.effectiveCooldownDays("collective", 30, 14));
        assertEquals(30, SwitchGate.effectiveCooldownDays("theocracy", 30, 14));
    }

    @Test void gateHappyPath() {
        assertEquals("OK", SwitchGate.evaluate(in("monarchy", 31, false, false, false, 0, 1000, 20, false, false)));
        assertEquals("OK", SwitchGate.evaluate(in("monarchy", 31, false, false, false, 0, 1000, 0, true, false))); // temple presence
        assertEquals("OK", SwitchGate.evaluate(in("monarchy", 31, false, false, false, 0, 1000, 0, false, true))); // to none waived
    }

    @Test void gateCooldown() {
        assertEquals("COOLDOWN", SwitchGate.evaluate(in("monarchy", 10, false, false, false, 0, 1000, 50, true, false)));
        assertEquals("COOLDOWN", SwitchGate.evaluate(in("republic", 40, false, false, false, 0, 1000, 50, true, false))); // needs 45
        assertEquals("OK", SwitchGate.evaluate(in("fascist", 15, false, false, false, 0, 1000, 50, true, false)));        // only needs 14
    }

    @Test void gateWartimeBan() {
        assertEquals("WARTIME", SwitchGate.evaluate(in("monarchy", 90, true, false, false, 0, 1000, 50, true, false)));
        assertEquals("OK", SwitchGate.evaluate(in("monarchy", 90, true, true, false, 0, 1000, 50, true, false))); // forced exception
    }

    @Test void gateFreedomLock() {
        assertEquals("FREEDOM_LOCKED", SwitchGate.evaluate(in("monarchy", 90, false, false, false, 2000, 1000, 50, true, false)));
        assertEquals("OK", SwitchGate.evaluate(in("monarchy", 90, false, false, false, 500, 1000, 50, true, false))); // lapsed
    }

    @Test void gatePresence() {
        assertEquals("NO_PRESENCE", SwitchGate.evaluate(in("monarchy", 90, false, false, false, 0, 1000, 5, false, false)));
    }

    @Test void gatePrivilegeWaivesAll() {
        assertEquals("OK", SwitchGate.evaluate(in("theocracy", 0, true, false, true, 2000, 1000, 0, false, false)));
    }

    @Test void gateForcedSkipsCooldownAndPresenceButNotLock() {
        assertEquals("OK", SwitchGate.evaluate(in("monarchy", 0, false, true, false, 0, 1000, 0, false, false)));
        assertEquals("FREEDOM_LOCKED", SwitchGate.evaluate(in("monarchy", 0, false, true, false, 2000, 1000, 0, false, false)));
    }
}
