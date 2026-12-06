package com.argutus.faith.logic;

/**
 * The §F9 switching gate as a pure function: authority matrix by
 * government, effective cooldown (Fascist 14d override; vote governments
 * x1.5 — the v1 simplification documented in FAITH-SPEC §F12: full vote
 * machinery belongs to Factions, so a leader-initiated switch under a
 * Republic/Collective records "vote passed" and pays for it in time),
 * wartime ban, freedom-lock, presence.
 */
public final class SwitchGate {
    private SwitchGate() {}

    public enum Authority { DECREE, DECREE_WITH_COUNCIL, MEMBER_VOTE, CONCLAVE, FIEF_ASSENT, TRIBUNAL, CHARTER_AMENDMENT, CONSENSUS, GLORY_DEED }

    public static Authority authorityFor(String governmentId) {
        if (governmentId == null) return Authority.DECREE;
        return switch (governmentId.toLowerCase()) {
            case "fascist", "monarchy" -> Authority.DECREE;
            case "junta" -> Authority.DECREE_WITH_COUNCIL; // treated as decree for v1 (task lock)
            case "republic", "collective" -> Authority.MEMBER_VOTE;
            case "theocracy" -> Authority.CONCLAVE;
            case "feudal" -> Authority.FIEF_ASSENT;
            case "technocracy" -> Authority.TRIBUNAL;
            case "oligarchy" -> Authority.CHARTER_AMENDMENT;
            case "anarchist" -> Authority.CONSENSUS;
            case "warband" -> Authority.GLORY_DEED;
            default -> Authority.DECREE;
        };
    }

    public static boolean isVoteGovernment(String governmentId) {
        return governmentId != null && (governmentId.equalsIgnoreCase("republic") || governmentId.equalsIgnoreCase("collective"));
    }

    public static boolean isTheocracy(String governmentId) {
        return governmentId != null && governmentId.equalsIgnoreCase("theocracy");
    }

    public static boolean isFascist(String governmentId) {
        return governmentId != null && governmentId.equalsIgnoreCase("fascist");
    }

    /** Effective cooldown in days: Fascist override, vote governments pay x1.5, else standard. */
    public static int effectiveCooldownDays(String governmentId, int standardDays, int fascistDays) {
        if (isFascist(governmentId)) return Math.max(0, fascistDays);
        if (isVoteGovernment(governmentId)) return (int) Math.ceil(Math.max(0, standardDays) * 1.5);
        return Math.max(0, standardDays);
    }

    public record GateInput(String governmentId, long daysSinceLastChange, int standardCooldownDays, int fascistCooldownDays,
                            boolean inWar, boolean forced, boolean foundingPrivilege,
                            long freedomLockUntil, long now,
                            double incomingSharePercent, boolean hasTempleOfFaith, boolean switchingToNone,
                            double presenceThresholdPercent) {}

    /** Returns "OK" or a refusal code: FREEDOM_LOCKED / WARTIME / COOLDOWN / NO_PRESENCE. */
    public static String evaluate(GateInput in) {
        if (in.freedomLockUntil() > in.now() && !in.foundingPrivilege()) return "FREEDOM_LOCKED";
        if (in.foundingPrivilege()) return "OK"; // privilege waives cooldown/war/presence (§F9)
        if (in.inWar() && !in.forced()) return "WARTIME";
        if (!in.forced()) {
            int cd = effectiveCooldownDays(in.governmentId(), in.standardCooldownDays(), in.fascistCooldownDays());
            if (in.daysSinceLastChange() < cd) return "COOLDOWN";
        }
        if (!in.forced() && !FaithCoreMath.presenceSatisfied(in.incomingSharePercent(), in.hasTempleOfFaith(),
                in.switchingToNone(), false, in.presenceThresholdPercent())) return "NO_PRESENCE";
        return "OK";
    }
}
