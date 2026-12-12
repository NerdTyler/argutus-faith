package com.argutus.faith.logic;

import com.argutus.faith.model.FactionSettlement;
import com.argutus.faith.model.Temple;
import com.argutus.faith.store.FaithData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Religious peace-settlement application (§F11.4) against the FaithData
 * model. Treasury movement goes through the Treasury port (FactionsHook
 * in production, a fake in tests); FORCED_CONVERSION goes through the
 * SwitchPerformer port so the FULL §F9 switching machinery runs.
 */
public final class SettlementLogic {
    private SettlementLogic() {}

    public interface Treasury {
        double balance(UUID factionId);
        boolean withdraw(UUID factionId, double amount);
        boolean deposit(UUID factionId, double amount);
    }

    public interface SwitchPerformer {
        String performSwitch(UUID factionId, String newFaithId, String authority);
    }

    public record Cfg(int forcedFreedomDays, double reparationsPercent) {}

    public static String apply(String term, UUID winner, UUID loser, String religionId,
                               FaithData data, Treasury treasury, SwitchPerformer switcher,
                               Cfg cfg, long now) {
        if (term == null) return "FAILED: no term";
        return switch (term.toUpperCase()) {
            case "TEMPLE_HANDOVER" -> templeHandover(winner, loser, religionId, data, now);
            case "HOLY_SITE_CUSTODIANSHIP" -> holySiteCustodianship(winner, loser, religionId, data, now);
            case "FORCED_FREEDOM" -> forcedFreedom(loser, data, cfg, now);
            case "FORCED_CONVERSION" -> switcher == null ? "FAILED: no switch performer"
                    : "FORCED_CONVERSION: " + switcher.performSwitch(loser, religionId, "FORCED");
            case "REPARATIONS" -> reparations(winner, loser, religionId, data, treasury, cfg, now);
            case "PRISONER_RELEASE" -> prisonerRelease(religionId, data);
            default -> "FAILED: unknown term " + term;
        };
    }

    /** Loser's temples OF the winner's faith flip administration to the winner's custodianship. */
    static String templeHandover(UUID winner, UUID loser, String religionId, FaithData data, long now) {
        int n = 0;
        for (Temple t : data.templesOfFactionAndFaith(loser, religionId)) {
            t.setCustodianFactionId(winner); t.setContested(false); n++;
        }
        data.addEvent(now + "|TEMPLE_HANDOVER " + n + " temple(s) of " + religionId + " from " + loser + " to " + winner);
        return "TEMPLE_HANDOVER: " + n + " temple(s) transferred";
    }

    static String holySiteCustodianship(UUID winner, UUID loser, String religionId, FaithData data, long now) {
        int n = 0;
        for (Temple t : data.holySitesOf(religionId)) {
            if (t.factionId().equals(loser) || t.custodianFactionId().equals(loser)) {
                t.setCustodianFactionId(winner); n++;
            }
        }
        data.addEvent(now + "|HOLY_SITE_CUSTODIANSHIP " + n + " site(s) of " + religionId + " to " + winner);
        return "HOLY_SITE_CUSTODIANSHIP: " + n + " holy site(s) transferred";
    }

    /** Loser adopts NO state faith and may not adopt/switch until the lock lapses (§F11.4). */
    static String forcedFreedom(UUID loser, FaithData data, Cfg cfg, long now) {
        FactionSettlement s = data.settlementOrCreate(loser);
        s.setPreviousFaith(s.stateFaith());
        s.setStateFaith("");
        long until = now + Math.max(1, cfg.forcedFreedomDays()) * 86_400_000L;
        s.setFreedomLockUntil(until);
        s.setLastSwitchAt(now);
        s.addHistory(now + "|FORCED_FREEDOM until " + until);
        data.addEvent(now + "|FORCED_FREEDOM imposed on " + loser + " until " + until);
        return "FORCED_FREEDOM: locked until " + until;
    }

    /** Money to the FAITH, not the winner: split across the treasuries of the faith's factions (§F11.4). */
    static String reparations(UUID winner, UUID loser, String religionId, FaithData data,
                              Treasury treasury, Cfg cfg, long now) {
        if (treasury == null) return "FAILED: no treasury port";
        double due = Math.round(treasury.balance(loser) * Math.max(0, cfg.reparationsPercent()) / 100.0 * 100.0) / 100.0;
        if (due <= 0) return "REPARATIONS: 0.00 due (loser treasury empty)";
        List<UUID> recipients = new ArrayList<>();
        for (FactionSettlement s : data.settlements.values())
            if (religionId.equals(s.stateFaith()) && !s.factionId().equals(loser)) recipients.add(s.factionId());
        if (recipients.isEmpty()) recipients.add(winner);
        if (!treasury.withdraw(loser, due)) return "FAILED: loser treasury could not pay " + due;
        List<Double> shares = FaithCoreMath.splitEvenly(due, recipients.size());
        double paid = 0, refunded = 0, queued = 0;
        for (int i = 0; i < recipients.size(); i++) {
            double share = shares.get(i);
            if (share <= 0) continue;
            if (treasury.deposit(recipients.get(i), share)) { paid += share; continue; }
            // 1.2.20 route-all-sinks: a share to a deleted/unreachable faction
            // is REFUNDED to the loser; if even the refund fails it is QUEUED
            // as a named liability and logged — never silently burned.
            if (treasury.deposit(loser, share)) { refunded += share; }
            else { data.queuePayout("FACTION", String.valueOf(loser), share,
                    "reparations share to deleted faction " + recipients.get(i) + " refund failed", now); queued += share; }
            data.addEvent(now + "|REPARATIONS_SHARE_FAILED share=" + share + " to=" + recipients.get(i)
                    + " refundedToLoser=" + (queued == 0 || refunded > 0));
        }
        data.addEvent(now + "|REPARATIONS " + due + " from " + loser + " split across " + recipients.size() + " faction(s) of " + religionId
                + " paid=" + paid + " refunded=" + refunded + " queued=" + queued);
        return "REPARATIONS: " + paid + " paid to " + recipients.size() + " faction(s) of " + religionId
                + (refunded > 0 ? "; " + refunded + " refunded to the loser (recipient unreachable)" : "")
                + (queued > 0 ? "; " + queued + " QUEUED for refund (see pending payouts)" : "");
    }

    /** Marker string NPCs consumes via pendingPrisonerReleases() (§F11.4: co-religionists freed FIRST). */
    static String prisonerRelease(String religionId, FaithData data) {
        String marker = "RELEASE_CO_RELIGIONIST:" + religionId;
        data.pendingReleases.add(marker);
        return marker;
    }
}
