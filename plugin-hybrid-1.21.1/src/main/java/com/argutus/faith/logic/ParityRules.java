package com.argutus.faith.logic;

import java.util.UUID;

/**
 * INTERFACE LAW parity rules (1.2.3, audit 2026-11-29): the
 * eligibility envelopes both surfaces — the GUI hub and the text
 * command — must apply IDENTICALLY. Every rule here is a pure
 * function so the parity is pinned by unit tests; the 2026-11-29
 * audit (V-03/V-04/V-06/V-12/V-14) found gate after gate that lived
 * in only one surface, or in neither. Surfaces call these (via the
 * manager where state is needed); neither surface invents its own
 * envelope again.
 */
public final class ParityRules {
    private ParityRules() {}

    /** Recent-events window: the SAME limit in the GUI Events page and /faith events (audit V-09). */
    public static final int RECENT_EVENTS_LIMIT = 53;

    /**
     * A faith a player may CHOOSE — adopt as a state faith (§F9
     * NORMAL path) or declare as a personal faith (§F6): it must be
     * a real, ACTIVE religion and not a Cult of the State. Cults are
     * imposed by a Fascist leader (§F10), never chosen from a list;
     * inactive faiths are closed. The GUI lists have always filtered
     * this way; since 1.2.3 the manager enforces it for both legs.
     */
    public static boolean choosable(boolean isCult, boolean active) {
        return !isCult && active;
    }

    /**
     * Temple tiers the registry accepts (audit V-06). Anything else
     * is refused BEFORE any charge — the pre-1.2.3 shared path let
     * `/faith temple BOGUS nosuchfaith` charge the TEMPLE price and
     * register a temple of a nonexistent faith.
     */
    public static boolean validTempleTier(String tier) {
        if (tier == null) return false;
        return switch (tier.trim().toUpperCase()) {
            case "SHRINE", "TEMPLE", "CATHEDRAL" -> true;
            default -> false;
        };
    }

    /**
     * Cult of the State (§F10): Fascist states only, and raised by
     * the faction LEADER alone. Pre-1.2.3 the text leg skipped the
     * Fascist check and the manager path passed a null actor, which
     * skipped the §F9 leader gate entirely — any member of any
     * government could impose a cult by text (audit V-04).
     */
    public static boolean mayFoundCult(String governmentId, boolean actorIsLeader) {
        return SwitchGate.isFascist(governmentId) && actorIsLeader;
    }

    /**
     * The citizen-pilgrimage dispatch gate (§F13.10), enforced by
     * the caller surface on behalf of the manager (which refuses
     * CLOSED itself and owns the caps): the citizen's OWN faction
     * only; policy OPEN = any member may send, LEADER = the faction
     * leader only, CLOSED = nobody. Both the text branch and the
     * GUI dispatch flow call FaithManager.citizenSendGate, which is
     * this rule over live state (audit V-14).
     */
    public static boolean maySendCitizen(String policy, boolean sameFaction, boolean actorIsLeader) {
        if (!sameFaction) return false;
        String p = policy == null ? "LEADER" : policy.trim().toUpperCase();
        return switch (p) {
            case "OPEN" -> true;
            case "CLOSED" -> false;
            default -> actorIsLeader; // LEADER (and any unknown value fails closed to leader-only)
        };
    }

    /**
     * Citizen aliveness (pre-deploy audit PD-1/PD-2/PD-3): a
     * citizen is LIVING unless the NPCs census state is DEAD or
     * QUIT. This is THE definition — CitizenInfo.alive() delegates
     * here, the GUI pickers enumerate by it, and since 1.2.5 the
     * manager's citizen acts (cure, blessing, pilgrimage dispatch)
     * refuse the dead and the departed through it. Pre-1.2.5 the
     * rule lived only in the GUI enumerations, so the text legs
     * could cure, bless, or dispatch a DEAD/QUIT citizen the GUI
     * could never offer.
     */
    public static boolean citizenAlive(String state) {
        return !"DEAD".equals(state) && !"QUIT".equals(state);
    }

    /**
     * Religious-CB query target (pre-deploy audit PD-4): a faction
     * cannot be its own CB target. The GUI Wars picker has never
     * offered the viewer's own faction; since 1.2.5 the text leg
     * refuses a self-query with the reason, so both legs answer
     * the same question the same way.
     */
    public static boolean mayQueryCbs(UUID declarer, UUID target) {
        return declarer != null && target != null && !declarer.equals(target);
    }

    /**
     * The citizen-pilgrimage PICKER set (full audit FA-05): a
     * citizen a sender may be offered for dispatch — living, of
     * the SENDER's own faction, holding a faith, and not already
     * on the road. The GUI Send picker has always enumerated
     * exactly this set (FaithManager.sendableCitizens); since
     * 1.2.6 the /faith pilgrimage send tab completion offers the
     * same set instead of every citizen on the server, so
     * completion never offers a name the shared citizenSendGate
     * must refuse. (Eligibility to DISPATCH stays maySendCitizen
     * + the manager's caps — this rule scopes the offering, not
     * the act.)
     */
    public static boolean sendableCitizen(boolean alive, UUID citizenFaction, UUID senderFaction,
                                          boolean hasFaith, boolean onRoad) {
        return alive && senderFaction != null && senderFaction.equals(citizenFaction)
                && hasFaith && !onRoad;
    }

    // --------------------------------------- the rites' text-leg confirm (1.2.10, shipped-code audit NEW-2)

    /** How long a text-leg rite arming stands, in milliseconds. */
    public static final long RITE_CONFIRM_WINDOW_MILLIS = 60_000L;

    /**
     * The text leg's repeat-to-confirm for the cure and blessing
     * rites (1.2.10, shipped-code audit NEW-2) — the deliberate
     * step the GUI legs got in 1.2.7 (L1's cure confirm screen;
     * the blessing rows print their offering), in the text leg's
     * own idiom: REPEAT-TO-CONFIRM, the shape the Artifacts text
     * rite settled on. The first {@code /faith cure <name>} only
     * QUOTES the exact offering (from the manager's cureQuote /
     * cureQuoteCitizen — the same figures the GUI confirm screen
     * prints) and ARMS the rite; the rite is performed only when
     * the SAME command — the same rite on the same target —
     * repeats inside the window. A repeat that names a different
     * rite or a different target does not confirm the armed one
     * (the caller re-arms the new one instead), and an expired
     * arming confirms nothing. Rite keys are internal and exact:
     * "cure:player:<uuid>", "cure:citizen:<uuid>",
     * "bless:player:<uuid>", "bless:citizen:<uuid>".
     */
    public static boolean riteRepeatConfirms(String armedRiteKey, long armedAtMillis,
                                             String riteKey, long nowMillis) {
        if (armedRiteKey == null || riteKey == null) return false;
        long age = nowMillis - armedAtMillis;
        if (age < 0 || age > RITE_CONFIRM_WINDOW_MILLIS) return false;
        return armedRiteKey.equals(riteKey);
    }

    /**
     * Admin-only subcommands (full audit FA-06): the names tab
     * completion may offer ONLY to argutusfaith.admin holders —
     * "daily" at the root and the pilgrimage family's admin/RCON
     * trio. All four are permission-gated at execution (§F13.11);
     * since 1.2.6 completion scopes them the same way, per the
     * house standard Companies 1.3.7 NEW-4 set. Null-safe,
     * case-insensitive.
     */
    public static boolean adminSubcommand(String sub) {
        if (sub == null) return false;
        return switch (sub.trim().toLowerCase()) {
            case "daily", "status", "lapse", "relic" -> true;
            default -> false;
        };
    }
}
