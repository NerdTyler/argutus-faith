package com.argutus.faith.logic;

/**
 * Pure routing rules for the FaithHub GUI flow (1.2.7, GUI-flow fix
 * wave). The hub consults these for its three flow decisions so the
 * rules are unit-pinned (HubFlowTest) instead of living as untested
 * convention inside click handlers:
 *
 * - L2: what a Directory click MEANS (declare vs select).
 * - S4: where a screen's Back button RETURNS to (its true parent,
 *   not always the hub).
 * - S1/L1: which acts must pass a confirm screen before executing.
 */
public final class HubFlow {
    private HubFlow() {}

    /**
     * Directory click routing (GUI-flow L2): a plain click DECLARES
     * the faith as the player's own (§F6) — the gesture a new player
     * naturally makes on a faith's row. A SHIFT-click SELECTS the
     * faith for temple registration (the pre-1.2.7 behaviour, kept
     * as the registrar's door and labelled as such on the row).
     */
    public static String directoryClick(boolean shiftClick) {
        return directoryClick(shiftClick, true);
    }

    /**
     * Directory click routing for a row whose faith may not be
     * choosable (1.2.8, GUI-flow re-audit NEW-1): setPlayerFaith
     * refuses cults and inactive faiths (ParityRules.choosable),
     * so a plain click on such a row can never DECLARE — it
     * SELECTS for temple registration instead, the gesture that
     * IS valid for every row, and the row's lore says why the
     * declare is not on offer. The button's word stays the act's
     * result.
     */
    public static String directoryClick(boolean shiftClick, boolean choosable) {
        return (shiftClick || !choosable) ? "SELECT" : "DECLARE";
    }

    /**
     * Back targets (GUI-flow S4): nested flows return to their true
     * parent screen; every top-level screen returns to the hub.
     * Unknown/null views fall back to the hub.
     */
    public static String backTarget(String view) {
        if (view == null) return "HUB";
        return switch (view) {
            case "DECLARE", "SEND" -> "PILGRIMAGE";
            case "WARD" -> "BLESS"; // §F14.4 (1.2.12): the ward section lives off the Bless panel
            case "SEND_DEST" -> "SEND";
            case "SEND_CONFIRM" -> "SEND_DEST";
            case "CURE_CONFIRM" -> "CURE";
            case "SETTLEMENT_CONFIRM", "HISTORY" -> "SETTLEMENT";
            case "WAR_CBS" -> "WARS";
            default -> "HUB";
        };
    }

    /**
     * Settlement acts that must pass the confirm screen before they
     * execute (GUI-flow S1): adopting a state faith, declaring none,
     * and raising the Cult of the State are faction-defining and
     * hard to reverse, so none of them fires on the panel click.
     */
    public static boolean settlementNeedsConfirm(String kind) {
        return "ADOPT".equals(kind) || "DECLARE_NONE".equals(kind) || "CULT".equals(kind);
    }

    /**
     * A cure quote whose refusal is null describes a rite that CAN
     * be performed — and a performable cure always passes the
     * confirm screen before any offering moves (GUI-flow L1). A
     * refused quote never reaches a confirm; the panel prints the
     * refusal on the candidate row instead.
     */
    public static boolean cureMustConfirm(String quoteRefusal) {
        return quoteRefusal == null;
    }
}
