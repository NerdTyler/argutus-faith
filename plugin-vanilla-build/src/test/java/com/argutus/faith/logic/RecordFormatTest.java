package com.argutus.faith.logic;

import com.argutus.faith.model.PilgrimState;
import com.argutus.faith.model.Religion;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Shared READ field-set pins (1.2.6, full audit FA-01/FA-03): the
 * directory entry and the pilgrim record are formatted ONCE, in
 * RecordFormat, and both surfaces render those lines — a field
 * dropped or added on one leg only fails here first.
 */
class RecordFormatTest {

    private static Religion religion(boolean proselytizing, String parentId, String state) {
        Religion r = new Religion("test_faith", "Test Faith", "PLAYER", "uuid-1",
                List.of("SUN", "CRAFT"), proselytizing, 1_000L);
        r.setParentId(parentId);
        r.setState(state);
        return r;
    }

    /** FA-01: the directory set carries stance + founder type AND state on the one provider both legs print. */
    @Test void directoryCarriesStanceFounderAndState() {
        List<String> lines = RecordFormat.directoryLines(religion(true, "", "ACTIVE"));
        assertEquals(List.of(
                "id: test_faith",
                "Tenets: SUN, CRAFT",
                "Proselytizing · founded by PLAYER",
                "Corruption stance: TOLERATE (§F17)",
                "State: ACTIVE",
                // §F14.5 (1.2.12): the directory gains the rites +
                // blessing lines — SUN/CRAFT is a MISSION-posture
                // mortal faith: it cures, and it blesses.
                "Rites: cures vampirism and lycanthropy",
                "Blessing: blesses against the sickness"), lines);
        assertTrue(RecordFormat.directoryLines(religion(false, "", "ACTIVE"))
                .contains("Insular · founded by PLAYER"));
    }

    /** §F16: the directory's rites lines take the caller's EFFECTIVE verdict — a state cult under a vampire leader advertises bestowal even though its carried stamp is false. */
    @Test void directoryLinesCarryTheEffectiveVerdict() {
        Religion r = religion(true, "", "ACTIVE");
        List<String> stamped = RecordFormat.directoryLines(r, true);
        assertTrue(stamped.contains("Rites: BESTOWS vampirism — a vampire's church; never cures"));
        assertTrue(stamped.contains("Blessing: removed — a vampire's church"));
        List<String> unstamped = RecordFormat.directoryLines(r, false);
        assertTrue(unstamped.contains("Rites: cures vampirism and lycanthropy"));
        // The one-arg form still reads the raw carried stamp (§F14 behaviour for pure contexts).
        assertEquals(RecordFormat.directoryLines(r, r.founderStamped()), RecordFormat.directoryLines(r));
    }

    /** FA-01: a heresy shows its STATE beside its parentage — the parentage line is additional, never a replacement. */
    @Test void heresyShowsStateBesideParentage() {
        List<String> lines = RecordFormat.directoryLines(religion(true, "parent_faith", "HISTORICAL"));
        assertTrue(lines.contains("State: HISTORICAL"));
        assertTrue(lines.contains("Heresy of parent_faith"));
        assertEquals(8, lines.size()); // 1.2.12: + the §F14 rites and blessing lines; 1.2.15: + the §F17 corruption-stance line
    }

    /** FA-03: no record at all still renders the declared faith + the empty line, as both legs always have. */
    @Test void emptyRecordRendersDeclaredFaithOnly() {
        List<String> lines = RecordFormat.pilgrimRecordLines(null, "<none>", "", 1_000L);
        assertEquals(List.of("Declared faith: <none>", "No pilgrimages, no cure state, no blessing."), lines);
    }

    /** FA-03(a): the cure state prints for ANY non-NONE state — a CONFIRMED pilgrim's state is in the record, not only the UNCONFIRMED banner. */
    @Test void confirmedCureStateIsInTheRecord() {
        PilgrimState st = new PilgrimState("P:u1");
        st.setCureState("CONFIRMED");
        st.setCureFaith("sun_court");
        st.setRelapseStage(0);
        List<String> lines = RecordFormat.pilgrimRecordLines(st, "Sun Court (sun_court)", "", 1_000L);
        assertTrue(lines.stream().anyMatch(l -> l.equals("Cure state: CONFIRMED (faith sun_court, relapse stage 0)")));
        st.setCureState("VAMPIRE_AGAIN");
        st.setRelapseStage(2);
        lines = RecordFormat.pilgrimRecordLines(st, "Sun Court (sun_court)", "", 1_000L);
        assertTrue(lines.stream().anyMatch(l -> l.contains("VAMPIRE_AGAIN") && l.contains("relapse stage 2")));
        st.setCureState("NONE");
        lines = RecordFormat.pilgrimRecordLines(st, "Sun Court (sun_court)", "", 1_000L);
        assertTrue(lines.stream().noneMatch(l -> l.startsWith("Cure state:")));
    }

    /** FA-03(b/c/d): the blessing names its faith, the certainty line carries the multiplier, the declared label carries the id. */
    @Test void blessingFaithCertaintyMultAndDeclaredId() {
        long now = 1_700_000_000_000L;
        PilgrimState st = new PilgrimState("P:u1");
        st.setCompletions(3);
        st.setCircuitCompletions(1);
        st.visited().add("temple-a");
        st.setBlessingFaith("sun_court");
        st.setBlessingUntil(now + 60_000L);
        st.setCertaintyUntil(now + 60_000L);
        st.setCertaintyMult(0.5);
        List<String> lines = RecordFormat.pilgrimRecordLines(st, "Sun Court (sun_court)", "Sun Court", now);
        assertEquals("Declared faith: Sun Court (sun_court)", lines.get(0));
        assertTrue(lines.contains("Completions: 3 (grand circuits: 1), sites visited: 1"));
        assertTrue(lines.stream().anyMatch(l -> l.startsWith("Blessed by Sun Court until ")));
        assertTrue(lines.stream().anyMatch(l -> l.startsWith("Certainty until ") && l.contains("susceptibility ×0.5")));
        // Expired blessing/certainty print nothing — same rule both legs always applied.
        st.setBlessingUntil(now - 1);
        st.setCertaintyUntil(now - 1);
        lines = RecordFormat.pilgrimRecordLines(st, "Sun Court (sun_court)", "Sun Court", now);
        assertTrue(lines.stream().noneMatch(l -> l.startsWith("Blessed by") || l.startsWith("Certainty until")));
    }

    /** FA-03: the on-the-road line carries status, journey faith and the confirmation flag in the shared set. */
    @Test void onTheRoadLineIsInTheSharedSet() {
        PilgrimState st = new PilgrimState("P:u1");
        st.setStatus("ACTIVE");
        st.setFaith("sun_court");
        st.setConfirmation(true);
        List<String> lines = RecordFormat.pilgrimRecordLines(st, "Sun Court (sun_court)", "", 1_000L);
        assertTrue(lines.stream().anyMatch(l -> l.startsWith("ON THE ROAD: status=ACTIVE faith=sun_court CONFIRMATION")));
    }
}
