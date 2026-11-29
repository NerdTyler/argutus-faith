package com.argutus.faith.store;

import com.argutus.faith.model.Religion;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Audit 1.2.2 (MED-6d): seeded plural-marriage doctrine must persist in faith.yml. */
class MarriageDoctrineCodecTest {

    @Test void pluralDoctrineSurvivesReligionCodecRoundTrip() {
        Religion r = new Religion("plural_faith", "Plural Faith", "SEEDED", "",
                List.of("SUN", "HARVEST"), true, 123L);
        r.setMarriagePlural(true);
        Religion back = Religion.fromMap(r.toMap());
        assertTrue(back.marriagePlural());
    }

    @Test void monogamousDefaultSurvivesRoundTrip() {
        Religion r = new Religion("mono_faith", "Mono Faith", "SEEDED", "",
                List.of("SEA", "DARKNESS"), false, 123L);
        assertFalse(Religion.fromMap(r.toMap()).marriagePlural());
        // Pre-1.2.2 faith.yml entries have no marriage-plural key at all.
        Map<String, Object> legacy = r.toMap();
        legacy.remove("marriage-plural");
        assertFalse(Religion.fromMap(legacy).marriagePlural());
    }

    @Test void pluralDoctrineSurvivesFaithDataRoundTrip() {
        FaithData d = new FaithData();
        Religion r = new Religion("plural_faith", "Plural Faith", "SEEDED", "",
                List.of("SUN", "HARVEST"), true, 123L);
        r.setMarriagePlural(true);
        d.religions.put(r.id(), r);
        FaithData back = FaithData.fromMap(d.toMap());
        assertTrue(back.religions.get("plural_faith").marriagePlural());
    }
}
