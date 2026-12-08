package com.argutus.faith.store;

import com.argutus.faith.model.PilgrimState;
import com.argutus.faith.model.Temple;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Codec round-trips for the 1.2.0 pilgrimage state (§F13) and the R53/traffic temple fields. */
class PilgrimageCodecTest {

    @Test void pilgrimStateRoundTrip() {
        UUID person = UUID.randomUUID(), home = UUID.randomUUID(), dest = UUID.randomUUID(), dest2 = UUID.randomUUID();
        PilgrimState s = new PilgrimState(PilgrimState.playerKey(person));
        s.setDisplayName("Tyler");
        s.setStatus("ACTIVE"); s.setFaith("harvest_mother");
        s.setHomeTempleId(home); s.setDestTempleId(dest); s.setDest2TempleId(dest2);
        s.setDepartedAt(123L); s.setCircuit(true); s.setLeg(1); s.setConfirmation(true);
        s.setCompletions(3); s.setCircuitCompletions(1);
        s.visited().add(dest.toString());
        s.setCertaintyUntil(999L); s.setCertaintyMult(0.35);
        s.setInspirationUntil(888L); s.setInspirationMult(1.5);
        s.setCureState("UNCONFIRMED"); s.setCureFaith("harvest_mother"); s.setCureAt(100L);
        s.setCureTempleName("CATHEDRAL of The Harvest Mother"); s.setRelapseStage(2); s.setRelapseToldStage(2);
        s.setBlessingFaith("smiths_creed"); s.setBlessingUntil(777L);

        PilgrimState back = PilgrimState.fromMap(s.toMap());
        assertEquals(s.key(), back.key());
        assertEquals(person, back.personId());
        assertFalse(back.citizen());
        assertEquals("Tyler", back.displayName());
        assertEquals("ACTIVE", back.status());
        assertTrue(back.active());
        assertEquals("harvest_mother", back.faith());
        assertEquals(home, back.homeTempleId());
        assertEquals(dest2, back.currentDest()); // circuit leg 1 walks to dest2
        assertTrue(back.circuit()); assertTrue(back.confirmation());
        assertEquals(3, back.completions()); assertEquals(1, back.circuitCompletions());
        assertEquals(java.util.List.of(dest.toString()), back.visited());
        assertEquals(0.35, back.certaintyMult(), 1e-9);
        assertEquals(1.5, back.inspirationMult(), 1e-9);
        assertEquals("UNCONFIRMED", back.cureState());
        assertEquals(2, back.relapseStage());
        assertEquals("smiths_creed", back.blessingFaith());
        assertEquals(777L, back.blessingUntil());

        PilgrimState citizen = PilgrimState.fromMap(new PilgrimState(PilgrimState.citizenKey(person)).toMap());
        assertTrue(citizen.citizen());
        assertEquals("NONE", citizen.cureState());
        assertEquals("IDLE", citizen.status());
    }

    @Test void curedSubraceAndWerewolfAgainRoundTrip() {
        // 1.2.18: the cured-subrace stamp + the WEREWOLF_AGAIN state survive the codec;
        // a pre-1.2.18 map (no cure-subrace key) reads the stamp as blank (= VAMPIRE by the legacy rule).
        PilgrimState s = new PilgrimState(PilgrimState.playerKey(UUID.randomUUID()));
        s.setCureState("WEREWOLF_AGAIN"); s.setCuredSubrace("WEREWOLF"); s.setCureAt(42L);
        PilgrimState back = PilgrimState.fromMap(s.toMap());
        assertEquals("WEREWOLF_AGAIN", back.cureState());
        assertEquals("WEREWOLF", back.curedSubrace());
        java.util.Map<String, Object> legacy = new java.util.LinkedHashMap<>(s.toMap());
        legacy.remove("cure-subrace");
        assertEquals("", PilgrimState.fromMap(legacy).curedSubrace());
    }

    @Test void templeOccupiedAndTrafficRoundTrip() {
        UUID f = UUID.randomUUID();
        Temple t = new Temple(UUID.randomUUID(), "harvest_mother", f, "world;1;64;2", "CATHEDRAL");
        t.setHolySite(true); t.setOccupied(true); t.addPilgrimTraffic(7);
        Temple back = Temple.fromMap(t.toMap());
        assertTrue(back.holySite());
        assertTrue(back.occupied());
        assertEquals(7, back.pilgrimTraffic());
        // Legacy maps (pre-1.2.0) load with defaults.
        Map<String, Object> legacy = new java.util.LinkedHashMap<>(t.toMap());
        legacy.remove("occupied"); legacy.remove("pilgrim-traffic");
        Temple old = Temple.fromMap(legacy);
        assertFalse(old.occupied());
        assertEquals(0, old.pilgrimTraffic());
    }

    @Test void faithDataPilgrimageSectionsRoundTrip() {
        FaithData d = new FaithData();
        UUID player = UUID.randomUUID(), faction = UUID.randomUUID(), temple = UUID.randomUUID();
        d.playerFaith.put(player, "harvest_mother");
        PilgrimState s = d.pilgrimOrCreate(PilgrimState.playerKey(player));
        s.setDisplayName("Tyler"); s.setBlessingUntil(4242L);
        d.theater.add("PILGRIMAGE COMPLETE: Tyler ...");
        d.pilgrimageLedger.add(faction + "|" + s.key() + "|2|1000");
        d.citizenPilgrimagePolicy.put(faction, "OPEN");
        d.relicTemples.put(temple, "harvest_mother");
        d.citizenCompletions.add(faction + "|2000");

        FaithData back = FaithData.fromMap(d.toMap());
        assertEquals("harvest_mother", back.playerFaith.get(player));
        assertNotNull(back.pilgrim(s.key()));
        assertEquals(4242L, back.pilgrim(s.key()).blessingUntil());
        assertEquals(java.util.List.of("PILGRIMAGE COMPLETE: Tyler ..."), back.theater);
        assertEquals(1, back.pilgrimageLedger.size());
        assertEquals("OPEN", back.citizenPilgrimagePolicy.get(faction));
        assertEquals("harvest_mother", back.relicTemples.get(temple));
        assertEquals(1, back.citizenCompletions.size());
    }
}
