package com.argutus.faith;

import com.argutus.faith.command.FaithCommand;
import com.argutus.faith.gui.FaithHub;
import com.argutus.faith.hook.FactionsHook;
import com.argutus.faith.hook.NpcsHook;
import com.argutus.faith.hook.VaultHook;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;

/**
 * ArgutusFaith 1.0.0 — a FOURTH stack addon (FAITH-SPEC.md): religion
 * for the Argutus world. Separate jar, softdepends on ArgutusFactions /
 * ArgutusNpcs / ArgutusCompanies / Vault and degrades gracefully:
 * no Factions -> faction systems off; no NPCs -> factions-only mode
 * (§F12), citizen-level effects no-op; no Vault -> player costs off.
 *
 * PUBLIC API (consumed reflectively by ArgutusFactions and ArgutusNpcs —
 * signatures deliberately stay String/UUID/double/List<String>):
 * stateFaithOf, majorityFaithOf, religionName, isHolySiteHeldBy,
 * religiousCBs, persecutionPoints, recordPersecution,
 * applyReligiousSettlement, pendingPrisonerReleases, faithOfNpc,
 * censurePressure, compositionBand, synergyFlags, pendingRemnants,
 * recentEvents, switchShockUntil.
 */
public final class ArgutusFaith extends JavaPlugin {
    private FaithManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        FactionsHook factions = new FactionsHook(getLogger());
        NpcsHook npcs = new NpcsHook(getLogger());
        VaultHook vault = new VaultHook(getLogger());
        boolean fOk = factions.available();
        boolean nOk = npcs.available();
        manager = new FaithManager(this, factions, npcs, vault);
        manager.enable();
        manager.startScheduler();
        FaithHub hub = new FaithHub(manager);
        getServer().getPluginManager().registerEvents(hub, this);
        FaithCommand cmd = new FaithCommand(hub, manager);
        if (getCommand("faith") != null) {
            getCommand("faith").setExecutor(cmd);
            getCommand("faith").setTabCompleter(cmd);
        }
        getLogger().info("ArgutusFaith enabled - factionsHook=" + fOk + ", npcsHook=" + nOk
                + ", religions=" + manager.religions().size()
                + (nOk ? "" : " (factions-only mode: citizen effects no-op)"));
        if (!fOk) getLogger().warning("ArgutusFaith running WITHOUT ArgutusFactions: settlement/temple/war systems disabled.");
    }

    @Override
    public void onDisable() { if (manager != null) manager.disable(); }

    /** House-pattern accessor for reflective consumers. */
    public FaithManager manager() { return manager; }

    // ---------------------------------------------------------- public API

    public String stateFaithOf(UUID factionId) { return manager.stateFaithOf(factionId); }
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
    public double censurePressure(UUID factionId) { return manager.censurePressure(factionId); }
    public String compositionBand(UUID factionId) { return manager.compositionBand(factionId); }
    public List<String> synergyFlags(UUID factionId) { return manager.synergyFlags(factionId); }
    public List<String> pendingRemnants() { return manager.pendingRemnants(); }
    public List<String> recentEvents() { return manager.recentEvents(); }
    public long switchShockUntil(UUID factionId) { return manager.switchShockUntil(factionId); }
    public boolean priestsAppointedByState(UUID factionId) { return manager.priestsAppointedByState(factionId); }
}
