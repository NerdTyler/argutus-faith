package com.argutus.faith.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure faith math for ArgutusFaith 1.0.0 — composition bands, presence,
 * drift, synergies, persecution-window sums, apostasy windows, censure
 * accrual, reparations splitting and prophet eligibility. Mirrors the
 * FaithMath / FaithHierarchyMath foundations specced in the NPCs tree
 * (FAITH-SPEC §F4/F8/F10/F11), owned here now that Faith is its own jar.
 */
public final class FaithCoreMath {
    private FaithCoreMath() {}

    public enum Band { HOLY_STATE, DOMINANT, FREE, NONE }

    /** Composition band from the top faith's citizen share (%). */
    public static Band compositionBand(double topFaithPercent) {
        if (topFaithPercent >= 90) return Band.HOLY_STATE;
        if (topFaithPercent >= 75) return Band.DOMINANT;
        if (topFaithPercent <= 40) return Band.FREE;
        return Band.NONE;
    }

    /** Majority faith id from a faith->count map ("" when empty / all zero). */
    public static String majorityFaith(Map<String, Integer> counts) {
        String best = ""; int bestN = 0;
        if (counts != null) for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (e.getValue() != null && e.getValue() > bestN) { bestN = e.getValue(); best = e.getKey(); }
        }
        return best;
    }

    public static double sharePercent(Map<String, Integer> counts, String faithId) {
        if (counts == null || counts.isEmpty()) return 0;
        int total = counts.values().stream().mapToInt(i -> i == null ? 0 : i).sum();
        if (total <= 0) return 0;
        return counts.getOrDefault(faithId, 0) * 100.0 / total;
    }

    /** Presence condition (§F9): >=threshold% adherents OR a temple of the faith; waived to-none / privilege. */
    public static boolean presenceSatisfied(double incomingSharePercent, boolean hasTempleOfFaith,
                                            boolean switchingToNone, boolean foundingPrivilege, double thresholdPercent) {
        if (switchingToNone || foundingPrivilege) return true;
        return incomingSharePercent >= thresholdPercent || hasTempleOfFaith;
    }

    /** One day of drift pressure (percentage points) toward a temple faith; priest ~doubles it. */
    public static double dailyDrift(double templeBasePerDay, boolean priestPresent, double missionaryTerm) {
        double flow = Math.max(0, templeBasePerDay) * (priestPresent ? 2.0 : 1.0) + Math.max(0, missionaryTerm);
        return Math.round(flow * 10000.0) / 10000.0;
    }

    /** Accumulate drift progress; returns true when it crosses 100 (a conversion). */
    public static boolean driftConverts(double progressAfterStep) { return progressAfterStep >= 100.0; }

    public static boolean loyalistRemnantForms(double oldFaithSharePercent) { return oldFaithSharePercent >= 50.0; }

    /** Named synergy flags (§F4/F10) exposed as data for NPCs/Core. */
    public static List<String> synergyFlags(String governmentId, Set<String> stateFaithTenets, boolean isStateFaith,
                                            String compositionStatus, String compositionRace) {
        List<String> out = new ArrayList<>();
        if (!isStateFaith || stateFaithTenets == null) return out;
        Set<String> t = new java.util.HashSet<>();
        stateFaithTenets.forEach(s -> t.add(s.toUpperCase()));
        if (governmentId != null && governmentId.equalsIgnoreCase("oligarchy") && t.contains("WEALTH")) out.add("MERCHANT_CHURCH");
        if (governmentId != null && governmentId.equalsIgnoreCase("collective") && t.contains("HARVEST")) out.add("HARVEST_COMMUNION");
        boolean undeadEthnostate = compositionStatus != null && compositionStatus.equalsIgnoreCase("ETHNOSTATE")
                && compositionRace != null && compositionRace.equalsIgnoreCase("UNDEAD");
        if (undeadEthnostate && t.contains("UNDEATH")) out.add("DEATH_SANCTIFIED");
        return out;
    }

    /** Theocracy censure pressure accrued in one day (§F10): only a Theocracy whose faith is violated accrues. */
    public static double censureAccrual(boolean theocracy, boolean atWar, Set<String> stateFaithTenets, double perDay) {
        if (!theocracy || !atWar || stateFaithTenets == null) return 0;
        boolean harvestViolated = stateFaithTenets.stream().anyMatch(s -> s.equalsIgnoreCase("HARVEST"));
        return harvestViolated ? Math.max(0, perDay) : 0;
    }

    /** Fascist tenet conflict (§F10): at war while the state faith lacks the WAR tenet = a reinterpretation strain. */
    public static boolean fascistTenetConflict(boolean fascist, boolean atWar, Set<String> stateFaithTenets) {
        if (!fascist || !atWar || stateFaithTenets == null) return false;
        return stateFaithTenets.stream().noneMatch(s -> s.equalsIgnoreCase("WAR"));
    }

    /** Persecution points inside the CB window: entries are "religion|byFaction|points|epochMillis". */
    public static double persecutionWithinWindow(List<String> ledger, String religionId, String byFactionId,
                                                 long now, long windowMillis) {
        double sum = 0;
        if (ledger == null) return 0;
        for (String e : ledger) {
            String[] p = e.split("\\|", -1);
            if (p.length != 4) continue;
            if (!p[0].equals(religionId) || !p[1].equals(byFactionId)) continue;
            try {
                long at = Long.parseLong(p[3]);
                if (now - at <= windowMillis) sum += Double.parseDouble(p[2]);
            } catch (NumberFormatException ignored) {}
        }
        return sum;
    }

    /** Apostasy CB window (§F11.1): target switched AWAY from the faith inside the window. */
    public static boolean apostasyActive(String previousFaith, String faithId, long lastSwitchAt, long now, long windowMillis) {
        return faithId != null && !faithId.isEmpty() && faithId.equals(previousFaith)
                && lastSwitchAt > 0 && now - lastSwitchAt <= windowMillis;
    }

    /** Split a reparations amount across n recipients, rounding-safe (last share takes the remainder). */
    public static List<Double> splitEvenly(double total, int recipients) {
        List<Double> out = new ArrayList<>();
        if (recipients <= 0 || total <= 0) return out;
        double each = Math.floor(total / recipients * 100.0) / 100.0;
        double assigned = 0;
        for (int i = 0; i < recipients; i++) {
            double share = (i == recipients - 1) ? Math.round((total - assigned) * 100.0) / 100.0 : each;
            out.add(share); assigned += share;
        }
        return out;
    }

    /** Prophet roll eligibility (§F1): enough citizens of a faith exist on the server. */
    public static boolean prophetEligible(int citizensOfFaith, int minCitizens) {
        return citizensOfFaith >= Math.max(1, minCitizens);
    }
}
