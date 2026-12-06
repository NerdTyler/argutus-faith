package com.argutus.faith.logic;

/**
 * §F18.2 DOCTRINAL COMPLIANCE — the faith -> churches direction as
 * a pure state machine. Every registered temple carries a standing
 * with its faith: COMPLIANT / LAX / DEFIANT. The daily beat feeds
 * it ONE verdict per day (cause present or absent, judged by the
 * manager from PUBLISHED state — Sorcery's shrine record through
 * the read-only SorceryHook, Faith's own stance record) and this
 * class owns the transitions:
 *
 *   cause present:  COMPLIANT -> LAX at once; LAX -> DEFIANT after
 *                   `defiantDays` consecutive cause days (1 when the
 *                   cause is ACUTE — corruption inside a faith whose
 *                   recorded stance is FORBID: the church is doing
 *                   the very thing its faith forbids).
 *   cause absent:   one step back toward COMPLIANT per
 *                   `recoverDays` consecutive clean days; an
 *                   ADMONISHED church recovers in half the time
 *                   (rounded up) — admonition works because the
 *                   church knows it is watched.
 *
 * Discipline marks (admonished / interdicted / compelled) live on
 * the temple record; this class also owns their verdicts: the
 * escalation order (interdict needs an admonition on record or a
 * DEFIANT standing), the interdict's auto-lift at COMPLIANT, and
 * the schism verdict (DEFIANT under interdict for `schismDays`).
 */
public final class DoctrineMath {
    private DoctrineMath() {}

    public enum Standing { COMPLIANT, LAX, DEFIANT }

    public static Standing byName(String name) {
        if (name != null) for (Standing s : Standing.values())
            if (s.name().equalsIgnoreCase(name.trim())) return s;
        return Standing.COMPLIANT;
    }

    /** One daily transition. causeDays/cleanDays are the CONSECUTIVE counters AFTER today's verdict is counted. */
    public static Standing dailyStep(Standing current, boolean causePresent, boolean acute,
                                     int causeDays, int cleanDays, boolean admonished,
                                     int defiantDays, int recoverDays) {
        if (current == null) current = Standing.COMPLIANT;
        if (causePresent) {
            return switch (current) {
                case COMPLIANT -> Standing.LAX;
                case LAX -> (acute || causeDays >= Math.max(1, defiantDays)) ? Standing.DEFIANT : Standing.LAX;
                case DEFIANT -> Standing.DEFIANT;
            };
        }
        int needed = Math.max(1, admonished ? (recoverDays + 1) / 2 : recoverDays);
        if (cleanDays < needed) return current;
        return switch (current) {
            case DEFIANT -> Standing.LAX;
            case LAX -> Standing.COMPLIANT;
            case COMPLIANT -> Standing.COMPLIANT;
        };
    }

    /** Escalation law: admonition is always available against a non-compliant church; interdict needs the admonition first (or defiance). */
    public static boolean canAdmonish(Standing standing, boolean admonished) {
        return standing != null && standing != Standing.COMPLIANT && !admonished;
    }

    public static boolean canInterdict(Standing standing, boolean admonished, boolean interdicted) {
        return !interdicted && (admonished || standing == Standing.DEFIANT);
    }

    /** The interdict lifts only when the church is COMPLIANT again — discipline resolves, then the doors reopen. */
    public static boolean interdictLifts(Standing standing) {
        return standing == Standing.COMPLIANT;
    }

    /** Schism verdict: DEFIANT, under interdict, past the window. */
    public static boolean schismDue(Standing standing, boolean interdicted, int interdictDays, int schismDays) {
        return standing == Standing.DEFIANT && interdicted && interdictDays >= Math.max(1, schismDays);
    }
}
