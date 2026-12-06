package com.argutus.faith.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** §F17 (1.2.15): the corruption stance vocabulary + the published tenet-name mapping Sorcery consumes. */
class CorruptionStanceTest {

    @Test void defaultIsTolerate() {
        assertEquals(CorruptionStance.TOLERATE, CorruptionStance.DEFAULT);
        assertEquals(CorruptionStance.TOLERATE, CorruptionStance.byName(null));
        assertEquals(CorruptionStance.TOLERATE, CorruptionStance.byName(""));
        assertEquals(CorruptionStance.TOLERATE, CorruptionStance.byName("NONSENSE"));
    }

    @Test void byNameIsCaseInsensitive() {
        assertEquals(CorruptionStance.FORBID, CorruptionStance.byName("forbid"));
        assertEquals(CorruptionStance.EMBRACE, CorruptionStance.byName("Embrace"));
        assertEquals(CorruptionStance.TOLERATE, CorruptionStance.byName(" TOLERATE "));
    }

    @Test void parseIsStrictForSetSurfaces() {
        assertNull(CorruptionStance.parse(null));
        assertNull(CorruptionStance.parse(""));
        assertNull(CorruptionStance.parse("CORRUPTION_FORBID")); // the tenet name is not the stance name
        assertEquals(CorruptionStance.FORBID, CorruptionStance.parse("FORBID"));
    }

    @Test void tenetNameRoundTrips() {
        for (CorruptionStance s : CorruptionStance.values()) {
            assertEquals("CORRUPTION_" + s.name(), s.tenetName());
            assertEquals(s, CorruptionStance.fromTenetName(s.tenetName()));
            assertEquals(s, CorruptionStance.fromTenetName(s.tenetName().toLowerCase()));
        }
        assertNull(CorruptionStance.fromTenetName("HARVEST"));
        assertNull(CorruptionStance.fromTenetName(null));
        assertNull(CorruptionStance.fromTenetName("CORRUPTION_NONENSE"));
    }
}
