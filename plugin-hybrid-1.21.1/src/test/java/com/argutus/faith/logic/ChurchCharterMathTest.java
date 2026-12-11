package com.argutus.faith.logic;

import com.argutus.faith.model.Religion;
import com.argutus.faith.store.FaithData;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** §F20 (1.2.21) church-founded factions: charter law, endowment debit, additive mark. */
class ChurchCharterMathTest {
    private static final UUID ACTOR = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID F1 = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID F2 = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test void governmentsDefaultTheocracyFirstAndConfigNormalizes() {
        assertEquals(List.of("theocracy", "monarchy", "feudal"), ChurchCharterMath.allowedGovernments(null));
        assertEquals(List.of("theocracy", "monarchy", "feudal"), ChurchCharterMath.allowedGovernments(List.of()));
        assertEquals(List.of("theocracy", "feudal"),
                ChurchCharterMath.allowedGovernments(List.of(" Theocracy ", "FEUDAL", "theocracy", "")));
        assertTrue(ChurchCharterMath.govAllowed("THEOCRACY", null));
        assertFalse(ChurchCharterMath.govAllowed("republic", null));
        assertFalse(ChurchCharterMath.govAllowed("oligarchy", null));
    }

    @Test void parseGrammarTownWordsGovAndSecede() {
        var p = ChurchCharterMath.parse(new String[]{"charter", "Saint", "Aurelia", "theocracy"});
        assertNull(p.error()); assertEquals("Saint Aurelia", p.town());
        assertEquals("theocracy", p.gov()); assertFalse(p.secede());
        var s = ChurchCharterMath.parse(new String[]{"charter", "Aurelia", "Monarchy", "secede"});
        assertNull(s.error()); assertEquals("Aurelia", s.town());
        assertEquals("monarchy", s.gov()); assertTrue(s.secede());
        assertNotNull(ChurchCharterMath.parse(new String[]{"charter", "Aurelia"}).error());
        assertNotNull(ChurchCharterMath.parse(new String[]{"charter", "secede"}).error());
        assertNotNull(ChurchCharterMath.parse(new String[]{"charter"}).error());
    }

    @Test void refusalLawEveryGate() {
        // happy path
        assertNull(ChurchCharterMath.refusal(true, true, true, false, false,
                "Aurelia", "theocracy", null, 25000, 25000));
        assertTrue(ChurchCharterMath.refusal(false, true, true, false, false,
                "Aurelia", "theocracy", null, 99999, 25000).contains("disabled"));
        assertTrue(ChurchCharterMath.refusal(true, false, true, false, false,
                "Aurelia", "theocracy", null, 99999, 25000).contains("leader"));
        assertTrue(ChurchCharterMath.refusal(true, true, true, true, false,
                "Aurelia", "theocracy", null, 99999, 25000).contains("Cult of the State"));
        assertTrue(ChurchCharterMath.refusal(true, true, false, false, false,
                "Aurelia", "theocracy", null, 99999, 25000).contains("not active"));
        assertTrue(ChurchCharterMath.refusal(true, true, true, false, true,
                "Aurelia", "theocracy", null, 99999, 25000).contains("already chartered"));
        assertTrue(ChurchCharterMath.refusal(true, true, true, false, false,
                "Aurelia", "republic", null, 99999, 25000).contains("church-friendly"));
        String poor = ChurchCharterMath.refusal(true, true, true, false, false,
                "Aurelia", "feudal", null, 24999, 25000);
        assertTrue(poor.contains("24999") && poor.contains("25000"), poor);
    }

    @Test void pickLedFaithDeclaredWinsAmbiguityIsNull() {
        assertEquals("", ChurchCharterMath.pickLedFaith(List.of(), "x"));
        assertEquals("a", ChurchCharterMath.pickLedFaith(List.of("a"), ""));
        assertEquals("b", ChurchCharterMath.pickLedFaith(List.of("a", "b"), "b"));
        assertNull(ChurchCharterMath.pickLedFaith(List.of("a", "b"), ""));
        assertNull(ChurchCharterMath.pickLedFaith(List.of("a", "b"), "unrelated"));
    }

    @Test void endowmentDebitFullOrNothingAndRefund() {
        FaithData d = new FaithData();
        d.creditEndowment("faithA", 30000);
        assertFalse(d.debitEndowment("faithA", 30001));   // insufficient: nothing moves
        assertEquals(30000, d.endowmentOf("faithA"));
        assertFalse(d.debitEndowment("faithA", 0));
        assertFalse(d.debitEndowment("faithA", -5));
        assertFalse(d.debitEndowment("faithA", Double.NaN));
        assertFalse(d.debitEndowment("", 100));
        assertTrue(d.debitEndowment("faithA", 25000));    // the charter price
        assertEquals(5000, d.endowmentOf("faithA"));
        d.creditEndowment("faithA", 25000);               // refund path restores exactly
        assertEquals(30000, d.endowmentOf("faithA"));
        // debit survives the codec (balance persisted, no phantom money)
        FaithData back = FaithData.fromMap(d.toMap());
        assertEquals(30000, back.endowmentOf("faithA"));
    }

    @Test void stateFaithFactionIdAdditiveCodec() {
        Religion r = new Religion("faithA", "Faith A", "PLAYER", ACTOR.toString(),
                List.of("SUN", "HARVEST"), true, 1L);
        assertEquals("", r.stateFaithFactionId());
        assertFalse(r.toMap().containsKey("state-faith-faction-id"),
                "unchartered record must be byte-identical to pre-1.2.21");
        assertFalse(r.toRegistryMap().containsKey("state-faith-faction-id"));
        r.setStateFaithFactionId(F1.toString());
        Map<String, Object> m = r.toMap();
        assertEquals(F1.toString(), m.get("state-faith-faction-id"));
        assertEquals(F1.toString(), Religion.fromMap(m).stateFaithFactionId());
        assertEquals(F1.toString(), Religion.fromRegistryMap(r.toRegistryMap()).stateFaithFactionId());
        // old saves (no key) read as unchartered
        Religion old = Religion.fromMap(Map.of("id", "x", "name", "X"));
        assertEquals("", old.stateFaithFactionId());
    }

    @Test void engineResultSuccessAndIdResolution() {
        assertTrue(ChurchCharterMath.success("OK: chartered Aurelia"));
        assertFalse(ChurchCharterMath.success("FAILED: town refuses"));
        assertFalse(ChurchCharterMath.success(null));
        assertFalse(ChurchCharterMath.success("chartered, probably"));
        assertEquals(F1, ChurchCharterMath.extractUuid("OK: faction " + F1 + " founded"));
        assertNull(ChurchCharterMath.extractUuid("OK: founded"));

        var after = List.of(
                new ChurchCharterMath.Candidate(F1, ACTOR, "theocracy"),   // pre-existing
                new ChurchCharterMath.Candidate(F2, ACTOR, "theocracy"));  // the new one
        assertEquals(F2, ChurchCharterMath.pickNewFaction(Set.of(F1), after, ACTOR, "theocracy"));
        // wrong gov / wrong leader / ambiguous -> null, never a guess
        assertNull(ChurchCharterMath.pickNewFaction(Set.of(F1), after, ACTOR, "monarchy"));
        assertNull(ChurchCharterMath.pickNewFaction(Set.of(), after, UUID.randomUUID(), "theocracy"));
        assertNull(ChurchCharterMath.pickNewFaction(Set.of(), after, ACTOR, "theocracy"));
    }
}
