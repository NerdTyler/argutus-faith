package com.argutus.faith.hook;

import com.argutus.faith.model.Religion;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * §F19: the FAITH_EVENT bridge line format is a stable contract with
 * the MC Bridge (mirrors ArgutusCompanies' CompanyEvents, which has
 * no format test - this one pins the format so the two sides can
 * never drift silently).
 */
class FaithEventsTest {

    private static Religion faith(String name, List<String> tenets) {
        return new Religion("id-" + name, name, "PLAYER", "founder-id", tenets, true, 0L);
    }

    @Test
    void foundedLineCarriesTypeFaithActorAndDetail() {
        Religion r = faith("Church of Resurection", List.of("SUN", "DEATH"));
        assertEquals(
                "FAITH_EVENT|type=founded|faith=Church of Resurection|actor=nerdtyler"
                        + "|detail=A new faith is founded: Church of Resurection (SUN, DEATH) by nerdtyler",
                FaithEvents.line("founded", r, "nerdtyler", FaithEvents.foundedDetail(r, "nerdtyler")));
    }

    @Test
    void namelessFounderPrintsDashAndDropsTheByClause() {
        Religion r = faith("Cult of Argutus", List.of("LEADER", "NATION"));
        String line = FaithEvents.line("founded", r, null, FaithEvents.foundedDetail(r, null));
        assertEquals(
                "FAITH_EVENT|type=founded|faith=Cult of Argutus|actor=-"
                        + "|detail=A new faith is founded: Cult of Argutus (LEADER, NATION)",
                line);
        assertFalse(line.contains(" by "));
    }

    @Test
    void detailIsSanitizedForThePipeFormat() {
        Religion r = faith("Odd Faith", List.of("SEA", "SUN"));
        String line = FaithEvents.line("founded", r, "founder", "a|b\nc");
        assertEquals("FAITH_EVENT|type=founded|faith=Odd Faith|actor=founder|detail=a/b c", line);
    }

    @Test
    void nullFaithAndNullDetailDegradeToDashes() {
        assertEquals("FAITH_EVENT|type=founded|faith=-|actor=-|detail=",
                FaithEvents.line("founded", null, null, null));
    }
}
