package com.argutus.faith.logic;

/**
 * §F17 (1.2.15): a faith's doctrinal stance toward corruption
 * (church corruption / sorcery — the ArgutusSorcery DESIGN-BRIEF
 * §6.1 amendment). Faith OWNS this record; Sorcery reads it through
 * the published seam (FaithManager.tenetNamesOf /
 * Religion.publishedTenets) and never writes Faith's stores.
 *
 * The stance is NOT one of the faith's two tenets: Religion.tenets()
 * keeps returning exactly the founding pair, and the stance rides
 * the published read as the synthetic tenet name
 * "CORRUPTION_<STANCE>" (see tenetName()).
 *
 * FORBID   — the dark rite is unavailable to the faith; absorption
 *            and top-down corruption gains are halved (Sorcery's
 *            ChurchLogic owns the arithmetic).
 * TOLERATE — all corruption routes at base rates; the faith looks
 *            away. THE DEFAULT: a faith with no recorded stance
 *            reads TOLERATE.
 * EMBRACE  — the dark rite is available and cheaper, gains are
 *            faster, and the church cannot reconsecrate itself —
 *            only an outside church or faction can (§5.4 of the
 *            Sorcery brief).
 */
public enum CorruptionStance {
    FORBID, TOLERATE, EMBRACE;

    /** The stance of a faith that has none recorded (§F17). */
    public static final CorruptionStance DEFAULT = TOLERATE;

    /** The synthetic tenet name this stance publishes as, e.g. CORRUPTION_EMBRACE. */
    public String tenetName() { return "CORRUPTION_" + name(); }

    /** Lenient read for codecs and reflective consumers: null or unknown names read as the DEFAULT. */
    public static CorruptionStance byName(String name) {
        CorruptionStance s = parse(name);
        return s == null ? DEFAULT : s;
    }

    /** Strict parse for set surfaces: null when the name is not a stance. */
    public static CorruptionStance parse(String name) {
        if (name == null) return null;
        for (CorruptionStance s : values())
            if (s.name().equalsIgnoreCase(name.trim())) return s;
        return null;
    }

    /** The stance named by a published tenet name ("CORRUPTION_FORBID" etc.); null when the name is not a stance tenet. */
    public static CorruptionStance fromTenetName(String tenetName) {
        if (tenetName == null || !tenetName.toUpperCase().startsWith("CORRUPTION_")) return null;
        return parse(tenetName.substring("CORRUPTION_".length()));
    }
}
