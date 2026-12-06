package com.argutus.faith.logic;

import com.argutus.faith.model.FactionSettlement;
import com.argutus.faith.store.FaithData;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MigrationLogicTest {
    private static final UUID F = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");

    @Test void firstSightFlagsPending() {
        FaithData d = new FaithData();
        assertTrue(MigrationLogic.ensureRecord(d, F, "monarchy", 1000));
        FactionSettlement s = d.settlement(F);
        assertNotNull(s);
        assertTrue(s.settlementPending());
        assertEquals("NONE", s.theocracyPrivilege());
        assertTrue(s.neverHeldStateFaith());
    }

    @Test void theocracyGetsPrivilege() {
        FaithData d = new FaithData();
        MigrationLogic.ensureRecord(d, F, "theocracy", 1000);
        assertEquals("AVAILABLE", d.settlement(F).theocracyPrivilege());
        assertTrue(MigrationLogic.privilegeUsable(d.settlement(F), "theocracy"));
    }

    @Test void idempotent() {
        FaithData d = new FaithData();
        MigrationLogic.ensureRecord(d, F, "theocracy", 1000);
        int historySize = d.settlement(F).history().size();
        assertFalse(MigrationLogic.ensureRecord(d, F, "theocracy", 2000));
        assertFalse(MigrationLogic.ensureRecord(d, F, "theocracy", 3000));
        assertEquals(historySize, d.settlement(F).history().size());
        assertEquals(1, d.settlements.size());
    }

    @Test void conversionToTheocracyGrantsPrivilege() {
        FaithData d = new FaithData();
        MigrationLogic.ensureRecord(d, F, "monarchy", 1000);   // born a monarchy, no privilege
        assertEquals("NONE", d.settlement(F).theocracyPrivilege());
        MigrationLogic.ensureRecord(d, F, "theocracy", 2000);  // converts, never held a faith
        assertEquals("AVAILABLE", d.settlement(F).theocracyPrivilege());
    }

    @Test void noPrivilegeAfterHoldingFaith() {
        FaithData d = new FaithData();
        MigrationLogic.ensureRecord(d, F, "monarchy", 1000);
        d.settlement(F).setStateFaith("some_faith");           // held a state faith once
        assertFalse(d.settlement(F).neverHeldStateFaith());
        MigrationLogic.ensureRecord(d, F, "theocracy", 2000);
        assertEquals("NONE", d.settlement(F).theocracyPrivilege()); // privilege is for the never-held only
    }

    @Test void consumePrivilegeOnce() {
        FaithData d = new FaithData();
        MigrationLogic.ensureRecord(d, F, "theocracy", 1000);
        FactionSettlement s = d.settlement(F);
        assertTrue(MigrationLogic.consumePrivilege(s, 2000));
        assertEquals("CONSUMED", s.theocracyPrivilege());
        assertFalse(MigrationLogic.consumePrivilege(s, 3000));
        assertFalse(MigrationLogic.privilegeUsable(s, "theocracy"));
    }

    @Test void resolvePending() {
        FaithData d = new FaithData();
        MigrationLogic.ensureRecord(d, F, "republic", 1000);
        MigrationLogic.resolvePending(d.settlement(F), "ADOPT", 2000);
        assertFalse(d.settlement(F).settlementPending());
    }

    @Test void dismissingKeepsRecordReopenable() {
        // §F12: dismissing the offer changes nothing — pending stays until a choice is made.
        FaithData d = new FaithData();
        MigrationLogic.ensureRecord(d, F, "theocracy", 1000);
        MigrationLogic.ensureRecord(d, F, "theocracy", 5000); // later scans don't clear it
        assertTrue(d.settlement(F).settlementPending());
        assertEquals("AVAILABLE", d.settlement(F).theocracyPrivilege());
    }
}
