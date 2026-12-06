package com.argutus.faith.store;

import com.argutus.faith.model.Religion;
import com.argutus.faith.model.Temple;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FaithDataCodecTest {

    @Test void roundTrip() {
        FaithData d = new FaithData();
        Religion r = new Religion("harvest_mother", "The Harvest Mother", "SEEDED", "",
                List.of("HARVEST", "SUN"), true, 123L);
        d.religions.put(r.id(), r);
        UUID f = UUID.randomUUID();
        MigrationFlag: { }
        var s = d.settlementOrCreate(f);
        s.setStateFaith("harvest_mother"); s.setSettlementPending(true);
        s.setTheocracyPrivilege("AVAILABLE"); s.addHistory("1|SETTLEMENT_PENDING");
        Temple t = new Temple(UUID.randomUUID(), "harvest_mother", f, "world;1;64;2", "CATHEDRAL");
        t.setHolySite(true);
        d.temples.put(t.id(), t);
        UUID npc = UUID.randomUUID();
        d.citizenFaith.put(npc, "harvest_mother");
        d.driftProgress.put(npc, "deep_call|42.5");
        d.persecutionLedger.add("harvest_mother|" + f + "|55.0|999");
        d.pendingReleases.add("RELEASE_CO_RELIGIONIST:harvest_mother");
        d.lastDailyDate = "2026-11-27"; d.heresySeq = 3;

        FaithData back = FaithData.fromMap(d.toMap());
        assertEquals("The Harvest Mother", back.religions.get("harvest_mother").name());
        assertEquals(List.of("HARVEST", "SUN"), back.religions.get("harvest_mother").tenets());
        assertTrue(back.religions.get("harvest_mother").proselytizing());
        assertEquals("harvest_mother", back.settlement(f).stateFaith());
        assertTrue(back.settlement(f).settlementPending());
        assertEquals("AVAILABLE", back.settlement(f).theocracyPrivilege());
        assertFalse(back.settlement(f).neverHeldStateFaith()); // held a faith now
        assertTrue(back.temples.values().iterator().next().holySite());
        assertEquals("harvest_mother", back.citizenFaith.get(npc));
        assertEquals("deep_call|42.5", back.driftProgress.get(npc));
        assertEquals(1, back.persecutionLedger.size());
        assertEquals(1, back.pendingReleases.size());
        assertEquals("2026-11-27", back.lastDailyDate);
        assertEquals(3, back.heresySeq);
    }

    @Test void emptyRoundTrip() {
        FaithData back = FaithData.fromMap(new FaithData().toMap());
        assertTrue(back.religions.isEmpty());
        assertTrue(back.settlements.isEmpty());
        assertEquals("", back.lastDailyDate);
    }

    @Test void templeQueries() {
        FaithData d = new FaithData();
        UUID f1 = UUID.randomUUID(), f2 = UUID.randomUUID();
        Temple a = new Temple(UUID.randomUUID(), "faithA", f1, "world;0;64;0", "TEMPLE");
        Temple b = new Temple(UUID.randomUUID(), "faithA", f2, "world;1;64;1", "CATHEDRAL");
        b.setHolySite(true);
        Temple c = new Temple(UUID.randomUUID(), "faithB", f1, "world;2;64;2", "SHRINE");
        d.temples.put(a.id(), a); d.temples.put(b.id(), b); d.temples.put(c.id(), c);
        assertEquals(2, d.templesOfFaction(f1).size());
        assertEquals(2, d.templesOfFaith("faithA").size());
        assertEquals(1, d.templesOfFactionAndFaith(f1, "faithA").size());
        assertEquals(List.of(b), d.holySitesOf("faithA"));
        Map<String, Object> m = d.toMap();
        assertEquals(3, ((List<?>) m.get("temples")).size());
    }
}
