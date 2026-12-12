package com.argutus.faith.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * §F20 (1.2.21) church-founded factions — pure charter law.
 *
 * Tyler 2026-12-11: "allow a church to found a faction too", of
 * church-friendly governments, theocracy first. The sovereign-founding
 * ENGINE is NPCs' (charterTownFaction, reflective); Faith owns the
 * faith-side law judged here: who may charter (the faith's recorded
 * leader), which governments a church may found, and the endowment
 * price. No Bukkit types — every verdict is unit-tested.
 */
public final class ChurchCharterMath {
    private ChurchCharterMath() {}

    /** DESIGN DEFAULT price (church-charter.cost): debited from the faith endowment, credited to the new faction's treasury — never burned. */
    public static final double DEFAULT_COST = 25000.0;

    /**
     * Church-friendly governments, theocracy first (§F20 reasoning):
     * theocracy — the faith IS the state (state-faith premium, §F9/F18);
     * monarchy — a crown anointed by the church, sacred hierarchy with a
     * single consecrated ruler; feudal — consecrated lordship, the church
     * as the realm's legitimating estate. Republics/oligarchies/etc. are
     * the company/civic road, not the church's.
     */
    public static final List<String> DEFAULT_GOVERNMENTS = List.of("theocracy", "monarchy", "feudal");

    public static String normalizeGov(String gov) {
        return gov == null ? "" : gov.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
    }

    /** Config list normalized/deduped; null/empty/all-blank config reads as the defaults (never "no government may charter" by accident). */
    public static List<String> allowedGovernments(List<String> configured) {
        List<String> out = new ArrayList<>();
        if (configured != null) for (String g : configured) {
            String n = normalizeGov(g);
            if (!n.isEmpty() && !out.contains(n)) out.add(n);
        }
        return out.isEmpty() ? DEFAULT_GOVERNMENTS : List.copyOf(out);
    }

    public static boolean govAllowed(String gov, List<String> allowed) {
        return allowedGovernments(allowed).contains(normalizeGov(gov));
    }

    public static boolean validAmount(double amount) {
        return amount > 0 && Double.isFinite(amount);
    }

    /** Endowment debit law: a real amount, covered in full — partial debits never happen. */
    public static boolean debitable(double endowment, double amount) {
        return validAmount(amount) && Double.isFinite(endowment) && endowment >= amount;
    }

    /**
     * The faith an actor leads, for the charter gate: their declared
     * faith when they lead it, else their sole led faith. "" = leads
     * none; null = leads several and has declared none of them
     * (ambiguous — the caller refuses and asks them to declare).
     */
    public static String pickLedFaith(List<String> ledFaithIds, String declaredFaithId) {
        if (ledFaithIds == null || ledFaithIds.isEmpty()) return "";
        if (declaredFaithId != null && ledFaithIds.contains(declaredFaithId)) return declaredFaithId;
        return ledFaithIds.size() == 1 ? ledFaithIds.get(0) : null;
    }

    /** Parsed /faith charter grammar: town words, then government, then optional trailing "secede". */
    public record Parsed(String town, String gov, boolean secede, String error) {}

    public static Parsed parse(String[] args) {
        // args[0] is "charter"; need at least town + gov after it.
        if (args == null || args.length < 3)
            return new Parsed("", "", false, "Usage: /faith charter <town> <government> [secede]");
        int end = args.length;
        boolean secede = false;
        if (args[end - 1].equalsIgnoreCase("secede")) { secede = true; end--; }
        if (end < 3)
            return new Parsed("", "", secede, "Usage: /faith charter <town> <government> [secede]");
        String gov = normalizeGov(args[end - 1]);
        String town = String.join(" ", java.util.Arrays.copyOfRange(args, 1, end - 1)).trim();
        if (town.isEmpty() || gov.isEmpty())
            return new Parsed("", "", secede, "Usage: /faith charter <town> <government> [secede]");
        return new Parsed(town, gov, secede, null);
    }

    /**
     * The charter verdict: null = may proceed to the NPCs engine,
     * else the refusal (FAILED:-prefixed, house style). Judged BEFORE
     * any money moves; the engine re-judges town/secession/consent.
     */
    public static String refusal(boolean enabled, boolean leader, boolean active, boolean cult,
                                 boolean alreadyChartered, String town, String gov,
                                 List<String> allowed, double endowment, double cost) {
        if (!enabled) return "FAILED: church charters are disabled (church-charter.enabled).";
        if (!leader) return "FAILED: only a faith's recorded leader (its founder) may charter a faction for the church (§F20).";
        if (cult) return "FAILED: a Cult of the State is a state's creature — it cannot found a state of its own (§F10/§F20).";
        if (!active) return "FAILED: the faith is not active — a faded church charters nothing (§F20).";
        if (alreadyChartered) return "FAILED: this faith has already chartered its faction — one sovereign founding per church (§F20).";
        if (town == null || town.isBlank()) return "FAILED: name the temple town to charter.";
        if (!govAllowed(gov, allowed))
            return "FAILED: a church may charter only a church-friendly government "
                    + allowedGovernments(allowed) + " (§F20) — not '" + normalizeGov(gov) + "'.";
        if (!debitable(endowment, cost))
            return "FAILED: the faith endowment holds " + fmt(endowment) + " — a charter endows the new faction's treasury with "
                    + fmt(cost) + " (§F20). Grow the endowment first (founding/temple/rededication money lands there).";
        return null;
    }

    /** NPCs engine result law: house OK:/FAILED: strings; anything else is NOT read as success. */
    public static boolean success(String result) {
        if (result == null) return false;
        String r = result.trim().toUpperCase(Locale.ROOT);
        return r.startsWith("OK") || r.startsWith("SUCCESS");
    }

    private static final Pattern UUID_RE =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /** First UUID named in an engine result, or null — the preferred faction-id read. */
    public static UUID extractUuid(String result) {
        if (result == null) return null;
        Matcher m = UUID_RE.matcher(result);
        if (!m.find()) return null;
        try { return UUID.fromString(m.group()); } catch (IllegalArgumentException e) { return null; }
    }

    /** A faction as the post-charter scan sees it. */
    public record Candidate(UUID id, UUID leader, String governmentId) {}

    /**
     * Resolve the chartered faction when the engine result names no id:
     * a faction that did not exist before the call, led by the actor,
     * of the chartered government. Exactly one such faction or null —
     * never a guess between two.
     */
    public static UUID pickNewFaction(Set<UUID> beforeIds, List<Candidate> after, UUID actor, String gov) {
        if (after == null || actor == null) return null;
        UUID found = null;
        for (Candidate c : after) {
            if (c == null || c.id() == null) continue;
            if (beforeIds != null && beforeIds.contains(c.id())) continue;
            if (!actor.equals(c.leader())) continue;
            if (!normalizeGov(gov).equals(normalizeGov(c.governmentId()))) continue;
            if (found != null) return null; // ambiguous
            found = c.id();
        }
        return found;
    }

    static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.2f", v);
    }
}
