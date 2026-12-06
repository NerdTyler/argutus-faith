package com.argutus.faith.store;

import com.argutus.faith.model.Temple;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** §F18.2/§F18.3 (1.2.15): discipline marks, standing and the forced interval persist on the temple record; the pressure ledger persists on FaithData. */
class TempleComplianceCodecTest {

    private static Temple temple() {
        return new Temple(UUID.randomUUID(), "sun_faith", UUID.randomUUID(), "world;10;64;10", "TEMPLE");
    }

    @Test void defaultsAreCompliantAndUnmarked() {
        Temple t = temple();
        assertEquals("COMPLIANT", t.compliance());
        assertFalse(t.admonished()); assertFalse(t.interdicted());
        assertFalse(t.compelledReconsecration()); assertFalse(t.forcedPending());
        Temple back = Temple.fromMap(t.toMap());
        assertEquals("COMPLIANT", back.compliance());
        assertFalse(back.interdicted());
    }

    @Test void disciplineStateSurvivesRoundTrip() {
        Temple t = temple();
        t.setCompliance("DEFIANT"); t.setAdmonished(true); t.setInterdicted(true);
        t.setInterdictDays(5); t.setComplianceCauseDays(4); t.setComplianceCleanDays(0);
        t.setCompelledReconsecration(true);
        t.setForcedFaith("moon_faith"); t.setForcedUntil(123456789L); t.setForcedBy("someone");
        Temple back = Temple.fromMap(t.toMap());
        assertEquals("DEFIANT", back.compliance());
        assertTrue(back.admonished()); assertTrue(back.interdicted());
        assertEquals(5, back.interdictDays());
        assertEquals(4, back.complianceCauseDays());
        assertTrue(back.compelledReconsecration());
        assertTrue(back.forcedPending());
        assertEquals("moon_faith", back.forcedFaith());
        assertEquals(123456789L, back.forcedUntil());
        assertEquals("someone", back.forcedBy());
    }

    @Test void legacyTempleMapReadsDefaults() {
        Temple t = temple();
        Map<String, Object> legacy = t.toMap();
        legacy.keySet().removeIf(k -> k.startsWith("compliance") || k.equals("admonished")
                || k.equals("interdicted") || k.equals("compelled-reconsecration")
                || k.equals("interdict-days") || k.startsWith("forced-"));
        Temple back = Temple.fromMap(legacy);
        assertEquals("COMPLIANT", back.compliance());
        assertFalse(back.interdicted());
        assertEquals(0, back.interdictDays());
    }

    @Test void pressureLedgerSurvivesFaithDataRoundTrip() {
        FaithData d = new FaithData();
        UUID templeId = UUID.randomUUID();
        d.conversionPressure.put(templeId, "moon_faith=42.50,sun_faith=3.25");
        d.conversionWarnings.put(templeId + "|moon_faith", 50);
        FaithData back = FaithData.fromMap(d.toMap());
        assertEquals("moon_faith=42.50,sun_faith=3.25", back.conversionPressure.get(templeId));
        assertEquals(50, back.conversionWarnings.get(templeId + "|moon_faith"));
    }
}
