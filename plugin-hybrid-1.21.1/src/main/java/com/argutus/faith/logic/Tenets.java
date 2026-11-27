package com.argutus.faith.logic;

import java.util.List;
import java.util.Set;

/** The tenet list (FAITH-SPEC §F1). LEADER/NATION are reserved for the Cult of the State (§F10). */
public final class Tenets {
    private Tenets() {}
    public static final List<String> ALL = List.of("UNDEATH", "HARVEST", "WAR", "WEALTH", "KNOWLEDGE",
            "SEA", "SUN", "DARKNESS", "CRAFT", "DEATH");
    public static final Set<String> RESERVED = Set.of("LEADER", "NATION");
    public static final List<String> CULT_TENETS = List.of("LEADER", "NATION");
    public static final Set<String> DARK = Set.of("UNDEATH", "DARKNESS", "DEATH");

    public static boolean validPair(List<String> tenets, boolean allowReserved) {
        if (tenets == null || tenets.size() != 2) return false;
        if (tenets.get(0).equalsIgnoreCase(tenets.get(1))) return false;
        for (String t : tenets) {
            String u = t.toUpperCase();
            if (ALL.contains(u)) continue;
            if (allowReserved && RESERVED.contains(u)) continue;
            return false;
        }
        return true;
    }

    public static boolean isDark(List<String> tenets) {
        return tenets != null && tenets.stream().anyMatch(t -> DARK.contains(t.toUpperCase()));
    }
}
