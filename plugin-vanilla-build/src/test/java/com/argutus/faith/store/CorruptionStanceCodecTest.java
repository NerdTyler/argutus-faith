package com.argutus.faith.store;

import com.argutus.faith.logic.CorruptionStance;
import com.argutus.faith.model.Religion;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** §F17 (1.2.15): the corruption stance persists with the faith's own record; absent key = TOLERATE. */
class CorruptionStanceCodecTest {

    private static Religion faith(String id) {
        return new Religion(id, "Faith " + id, "SEEDED", "",
                List.of("SUN", "HARVEST"), true, 123L);
    }

    @Test void nonDefaultStancesSurviveReligionCodecRoundTrip() {
        for (CorruptionStance s : List.of(CorruptionStance.FORBID, CorruptionStance.EMBRACE)) {
            Religion r = faith("stance_" + s.name().toLowerCase());
            r.setCorruptionStance(s);
            assertEquals(s.name(), r.toMap().get("corruption-stance"));
            assertEquals(s, Religion.fromMap(r.toMap()).corruptionStance());
        }
    }

    @Test void defaultStanceWritesNoKeyAndLegacyMapsReadTolerate() {
        Religion r = faith("plain_faith");
        assertEquals(CorruptionStance.TOLERATE, r.corruptionStance());
        assertFalse(r.toMap().containsKey("corruption-stance"));
        // Pre-1.2.15 faith.yml entries have no corruption-stance key at all.
        Map<String, Object> legacy = r.toMap();
        legacy.remove("corruption-stance");
        assertEquals(CorruptionStance.TOLERATE, Religion.fromMap(legacy).corruptionStance());
        // A corrupt stored value also reads as the default, never as a crash.
        legacy.put("corruption-stance", "BOGUS");
        assertEquals(CorruptionStance.TOLERATE, Religion.fromMap(legacy).corruptionStance());
    }

    @Test void stanceSurvivesFaithDataAndRegistryRoundTrips() {
        FaithData d = new FaithData();
        Religion r = faith("embrace_faith");
        r.setCorruptionStance(CorruptionStance.EMBRACE);
        d.religions.put(r.id(), r);
        assertEquals(CorruptionStance.EMBRACE,
                FaithData.fromMap(d.toMap()).religions.get("embrace_faith").corruptionStance());
        assertEquals(CorruptionStance.EMBRACE,
                Religion.fromRegistryMap(r.toRegistryMap()).corruptionStance());
    }

    @Test void publishedTenetsCarryTheStanceAndTenetsStayTheFoundingPair() {
        Religion r = faith("published_faith");
        assertEquals(List.of("SUN", "HARVEST", "CORRUPTION_TOLERATE"), r.publishedTenets());
        r.setCorruptionStance(CorruptionStance.FORBID);
        assertEquals(List.of("SUN", "HARVEST", "CORRUPTION_FORBID"), r.publishedTenets());
        // The founding pair itself is untouched by the stance record.
        assertEquals(List.of("SUN", "HARVEST"), r.tenets());
        assertEquals(2, r.tenets().size());
    }

    @Test void nullSetterFallsBackToDefault() {
        Religion r = faith("null_faith");
        r.setCorruptionStance(CorruptionStance.EMBRACE);
        r.setCorruptionStance(null);
        assertEquals(CorruptionStance.TOLERATE, r.corruptionStance());
    }
}
