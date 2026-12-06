package com.argutus.faith.logic;

import com.argutus.faith.model.PilgrimState;
import com.argutus.faith.model.Religion;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Shared READ formats (1.2.6, full-audit parity wave FA-01/FA-03):
 * the field sets of the two records both surfaces print — the
 * religion directory entry and the pilgrim record. Pre-1.2.6 each
 * leg assembled its own fields and they had drifted apart: the
 * directory's GUI lore carried stance + founder type the text leg
 * never printed, while the text leg printed a heresy's STATE the
 * GUI replaced with its parentage; the pilgrim record's text leg
 * printed the cure state for every non-NONE state, the blessing's
 * faith and the declared faith's id, while the GUI printed the
 * certainty susceptibility multiplier the text leg omitted.
 *
 * These formatters are the ONE provider: FaithManager exposes
 * them, the hub and the text command both render their lines, so
 * the field set cannot diverge again — the FAITH-SPEC interface
 * law (§F11.7 / §F13.11: full parity, no exceptions) made code.
 * Pure functions over the
 * model records (uncolored lines — each surface applies its own
 * colour conventions); pinned by RecordFormatTest.
 */
public final class RecordFormat {
    private RecordFormat() {}

    /**
     * The directory field set for one religion (FA-01): id, tenets,
     * stance + founder type, state — and, for a heresy, its
     * parentage as an ADDITIONAL line, never instead of the state.
     */
    public static List<String> directoryLines(Religion r) {
        return directoryLines(r, r.founderStamped());
    }

    /**
     * The directory field set with the caller's vampire-church
     * verdict (§F16): the manager passes its EFFECTIVE read
     * (FaithManager.vampireChurch — founder stamp for ordinary
     * faiths, the live leader derivation for a state cult), so the
     * advertised rites are the ones the gates will actually apply.
     * The one-arg form keeps the raw stamp read for pure contexts.
     */
    public static List<String> directoryLines(Religion r, boolean vampireChurch) {
        List<String> lines = new ArrayList<>();
        lines.add("id: " + r.id());
        lines.add("Tenets: " + String.join(", ", r.tenets()));
        lines.add((r.proselytizing() ? "Proselytizing" : "Insular") + " · founded by " + r.founderType());
        lines.add("Corruption stance: " + r.corruptionStance() + " (§F17)");
        lines.add("State: " + r.state());
        if (r.isHeresy()) lines.add("Heresy of " + r.parentId());
        // §F14.5 (1.2.12): the directory advertises the rites — from
        // the ONE availability family (VampireChurchMath), religion
        // level only; the per-temple leader suspension never prints
        // here, exactly as the cure's does not.
        CureMath.Posture posture = CureMath.posture(r.tenets());
        lines.add(VampireChurchMath.religionRitesLine(posture, vampireChurch));
        lines.add(VampireChurchMath.religionBlessingLine(posture, vampireChurch));
        return lines;
    }

    /**
     * The pilgrim record field set (FA-03). {@code declaredLabel}
     * is the caller's rendering of the declared faith — name AND
     * id, or "<none>" — and {@code blessingFaithName} the resolved
     * name of the blessing's faith; name resolution stays with the
     * manager, the field set lives here. The cure state prints for
     * ANY non-NONE state (CONFIRMED and VAMPIRE_AGAIN included),
     * the blessing names its faith, and the certainty line carries
     * the susceptibility multiplier — the union both legs print.
     */
    public static List<String> pilgrimRecordLines(PilgrimState st, String declaredLabel,
                                                  String blessingFaithName, long now) {
        List<String> lines = new ArrayList<>();
        lines.add("Declared faith: " + declaredLabel);
        if (st == null) {
            lines.add("No pilgrimages, no cure state, no blessing.");
            return lines;
        }
        lines.add("Completions: " + st.completions() + " (grand circuits: " + st.circuitCompletions()
                + "), sites visited: " + st.visited().size());
        if (st.active())
            lines.add("ON THE ROAD: status=" + st.status() + " faith=" + st.faith()
                    + (st.confirmation() ? " CONFIRMATION" : "")
                    + (st.currentDest() != null ? " → dest " + st.currentDest() : ""));
        if (!"NONE".equals(st.cureState()))
            lines.add("Cure state: " + st.cureState() + " (faith " + st.cureFaith()
                    + ", relapse stage " + st.relapseStage() + ")");
        if (st.blessingUntil() > now)
            lines.add("Blessed by " + blessingFaithName + " until " + new Date(st.blessingUntil()));
        // §F14.4 (1.2.12): the ward prints beside the blessing on
        // every status surface that prints the blessing — the form
        // is the granting church's, stamped on the record at grant.
        if (st.wardUntil() > now)
            lines.add("MANTLE".equals(st.wardForm())
                    ? "Under the Mantle of the Dead until " + new Date(st.wardUntil())
                    : "Warded until " + new Date(st.wardUntil()) + " — the hostile world lets you pass");
        if (st.certaintyUntil() > now)
            lines.add("Certainty until " + new Date(st.certaintyUntil())
                    + " (susceptibility ×" + st.certaintyMult() + ")");
        return lines;
    }
}
