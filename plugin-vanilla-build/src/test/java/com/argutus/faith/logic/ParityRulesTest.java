package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * INTERFACE LAW pins (1.2.3): the gate rules both /faith surfaces
 * share. Each test names the audit finding it closes — a regression
 * here means a gate hole has reopened on at least one leg.
 */
class ParityRulesTest {

    /** V-03 + V-12: cults and inactive faiths are never choosable — not as a state faith, not as a personal faith. */
    @Test void choosableExcludesCultsAndInactive() {
        assertTrue(ParityRules.choosable(false, true));
        assertFalse(ParityRules.choosable(true, true));   // a cult, even an "active" one
        assertFalse(ParityRules.choosable(false, false)); // an inactive faith
        assertFalse(ParityRules.choosable(true, false));
    }

    /** V-06: only the three real tiers register; a bogus tier must be refused before any charge. */
    @Test void templeTiersAreClosed() {
        assertTrue(ParityRules.validTempleTier("SHRINE"));
        assertTrue(ParityRules.validTempleTier("temple"));
        assertTrue(ParityRules.validTempleTier(" Cathedral "));
        assertFalse(ParityRules.validTempleTier("BOGUS"));
        assertFalse(ParityRules.validTempleTier(""));
        assertFalse(ParityRules.validTempleTier(null));
    }

    /** V-04: the cult needs BOTH a Fascist government AND the faction leader — on the text leg and the GUI leg alike. */
    @Test void cultNeedsFascistLeader() {
        assertTrue(ParityRules.mayFoundCult("fascist", true));
        assertTrue(ParityRules.mayFoundCult("FASCIST", true));
        assertFalse(ParityRules.mayFoundCult("fascist", false)); // a Fascist member is not enough
        assertFalse(ParityRules.mayFoundCult("monarchy", true)); // a leader of the wrong government is not enough
        assertFalse(ParityRules.mayFoundCult("republic", false));
        assertFalse(ParityRules.mayFoundCult(null, true));
        assertFalse(ParityRules.mayFoundCult("", true));
    }

    /** V-14: citizen dispatch — own faction only; OPEN any member, LEADER leader-only, CLOSED nobody. */
    @Test void citizenSendGateMatrix() {
        // OPEN
        assertTrue(ParityRules.maySendCitizen("OPEN", true, false));
        assertTrue(ParityRules.maySendCitizen("OPEN", true, true));
        assertFalse(ParityRules.maySendCitizen("OPEN", false, true)); // another faction's citizen, even for its own leader elsewhere
        // LEADER (the default)
        assertFalse(ParityRules.maySendCitizen("LEADER", true, false));
        assertTrue(ParityRules.maySendCitizen("LEADER", true, true));
        assertFalse(ParityRules.maySendCitizen("LEADER", false, true));
        assertFalse(ParityRules.maySendCitizen(null, true, false)); // unset policy reads as LEADER
        assertTrue(ParityRules.maySendCitizen(null, true, true));
        // CLOSED — nobody, not even the leader (the manager refuses too)
        assertFalse(ParityRules.maySendCitizen("CLOSED", true, true));
        assertFalse(ParityRules.maySendCitizen("CLOSED", true, false));
        // Unknown policy values fail closed to leader-only
        assertFalse(ParityRules.maySendCitizen("SIDEWAYS", true, false));
        assertTrue(ParityRules.maySendCitizen("SIDEWAYS", true, true));
    }

    /** V-09: one events window, both legs. */
    @Test void eventsWindowIsShared() {
        assertEquals(53, ParityRules.RECENT_EVENTS_LIMIT);
    }

    /** PD-1/PD-2/PD-3: only the DEAD and the QUIT are not living — the one aliveness rule the pickers enumerate by and the manager acts refuse through. */
    @Test void citizenAlivenessExcludesOnlyDeadAndQuit() {
        assertFalse(ParityRules.citizenAlive("DEAD"));
        assertFalse(ParityRules.citizenAlive("QUIT"));
        assertTrue(ParityRules.citizenAlive("ACTIVE"));
        assertTrue(ParityRules.citizenAlive("IDLE"));
        assertTrue(ParityRules.citizenAlive(""));   // an unrecorded state is not a death
        assertTrue(ParityRules.citizenAlive(null)); // matches CitizenInfo.alive()'s equals-semantics
    }

    /** PD-4: a faction is never its own religious-CB target — the GUI picker excludes it, the text leg refuses it. */
    @Test void cbsTargetIsNeverSelf() {
        java.util.UUID a = java.util.UUID.randomUUID();
        java.util.UUID b = java.util.UUID.randomUUID();
        assertFalse(ParityRules.mayQueryCbs(a, a)); // self-query refused on both legs
        assertTrue(ParityRules.mayQueryCbs(a, b));
        assertFalse(ParityRules.mayQueryCbs(null, b));
        assertFalse(ParityRules.mayQueryCbs(a, null));
        assertFalse(ParityRules.mayQueryCbs(null, null));
    }

    /** FA-05 (1.2.6): the dispatch offering set — the GUI picker's set and the send completion's set are the same predicate. */
    @Test void sendableCitizenIsThePickerSet() {
        java.util.UUID mine = java.util.UUID.randomUUID();
        java.util.UUID theirs = java.util.UUID.randomUUID();
        assertTrue(ParityRules.sendableCitizen(true, mine, mine, true, false));   // the one offered case
        assertFalse(ParityRules.sendableCitizen(false, mine, mine, true, false)); // dead/quit
        assertFalse(ParityRules.sendableCitizen(true, theirs, mine, true, false)); // another faction's citizen
        assertFalse(ParityRules.sendableCitizen(true, null, mine, true, false));   // factionless citizen
        assertFalse(ParityRules.sendableCitizen(true, mine, null, true, false));   // factionless sender
        assertFalse(ParityRules.sendableCitizen(true, mine, mine, false, false));  // faithless
        assertFalse(ParityRules.sendableCitizen(true, mine, mine, true, true));    // already on the road
    }

    /** FA-06 (1.2.6): exactly the four admin subcommands are completion-scoped to permission holders. */
    @Test void adminSubcommandsAreTheScopedFour() {
        assertTrue(ParityRules.adminSubcommand("daily"));
        assertTrue(ParityRules.adminSubcommand("status"));
        assertTrue(ParityRules.adminSubcommand("lapse"));
        assertTrue(ParityRules.adminSubcommand("relic"));
        assertTrue(ParityRules.adminSubcommand(" DAILY ")); // case/space-insensitive
        assertFalse(ParityRules.adminSubcommand("record"));
        assertFalse(ParityRules.adminSubcommand("send"));
        assertFalse(ParityRules.adminSubcommand("policy"));
        assertFalse(ParityRules.adminSubcommand(""));
        assertFalse(ParityRules.adminSubcommand(null));
    }

    /** NEW-2 (1.2.10): the text rite confirms only on the SAME rite on the SAME target, repeated inside the window. */
    @Test void riteRepeatConfirmsOnlyTheSameRiteInsideTheWindow() {
        long armedAt = 1_000_000L;
        String key = "cure:player:00000000-0000-0000-0000-000000000001";
        assertTrue(ParityRules.riteRepeatConfirms(key, armedAt, key, armedAt));
        assertTrue(ParityRules.riteRepeatConfirms(key, armedAt, key, armedAt + ParityRules.RITE_CONFIRM_WINDOW_MILLIS));
        // A different target — or a different rite on the same person — re-arms instead of confirming.
        assertFalse(ParityRules.riteRepeatConfirms(key, armedAt,
                "cure:player:00000000-0000-0000-0000-000000000002", armedAt + 1_000L));
        assertFalse(ParityRules.riteRepeatConfirms(key, armedAt,
                "bless:player:00000000-0000-0000-0000-000000000001", armedAt + 1_000L));
        assertFalse(ParityRules.riteRepeatConfirms(key, armedAt,
                "cure:citizen:00000000-0000-0000-0000-000000000001", armedAt + 1_000L));
    }

    /** NEW-2 (1.2.10): an expired (or future-stamped, or null) arming confirms nothing — the first call after the window quotes again. */
    @Test void riteRepeatNeverConfirmsAnExpiredArming() {
        long armedAt = 1_000_000L;
        String key = "bless:citizen:00000000-0000-0000-0000-000000000003";
        assertFalse(ParityRules.riteRepeatConfirms(key, armedAt, key, armedAt + ParityRules.RITE_CONFIRM_WINDOW_MILLIS + 1));
        assertFalse(ParityRules.riteRepeatConfirms(key, armedAt, key, armedAt - 1L)); // clock skew: a future stamp confirms nothing
        assertFalse(ParityRules.riteRepeatConfirms(null, armedAt, key, armedAt));
        assertFalse(ParityRules.riteRepeatConfirms(key, armedAt, null, armedAt));
        assertEquals(60_000L, ParityRules.RITE_CONFIRM_WINDOW_MILLIS);
    }
}
