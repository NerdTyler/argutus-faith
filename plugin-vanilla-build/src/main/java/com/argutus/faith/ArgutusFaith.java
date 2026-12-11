package com.argutus.faith;

import com.argutus.faith.command.FaithCommand;
import com.argutus.faith.gui.FaithHub;
import com.argutus.faith.hook.FactionsHook;
import com.argutus.faith.hook.HookRetryDriver;
import com.argutus.faith.hook.NpcsHook;
import com.argutus.faith.hook.RacesHook;
import com.argutus.faith.hook.RetryableHook;
import com.argutus.faith.hook.VaultHook;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;

/**
 * ArgutusFaith 1.2.2 — a FOURTH stack addon (FAITH-SPEC.md): religion
 * for the Argutus world. Separate jar, softdepends on ArgutusFactions /
 * ArgutusNpcs / Vault / ArgutusRaces / ArgutusArtifacts and degrades
 * gracefully: no Factions -> faction systems off; no NPCs ->
 * factions-only mode (§F12), citizen-level effects no-op; no Vault ->
 * player costs off; no Races -> cure rite off; no Artifacts -> relic
 * facts from Faith's admin registry. (LOW-4, audit 1.2.2: an earlier
 * javadoc also claimed an ArgutusCompanies softdepend/degradation that
 * never existed in code — removed from plugin.yml and here.)
 *
 * PUBLIC API (consumed reflectively by ArgutusFactions and ArgutusNpcs —
 * signatures deliberately stay String/UUID/double/List<String>):
 * stateFaithOf, majorityFaithOf, religionName, isHolySiteHeldBy,
 * religiousCBs, persecutionPoints, recordPersecution,
 * applyReligiousSettlement, pendingPrisonerReleases, faithOfNpc,
 * censurePressure, compositionBand, synergyFlags, pendingRemnants,
 * recentEvents, switchShockUntil, pendingCurePrestige,
 * consumeCurePrestige (1.1.0 cure rite — for the future Crown plugin).
 *
 * 1.2.2: audit sweep — VaultHook transient-never-cached (HIGH-2);
 * bounded HookRetryDriver re-running the §F12 migration on late
 * connect (MED-6a); ArtifactsHook dead retry branch fixed (MED-6b);
 * RacesHook isEnabled guard (MED-6c); seeded marriage doctrines
 * persisted (MED-6d); daily watermark stamped after success (MED-7);
 * faith.yml atomic save (MED-8); dead Companies softdepend removed
 * (LOW-4); hook census discipline applied to every hook (HIGH-1).
 *
 * 1.2.1: load-order hook fix (the ArgutusNpcs 1.3.3 pattern) — the
 * Factions and Npcs hooks no longer latch a not-yet-enabled peer as a
 * permanent failure; they retry until the peer's manager exists and
 * cache only genuine signature failures. A delayed post-enable
 * re-check runs the §F12 migration in the same boot once the Factions
 * hook resolves.
 *
 * 1.2.0 additions (§F13 pilgrimage + the blessing): isBlessed,
 * blessingExpiryMillis (THE Races anti-transmission seam — exact
 * signatures, Races 1.4.0 FaithHook contract), citizenBlessed,
 * cureStateOf, isActivePilgrim, protectionOf, recordPilgrimKill,
 * pendingTheater / consumeTheater (R51 bridge + Gazette),
 * pendingPilgrimageLedger / consumePilgrimageLedger (Crown seam).
 */
public final class ArgutusFaith extends JavaPlugin {
    private FaithManager manager;
    private HookRetryDriver hookRetryDriver;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        FactionsHook factions = new FactionsHook(getLogger());
        NpcsHook npcs = new NpcsHook(getLogger());
        VaultHook vault = new VaultHook(getLogger());
        RacesHook races = new RacesHook(getLogger());
        boolean fOk = factions.available();
        boolean nOk = npcs.available();
        // The Races hook resolves LAZILY on first cure use: ArgutusRaces may
        // still be enabling when Faith enables (its manager is built in its
        // own onEnable), so no availability verdict is taken here.
        String rOk = "lazy";
        manager = new FaithManager(this, factions, npcs, vault, races);
        manager.enable();
        manager.startScheduler();
        // 1.2.1: on the current load order ArgutusFactions enables AFTER
        // Faith, so the §F12 migration scan inside enable() ran while the
        // Factions hook was still pending. Re-check shortly after startup
        // (house pattern: ArgutusNpcs' deferred seed) so the migration
        // lands in the same boot once the hook resolves; per-use retry in
        // the hooks covers every other faction-dependent path, and the
        // daily cycle re-runs the migration regardless.
        getServer().getScheduler().runTaskLater(this, () -> {
            if (factions.available()) manager.runMigration();
        }, 200L);
        // MED-6a (audit 1.2.2): bounded retry driver \u2014 the 1.2.1 hooks
        // recover lazily, but the \u00a7F12 migration's enable-time consumer
        // had only the +200t re-check and the 04:00 daily. The driver
        // (~15s interval, ~40 attempts, self-cancels when settled, stops
        // on disable) guarantees the call, and its late-connect callback
        // re-runs the migration check once hooks connect.
        java.util.List<RetryableHook> retryHooks = java.util.List.of(
                factions, npcs, vault, races, manager.artifacts(), manager.sorcery());
        hookRetryDriver = new HookRetryDriver(this, retryHooks,
                getConfig().getLong("hooks.retry-interval-ticks", 300L),
                getConfig().getInt("hooks.retry-max-attempts", 40),
                hookName -> manager.runMigration());
        hookRetryDriver.start(100L);
        FaithHub hub = new FaithHub(manager);
        getServer().getPluginManager().registerEvents(hub, this);
        getServer().getPluginManager().registerEvents(
                new com.argutus.faith.gui.PilgrimageEvents(manager), this);
        getServer().getPluginManager().registerEvents(
                new com.argutus.faith.gui.WardEvents(manager), this);
        FaithCommand cmd = new FaithCommand(hub, manager);
        if (getCommand("faith") != null) {
            getCommand("faith").setExecutor(cmd);
            getCommand("faith").setTabCompleter(cmd);
        }
        getLogger().info("ArgutusFaith enabled - factionsHook=" + fOk + ", npcsHook=" + nOk + ", racesHook=" + rOk
                + ", religions=" + manager.religions().size()
                + (nOk ? "" : " (factions-only mode: citizen effects no-op)"));
        // Warn only on genuine absence: a present-but-not-yet-enabled
        // Factions is transient (the hook logs its own retry line and
        // resolves moments later), and a genuine signature failure is
        // already warned by the hook itself.
        if (!fOk && getServer().getPluginManager().getPlugin("ArgutusFactions") == null)
            getLogger().warning("ArgutusFaith running WITHOUT ArgutusFactions: settlement/temple/war systems disabled.");
    }

    @Override
    public void onDisable() {
        if (hookRetryDriver != null) hookRetryDriver.stop();
        if (manager != null) manager.disable();
    }

    /** House-pattern accessor for reflective consumers. */
    public FaithManager manager() { return manager; }

    // ---------------------------------------------------------- public API

    public String stateFaithOf(UUID factionId) { return manager.stateFaithOf(factionId); }
    /** §F15/JC-10 (ADDED 1.2.13): Justice's tenet read — registry-backed, loaded fresh. Absent in 1.2.12. */
    public List<String> tenetsOf(String religionId) { return manager.tenetsOf(religionId); }
    public boolean marriageDoctrinePlural(String religionId) { return manager.marriageDoctrinePlural(religionId); }
    public String majorityFaithOf(UUID factionId) { return manager.majorityFaithOf(factionId); }
    public String religionName(String id) { return manager.religionName(id); }
    public boolean isHolySiteHeldBy(String religionId, UUID factionId) { return manager.isHolySiteHeldBy(religionId, factionId); }
    public List<String> religiousCBs(UUID declarer, UUID target) { return manager.religiousCBs(declarer, target); }
    public double persecutionPoints(String religionId, UUID byFaction) { return manager.persecutionPoints(religionId, byFaction); }
    public void recordPersecution(String religionId, UUID byFaction, double points) { manager.recordPersecution(religionId, byFaction, points); }
    public String applyReligiousSettlement(String term, UUID winnerFaction, UUID loserFaction, String religionId) {
        return manager.applyReligiousSettlement(term, winnerFaction, loserFaction, religionId);
    }
    public List<String> pendingPrisonerReleases() { return manager.pendingPrisonerReleases(); }
    public String faithOfNpc(UUID npcId) { return manager.faithOfNpc(npcId); }
    /** §F20 (1.2.21) church charter contract for NPCs — same signatures as FaithManager's. */
    public java.util.Map<String, Object> faithFacts(String faithId) { return manager.faithFacts(faithId); }
    public boolean faithDebitEndowment(String faithId, double amount, String reason) {
        return manager.faithDebitEndowment(faithId, amount, reason);
    }
    public boolean faithCreditEndowment(String faithId, double amount, String reason) {
        return manager.faithCreditEndowment(faithId, amount, reason);
    }
    public double censurePressure(UUID factionId) { return manager.censurePressure(factionId); }
    public String compositionBand(UUID factionId) { return manager.compositionBand(factionId); }
    public List<String> synergyFlags(UUID factionId) { return manager.synergyFlags(factionId); }
    public List<String> pendingRemnants() { return manager.pendingRemnants(); }
    public List<String> recentEvents() { return manager.recentEvents(); }
    public long switchShockUntil(UUID factionId) { return manager.switchShockUntil(factionId); }
    public boolean priestsAppointedByState(UUID factionId) { return manager.priestsAppointedByState(factionId); }
    /** Cure rite (1.1.0): Theocracy prestige earned by cures, awaiting the Crown plugin. */
    public double pendingCurePrestige(UUID factionId) { return manager.pendingCurePrestige(factionId); }
    public void consumeCurePrestige(UUID factionId) { manager.consumeCurePrestige(factionId); }

    // ---------------------------------------------------------- 1.2.0: blessing + pilgrimage seams

    /**
     * THE Races anti-transmission seam (Races SPEC Door 3; Races 1.4.0
     * FaithHook contract — exact signature): true while the player's
     * blessing is live. The blessing state is Faith-owned: it lives in
     * Faith's store (faith.yml, the person's PilgrimState record:
     * blessingFaith + blessingUntil epoch millis), set ONLY by the
     * blessing rite at a temple. While true, accidental vampirism
     * cannot take root; the feeding itself still harms.
     */
    public boolean isBlessed(UUID playerId) { return manager.blessingActive(playerId); }

    /** Blessing expiry (epoch millis) for display; 0 when no blessing is recorded. */
    public long blessingExpiryMillis(UUID playerId) { return manager.blessingUntil(playerId); }

    /** Citizen variant of the transmission check (citizens are blessed at temples too). */
    public boolean citizenBlessed(UUID citizenId) { return manager.citizenBlessingActive(citizenId); }

    /**
     * §F13.7 cure state for a player: NONE | UNCONFIRMED | CONFIRMED |
     * LAPSED | VAMPIRE_AGAIN | WEREWOLF_AGAIN (1.2.18 — WEREWOLF_AGAIN
     * is the werewolf cure's full-relapse state, sibling to
     * VAMPIRE_AGAIN; Races' FaithHook reads any *_AGAIN state as the
     * full-relapse stage 4, exactly as VAMPIRE_AGAIN has always read).
     */
    public String cureStateOf(UUID playerId) { return manager.cureStateOf(playerId); }

    /** 1.2.18: which curable subrace a player's cure lifted: "" | VAMPIRE | WEREWOLF (legacy unstamped cures read VAMPIRE). */
    public String curedSubraceOf(UUID playerId) { return manager.curedSubraceOf(playerId); }

    /** §F13.8: true while the player walks an ACTIVE pilgrimage (protected non-combatant, unless voided). */
    public boolean isActivePilgrim(UUID playerId) { return manager.isActivePilgrim(playerId); }

    /** §F13.8 protection class: PROTECTED / COMBATANT / ORDINARY. */
    public String protectionOf(UUID playerId, boolean escort) { return manager.protectionOf(playerId, escort); }

    /** §F13.8 PILGRIM KILL: atrocity at 2× + persecution feed. Returns the atrocity value applied (0 = not a protected pilgrim). */
    public double recordPilgrimKill(UUID victimPlayerId, UUID killerFactionId, double civilianKillValue) {
        return manager.recordPilgrimKill(victimPlayerId, killerFactionId, civilianKillValue);
    }

    /** R51 theater: pending bridge/Gazette posts for pilgrimage (Tyler's carve-out). Non-destructive read. */
    public List<String> pendingTheater() { return manager.pendingTheater(); }
    public void consumeTheater() { manager.consumeTheater(); }

    /** §F13.6 Crown seam: pending PILGRIMAGE_COMPLETION ledger events "factionUuid|personKey|weight|epochMillis". */
    public List<String> pendingPilgrimageLedger() { return manager.pendingPilgrimageLedger(); }
    public void consumePilgrimageLedger() { manager.consumePilgrimageLedger(); }
}
