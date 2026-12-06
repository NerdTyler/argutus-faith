package com.argutus.faith.logic;

import com.argutus.faith.model.PilgrimState;
import com.argutus.faith.model.Religion;
import com.argutus.faith.store.FaithData;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * §F14 codec + record pins (1.2.12): the founder stamp's three
 * states survive the Religion map codec DISTINGUISHABLY (absent is
 * not false), the ward record round-trips with its stamped form,
 * the NPC sire-pacing map round-trips through FaithData, and the
 * shared record formats print the ward beside the blessing and the
 * §F14 directory lines for a stamped faith.
 */
class VampireChurchModelTest {

    private static Religion religion() {
        return new Religion("blood_court", "The Blood Court", "PLAYER", "uuid-1",
                List.of("UNDEATH", "DARKNESS"), false, 1_000L);
    }

    @Test void stampCodecDistinguishesAbsentFalseTrue() {
        Religion r = religion();
        assertNull(r.founderVampire());
        assertFalse(r.toMap().containsKey("founder-vampire")); // ABSENT = not yet derived
        assertNull(Religion.fromMap(r.toMap()).founderVampire());
        assertFalse(Religion.fromMap(r.toMap()).founderStamped());

        r.setFounderVampire(false);
        assertEquals(Boolean.FALSE, r.toMap().get("founder-vampire"));
        Religion back = Religion.fromMap(r.toMap());
        assertEquals(Boolean.FALSE, back.founderVampire());
        assertFalse(back.founderStamped());

        r.setFounderVampire(true);
        back = Religion.fromMap(r.toMap());
        assertEquals(Boolean.TRUE, back.founderVampire());
        assertTrue(back.founderStamped());
    }

    @Test void directoryLinesForAStampedFaith() {
        Religion r = religion();
        r.setFounderVampire(true);
        List<String> lines = RecordFormat.directoryLines(r);
        assertTrue(lines.contains("Rites: BESTOWS vampirism — a vampire's church; never cures"));
        assertTrue(lines.contains("Blessing: removed — a vampire's church"));
    }

    @Test void wardRecordRoundTripsWithItsForm() {
        PilgrimState st = new PilgrimState(PilgrimState.playerKey(UUID.randomUUID()));
        st.setWardFaith("blood_court");
        st.setWardUntil(123_456_789L);
        st.setWardForm("MANTLE");
        Map<String, Object> m = st.toMap();
        assertEquals("blood_court", m.get("ward-faith"));
        assertEquals(123_456_789L, m.get("ward-until"));
        assertEquals("MANTLE", m.get("ward-form"));
        PilgrimState back = PilgrimState.fromMap(m);
        assertEquals("blood_court", back.wardFaith());
        assertEquals(123_456_789L, back.wardUntil());
        assertEquals("MANTLE", back.wardForm());
        // A pre-§F14 record (no ward keys) reads as never warded.
        PilgrimState old = PilgrimState.fromMap(Map.of("key", st.key()));
        assertEquals(0L, old.wardUntil());
        assertEquals("", old.wardForm());
    }

    @Test void refreshReplacesFormAndFaith() {
        // Re-warding replaces the record wholesale — the later
        // grant's form + faith stand, the earlier grant's are gone
        // (a leadership flip changes the NEXT grant only).
        PilgrimState st = new PilgrimState(PilgrimState.citizenKey(UUID.randomUUID()));
        st.setWardFaith("blood_court"); st.setWardForm("MANTLE"); st.setWardUntil(1000L);
        st.setWardFaith("sun_court"); st.setWardForm("WARD"); st.setWardUntil(2000L);
        assertEquals("sun_court", st.wardFaith());
        assertEquals("WARD", st.wardForm());
        assertEquals(2000L, st.wardUntil());
    }

    @Test void pilgrimRecordPrintsTheWardBesideTheBlessing() {
        long now = 1_700_000_000_000L;
        PilgrimState st = new PilgrimState(PilgrimState.playerKey(UUID.randomUUID()));
        st.setWardUntil(now + 60_000L);
        st.setWardForm("WARD");
        List<String> lines = RecordFormat.pilgrimRecordLines(st, "<none>", "", now);
        assertTrue(lines.stream().anyMatch(l -> l.startsWith("Warded until") && l.contains("the hostile world lets you pass")));
        st.setWardForm("MANTLE");
        lines = RecordFormat.pilgrimRecordLines(st, "<none>", "", now);
        assertTrue(lines.stream().anyMatch(l -> l.startsWith("Under the Mantle of the Dead until")));
        // A lapsed ward prints nothing.
        st.setWardUntil(now - 1);
        lines = RecordFormat.pilgrimRecordLines(st, "<none>", "", now);
        assertTrue(lines.stream().noneMatch(l -> l.contains("Warded") || l.contains("Mantle")));
    }

    @Test void npcSireStampMapRoundTrips() {
        FaithData d = new FaithData();
        UUID priest = UUID.randomUUID();
        d.npcSireBestowalAt.put(priest, 987_654_321L);
        FaithData back = FaithData.fromMap(d.toMap());
        assertEquals(987_654_321L, back.npcSireBestowalAt.get(priest));
        // A pre-§F14 store (no key) reads empty, never an error.
        assertTrue(FaithData.fromMap(Map.of()).npcSireBestowalAt.isEmpty());
    }

    @Test void wardBacksOutToBlessPanel() {
        assertEquals("BLESS", HubFlow.backTarget("WARD"));
    }
}
