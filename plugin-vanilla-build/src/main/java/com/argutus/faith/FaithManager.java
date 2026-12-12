package com.argutus.faith;

import com.argutus.faith.hook.ArtifactsHook;
import com.argutus.faith.hook.FactionsHook;
import com.argutus.faith.hook.FaithEvents;
import com.argutus.faith.hook.NpcsHook;
import com.argutus.faith.hook.RacesHook;
import com.argutus.faith.hook.VaultHook;
import com.argutus.faith.logic.ChurchCharterMath;
import com.argutus.faith.logic.ComplianceMath;
import com.argutus.faith.logic.CorruptionStance;
import com.argutus.faith.logic.CureMath;
import com.argutus.faith.logic.DoctrineMath;
import com.argutus.faith.logic.ForcedConversionMath;
import com.argutus.faith.logic.FaithCoreMath;
import com.argutus.faith.logic.MigrationLogic;
import com.argutus.faith.logic.ParityRules;
import com.argutus.faith.logic.PilgrimageMath;
import com.argutus.faith.logic.RecordFormat;
import com.argutus.faith.logic.SettlementLogic;
import com.argutus.faith.logic.SettlementMerge;
import com.argutus.faith.store.SettlementMigration;
import com.argutus.faith.logic.SwitchGate;
import com.argutus.faith.logic.Tenets;
import com.argutus.faith.logic.VampireChurchMath;
import com.argutus.faith.model.FactionSettlement;
import com.argutus.faith.model.HolySiteRef;
import com.argutus.faith.model.PilgrimState;
import com.argutus.faith.model.PlayerRegistryRecord;
import com.argutus.faith.model.Religion;
import com.argutus.faith.model.Temple;
import com.argutus.faith.store.FaithData;
import com.argutus.faith.store.FaithStore;
import com.argutus.faith.store.RegistryStore;
import com.argutus.faith.logic.RegistryMath;
import com.argutus.faith.logic.ThreeWayMerge;
import org.bukkit.Location;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * ArgutusFaith business logic: registry, settlement, switching (§F9),
 * temples/holy sites, CB evidence (§F11.1), daily drift/prophet/schism/
 * censure processing. All public API methods on ArgutusFaith delegate
 * here; signatures stay String/UUID/double/List<String> for reflective
 * consumers (Factions, NPCs).
 */
public final class FaithManager {
    private final java.util.Map<String, Boolean> pluralDoctrines = new java.util.HashMap<>();
    private final JavaPlugin plugin;
    private final FactionsHook factions;
    private final NpcsHook npcs;
    private final VaultHook vault;
    private final RacesHook races;
    private final ArtifactsHook artifacts;
    private final com.argutus.faith.hook.SorceryHook sorcery;
    private final FaithStore store;
    private FaithData data;
    // §F15 registry state
    private RegistryStore registryStore; private boolean registryActive=false, registryDegraded=false; private String serverId="";
    // §F15 fix wave: registryExpected distinguishes a CONFIGURED registry that failed
    // (degraded — shared-state mutations REFUSE, §10) from registry.enabled=false
    // (plain local-only 1.2.12, nothing refused). Baselines are the last-synced
    // serialized shared records; save() diffs against them and writes changes through.
    private boolean registryExpected=false; private java.io.File registryRoot;
    private final Map<String, String> syncedReligions = new HashMap<>();
    private final Map<UUID, String> syncedPlayers = new HashMap<>();
    // §F15 fix wave 2 (re-audit L1c): the same baselines as CONTENT FIELD MAPS —
    // the three-way merge's baseline input, kept beside every string baseline.
    private final Map<String, Map<String, Object>> syncedReligionFields = new HashMap<>();
    private final Map<UUID, Map<String, Object>> syncedPlayerFields = new HashMap<>();
    private final Map<UUID, String> playerOwners = new HashMap<>();
    private final Map<UUID, String> syncedHolySites = new HashMap<>();
    // 1.2.16 (§F15 settlement shards): last-synced serialized settlement forms, same baseline pattern as religions/players.
    private final Map<UUID, String> syncedSettlements = new HashMap<>();
    private long lastSummaryPublishMillis = 0; private int stealLinesDrained = 0;
    public boolean registryActive(){return registryActive;} public String serverId(){return serverId;} public RegistryStore registryStore(){return registryStore;}
    public List<String> tenetsOf(String religionId){ Religion r=religion(religionId); return r==null?List.of():new ArrayList<>(r.tenets()); }
    /**
     * §F17 (1.2.15) PUBLISHED READ — the ArgutusSorcery seam
     * (Sorcery's FaithHook.tenetNamesOf consumes exactly this shape):
     * the faith's tenet names PLUS its corruption stance as the
     * synthetic tenet name "CORRUPTION_<FORBID|TOLERATE|EMBRACE>",
     * stance last. Empty for an unknown religion. A faith with no
     * recorded stance publishes CORRUPTION_TOLERATE (the default).
     */
    public List<String> tenetNamesOf(String religionId){ Religion r=religion(religionId); return r==null?List.of():r.publishedTenets(); }
    /** §F17: the faith's recorded corruption stance; the DEFAULT (TOLERATE) when the faith is unknown or has none recorded. */
    public CorruptionStance corruptionStanceOf(String religionId){ Religion r=religion(religionId); return r==null?CorruptionStance.DEFAULT:r.corruptionStance(); }

    // ------------------------------------------------------------ compliance pressure (§F18.1)

    /**
     * §F18.1 PUBLISHED STATE (the NPCs seam): one non-adherent
     * citizen's compliance standing under a held temple's parish,
     * rebuilt by every daily drift pass. debuffStrength is the
     * sim-side contentment/output fraction the citizen loses while
     * unconverted; pressureMultiplier is the §F8 step multiplier
     * actually applied. NPCs consumes this read-only; Faith never
     * writes NPCs' stores. Absent citizen = no parish pressure.
     */
    public record ComplianceState(UUID citizenId, String faithId, ComplianceMath.Tier tier,
                                  double debuffStrength, double pressureMultiplier) {}
    private final Map<UUID, ComplianceState> complianceStates = new HashMap<>();
    private final Set<UUID> complianceDebuffed = new HashSet<>();
    public ComplianceState complianceStateOf(UUID citizenId){ return citizenId==null?null:complianceStates.get(citizenId); }
    public java.util.Collection<ComplianceState> complianceStates(){ return java.util.List.copyOf(complianceStates.values()); }
    private boolean complianceEnabled(){ return cfg().getBoolean("compliance.enabled", true); }

    /** The player leg (§F18.1), run on the minute tick: a non-adherent player standing in a held temple's parish claims carries the configured debuff, refreshed while inside and REMOVED the minute they leave, convert, or the switch turns off. */
    @SuppressWarnings("deprecation")
    private void compliancePlayerTick() {
        PotionEffectType type = PotionEffectType.getByName(cfg().getString("compliance.player-debuff.effect", "MINING_FATIGUE"));
        if (type == null) type = PotionEffectType.MINING_FATIGUE;
        Set<UUID> inScope = new HashSet<>();
        if (complianceEnabled() && cfg().getBoolean("compliance.player-debuff.enabled", true) && factions.available()) {
            int ampSlight = cfg().getInt("compliance.player-debuff.amplifier", 0);
            int ampBig = cfg().getInt("compliance.player-debuff.big-amplifier", 0);
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                FactionsHook.FactionInfo owner = factions.claimOwnerAt(p.getLocation());
                if (owner == null) continue;
                Temple held = null;
                for (Temple t : data.temples.values())
                    if (t.factionId().equals(owner.id()) && !t.interdicted()) { held = t; break; }
                if (held == null) continue;
                if (held.religionId().equals(playerFaithOf(p.getUniqueId()))) continue; // adherents are exempt
                boolean big = held.religionId().equals(stateFaithOf(owner.id()))
                        && SwitchGate.isTheocracy(owner.governmentId());
                p.addPotionEffect(new PotionEffect(type, 1400, big ? ampBig : ampSlight, true, false, false));
                inScope.add(p.getUniqueId());
            }
        }
        for (UUID id : new ArrayList<>(complianceDebuffed)) {
            if (inScope.contains(id)) continue;
            Player p = plugin.getServer().getPlayer(id);
            if (p != null) p.removePotionEffect(type);
        }
        complianceDebuffed.clear(); complianceDebuffed.addAll(inScope);
    }
    private final Random random = new Random();

    private static final List<String> EPITHETS = List.of("of the Open Hand", "of the Second Dawn",
            "of the True Tithe", "of the Unveiled", "of the Ashen Path", "of the Listening");

    public FaithManager(JavaPlugin plugin, FactionsHook factions, NpcsHook npcs, VaultHook vault) {
        this(plugin, factions, npcs, vault, null);
    }

    public FaithManager(JavaPlugin plugin, FactionsHook factions, NpcsHook npcs, VaultHook vault, RacesHook races) {
        this.plugin = plugin; this.factions = factions; this.npcs = npcs; this.vault = vault;
        this.races = races != null ? races : new RacesHook(plugin.getLogger());
        this.artifacts = new ArtifactsHook(plugin.getLogger());
        this.sorcery = new com.argutus.faith.hook.SorceryHook(plugin.getLogger());
        this.store = new FaithStore(plugin.getDataFolder());
    }

    public void enable() {
        data = store.load();
        initRegistry();
        if (registryActive) {
            // 1.2.16: the ONE-TIME pre-shard settlement migration runs BEFORE the
            // overlay, while data.settlements still holds this server's LOCAL
            // records — it merges them into the shared shards (backup first,
            // every decision reported; see SettlementMigration). Idempotent:
            // the marker makes every later boot a no-op. A degraded boot never
            // reaches here, so local records survive untouched until the first
            // registry-active boot.
            SettlementMigration.Result mig = SettlementMigration.run(plugin.getDataFolder(), data, registryStore, serverId,
                    line -> plugin.getLogger().info(line), System.currentTimeMillis());
            if (mig.aborted()) plugin.getLogger().warning("SETTLEMENT_SHARD_MIGRATION aborted — local settlements kept in faith.yml; will retry next boot.");
            // §F15: shared records REPLACE the local religion/player picture; citizen adherence + temples stay local (JC-1).
            overlayRegistryPicture();
            seedReligionsLocalOnly();
        } else {
            seedReligions();
            // §F14 backfill runs ONLY in local mode; in registry mode the ladder lives in the offline merge (JC-3).
            backfillFounderStamps();
        }
        runMigration();
        save();
    }
    private void seedReligionsLocalOnly(){ /* registry mode: seeds come from the merged registry; never seed locally */ }
    private void initRegistry() {
        registryActive=false; registryDegraded=false; registryExpected=false;
        if (!cfg().getBoolean("registry.enabled", true)) { registryDegraded=true; return; }
        serverId = cfg().getString("registry.server-id", "");
        if (!"VANILLA".equals(serverId) && !"HYBRID".equals(serverId)) {
            plugin.getLogger().warning("REGISTRY DEGRADED: registry.server-id must be VANILLA or HYBRID (was '" + serverId + "') — running local-only, shared-state mutations refused.");
            registryDegraded=true; registryExpected=true; return;
        }
        registryExpected=true;
        String dir = cfg().getString("registry.shared-dir", "shared/faith-registry");
        java.io.File root = new java.io.File(dir); if (!root.isAbsolute()) root = new java.io.File(plugin.getDataFolder().getParentFile().getParentFile(), dir);
        registryRoot = root;
        registryStore = new RegistryStore(root, cfg().getLong("registry.lock-stale-seconds", 30), cfg().getLong("registry.lock-wait-millis", 250));
        boolean merged = new java.io.File(root, "merge-report.txt").exists();
        if (!merged && !data.religions.isEmpty()) {
            plugin.getLogger().warning("REGISTRY DEGRADED: shared registry at " + root + " has no merge-report.txt — the offline merge (§F15 §7) has not run; running local-only, shared-state mutations refused.");
            registryDegraded=true; return;
        }
        if (!merged) { registryDegraded=true; return; } // fresh install with no local data: local-only until merge
        registryActive=true;
        plugin.getLogger().info("REGISTRY ACTIVE: server=" + serverId + " dir=" + root);
    }

    /** §F15 fix wave: the boot/re-verify overlay — shared religion + player records
     * REPLACE the local picture and become the sync baselines, so the first save()
     * after boot never pushes a stale local copy over the merged registry. Local
     * religions with no registry record are named, never silently carried. */
    private void overlayRegistryPicture() {
        Set<String> sharedIds = new HashSet<>();
        List<Religion> shared = registryStore.loadAllReligions();
        for (Religion r : shared) {
            sharedIds.add(r.id());
            data.religions.put(r.id(), r);
            syncedReligions.put(r.id(), registryReligionForm(r));
            syncedReligionFields.put(r.id(), religionFields(r));
            if (r.founderVampire() == null) plugin.getLogger().warning("FOUNDER_STAMP_MISSING faith=" + r.id() + " — shared record carries no founder stamp; gates read it as NOT founder-stamped until the merge/admin path writes one (JC-3). NO boot derivation is performed for shared records.");
        }
        for (String id : data.religions.keySet())
            if (!sharedIds.contains(id)) plugin.getLogger().warning("REGISTRY_LOCAL_ONLY faith=" + id + " — present in the local store but NOT in the shared registry (founded during a degraded window?); it stays local-only until the merge/admin path carries it over.");
        // 1.2.16: settlement shards REPLACE the local settlement picture, same
        // as religions/players — and once the migration marker exists, faith.yml
        // never carries a settlements section again (FaithStore honours the
        // flag). No marker (migration aborted) = the local section stays as
        // the record of last resort until the migration completes.
        data.settlementsSharded = SettlementMigration.markerPresent(plugin.getDataFolder());
        Set<UUID> sharedSettlementIds = new HashSet<>();
        for (FactionSettlement s : registryStore.loadAllSettlements()) {
            sharedSettlementIds.add(s.factionId());
            data.settlements.put(s.factionId(), s);
            syncedSettlements.put(s.factionId(), settlementForm(s));
        }
        for (UUID id : data.settlements.keySet())
            if (!sharedSettlementIds.contains(id)) plugin.getLogger().warning("REGISTRY_LOCAL_ONLY settlement=" + id + " — present in the local store but NOT in the shared registry (migration aborted or record born in a degraded window?); it stays local until the next save's merge-on-write carries it into its shard.");
        for (PlayerRegistryRecord pr : registryStore.loadAllPlayers()) {
            if (pr.pilgrim() != null) data.pilgrims.put(pr.pilgrim().key(), pr.pilgrim());
            if (pr.faith() == null || pr.faith().isEmpty()) data.playerFaith.remove(pr.player());
            else data.playerFaith.put(pr.player(), pr.faith());
            playerOwners.put(pr.player(), pr.ownerServer());
            syncedPlayers.put(pr.player(), registryPlayerForm(pr.faith(), pr.pilgrim(), pr.pilgrimWorld()));
            syncedPlayerFields.put(pr.player(), playerFields(pr));
        }
        snapshotHolySiteBaseline(shared);
    }

    /** The holy-site baseline is what the REGISTRY records actually carry for THIS
     * server — never what the local temple set claims. A temple raised during a
     * degraded window is absent here, so its append lands on the next save after
     * re-verify instead of being baselined away. */
    private void snapshotHolySiteBaseline(List<Religion> shared) {
        syncedHolySites.clear();
        Map<String, Religion> byId = new HashMap<>();
        for (Religion r : shared) byId.put(r.id(), r);
        for (Temple t : data.temples.values()) {
            if (!t.holySite()) continue;
            Religion r = byId.get(t.religionId());
            if (r != null && r.holySites().stream().anyMatch(x -> x.server().equals(serverId) && x.templeId().equals(t.id().toString())))
                syncedHolySites.put(t.id(), t.religionId());
        }
    }

    /** Canonical CONTENT forms for dirty-checking (revision/writer excluded — they are
     * envelope, not content; key order is fixed by the codecs, equality only). */
    private static String registryReligionForm(Religion r) {
        return String.valueOf(r.toMap()) + "|owner=" + r.ownerServer() + "|sites=" + r.holySites() + "|templeless=" + r.templelessDays();
    }
    private static String registryPlayerForm(String faith, PilgrimState st, String world) {
        return faith + "|" + (st == null ? "" : String.valueOf(st.toMap())) + "|" + world;
    }
    /** 1.2.16: canonical CONTENT form for settlement dirty-checking (revision/writer envelope excluded). */
    private static String settlementForm(FactionSettlement s) {
        return String.valueOf(s.toMap());
    }

    /** §F15 fix wave 2 (re-audit L1c): the CONTENT field maps the three-way merge
     * diffs — the same content the serialized forms above compare, decomposed per
     * field (registry envelope revision/writer excluded: envelope, not content).
     * Values are the codecs' own snapshot objects (toMap/toRegistryMap copy), so
     * a merged map rebuilds the record through the existing codec — no new
     * persistence format. PilgrimState entries ride as "pilgrim.<key>" fields so
     * a cure-state change and a blessing change on the same record diff apart. */
    private static Map<String, Object> religionFields(Religion r) {
        Map<String, Object> m = new LinkedHashMap<>(r.toRegistryMap());
        m.remove("revision"); m.remove("writer");
        return m;
    }
    private static Map<String, Object> playerFields(UUID pid, String faith, PilgrimState st, String world) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("faith", faith == null ? "" : faith);
        m.put("pilgrim-world", world == null ? "" : world);
        // A null PilgrimState and the registry record's materialized empty state
        // are the SAME content (PlayerRegistryRecord.toMap writes an empty state
        // for a null pilgrim) — diff them as such, or every pilgrim field would
        // read as moved on both sides and phantom-conflict.
        PilgrimState eff = st != null ? st : new PilgrimState(PilgrimState.playerKey(pid));
        for (Map.Entry<String, Object> e : eff.toMap().entrySet()) m.put("pilgrim." + e.getKey(), e.getValue());
        return m;
    }
    private static Map<String, Object> playerFields(PlayerRegistryRecord pr) {
        return playerFields(pr.player(), pr.faith(), pr.pilgrim(), pr.pilgrimWorld());
    }

    public boolean registryDegraded() { return registryDegraded; }

    /** §F15 §10 (fix wave, audit L2): the availability read at WRITE time. Active mode
     * probes the mount (root + merge report still there); a mount lost mid-run degrades
     * the manager NOW, not at next boot. Degraded-with-expectation probes for the
     * mount's return and resumes only after the §7.5 verify passes. */
    private boolean registryWritable() {
        if (!registryExpected) return false;
        if (registryStore == null || registryRoot == null) return false;
        boolean up = registryRoot.isDirectory() && new java.io.File(registryRoot, "merge-report.txt").exists();
        if (registryActive) {
            if (!up) {
                registryActive = false; registryDegraded = true;
                plugin.getLogger().warning("REGISTRY DEGRADED (mount lost mid-run): shared registry at " + registryRoot + " is no longer reachable — shared-state mutations are REFUSED from this moment; local citizen/temple function continues (§F15 §10).");
                data.addEvent(System.currentTimeMillis() + "|REGISTRY_DEGRADED mount lost mid-run at " + registryRoot);
                return false;
            }
            return true;
        }
        if (registryDegraded && up) {
            registryActive = true; registryDegraded = false;
            overlayRegistryPicture();
            String v = registryVerify();
            if (v.startsWith("OK")) {
                plugin.getLogger().info("REGISTRY RE-VERIFIED: mount returned at " + registryRoot + " — registry mode resumed (§F15 §10).");
                data.addEvent(System.currentTimeMillis() + "|REGISTRY_REVERIFIED mount returned; registry mode resumed");
                return true;
            }
            registryActive = false; registryDegraded = true;
            plugin.getLogger().warning("REGISTRY STILL DEGRADED: mount returned but verify failed (" + v + ") — shared-state mutations remain refused.");
            return false;
        }
        return false;
    }

    /** The degraded refusal every shared-state mutation path consults FIRST (audit L2).
     * Null when the mutation may proceed: registry active, or plain local-only mode
     * (registry not configured — 1.2.12 behaviour, nothing is shared so nothing refuses). */
    private String sharedRefusal() {
        if (!registryExpected) return null;
        if (registryWritable()) return null;
        return "FAILED: REGISTRY UNAVAILABLE — the shared faith registry is not reachable from this server, so this shared-state change is REFUSED rather than judged on stale data (§F15 §10). Local citizen and temple facts are unaffected.";
    }
    /** §F15 §7.5 verify on demand: registry reachable + every local temple/citizen reference resolves. */
    public String registryVerify() {
        if (!registryActive) return "FAILED: registry not active (degraded/local-only)";
        int bad=0; for (Temple t : data.temples.values()) if (religion(t.religionId())==null) bad++;
        for (String f : data.citizenFaith.values()) if (!f.isEmpty() && religion(f)==null) bad++;
        return bad==0 ? "OK: registry verified — all local temple + citizen faith references resolve." : "FAILED: " + bad + " unresolved reference(s)";
    }
    public String registryStatus() {
        return "registry active=" + registryActive + " degraded=" + registryDegraded + " server=" + serverId
            + " religions=" + (registryStore==null?0:registryStore.loadAllReligions().size())
            + " settlements=" + (registryStore==null?0:registryStore.loadAllSettlements().size())
            + " ownerHeartbeatAgeMs=" + (registryStore==null?-1:registryStore.heartbeatAgeMillis("VANILLA".equals(serverId)?"HYBRID":"VANILLA", System.currentTimeMillis()))
            + " steals=" + (registryStore==null?List.of():registryStore.stealLog());
    }
    public String registrySetOwner(String religionId, String owner) {
        if (!registryActive) return "FAILED: registry not active";
        if (!"VANILLA".equals(owner) && !"HYBRID".equals(owner)) return "FAILED: owner must be VANILLA or HYBRID";
        RegistryStore.Status st = registryStore.mutateReligion(religionId, serverId, false, r -> { r.setOwnerServer(owner); return true; });
        if (st==RegistryStore.Status.OK) { data.addEvent(System.currentTimeMillis()+"|REGISTRY_SET_OWNER faith="+religionId+" owner="+owner+" by="+serverId); refreshReligion(religionId); }
        return st==RegistryStore.Status.OK ? "OK: owner of " + religionId + " is now " + owner : "FAILED: " + st;
    }
    private void refreshReligion(String id){
        if(!registryActive||id==null)return;
        RegistryStore.Loaded<Religion> l=registryStore.loadReligion(id);
        if(l.status()==RegistryStore.Status.OK){ data.religions.put(id,l.value()); syncedReligions.put(id,registryReligionForm(l.value())); syncedReligionFields.put(id,religionFields(l.value())); }
        // Fix wave (audit S1): CORRUPT reads ABSENT even against the boot cache — the
        // quarantined record must not keep being served from the local picture. MISSING
        // removes a record the baseline knew (it was quarantined/deleted upstream);
        // a never-shared local record is left alone (named at boot as REGISTRY_LOCAL_ONLY).
        else if(l.status()==RegistryStore.Status.CORRUPT){ data.religions.remove(id); syncedReligions.remove(id); syncedReligionFields.remove(id); }
        else if(l.status()==RegistryStore.Status.MISSING && syncedReligions.containsKey(id)){ data.religions.remove(id); syncedReligions.remove(id); syncedReligionFields.remove(id); }
    }
    /** 1.2.16 (§F15 settlement shards): load-fresh settlement read — the shard
     * replaces the local picture on every standing/legal-effect read (state
     * faith, §F9/§F10 gate, pending flags), exactly like refreshReligion.
     * CORRUPT reads ABSENT (fail-closed, audit S1 shape); MISSING drops a
     * baseline-known record; a never-shared local record is left alone. */
    private void refreshSettlement(UUID factionId){
        if(!registryActive||factionId==null)return;
        RegistryStore.Loaded<FactionSettlement> l=registryStore.loadSettlement(factionId);
        if(l.status()==RegistryStore.Status.OK){ data.settlements.put(factionId,l.value()); syncedSettlements.put(factionId,settlementForm(l.value())); }
        else if(l.status()==RegistryStore.Status.CORRUPT){ data.settlements.remove(factionId); syncedSettlements.remove(factionId); }
        else if(l.status()==RegistryStore.Status.MISSING && syncedSettlements.containsKey(factionId)){ data.settlements.remove(factionId); syncedSettlements.remove(factionId); }
    }
    /** The settlement as the SHARD knows it (load-fresh in registry mode). */
    public FactionSettlement settlementOf(UUID factionId) {
        refreshSettlement(factionId);
        return factionId == null ? null : data.settlement(factionId);
    }

    /** Load-fresh player read (fix wave, audit L1): the shared player record replaces
     * the local picture on every standing read. CORRUPT reads ABSENT (fail-closed).
     * JC-7: an ACTIVE pilgrimage whose record world is another server LAPSES here —
     * the first read on this server judges the hop a §F13.3 displacement. */
    private void refreshPlayer(UUID playerId){
        if(!registryActive||playerId==null)return;
        RegistryStore.Loaded<PlayerRegistryRecord> l=registryStore.loadPlayer(playerId);
        if(l.status()==RegistryStore.Status.OK){
            PlayerRegistryRecord pr=l.value();
            PilgrimState st=pr.pilgrim();
            if(st!=null&&st.active()&&RegistryMath.pilgrimageLapsesOnHop(pr.pilgrimWorld(),serverId,true)){
                st.clearJourney();
                data.addEvent(System.currentTimeMillis()+"|PILGRIMAGE_LAPSED pilgrim="+st.displayName()+" reason=server-hop (JC-7: the record crossed, the road did not)");
                plugin.getLogger().info("PILGRIMAGE_LAPSED pilgrim="+st.displayName()+" reason=server-hop from="+pr.pilgrimWorld()+" (JC-7)");
                pr.setPilgrimWorld("");
                if(pr.faith()==null||pr.faith().isEmpty())data.playerFaith.remove(playerId); else data.playerFaith.put(playerId,pr.faith());
                if(st!=null)data.pilgrims.put(st.key(),st);
                playerOwners.put(playerId,pr.ownerServer());
                save();
                return;
            }
            if(pr.faith()==null||pr.faith().isEmpty())data.playerFaith.remove(playerId); else data.playerFaith.put(playerId,pr.faith());
            if(st!=null)data.pilgrims.put(st.key(),st);
            playerOwners.put(playerId,pr.ownerServer());
            syncedPlayers.put(playerId,registryPlayerForm(pr.faith(),st,pr.pilgrimWorld()));
            syncedPlayerFields.put(playerId,playerFields(pr));
        } else if(l.status()==RegistryStore.Status.CORRUPT){
            data.playerFaith.remove(playerId); data.pilgrims.remove(PilgrimState.playerKey(playerId)); syncedPlayers.remove(playerId); syncedPlayerFields.remove(playerId);
        }
    }
    /** Publish this server's temple summary (§F15 §3.4) + heartbeat.
     * Fix wave: the summary gains this world's PRIEST count per religion (the §F6
     * fade judge needs priests from BOTH summaries, brief §6). */
    public void publishRegistrySummary() {
        if (!registryActive) return;
        Map<String,int[]> by=new LinkedHashMap<>();
        for (Temple t : data.temples.values()) { int[] a=by.computeIfAbsent(t.religionId(),k->new int[4]); a[0]++; if("CATHEDRAL".equals(t.tier()))a[1]++; if(t.holySite())a[2]=1; }
        if (npcs.available()) for (NpcsHook.CitizenInfo c : npcs.citizens()) {
            if (!c.alive() || !c.priest()) continue;
            String f = data.citizenFaith.getOrDefault(c.id(), "");
            if (!f.isEmpty()) by.computeIfAbsent(f,k->new int[4])[3]++;
        }
        registryStore.writeSummary(serverId, by); registryStore.heartbeat(serverId);
        lastSummaryPublishMillis = System.currentTimeMillis();
    }

    /** §F15 §6/§9 cadence (fix wave, audit L3): called on the minute tick — the
     * heartbeat publishes EVERY minute tick; the temple summary republishes on the
     * registry.summary-refresh-minutes cadence (and immediately on temple change,
     * via registerTemple). The config key is read fresh each tick and honoured. */
    public void registryTick() {
        if (!registryActive) return;
        registryStore.heartbeat(serverId);
        long cadenceMs = Math.max(0, cfg().getLong("registry.summary-refresh-minutes", 15)) * 60_000L;
        if (System.currentTimeMillis() - lastSummaryPublishMillis >= cadenceMs) publishRegistrySummary();
    }
    /** §F15 §6: may this server run religion-level beats for r this cycle? Owner, or failover lease after 26h stale heartbeat. */
    public boolean mayRunReligionBeat(Religion r, String cycle) {
        if (!registryActive) return true;
        String other="VANILLA".equals(serverId)?"HYBRID":"VANILLA";
        long age=registryStore.heartbeatAgeMillis(r.ownerServer(), System.currentTimeMillis());
        RegistryMath.BeatRunner b=RegistryMath.beatRunner(r.ownerServer(), serverId, age, cfg().getLong("registry.owner-failover-hours",26), registryStore.leaseHeld(r.id(), cycle));
        if (b==RegistryMath.BeatRunner.OWNER) return true;
        if (b==RegistryMath.BeatRunner.FAILOVER && registryStore.claimLease(r.id(), serverId, cycle)) {
            plugin.getLogger().info("REGISTRY_BEAT_FAILOVER faith=" + r.id() + " owner=" + r.ownerServer() + " runner=" + serverId);
            data.addEvent(System.currentTimeMillis()+"|REGISTRY_BEAT_FAILOVER faith="+r.id()+" owner="+r.ownerServer()+" runner="+serverId);
            return true; }
        return false;
    }


    public void disable() { save(); }

    public void save() {
        if (registryActive) syncSharedToRegistry();
        try { store.save(data); }
        catch (IOException e) { plugin.getLogger().warning("faith.yml save failed: " + e.getMessage()); }
    }

    /** §F15 fix wave (audit L1 — the write-coverage headline): EVERY shared-state change
     * that reached the local store lands in the registry HERE, at the same persistence
     * boundary, through revision-checked writes. Each record is compared against a
     * FRESH load (never just the boot cache): equal = no write; different = write with
     * the fresh revision, STALE retries once inside the store's mutate shape, and any
     * final failure is logged REGISTRY_SYNC_FAILED with the baseline left stale so the
     * next save retries. CORRUPT records are never overwritten. */
    private void syncSharedToRegistry() {
        if (!registryWritable()) return;
        // lock steals surface in THIS server's Faith event log too (brief §2)
        List<String> steals = registryStore.stealLog();
        while (stealLinesDrained < steals.size()) { data.addEvent(System.currentTimeMillis() + "|" + steals.get(stealLinesDrained)); stealLinesDrained++; }
        // ---- religions ----
        for (Religion local : new ArrayList<>(data.religions.values())) {
            String form = registryReligionForm(local);
            if (form.equals(syncedReligions.get(local.id()))) continue;
            RegistryStore.Loaded<Religion> cur = registryStore.loadReligion(local.id());
            if (cur.status() == RegistryStore.Status.CORRUPT) { plugin.getLogger().warning("REGISTRY_SYNC_FAILED faith=" + local.id() + " reason=CORRUPT (quarantined record is never overwritten)"); continue; }
            if (cur.status() == RegistryStore.Status.OK && form.equals(registryReligionForm(cur.value()))) { syncedReligions.put(local.id(), form); syncedReligionFields.put(local.id(), religionFields(cur.value())); local.setRegistryRevision(cur.value().registryRevision()); continue; }
            // Fix wave 2 (re-audit L1c): the registry record exists AND this server
            // holds a sync baseline for it — if the fresh form has ALSO moved since
            // that baseline, both servers dirtied the same record between syncs and
            // the whole-record write below would silently erase the other server's
            // change. The three-way conflict branch owns that case.
            if (cur.status() == RegistryStore.Status.OK && syncedReligionFields.containsKey(local.id())) { syncReligionMerged(local, cur); continue; }
            Religion copy = Religion.fromRegistryMap(local.toRegistryMap());
            if (cur.status() == RegistryStore.Status.OK) copy.setRegistryRevision(cur.value().registryRevision());
            else { copy.setRegistryRevision(0); if (copy.ownerServer() == null || copy.ownerServer().isEmpty()) copy.setOwnerServer(serverId); }
            RegistryStore.Status s = registryStore.writeReligion(copy, copy.registryRevision(), serverId, false);
            if (s == RegistryStore.Status.STALE) { // reload + retry ONCE (spine rule 3)
                RegistryStore.Loaded<Religion> re = registryStore.loadReligion(local.id());
                if (re.status() == RegistryStore.Status.OK) {
                    Religion retry = Religion.fromRegistryMap(local.toRegistryMap());
                    retry.setRegistryRevision(re.value().registryRevision());
                    s = registryStore.writeReligion(retry, re.value().registryRevision(), serverId, false);
                    if (s == RegistryStore.Status.OK) copy = retry;
                }
            }
            if (s == RegistryStore.Status.OK) { syncedReligions.put(local.id(), form); syncedReligionFields.put(local.id(), religionFields(copy)); local.setRegistryRevision(copy.registryRevision()); }
            else plugin.getLogger().warning("REGISTRY_SYNC_FAILED faith=" + local.id() + " status=" + s + " — local change kept locally; the next save retries.");
        }
        // ---- players ----
        Set<UUID> pids = new HashSet<>(data.playerFaith.keySet());
        for (PilgrimState st : data.pilgrims.values()) if (!st.citizen() && st.personId() != null) pids.add(st.personId());
        for (UUID pid : pids) {
            PilgrimState st = data.pilgrims.get(PilgrimState.playerKey(pid));
            String faith = data.playerFaith.getOrDefault(pid, "");
            // pilgrim-world: the world an ACTIVE journey was declared in rides the record (JC-7);
            // a journey first seen active in this sync was declared HERE.
            String world = "";
            RegistryStore.Loaded<PlayerRegistryRecord> cur = registryStore.loadPlayer(pid);
            if (cur.status() == RegistryStore.Status.CORRUPT) { plugin.getLogger().warning("REGISTRY_SYNC_FAILED player=" + pid + " reason=CORRUPT (quarantined record is never overwritten)"); continue; }
            if (cur.status() == RegistryStore.Status.OK) world = cur.value().pilgrimWorld();
            if (st != null && st.active() && (world == null || world.isEmpty())) world = serverId;
            if (st == null || !st.active()) world = "";
            String form = registryPlayerForm(faith, st, world);
            if (form.equals(syncedPlayers.get(pid))) continue;
            if (cur.status() == RegistryStore.Status.OK && form.equals(registryPlayerForm(cur.value().faith(), cur.value().pilgrim(), cur.value().pilgrimWorld()))) { syncedPlayers.put(pid, form); syncedPlayerFields.put(pid, playerFields(cur.value())); continue; }
            // Fix wave 2 (re-audit L1c): same three-way conflict branch as the
            // religion leg — a baselined record the registry has also moved is
            // merged field by field, never overwritten whole.
            if (cur.status() == RegistryStore.Status.OK && syncedPlayerFields.containsKey(pid)) { syncPlayerMerged(pid, faith, st, world, cur); continue; }
            PlayerRegistryRecord rec = new PlayerRegistryRecord(pid);
            rec.setFaith(faith); rec.setPilgrim(st); rec.setPilgrimWorld(world);
            rec.setRevision(cur.status() == RegistryStore.Status.OK ? cur.value().revision() : 0);
            rec.setOwnerServer(serverId); // §3.2: ownership rides the rite write that changed the record
            RegistryStore.Status s = registryStore.writePlayer(rec, serverId);
            if (s == RegistryStore.Status.STALE) {
                RegistryStore.Loaded<PlayerRegistryRecord> re = registryStore.loadPlayer(pid);
                if (re.status() == RegistryStore.Status.OK) { rec.setRevision(re.value().revision()); s = registryStore.writePlayer(rec, serverId); }
            }
            if (s == RegistryStore.Status.OK) { syncedPlayers.put(pid, form); syncedPlayerFields.put(pid, playerFields(pid, faith, st, world)); playerOwners.put(pid, serverId); }
            else plugin.getLogger().warning("REGISTRY_SYNC_FAILED player=" + pid + " status=" + s + " — local change kept locally; the next save retries.");
        }
        // ---- settlements (1.2.16: §F15 shards — merge-on-write, never a blind overwrite) ----
        for (FactionSettlement local : new ArrayList<>(data.settlements.values())) {
            UUID fid = local.factionId();
            String form = settlementForm(local);
            if (form.equals(syncedSettlements.get(fid))) continue;
            RegistryStore.Loaded<FactionSettlement> cur = registryStore.loadSettlement(fid);
            if (cur.status() == RegistryStore.Status.CORRUPT) { plugin.getLogger().warning("REGISTRY_SYNC_FAILED settlement=" + fid + " reason=CORRUPT (quarantined record is never overwritten)"); continue; }
            if (cur.status() == RegistryStore.Status.OK && form.equals(settlementForm(cur.value()))) { syncedSettlements.put(fid, form); local.setRegistryRevision(cur.value().registryRevision()); continue; }
            if (cur.status() == RegistryStore.Status.OK) {
                // The shard moved (or was never baselined): MERGE, per SettlementMerge —
                // RESOLVED beats PENDING, both-resolved conflicts arbitrate by resolution
                // timestamp with the shard standing on no evidence, histories union.
                SettlementMerge.Outcome outcome = SettlementMerge.merge(local, cur.value());
                FactionSettlement winner = outcome.winner();
                if (outcome.conflict()) {
                    String line = "REGISTRY_SYNC_CONFLICT record=settlement:" + fid
                        + " local='" + SettlementMerge.describe(local) + "' (server " + serverId + ")"
                        + " registry='" + SettlementMerge.describe(cur.value()) + "' (server " + (cur.value().registryWriter().isEmpty() ? "?" : cur.value().registryWriter()) + ")"
                        + " rule=" + outcome.rule() + " winner=" + outcome.winnerSide() + " — see SettlementMerge (§F15, 1.2.16)";
                    plugin.getLogger().warning(line);
                    data.addEvent(System.currentTimeMillis() + "|" + line);
                }
                if (settlementForm(winner).equals(settlementForm(cur.value()))) {
                    // The merge kept the shard whole (plus at most its own history): install + baseline, no write.
                    data.settlements.put(fid, cur.value()); syncedSettlements.put(fid, settlementForm(cur.value()));
                    continue;
                }
                FactionSettlement copy = FactionSettlement.fromRegistryMap(winner.toRegistryMap());
                RegistryStore.Status s = registryStore.writeSettlement(copy, cur.revision(), serverId);
                if (s == RegistryStore.Status.STALE) { // reload + re-merge + retry ONCE (spine rule 3)
                    RegistryStore.Loaded<FactionSettlement> re = registryStore.loadSettlement(fid);
                    if (re.status() == RegistryStore.Status.OK) {
                        FactionSettlement retry = FactionSettlement.fromRegistryMap(SettlementMerge.merge(local, re.value()).winner().toRegistryMap());
                        s = registryStore.writeSettlement(retry, re.revision(), serverId);
                        if (s == RegistryStore.Status.OK) copy = retry;
                    }
                }
                if (s == RegistryStore.Status.OK) { data.settlements.put(fid, copy); syncedSettlements.put(fid, settlementForm(copy)); }
                else plugin.getLogger().warning("REGISTRY_SYNC_FAILED settlement=" + fid + " status=" + s + " — local change kept locally; the next save retries.");
                continue;
            }
            // No shard yet: first write, revision 1.
            FactionSettlement copy = FactionSettlement.fromRegistryMap(local.toRegistryMap());
            RegistryStore.Status s = registryStore.writeSettlement(copy, 0, serverId);
            if (s == RegistryStore.Status.OK) { local.setRegistryRevision(copy.registryRevision()); syncedSettlements.put(fid, form); }
            else plugin.getLogger().warning("REGISTRY_SYNC_FAILED settlement=" + fid + " status=" + s + " — local change kept locally; the next save retries.");
        }
        // ---- holy sites (§3.4: the one temple act with a registry write) ----
        Map<UUID, String> nowSites = new HashMap<>();
        for (Temple t : data.temples.values()) if (t.holySite()) nowSites.put(t.id(), t.religionId());
        for (Map.Entry<UUID, String> e : nowSites.entrySet()) {
            if (e.getValue().equals(syncedHolySites.get(e.getKey()))) continue;
            Temple t = data.temples.get(e.getKey());
            String kind = t != null && "CATHEDRAL".equals(t.tier()) ? "CATHEDRAL" : "FOUNDING";
            HolySiteRef ref = new HolySiteRef(serverId, e.getKey().toString(), kind);
            RegistryStore.Status s = registryStore.mutateReligion(e.getValue(), serverId, false, r -> {
                if (r.holySites().stream().anyMatch(x -> x.templeId().equals(ref.templeId()) && x.server().equals(ref.server()))) return false;
                r.holySites().add(ref); return true; });
            if (s == RegistryStore.Status.OK) { syncedHolySites.put(e.getKey(), e.getValue()); refreshReligion(e.getValue()); }
            else plugin.getLogger().warning("REGISTRY_SYNC_FAILED holy-site temple=" + e.getKey() + " faith=" + e.getValue() + " status=" + s);
        }
        for (Map.Entry<UUID, String> e : new ArrayList<>(syncedHolySites.entrySet())) {
            if (e.getValue().equals(nowSites.get(e.getKey()))) continue;
            String templeId = e.getKey().toString(), oldFaith = e.getValue();
            RegistryStore.Status s = registryStore.mutateReligion(oldFaith, serverId, false, r -> r.holySites().removeIf(x -> x.templeId().equals(templeId) && x.server().equals(serverId)));
            if (s == RegistryStore.Status.OK) { syncedHolySites.remove(e.getKey()); refreshReligion(oldFaith); }
            else plugin.getLogger().warning("REGISTRY_SYNC_FAILED holy-site-remove temple=" + e.getKey() + " faith=" + oldFaith + " status=" + s);
        }
    }

    /** §F15 fix wave 2 (re-audit L1c): a displaced local change is NEVER silently
     * dropped. Every both-sides-changed field is named — record id, field, both
     * values, and their provenance (this server vs the fresh record's writer) —
     * in the console log AND the local Faith event log, where an operator can
     * see it and re-apply the change. The registry version stands for the field. */
    private void logSyncConflicts(String recordId, List<ThreeWayMerge.Conflict> conflicts, String freshWriter) {
        for (ThreeWayMerge.Conflict c : conflicts) {
            String line = "REGISTRY_SYNC_CONFLICT record=" + recordId + " field=" + c.field()
                + " local='" + c.localValue() + "' (server " + serverId + ")"
                + " registry='" + c.freshValue() + "' (server " + (freshWriter == null || freshWriter.isEmpty() ? "?" : freshWriter) + ")"
                + " — the registry version stands; the displaced local change was NOT applied (re-apply it if still wanted)";
            plugin.getLogger().warning(line);
            data.addEvent(System.currentTimeMillis() + "|" + line);
        }
    }

    /** §F15 fix wave 2 (re-audit L1c) — religion leg of the three-way conflict
     * branch. baseline = last-synced content, fresh = the registry's current
     * record, local = this server's dirty copy. Local-only field changes are
     * merged onto the fresh record and written revision-checked (STALE reloads
     * and re-merges ONCE, spine rule 3); registry-only changes are taken from
     * fresh; both-sides changes conflict per {@link ThreeWayMerge}. Either way
     * the record baselines to the MERGED result and the local picture is
     * replaced by it, so the next save starts from the merge — no wedge, no
     * repeat conflict. A final write failure logs REGISTRY_SYNC_FAILED and
     * leaves the baseline stale for the next save, exactly like the plain path. */
    private void syncReligionMerged(Religion local, RegistryStore.Loaded<Religion> cur) {
        Map<String, Object> baseline = syncedReligionFields.get(local.id());
        Map<String, Object> localFields = religionFields(local);
        RegistryStore.Loaded<Religion> fresh = cur;
        for (int attempt = 0; ; attempt++) {
            Religion freshRel = fresh.value();
            ThreeWayMerge.Result res = ThreeWayMerge.merge(baseline, religionFields(freshRel), localFields);
            Map<String, Object> full = new LinkedHashMap<>(res.merged());
            full.put("revision", freshRel.registryRevision());
            full.put("writer", freshRel.registryWriter());
            Religion merged = Religion.fromRegistryMap(full);
            if (!res.differsFromFresh()) {
                // local contributed nothing the registry does not already carry
                // (every local change was identical to fresh, or conflicted with it)
                logSyncConflicts(local.id(), res.conflicts(), freshRel.registryWriter());
                data.religions.put(local.id(), merged);
                syncedReligions.put(local.id(), registryReligionForm(merged));
                syncedReligionFields.put(local.id(), new LinkedHashMap<>(res.merged()));
                return;
            }
            RegistryStore.Status s = registryStore.writeReligion(merged, freshRel.registryRevision(), serverId, false);
            if (s == RegistryStore.Status.OK) {
                logSyncConflicts(local.id(), res.conflicts(), freshRel.registryWriter());
                data.religions.put(local.id(), merged);
                syncedReligions.put(local.id(), registryReligionForm(merged));
                syncedReligionFields.put(local.id(), new LinkedHashMap<>(res.merged()));
                return;
            }
            if (s == RegistryStore.Status.STALE && attempt == 0) {
                RegistryStore.Loaded<Religion> re = registryStore.loadReligion(local.id());
                if (re.status() == RegistryStore.Status.OK) { fresh = re; continue; }
            }
            plugin.getLogger().warning("REGISTRY_SYNC_FAILED faith=" + local.id() + " status=" + s + " — local change kept locally; the next save retries.");
            return;
        }
    }

    /** §F15 fix wave 2 (re-audit L1c) — player leg of the three-way conflict
     * branch: same rules as {@link #syncReligionMerged}, over the player
     * record's fields (declared faith, pilgrim-world, and each PilgrimState
     * field as "pilgrim.<key>"). Ownership rides the write as before (§3.2);
     * a no-write merge keeps the fresh record's owner. */
    private void syncPlayerMerged(UUID pid, String faith, PilgrimState st, String world, RegistryStore.Loaded<PlayerRegistryRecord> cur) {
        Map<String, Object> baseline = syncedPlayerFields.get(pid);
        Map<String, Object> localFields = playerFields(pid, faith, st, world);
        RegistryStore.Loaded<PlayerRegistryRecord> fresh = cur;
        for (int attempt = 0; ; attempt++) {
            PlayerRegistryRecord freshRec = fresh.value();
            ThreeWayMerge.Result res = ThreeWayMerge.merge(baseline, playerFields(freshRec), localFields);
            String mFaith = String.valueOf(res.merged().getOrDefault("faith", ""));
            String mWorld = String.valueOf(res.merged().getOrDefault("pilgrim-world", ""));
            Map<String, Object> pilgrimMap = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : res.merged().entrySet())
                if (e.getKey().startsWith("pilgrim.")) pilgrimMap.put(e.getKey().substring("pilgrim.".length()), e.getValue());
            PilgrimState mSt = pilgrimMap.isEmpty() ? null : PilgrimState.fromMap(pilgrimMap);
            String mForm = registryPlayerForm(mFaith, mSt, mWorld);
            if (!res.differsFromFresh()) {
                logSyncConflicts(String.valueOf(pid), res.conflicts(), freshRec.writer());
                installMergedPlayer(pid, mFaith, mSt, freshRec.ownerServer());
                syncedPlayers.put(pid, mForm);
                syncedPlayerFields.put(pid, new LinkedHashMap<>(res.merged()));
                return;
            }
            PlayerRegistryRecord rec = new PlayerRegistryRecord(pid);
            rec.setFaith(mFaith); rec.setPilgrim(mSt); rec.setPilgrimWorld(mWorld);
            rec.setRevision(freshRec.revision());
            rec.setOwnerServer(serverId); // §3.2: ownership rides the rite write that changed the record
            RegistryStore.Status s = registryStore.writePlayer(rec, serverId);
            if (s == RegistryStore.Status.OK) {
                logSyncConflicts(String.valueOf(pid), res.conflicts(), freshRec.writer());
                installMergedPlayer(pid, mFaith, mSt, serverId);
                syncedPlayers.put(pid, mForm);
                syncedPlayerFields.put(pid, new LinkedHashMap<>(res.merged()));
                return;
            }
            if (s == RegistryStore.Status.STALE && attempt == 0) {
                RegistryStore.Loaded<PlayerRegistryRecord> re = registryStore.loadPlayer(pid);
                if (re.status() == RegistryStore.Status.OK) { fresh = re; continue; }
            }
            plugin.getLogger().warning("REGISTRY_SYNC_FAILED player=" + pid + " status=" + s + " — local change kept locally; the next save retries.");
            return;
        }
    }

    /** Install a merged player result as this server's local picture (the sync
     * baselines to the merged result, so the local picture must BE the merge). */
    private void installMergedPlayer(UUID pid, String mFaith, PilgrimState mSt, String owner) {
        if (mFaith == null || mFaith.isEmpty()) data.playerFaith.remove(pid); else data.playerFaith.put(pid, mFaith);
        if (mSt != null) data.pilgrims.put(mSt.key(), mSt); else data.pilgrims.remove(PilgrimState.playerKey(pid));
        playerOwners.put(pid, owner == null ? "" : owner);
    }

    public FaithData data() { return data; }
    public JavaPlugin plugin() { return plugin; }
    public org.bukkit.configuration.file.FileConfiguration getPluginConfig() { return plugin.getConfig(); }
    public FactionsHook factions() { return factions; }
    public NpcsHook npcs() { return npcs; }
    public VaultHook vault() { return vault; }

    // ---- 1.2.20 route-all-sinks (Tyler: route all, no burned money) ----
    /** Credit a faith's endowment purse (founding/temple/rededication recipient). */
    public void creditEndowment(String religionId, double amount, String why) {
        if (amount <= 0 || religionId == null || religionId.isEmpty()) return;
        data.creditEndowment(religionId, amount);
        data.addEvent(System.currentTimeMillis() + "|ENDOWMENT_CREDIT faith=" + religionId
                + " amount=" + fmt(amount) + " balance=" + fmt(data.endowmentOf(religionId)) + " why=" + why);
        save();
    }
    public double endowmentOf(String religionId) { return data.endowmentOf(religionId); }

    // ---- §F20 (1.2.21) church-founded factions: the NPCs reflective contract ----
    // NPCs' charter engine reads/debits the faith through these three
    // methods (exact signatures, house String/double/Map shapes). The
    // endowment is the 1.2.20 route-all-sinks purse: founding, temple
    // registration and rededication money lands there; a charter debits
    // it and the CALLER (NPCs) credits the new faction's treasury —
    // debit == credit, never burned. Tithes/rite money keep landing in
    // the temple treasury / endowment exactly as before; the charter is
    // the one bridge from endowment to faction treasury.

    public double churchCharterCost() {
        double c = cfg().getDouble("church-charter.cost", ChurchCharterMath.DEFAULT_COST);
        return ChurchCharterMath.validAmount(c) ? c : ChurchCharterMath.DEFAULT_COST;
    }

    public List<String> churchCharterGovernments() {
        return ChurchCharterMath.allowedGovernments(cfg().getStringList("church-charter.governments"));
    }

    /** Principal temple of a faith: holy site first, then highest tier. Null when templeless. */
    private Temple principalTemple(String faithId) {
        Temple best = null; int bestScore = -1;
        for (Temple t : data.templesOfFaith(faithId)) {
            int score = (t.holySite() ? 10 : 0) + switch (t.tier() == null ? "" : t.tier().toUpperCase()) {
                case "CATHEDRAL" -> 3; case "TEMPLE" -> 2; default -> 1;
            };
            if (score > bestScore) { bestScore = score; best = t; }
        }
        return best;
    }

    /**
     * §F20 published facts for NPCs (reflective). Contract keys:
     * name, leaderId (founder UUID string, "" when the faith has no
     * person-leader — seeded/cult), leaderName, endowment,
     * templeTownId. Faith keeps NO town registry (towns are NPCs'), so
     * templeTownId is honestly "" — the principal temple's holding
     * faction / location / tier ride as EXTRA keys
     * (templeFactionId/templeLocRef/templeTier) for the engine to match
     * its town against, plus founderType/active/stateFaithFactionId/
     * charterCost/charterGovernments. Unknown faith = empty map.
     */
    public java.util.Map<String, Object> faithFacts(String faithId) {
        java.util.Map<String, Object> out = new LinkedHashMap<>();
        Religion r = faithId == null ? null : religion(faithId);
        if (r == null) return out;
        String leaderId = "";
        if (("PLAYER".equals(r.founderType()) || "NPC".equals(r.founderType()))
                && r.founderId() != null && !r.founderId().isBlank()) {
            try { leaderId = UUID.fromString(r.founderId().trim()).toString(); }
            catch (IllegalArgumentException ignored) { /* a non-UUID founder names no leader */ }
        }
        String leaderName = founderDisplayName(r.founderType(), r.founderId());
        Temple principal = principalTemple(r.id());
        out.put("name", r.name());
        out.put("leaderId", leaderId);
        out.put("leaderName", leaderName == null ? "" : leaderName);
        out.put("endowment", data.endowmentOf(r.id()));
        out.put("templeTownId", "");
        out.put("founderType", r.founderType());
        out.put("active", r.active());
        out.put("stateFaithFactionId", r.stateFaithFactionId());
        out.put("templeFactionId", principal == null ? "" : principal.factionId().toString());
        out.put("templeLocRef", principal == null ? "" : principal.locRef());
        out.put("templeTier", principal == null ? "" : principal.tier());
        out.put("charterCost", churchCharterCost());
        out.put("charterGovernments", churchCharterGovernments());
        return out;
    }

    /**
     * §F20 debit the faith endowment (NPCs charter engine). False —
     * with NOTHING moved — when the faith is absent, the amount is not
     * a real positive sum, or the endowment cannot cover it in full.
     * On true the caller MUST route the sum to its named recipient
     * (the chartered faction's treasury); the log names the reason so
     * the recipient is on record. Never a burn.
     */
    public boolean faithDebitEndowment(String faithId, double amount, String reason) {
        if (faithId == null || religion(faithId) == null) return false;
        if (!data.debitEndowment(faithId, amount)) return false;
        data.addEvent(System.currentTimeMillis() + "|ENDOWMENT_DEBIT faith=" + faithId
                + " amount=" + fmt(amount) + " balance=" + fmt(data.endowmentOf(faithId)) + " why=" + reason);
        plugin.getLogger().info("[Faith] endowment debit faith=" + faithId + " amount=" + fmt(amount)
                + " balance=" + fmt(data.endowmentOf(faithId)) + " recipient/reason=" + reason);
        save();
        return true;
    }

    /** §F20 refund path: credit the endowment back (e.g. a charter that failed after debit). False when the faith is absent or the amount is unreal. */
    public boolean faithCreditEndowment(String faithId, double amount, String reason) {
        if (faithId == null || religion(faithId) == null || !ChurchCharterMath.validAmount(amount)) return false;
        data.creditEndowment(faithId, amount);
        data.addEvent(System.currentTimeMillis() + "|ENDOWMENT_CREDIT faith=" + faithId
                + " amount=" + fmt(amount) + " balance=" + fmt(data.endowmentOf(faithId)) + " why=" + reason);
        plugin.getLogger().info("[Faith] endowment credit faith=" + faithId + " amount=" + fmt(amount)
                + " balance=" + fmt(data.endowmentOf(faithId)) + " reason=" + reason);
        save();
        return true;
    }

    /** Faiths whose recorded leader (PLAYER founder) is this actor. */
    private List<String> ledFaithIds(UUID actor) {
        List<String> out = new ArrayList<>();
        if (actor == null) return out;
        for (Religion r : data.religions.values())
            if ("PLAYER".equals(r.founderType()) && actor.toString().equals(r.founderId())) out.add(r.id());
        return out;
    }

    /** The actor's charter faith id, "" = leads none, null = leads several undeclared (ambiguous). */
    private String charterFaithOf(UUID actor) {
        return ChurchCharterMath.pickLedFaith(ledFaithIds(actor), playerFaithOf(actor));
    }

    /** One-line charter eligibility readout (GUI tile + quote share it). */
    public String churchCharterStatus(Player p) {
        if (p == null) return "FAILED: no player";
        String faithId = charterFaithOf(p.getUniqueId());
        if (faithId == null)
            return "You lead several faiths — declare the chartering one as your faith first (/faith join <id>), then charter.";
        if (faithId.isEmpty())
            return "Only a faith's recorded leader may charter a faction for the church (§F20) — you lead no faith.";
        Religion r = religion(faithId);
        if (r == null) return "FAILED: your faith record is unavailable.";
        if (!r.stateFaithFactionId().isEmpty())
            return r.name() + " has already chartered its faction (" + r.stateFaithFactionId() + ") — one sovereign founding per church.";
        return r.name() + ": endowment " + fmt(data.endowmentOf(faithId)) + " of " + fmt(churchCharterCost())
                + " needed; church-friendly governments " + churchCharterGovernments()
                + ". Charter with: /faith charter <town> <government> [secede] (first call quotes, repeat confirms).";
    }

    /**
     * §F20 quote (two-step confirm, first step): the refusal, or the
     * exact terms. Nothing moves on a quote.
     */
    public String churchCharterQuote(Player p, String town, String gov, boolean secede) {
        if (p == null) return "FAILED: no player";
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        String faithId = charterFaithOf(p.getUniqueId());
        if (faithId == null)
            return "FAILED: you lead several faiths — declare the chartering one as your faith first (/faith join <id>).";
        Religion r = faithId.isEmpty() ? null : religion(faithId);
        String verdict = ChurchCharterMath.refusal(
                cfg().getBoolean("church-charter.enabled", true), r != null,
                r != null && r.active(), r != null && r.isCult(),
                r != null && !r.stateFaithFactionId().isEmpty(), town, gov,
                churchCharterGovernments(), r == null ? 0 : data.endowmentOf(faithId), churchCharterCost());
        if (verdict != null) return verdict;
        return "Charter " + town + " as a " + ChurchCharterMath.normalizeGov(gov) + " faction for " + r.name()
                + (secede ? ", SECEDING from its host land" : "")
                + ": " + fmt(churchCharterCost()) + " leaves the faith endowment (balance "
                + fmt(data.endowmentOf(faithId)) + ") and endows the new faction's treasury — never burned. "
                + r.name() + " becomes its state faith. Nothing is charged yet: repeat the identical command within 60 seconds to charter.";
    }

    /**
     * §F20 perform (second step): re-judge every gate, forward to the
     * NPCs engine reflectively (dissolveCompany=false — a church is not
     * a company), and ONLY on success mark the religion
     * stateFaithFactionId + set the new faction's state faith. Faith
     * does not debit locally: the engine debits via
     * faithDebitEndowment and credits the faction treasury, refunding
     * via faithCreditEndowment if founding then fails — one debit, one
     * credit, no double charge.
     */
    public String charterChurchFaction(Player p, String town, String gov, boolean secede) {
        String quote = churchCharterQuote(p, town, gov, secede);
        if (quote.startsWith("FAILED")) return quote;
        String faithId = charterFaithOf(p.getUniqueId());
        Religion r = religion(faithId);
        Set<UUID> before = new HashSet<>();
        if (factions.available()) for (FactionsHook.FactionInfo f : factions.allFactions()) before.add(f.id());
        String result = npcs.charterTownFaction(p.getUniqueId(), town, ChurchCharterMath.normalizeGov(gov), secede, false);
        if (result == null)
            return "FAILED: the NPCs charter engine (charterTownFaction) is not present in this ArgutusNpcs build — "
                    + "no charter was attempted and no endowment moved (§F20).";
        if (!ChurchCharterMath.success(result))
            return result.startsWith("FAILED") ? result : "FAILED: " + result;
        UUID factionId = ChurchCharterMath.extractUuid(result);
        if (factionId == null && factions.available()) {
            List<ChurchCharterMath.Candidate> after = new ArrayList<>();
            for (FactionsHook.FactionInfo f : factions.allFactions())
                after.add(new ChurchCharterMath.Candidate(f.id(), f.leader(), f.governmentId()));
            factionId = ChurchCharterMath.pickNewFaction(before, after, p.getUniqueId(), gov);
        }
        if (factionId == null) {
            plugin.getLogger().warning("[Faith] church charter SUCCEEDED per NPCs but the new faction id could not be resolved"
                    + " faith=" + faithId + " town=" + town + " result=" + result
                    + " — stateFaithFactionId NOT marked; set the state faith by hand if needed.");
            data.addEvent(System.currentTimeMillis() + "|CHURCH_CHARTER faith=" + faithId + " town=" + town
                    + " gov=" + ChurchCharterMath.normalizeGov(gov) + " faction=UNRESOLVED");
            save();
            return result + " (Faith could not resolve the new faction's id, so the state-faith mark was not laid — see server log.)";
        }
        r.setStateFaithFactionId(factionId.toString());
        refreshSettlement(factionId);
        FactionSettlement s = data.settlementOrCreate(factionId);
        s.setPreviousFaith(s.stateFaith());
        s.setStateFaith(faithId);
        s.setLastSwitchAt(System.currentTimeMillis());
        MigrationLogic.resolvePending(s, "CHURCH_CHARTER", System.currentTimeMillis());
        data.addEvent(System.currentTimeMillis() + "|CHURCH_CHARTER faith=" + faithId + " town=" + town
                + " gov=" + ChurchCharterMath.normalizeGov(gov) + " faction=" + factionId
                + (secede ? " secede=true" : ""));
        save();
        return result + " " + r.name() + " is now the state faith of the chartered faction.";
    }
    /** Queue a failed credit as a named liability + loud log; retried daily. */
    public void queuePayout(String kind, String target, double amount, String reason) {
        if (amount <= 0) return;
        data.queuePayout(kind, target, amount, reason, System.currentTimeMillis());
        plugin.getLogger().warning("[Faith] PAYOUT QUEUED kind=" + kind + " target=" + target
                + " amount=" + fmt(amount) + " reason=" + reason + " — will retry daily, money is NOT burned.");
        save();
    }
    /** Daily retry of queued payouts; successes leave the queue, failures stay + log. */
    public void retryPendingPayouts() {
        if (data.pendingPayouts.isEmpty()) return;
        java.util.List<String> keep = new java.util.ArrayList<>();
        for (String line : data.pendingPayouts) {
            String[] p = line.split("\\|", -1);
            boolean done = false;
            try {
                double amt = Double.parseDouble(p[2]);
                done = switch (p[0]) {
                    case "FACTION" -> factions.available() && factions.treasuryDeposit(UUID.fromString(p[1]), amt);
                    case "PRIEST" -> npcs.available() && npcs.depositCitizenPurse(UUID.fromString(p[1]), amt);
                    case "PLAYER" -> vault.available() && vault.deposit(UUID.fromString(p[1]), amt);
                    default -> false;
                };
                if (done) plugin.getLogger().info("[Faith] queued payout settled: " + line);
            } catch (RuntimeException e) { done = false; }
            if (!done) keep.add(line);
        }
        data.pendingPayouts.clear(); data.pendingPayouts.addAll(keep);
        if (!keep.isEmpty()) plugin.getLogger().warning("[Faith] " + keep.size() + " payout(s) still queued (credit still failing).");
        save();
    }
    /** Pay the officiating priest; queue loud if the purse credit fails. */
    private void payPriest(UUID priestId, double amount, String rite) {
        if (amount <= 0) return;
        if (npcs.available() && npcs.depositCitizenPurse(priestId, amount)) return;
        queuePayout("PRIEST", String.valueOf(priestId), amount, "NPC officiation " + rite + " priest purse credit failed");
    }
    public RacesHook races() { return races; }
    public ArtifactsHook artifacts() { return artifacts; }
    public com.argutus.faith.hook.SorceryHook sorcery() { return sorcery; }
    private FileConfiguration cfg() { return plugin.getConfig(); }

    // ------------------------------------------------------------ seeds + migration

    private void seedReligions() {
        // MED-6d (audit 1.2.2): the doctrine flags must survive restarts.
        // They are now PERSISTED on the Religion record (faith.yml,
        // "marriage-plural") and re-derived from config for seeded
        // religions on EVERY load \u2014 previously pluralDoctrines was
        // filled only while seeding, which is skipped once religions
        // exist, so a seeded `marriage: plural` faith silently reverted
        // to monogamous after the first restart.
        for (Map<?, ?> raw : cfg().getMapList("seeded-religions")) {
            String id = raw.get("id") == null ? "" : String.valueOf(raw.get("id"));
            if (id.isEmpty()) continue;
            boolean plural = "plural".equalsIgnoreCase(String.valueOf(raw.get("marriage")));
            pluralDoctrines.put(id, plural);
            Religion existing = data.religions.get(id);
            if (existing != null && "SEEDED".equals(existing.founderType())) existing.setMarriagePlural(plural);
        }
        for (Religion r : data.religions.values()) pluralDoctrines.putIfAbsent(r.id(), r.marriagePlural());
        if (!data.religions.isEmpty()) return;
        for (Map<?, ?> raw : cfg().getMapList("seeded-religions")) {
            String id = raw.get("id") == null ? "" : String.valueOf(raw.get("id"));
            if (id.isEmpty()) continue;
            List<String> tenets = new ArrayList<>();
            if (raw.get("tenets") instanceof List<?> l) for (Object o : l) tenets.add(String.valueOf(o).toUpperCase());
            Religion r = new Religion(id, raw.get("name") == null ? id : String.valueOf(raw.get("name")), "SEEDED", "",
                    tenets, Boolean.TRUE.equals(raw.get("proselytizing")), System.currentTimeMillis());
            r.setMarriagePlural(pluralDoctrines.getOrDefault(id, false));
            data.religions.put(id, r);
        }
        if (!data.religions.isEmpty()) plugin.getLogger().info("Seeded " + data.religions.size() + " world religions.");
    }

    /** §F12 migration scan — runs on enable and daily; idempotent. */
    public void runMigration() {
        if (!factions.available()) return;
        int created = 0;
        for (FactionsHook.FactionInfo f : factions.allFactions()) {
            refreshSettlement(f.id()); // 1.2.16: a record the other server created is seen, never duplicated as a fresh PENDING
            if (MigrationLogic.ensureRecord(data, f.id(), f.governmentId(), System.currentTimeMillis())) created++;
        }
        if (created > 0) {
            plugin.getLogger().info("Faith settlement migration: " + created + " faction(s) flagged settlementPending (§F12).");
            save();
        }
    }

    // ------------------------------------------------------------ registry API

    public String stateFaithOf(UUID factionId) {
        if (factionId == null) return "";
        FactionSettlement s = settlementOf(factionId); // 1.2.16: load-fresh from the shard
        return s == null ? "" : s.stateFaith();
    }

    public Map<String, Integer> citizenFaithCounts(UUID factionId) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        if (!npcs.available() || factionId == null) return counts;
        for (NpcsHook.CitizenInfo c : npcs.citizens()) {
            if (!c.alive() || !factionId.equals(c.ownerFactionId())) continue;
            String f = data.citizenFaith.getOrDefault(c.id(), "");
            if (!f.isEmpty()) counts.merge(f, 1, Integer::sum);
        }
        return counts;
    }

    public String majorityFaithOf(UUID factionId) {
        return FaithCoreMath.majorityFaith(citizenFaithCounts(factionId));
    }

    public String religionName(String id) {
        Religion r = id == null ? null : data.religions.get(id);
        return r == null ? "" : r.name();
    }

    public Religion religion(String id) { if (id == null) return null; refreshReligion(id); return data.religions.get(id); }
    public List<Religion> religions() { return new ArrayList<>(data.religions.values()); }

    /**
     * The religion-directory field set (1.2.6, full audit FA-01):
     * ONE provider for the hub Directory lore and /faith list —
     * RecordFormat.directoryLines, so stance, founder type and
     * state (a heresy's state included, beside its parentage)
     * print identically on both legs.
     */
    public List<String> directoryLines(Religion r) {
        List<String> out = new ArrayList<>(RecordFormat.directoryLines(r, r != null && vampireChurch(r)));
        if (r != null) out.addAll(sharedHolySiteLines(r.id())); // JC-6: shared sites print world-marked in the directory
        return out;
    }

    public boolean isHolySiteHeldBy(String religionId, UUID factionId) {
        if (religionId == null || factionId == null) return false;
        for (Temple t : data.holySitesOf(religionId))
            if (t.factionId().equals(factionId) || t.custodianFactionId().equals(factionId)) return true;
        return false;
    }

    public String faithOfNpc(UUID npcId) {
        return npcId == null ? "" : data.citizenFaith.getOrDefault(npcId, "");
    }

    public void setFaithOfNpc(UUID npcId, String faithId) {
        if (npcId == null) return;
        if (faithId == null || faithId.isEmpty()) data.citizenFaith.remove(npcId);
        else data.citizenFaith.put(npcId, faithId);
        save();
    }

    // ------------------------------------------------------------ §F14 founder stamp + standings (1.2.12)

    /**
     * Stamp a NEW religion at its founding (§F14.2), from the
     * founder's CURRENT state: PLAYER → the Races vampire read;
     * NPC with a citizen founderId → the citizen's vampire read.
     * When the needed hook is unavailable the founding still
     * succeeds and the field stays ABSENT — derivation picks it up
     * on a later boot rather than guessing. SEEDED religions and
     * the Cult of the State are never stamped here (the cult record
     * is built directly in foundStateCult with a blank founderId,
     * and seeded records in seedReligions likewise).
     */
    private void stampAtFounding(Religion r, String founderType, String founderId) {
        if (r == null || founderId == null || founderId.isBlank()) return;
        try {
            UUID fid = UUID.fromString(founderId);
            if ("PLAYER".equals(founderType)) {
                if (races.available()) r.setFounderVampire(races.isVampire(fid));
            } else if ("NPC".equals(founderType)) {
                if (npcs.available()) {
                    NpcsHook.CitizenInfo c = npcs.citizenById(fid);
                    if (c != null) r.setFounderVampire(c.vampire());
                }
            }
        } catch (IllegalArgumentException ignored) { /* a non-UUID founderId carries no readable state */ }
    }

    /**
     * One-time backfill (§F14.2): every religion whose stored record
     * LACKS the founder-vampire key is derived once, by the ladder
     * in VampireChurchMath, and the result persisted. A record whose
     * rung needs an unavailable hook stays un-derived (DEFER) — it
     * is never guessed false out of a missing hook. The unknowable
     * land on the rung-5 fallback: stamp FALSE + list UNRESOLVED in
     * the boot log and the Faith event log, for the admin stamp
     * command to settle. No code path ever recomputes a carried
     * stamp — this loop skips any record that carries one.
     */
    private void backfillFounderStamps() {
        for (Religion r : data.religions.values()) {
            if (r.founderVampire() != null) continue;
            boolean hasPerson = r.founderId() != null && !r.founderId().isBlank()
                    && ("PLAYER".equals(r.founderType()) || "NPC".equals(r.founderType()));
            VampireChurchMath.StampResult res;
            if (!hasPerson) {
                res = VampireChurchMath.derivePlayerStamp(false, false, null, 0, r.createdAt(), null, 0);
            } else if ("NPC".equals(r.founderType())) {
                Boolean cv = null; boolean citizenGone = false;
                if (npcs.available()) {
                    try {
                        NpcsHook.CitizenInfo c = npcs.citizenById(UUID.fromString(r.founderId()));
                        if (c == null) citizenGone = true; else cv = c.vampire();
                    } catch (IllegalArgumentException ignored) { citizenGone = true; }
                }
                res = citizenGone ? VampireChurchMath.StampResult.UNRESOLVED_FALSE
                        : VampireChurchMath.deriveCitizenStamp(npcs.available(), cv);
            } else {
                UUID fid = null;
                try { fid = UUID.fromString(r.founderId()); } catch (IllegalArgumentException ignored) {}
                if (fid == null) res = VampireChurchMath.StampResult.UNRESOLVED_FALSE;
                else if (!races.available()) res = VampireChurchMath.StampResult.DEFER;
                else res = VampireChurchMath.derivePlayerStamp(true, true, races.isVampire(fid),
                        races.vampireSinceMillis(fid), r.createdAt(),
                        races.hasVampireHistory(fid), races.lineageTurningMillis(fid));
            }
            switch (res) {
                case TRUE -> {
                    r.setFounderVampire(true);
                    plugin.getLogger().info("§F14 founder stamp backfilled: " + r.id()
                            + " (" + r.name() + ") — VAMPIRE-founded, proven by the ladder.");
                }
                case FALSE -> r.setFounderVampire(false);
                case UNRESOLVED_FALSE -> {
                    r.setFounderVampire(false);
                    plugin.getLogger().warning("§F14 founder stamp UNRESOLVED for " + r.id() + " (" + r.name()
                            + "), founder " + r.founderId() + " — stamped FALSE by the rung-5 fallback (never brand on suspicion)."
                            + " Settle it with /faith founderstamp " + r.id() + " <vampire|mortal>.");
                    data.addEvent(System.currentTimeMillis() + "|FOUNDER_STAMP_UNRESOLVED faith=" + r.id()
                            + " founder=" + r.founderId());
                }
                case DEFER -> { /* the hook a rung needs is absent this boot; derivation retries on a later boot */ }
            }
        }
    }

    /** Admin surface (§F14.2): set a religion's founder stamp by ruling. Logs FOUNDER_STAMP_SET.
     * §F15 §3.1: in registry mode this is a TRANSACTIONAL any-server registry write —
     * it lands through the save() sync, so the correction can never self-revert on the
     * next refreshed read (fix wave, audit L1). */
    public String setFounderStamp(String religionId, boolean vampire) {
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        Religion r = religion(religionId);
        if (r == null) return "FAILED: unknown religion " + religionId;
        r.setFounderVampire(vampire);
        data.addEvent(System.currentTimeMillis() + "|FOUNDER_STAMP_SET faith=" + r.id() + " founder-vampire=" + vampire + " (admin ruling)");
        save();
        return "OK: founder stamp for " + r.name() + " (" + r.id() + ") is now "
                + (vampire ? "VAMPIRE — its churches bestow and never cure." : "MORTAL — its churches stand under the ordinary law.");
    }

    /**
     * §F17 (1.2.15): set a faith's corruption stance. The gate is the
     * faith's own authority — its recorded PLAYER founder, or an
     * argutusfaith.admin holder (the caller passes admin=true;
     * console/RCON therefore works, as with /faith founderstamp).
     * Faith has no general tenet-change surface (tenets are fixed at
     * founding), so this dedicated record gets its own set path in
     * the founderstamp style. A shared-state mutation: refused
     * outright while the registry is degraded (§F15 §10), and lands
     * through save()'s registry sync like every shared mutation.
     */
    public String setCorruptionStance(String religionId, String stanceName, UUID actor, boolean admin) {
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        Religion r = religion(religionId);
        if (r == null) return "FAILED: unknown religion " + religionId;
        CorruptionStance stance = CorruptionStance.parse(stanceName);
        if (stance == null) return "FAILED: stance must be FORBID, TOLERATE or EMBRACE";
        boolean founder = actor != null && "PLAYER".equals(r.founderType())
                && actor.toString().equals(r.founderId());
        if (!admin && !founder)
            return "FAILED: only the faith's founder or an admin may set its corruption stance";
        CorruptionStance before = r.corruptionStance();
        r.setCorruptionStance(stance);
        data.addEvent(System.currentTimeMillis() + "|CORRUPTION_STANCE_SET faith=" + r.id()
                + " stance=" + before + "->" + stance + (admin && !founder ? " (admin ruling)" : " (founder)"));
        save();
        return "OK: corruption stance for " + r.name() + " (" + r.id() + ") is now " + stance
                + " — its churches publish " + stance.tenetName() + " to Sorcery.";
    }

    /** The §F17/§F18.2 authority gate, shared: the faith's recorded PLAYER founder, or an admin. */
    private boolean faithAuthority(Religion r, UUID actor, boolean admin) {
        if (admin) return true;
        return actor != null && r != null && "PLAYER".equals(r.founderType())
                && actor.toString().equals(r.founderId());
    }

    // ------------------------------------------------------------ doctrinal compliance (§F18.2)

    /** A temple's doctrinal standing with its faith (§F18.2). */
    public DoctrineMath.Standing complianceStandingOf(Temple t) {
        return t == null ? DoctrineMath.Standing.COMPLIANT : DoctrineMath.byName(t.compliance());
    }

    /** PUBLISHED READ for the Sorcery wiring crew (§F18.2 step 3): true while this temple stands under a compelled-reconsecration mark from its faith. */
    public boolean reconsecrationCompelled(Temple t) { return t != null && t.compelledReconsecration(); }

    /**
     * The §F18.2 daily beat: one DoctrineMath verdict per temple.
     * Causes are judged ONLY from published state — Sorcery's shrine
     * record through the read-only SorceryHook (corruption; the
     * recorded leader's Effective Warp) and Faith's own §F17 stance
     * record (any corruption inside a FORBID faith is defiance of
     * the stance, and ACUTE). Seam dark = no cause can be seen, so
     * churches recover on schedule; Faith never writes Sorcery.
     */
    private void doctrineDaily(long now) {
        if (!cfg().getBoolean("doctrine.enabled", true)) return;
        int corruptionThreshold = cfg().getInt("doctrine.corruption-threshold", 250);
        int warpThreshold = cfg().getInt("doctrine.leader-warp-threshold", 500);
        int defiantDays = cfg().getInt("doctrine.defiant-days", 3);
        int recoverDays = cfg().getInt("doctrine.recover-days", 2);
        int schismDays = cfg().getInt("doctrine.schism-days", 14);
        boolean schismEnabled = cfg().getBoolean("doctrine.schism-enabled", true);
        for (Temple t : data.temples.values()) {
            if (t.religionId() == null || t.religionId().isEmpty()) continue;
            CorruptionStance stance = corruptionStanceOf(t.religionId());
            Integer corruption = sorcery.shrineCorruption(t.religionId(), t.locRef());
            boolean cause = false, acute = false;
            if (corruption != null && corruption > 0 && stance == CorruptionStance.FORBID) { cause = true; acute = true; }
            else if (corruption != null && corruption >= corruptionThreshold) cause = true;
            if (!cause) {
                String leader = sorcery.shrineLeaderUuid(t.religionId(), t.locRef());
                if (!leader.isEmpty()) {
                    Integer warp = null;
                    try { warp = sorcery.effectiveWarp(UUID.fromString(leader)); }
                    catch (IllegalArgumentException ignored) { /* an unreadable leader id is no cause */ }
                    if (warp != null && warp >= warpThreshold) cause = true;
                }
            }
            if (cause) { t.setComplianceCauseDays(t.complianceCauseDays() + 1); t.setComplianceCleanDays(0); }
            else { t.setComplianceCleanDays(t.complianceCleanDays() + 1); t.setComplianceCauseDays(0); }
            DoctrineMath.Standing before = complianceStandingOf(t);
            DoctrineMath.Standing after = DoctrineMath.dailyStep(before, cause, acute,
                    t.complianceCauseDays(), t.complianceCleanDays(), t.admonished(), defiantDays, recoverDays);
            if (after != before) {
                t.setCompliance(after.name());
                data.addEvent(now + "|DOCTRINE temple=" + t.id() + " faith=" + t.religionId()
                        + " standing " + before + "->" + after + (cause ? " (cause present" + (acute ? ", ACUTE — FORBID stance defied" : "") + ")" : " (cause absent)"));
            }
            if (t.interdicted()) {
                t.setInterdictDays(t.interdictDays() + 1);
                if (DoctrineMath.interdictLifts(complianceStandingOf(t))) {
                    t.setInterdicted(false); t.setAdmonished(false); t.setInterdictDays(0);
                    data.addEvent(now + "|INTERDICT_LIFTED temple=" + t.id() + " faith=" + t.religionId() + " — compliant again; its doors reopen.");
                } else if (schismEnabled && DoctrineMath.schismDue(complianceStandingOf(t), true, t.interdictDays(), schismDays)) {
                    // SCHISM on the §F-heresy rails: the church splits toward heresy and takes its roof with it.
                    String parentId = t.religionId();
                    Religion heresy = spawnHeresy(parentId, "TEMPLE_SCHISM", t.factionId().toString());
                    if (heresy != null) {
                        heresy.setCorruptionStance(corruptionStanceOf(parentId));
                        t.setReligionId(heresy.id());
                        t.setCompliance("COMPLIANT"); t.setAdmonished(false); t.setInterdicted(false);
                        t.setInterdictDays(0); t.setComplianceCauseDays(0); t.setComplianceCleanDays(0);
                        t.setCompelledReconsecration(false);
                        data.conversionPressure.remove(t.id());
                        data.addEvent(now + "|TEMPLE_SCHISM temple=" + t.id() + " split from " + parentId
                                + " to heresy " + heresy.id() + " after " + schismDays + "+ days DEFIANT under interdict (§F18.2).");
                    }
                }
            }
        }
    }

    /**
     * §F18.2 discipline, applied by the faith's authority (its
     * founder, or an admin — the §F17 gate). Actions: admonish /
     * interdict / lift / compel. Temple facts are LOCAL (§F15 JC-1),
     * so no registry refusal applies; the schism path's heresy mint
     * runs its own shared-state refusal inside spawnHeresy.
     * COMPEL marks the forced §5.4 reconsecration path Faith-side
     * (reconsecrationCompelled is the published read); Sorcery owns
     * the rite itself — see FAITH-SPEC §F18.2 for the seam.
     */
    public String disciplineTemple(String templeId, String action, UUID actor, boolean admin) {
        Temple t = null;
        try { t = data.temples.get(UUID.fromString(templeId == null ? "" : templeId)); }
        catch (IllegalArgumentException ignored) { /* falls through to unknown */ }
        if (t == null) return "FAILED: unknown temple " + templeId;
        Religion faith = religion(t.religionId());
        if (!faithAuthority(faith, actor, admin))
            return "FAILED: only the faith's founder or an admin may discipline its churches";
        DoctrineMath.Standing standing = complianceStandingOf(t);
        String act = action == null ? "" : action.toLowerCase();
        switch (act) {
            case "admonish" -> {
                if (!DoctrineMath.canAdmonish(standing, t.admonished()))
                    return "FAILED: admonition needs a non-compliant, not-yet-admonished church (standing is " + standing + ")";
                t.setAdmonished(true);
                data.addEvent(System.currentTimeMillis() + "|ADMONITION temple=" + t.id() + " faith=" + t.religionId() + " standing=" + standing);
                save();
                return "OK: " + t.tier() + " of " + religionName(t.religionId()) + " is ADMONISHED — marked, and watched; it drifts back toward compliance while its cause is absent.";
            }
            case "interdict" -> {
                if (!DoctrineMath.canInterdict(standing, t.admonished(), t.interdicted()))
                    return "FAILED: interdict is the SECOND step — admonish first (or the church must stand DEFIANT); standing is " + standing;
                t.setInterdicted(true); t.setInterdictDays(0);
                data.addEvent(System.currentTimeMillis() + "|INTERDICT temple=" + t.id() + " faith=" + t.religionId() + " standing=" + standing + " — presence, rites and services suspended.");
                save();
                return "OK: INTERDICT laid on the " + t.tier() + " of " + religionName(t.religionId()) + " — it stops spreading and stops serving until it returns to compliance.";
            }
            case "lift" -> {
                if (!t.interdicted()) return "FAILED: this church is not under interdict";
                if (!DoctrineMath.interdictLifts(standing))
                    return "FAILED: the interdict lifts when the church is COMPLIANT again (standing is " + standing + ") — discipline resolves first";
                t.setInterdicted(false); t.setAdmonished(false); t.setInterdictDays(0);
                data.addEvent(System.currentTimeMillis() + "|INTERDICT_LIFTED temple=" + t.id() + " faith=" + t.religionId() + " (authority)");
                save();
                return "OK: interdict lifted — the " + t.tier() + " of " + religionName(t.religionId()) + " serves again.";
            }
            case "compel" -> {
                Integer corruption = sorcery.shrineCorruption(t.religionId(), t.locRef());
                if (corruption == null)
                    return "FAILED: Sorcery's shrine record for this church is unreadable — corruption cannot be verified, so the reconsecration path cannot be compelled";
                if (corruption <= 0)
                    return "FAILED: this church carries no corruption — there is nothing to reconsecrate";
                t.setCompelledReconsecration(true);
                data.addEvent(System.currentTimeMillis() + "|RECONSECRATION_COMPELLED temple=" + t.id() + " faith=" + t.religionId()
                        + " corruption=" + corruption + " — the faith compels the §5.4 path; the source must still be dealt with.");
                save();
                return "OK: the " + t.tier() + " of " + religionName(t.religionId()) + " is marked COMPELLED to the reconsecration path (corruption " + corruption + "). The faith's authority offsets the source-resistance — but land, leadership and anchor must still be dealt with; the cost is not waived.";
            }
            default -> { return "FAILED: action must be admonish, interdict, lift or compel"; }
        }
    }

    // ------------------------------------------------------------ forced conversion (§F18.3)

    /** The §F18.3 ledger for one temple: challenger faith -> pressure points (the FaithData string codec). */
    private Map<String, Double> pressureOf(Temple t) {
        Map<String, Double> out = new LinkedHashMap<>();
        String enc = data.conversionPressure.get(t.id());
        if (enc == null || enc.isEmpty()) return out;
        for (String part : enc.split(",")) {
            int i = part.lastIndexOf('=');
            if (i > 0) try { out.put(part.substring(0, i), Double.parseDouble(part.substring(i + 1))); }
            catch (NumberFormatException ignored) { /* a corrupt entry is dropped, never fatal */ }
        }
        return out;
    }

    private void storePressure(Temple t, Map<String, Double> ledger) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Double> e : ledger.entrySet()) {
            if (e.getValue() <= 0) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(e.getKey()).append('=').append(String.format(java.util.Locale.ROOT, "%.2f", e.getValue()));
        }
        if (sb.length() == 0) data.conversionPressure.remove(t.id());
        else data.conversionPressure.put(t.id(), sb.toString());
    }

    /** PUBLISHED READ (§F18.3): one challenger faith's current pressure on one temple. */
    public double conversionPressureOf(UUID templeId, String challengerFaithId) {
        Temple t = templeId == null ? null : data.temples.get(templeId);
        return t == null ? 0 : pressureOf(t).getOrDefault(challengerFaithId, 0.0);
    }

    /** The §F18.3 forcing threshold for a temple, from its incumbent's live strength. */
    private double forcedThreshold(Temple t) {
        Map<String, Integer> counts = citizenFaithCounts(t.factionId());
        int residents = counts.values().stream().mapToInt(Integer::intValue).sum();
        double share = residents <= 0 ? 0 : FaithCoreMath.sharePercent(counts, t.religionId()) / 100.0;
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(t.factionId()) : null;
        boolean stateBacked = t.religionId().equals(stateFaithOf(t.factionId()));
        return ForcedConversionMath.threshold(
                cfg().getDouble("forced-conversion.base-threshold", 100),
                cfg().getDouble("forced-conversion.empty-threshold", 25),
                residents, share,
                cfg().getDouble("forced-conversion.congregation-weight", 2.0),
                t.holySite(), cfg().getDouble("forced-conversion.holy-site-multiplier", 3.0),
                stateBacked, cfg().getDouble("forced-conversion.state-multiplier", 1.5),
                stateBacked && fi != null && SwitchGate.isTheocracy(fi.governmentId()),
                cfg().getDouble("forced-conversion.theocracy-multiplier", 2.0));
    }

    private void warnForcedConversion(Temple t, String challenger, int band, double pressure, double threshold) {
        String msg = "§c[Faith] ⚠ Forced-conversion pressure on your " + t.tier() + " of " + religionName(t.religionId())
                + " has reached " + band + "% of the forcing threshold — " + religionName(challenger) + " adherents are campaigning in its parish.";
        Religion incumbent = religion(t.religionId());
        if (incumbent != null && "PLAYER".equals(incumbent.founderType())) {
            try {
                Player founder = plugin.getServer().getPlayer(UUID.fromString(incumbent.founderId()));
                if (founder != null) founder.sendMessage(msg);
            } catch (IllegalArgumentException ignored) { /* founder id is not a player uuid */ }
        }
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(t.factionId()) : null;
        if (fi != null && fi.leader() != null) {
            Player leader = plugin.getServer().getPlayer(fi.leader());
            if (leader != null) leader.sendMessage(msg);
        }
        data.addEvent(System.currentTimeMillis() + "|FORCED_CONVERSION_WARNING temple=" + t.id()
                + " incumbent=" + t.religionId() + " challenger=" + challenger + " band=" + band
                + " pressure=" + String.format(java.util.Locale.ROOT, "%.0f", pressure)
                + "/" + String.format(java.util.Locale.ROOT, "%.0f", threshold));
    }

    /**
     * The §F18.3 accrual minute: adherent PLAYERS of a challenger
     * faith present in a church's parish (standing in the holding
     * faction's claims, or within the parish radius of the seat)
     * press its ledger; everyone else's ledgers decay. Guards: an
     * INTERDICTED church cannot be pressed (its faith's discipline
     * resolves first), a church already in its forced interval is
     * frozen, and the incumbent's own adherents never press their
     * own church (they are not challengers by construction).
     * Missionary-citizen trickle: SEAM — NPCs publishes no
     * missionary-assignment read, so citizens add nothing here
     * (FAITH-SPEC §F18.3).
     */
    private void forcedConversionTick() {
        if (!cfg().getBoolean("forced-conversion.enabled", true)) return;
        double decay = cfg().getDouble("forced-conversion.decay-per-minute", 0.5);
        double perWeight = cfg().getDouble("forced-conversion.accrual-per-weight-minute", 1.0);
        double leaderW = cfg().getDouble("forced-conversion.leader-weight", 3.0);
        double adherentW = cfg().getDouble("forced-conversion.adherent-weight", 1.0);
        double prosMult = cfg().getDouble("forced-conversion.proselytizing-multiplier", 1.5);
        double radius = cfg().getDouble("forced-conversion.parish-radius", 48);
        long intervalMillis = cfg().getLong("forced-conversion.interval-days", 3) * 86_400_000L;
        boolean changed = false;
        for (Temple t : data.temples.values()) {
            if (t.religionId() == null || t.religionId().isEmpty() || t.forcedPending()) continue;
            Location seat = NpcsHook.parseLocRef(t.locRef());
            // Weighted presence per challenger faith this minute.
            Map<String, Double> weights = new HashMap<>();
            Map<String, UUID> carriers = new HashMap<>();
            if (!t.interdicted()) {
                for (Player p : plugin.getServer().getOnlinePlayers()) {
                    String faith = playerFaithOf(p.getUniqueId());
                    if (faith.isEmpty() || faith.equals(t.religionId())) continue;
                    boolean inParish = false;
                    if (factions.available()) {
                        FactionsHook.FactionInfo owner = factions.claimOwnerAt(p.getLocation());
                        inParish = owner != null && owner.id().equals(t.factionId());
                    }
                    if (!inParish && seat != null && seat.getWorld() != null
                            && seat.getWorld().equals(p.getWorld())
                            && seat.distance(p.getLocation()) <= radius) inParish = true;
                    if (!inParish) continue;
                    Religion challenger = religion(faith);
                    double w = (challenger != null && "PLAYER".equals(challenger.founderType())
                            && p.getUniqueId().toString().equals(challenger.founderId())) ? leaderW : adherentW;
                    weights.merge(faith, w, Double::sum);
                    if (w >= weights.getOrDefault(faith, 0.0) || !carriers.containsKey(faith))
                        carriers.put(faith, p.getUniqueId());
                }
            }
            Map<String, Double> ledger = pressureOf(t);
            Set<String> faiths = new HashSet<>(ledger.keySet()); faiths.addAll(weights.keySet());
            if (faiths.isEmpty()) continue;
            double threshold = forcedThreshold(t);
            for (String challenger : faiths) {
                Religion ch = religion(challenger);
                double accrued = weights.containsKey(challenger)
                        ? ForcedConversionMath.accrual(weights.get(challenger) * perWeight,
                                ch != null && ch.proselytizing(), prosMult)
                        : 0;
                double before = ledger.getOrDefault(challenger, 0.0);
                double after = ForcedConversionMath.nextPressure(before, accrued, decay);
                if (Math.abs(after - before) > 0.001) changed = true;
                String warnKey = t.id() + "|" + challenger;
                int band = ForcedConversionMath.warningBand(after, threshold);
                int warned = data.conversionWarnings.getOrDefault(warnKey, 0);
                if (band > warned && after > 0) {
                    warnForcedConversion(t, challenger, band, after, threshold);
                    data.conversionWarnings.put(warnKey, band); changed = true;
                } else if (band < warned) {
                    data.conversionWarnings.put(warnKey, band); changed = true; // decayed: re-arm the warnings
                }
                if (after <= 0) { ledger.remove(challenger); data.conversionWarnings.remove(warnKey); }
                else ledger.put(challenger, after);
                if (!t.interdicted() && ForcedConversionMath.forced(after, threshold)) {
                    // THRESHOLD: the §F9 contested state + a shock-style deadline, judged by the daily beat.
                    String from = t.religionId();
                    t.setContested(true);
                    t.setForcedFaith(challenger);
                    t.setForcedUntil(System.currentTimeMillis() + intervalMillis);
                    UUID carrier = carriers.get(challenger);
                    t.setForcedBy(carrier == null ? "" : carrier.toString());
                    ledger.remove(challenger); data.conversionWarnings.remove(warnKey);
                    data.addEvent(System.currentTimeMillis() + "|FORCED_CONVERSION_INTERVAL temple=" + t.id()
                            + " " + from + " -> " + challenger + " — threshold crossed; the church stands CONTESTED and flips at the interval's end unless the interval is broken (§F18.3).");
                    changed = true;
                    break;
                }
            }
            storePressure(t, ledger);
        }
        if (changed) save();
    }

    /**
     * The §F18.3 flip, judged by the daily beat: at the interval's
     * end the church converts to the challenger EVEN IF the
     * incumbent's congregation share is still higher — that is what
     * makes it forced (the §64 earning rule is a separate road and
     * is untouched). The congregation does NOT convert with the
     * building: no citizenFaith entry changes here. Consequences:
     * the persecution ledger takes the grievance (§F11.1), and the
     * published ForcedConversionEvent fires for Justice.
     */
    private void forcedConversionDaily(long now) {
        if (!cfg().getBoolean("forced-conversion.enabled", true)) return;
        for (Temple t : data.temples.values()) {
            if (!t.forcedPending() || now < t.forcedUntil()) continue;
            String from = t.religionId(), to = t.forcedFaith();
            UUID actor = null;
            try { if (!t.forcedBy().isEmpty()) actor = UUID.fromString(t.forcedBy()); }
            catch (IllegalArgumentException ignored) { /* carrier unknown: the event carries a null actor */ }
            t.setReligionId(to);
            t.setContested(false); t.setForcedFaith(""); t.setForcedUntil(0); t.setForcedBy("");
            // The new faith inherits a clean disciplinary slate; the old faith's marks do not follow the roof.
            t.setCompliance("COMPLIANT"); t.setAdmonished(false); t.setInterdicted(false);
            t.setInterdictDays(0); t.setComplianceCauseDays(0); t.setComplianceCleanDays(0);
            t.setCompelledReconsecration(false);
            data.conversionPressure.remove(t.id());
            UUID byFaction = null;
            if (actor != null && factions.available()) {
                FactionsHook.FactionInfo af = factions.factionOf(actor);
                if (af != null) byFaction = af.id();
            }
            if (byFaction != null)
                recordPersecution(from, byFaction, cfg().getDouble("forced-conversion.persecution-points", 50));
            Location seat = NpcsHook.parseLocRef(t.locRef());
            plugin.getServer().getPluginManager().callEvent(new com.argutus.faith.event.ForcedConversionEvent(
                    actor, t.id(), from, to, seat, t.factionId(),
                    "Church of " + from + " at " + t.locRef() + " force-converted to " + to
                            + " after a sustained parish campaign crossed the scaled threshold (§F18.3)."));
            data.addEvent(now + "|FORCED_CONVERSION temple=" + t.id() + " " + from + " -> " + to
                    + " — the building converts; the congregation keeps its faiths (§F18.3).");
            save();
        }
    }

    /** The faction that HOLDS a temple for the §F14 gates: the custodian, falling back to the registering faction. */
    private UUID templeHolder(Temple t) {
        return t.custodianFactionId() != null ? t.custodianFactionId() : t.factionId();
    }

    /** Gate (b)'s live read: is the temple's HOLDER currently led by a vampire? Factions unavailable or leaderless = gate open. */
    private boolean holderLeaderIsVampire(Temple t) {
        if (t == null || !factions.available() || !races.available()) return false;
        FactionsHook.FactionInfo fi = factions.byId(templeHolder(t));
        return fi != null && fi.leader() != null && races.isVampire(fi.leader());
    }

    /** The faction a STATE cult belongs to, parsed out of its id (CULT_OF_STATE:<factionId>); null for non-cults and unparseable ids. */
    private UUID cultFactionId(Religion r) {
        if (r == null || !r.isCult()) return null;
        try { return UUID.fromString(r.id().substring("CULT_OF_STATE:".length())); }
        catch (RuntimeException e) { return null; }
    }

    /**
     * THE vampire-church read (§F14 as amended by §F16) — every gate
     * that once read the founder stamp reads this instead. Ordinary
     * faiths: the carried founder stamp, exactly as §F14 wrote it.
     * A STATE cult: derived LIVE from its own faction's current
     * leader (Tyler's law, 2026-12-03 — state cults update based on
     * the leader): the cult record is raised by the state with a
     * blank founder, so the §F14 ladder could only ever stamp it
     * FALSE; under §F16 a vampire leader makes the cult a vampire
     * church (its temples bestow, never cure; the blessing is
     * removed; the ward speaks the Mantle), and the day leadership
     * passes to a mortal the cult returns to the ordinary law —
     * nothing is written, so nothing can go stale. When the live
     * read cannot be made (a hook dark, the faction gone or
     * leaderless) the cult falls back to its carried stamp.
     */
    public boolean vampireChurch(Religion r) {
        if (r == null) return false;
        Boolean leaderVampire = null;
        UUID fid = cultFactionId(r);
        if (fid != null && factions.available() && races.available()) {
            FactionsHook.FactionInfo fi = factions.byId(fid);
            if (fi != null && fi.leader() != null) leaderVampire = races.isVampire(fi.leader());
        }
        return VampireChurchMath.effectiveVampireChurch(r.isCult(), leaderVampire, r.founderStamped());
    }

    private String holderFactionLabel(Temple t) {
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(templeHolder(t)) : null;
        return fi != null && fi.name() != null && !fi.name().isEmpty() ? fi.name() : String.valueOf(templeHolder(t));
    }

    private String holderLeaderName(Temple t) {
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(templeHolder(t)) : null;
        if (fi == null || fi.leader() == null) return "their leader";
        String n = plugin.getServer().getOfflinePlayer(fi.leader()).getName();
        return n == null || n.isEmpty() ? fi.leader().toString() : n;
    }

    /** Faction display for the directory legs: name + government via the Factions hook, degrading to the raw UUID when unavailable (§F14.5). */
    public String factionLabel(UUID factionId) {
        if (factionId == null) return "";
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(factionId) : null;
        if (fi == null) return factionId.toString();
        String nm = fi.name() == null || fi.name().isEmpty() ? factionId.toString() : fi.name();
        return nm + " (" + fi.governmentId() + ")";
    }

    /**
     * THE cure standing of a temple (§F14.1) — the one availability
     * read behind both cure methods, both quotes, the directory and
     * the hub panels. Composed fresh from the stamp + the live
     * leader read + tenet posture; nobody re-derives it.
     */
    public VampireChurchMath.RiteStanding cureStanding(Temple t) {
        Religion rel = t == null ? null : religion(t.religionId());
        CureMath.Posture posture = rel == null ? CureMath.Posture.STANDARD : CureMath.posture(rel.tenets());
        return VampireChurchMath.cureAvailability(posture, rel != null && vampireChurch(rel), holderLeaderIsVampire(t));
    }

    /** THE blessing standing of a temple (§F14.4) — the second availability composition, on the same rails. */
    public VampireChurchMath.BlessingStanding blessingStanding(Temple t) {
        Religion rel = t == null ? null : religion(t.religionId());
        CureMath.Posture posture = rel == null ? CureMath.Posture.STANDARD : CureMath.posture(rel.tenets());
        return VampireChurchMath.blessingAvailability(posture, rel != null && vampireChurch(rel), holderLeaderIsVampire(t));
    }

    /** The form the ward takes at this temple (§F14.4): a pure function of the temple's standing at grant time. */
    public VampireChurchMath.WardForm wardFormAt(Temple t) {
        Religion rel = t == null ? null : religion(t.religionId());
        return VampireChurchMath.wardForm(rel != null && vampireChurch(rel), holderLeaderIsVampire(t));
    }

    /**
     * The per-temple directory field set (§F14.5): rite advertisement
     * + blessing line + ward line + the urging readout, all from the
     * one availability family. ONE provider for the hub Temples page
     * and /faith temples.
     */
    public List<String> templeRiteLines(Temple t) {
        List<String> out = new ArrayList<>();
        if (t == null || religion(t.religionId()) == null) return out;
        out.add("Rites: " + switch (cureStanding(t)) {
            case CURES -> "cures vampirism and lycanthropy";
            case BESTOWS -> "bestows vampirism";
            case SUSPENDED_LEADER -> "cures suspended — " + holderFactionLabel(t) + " is vampire-led";
            case REFUSES_FOUNDER -> "does not cure — a vampire's church";
            case REFUSES_TENETS -> "does not cure (tenets)";
        });
        out.add("Blessing: " + switch (blessingStanding(t)) {
            case BLESSES -> "blesses against the sickness";
            case REFUSES_TENETS -> "does not bless (tenets)";
            case REMOVED_FOUNDER -> "blessing removed — vampire church";
            case SUSPENDED_LEADER -> "blessing suspended — " + holderFactionLabel(t) + " is vampire-led";
        });
        out.add("Ward: speaks the " + (wardFormAt(t) == VampireChurchMath.WardForm.MANTLE ? "Mantle of the Dead" : "Ward"));
        UrgingReadout ur = urgingReadout(t);
        if (ur != null)
            out.add("The priests urge conversion — " + ur.adherents() + " of " + ur.total()
                    + " citizens adhere, " + ur.drifting() + " drifting toward the faith.");
        return out;
    }

    /** The urging readout (§F14.6): null unless the temple's faith is a vampire church (§F14 stamp, or a §F16 vampire-led state cult). */
    public record UrgingReadout(int adherents, int drifting, int total) {}

    public UrgingReadout urgingReadout(Temple t) {
        if (t == null) return null;
        Religion rel = religion(t.religionId());
        if (rel == null || !vampireChurch(rel)) return null;
        if (!npcs.available()) return new UrgingReadout(0, 0, 0);
        List<String> faiths = new ArrayList<>();
        List<String> drifts = new ArrayList<>();
        for (NpcsHook.CitizenInfo c : npcs.citizens()) {
            if (!c.alive() || !t.factionId().equals(c.ownerFactionId())) continue;
            faiths.add(data.citizenFaith.getOrDefault(c.id(), ""));
            drifts.add(data.driftProgress.getOrDefault(c.id(), ""));
        }
        int[] counts = VampireChurchMath.urgingCounts(faiths, drifts, t.religionId());
        return new UrgingReadout(counts[0], counts[1], counts[2]);
    }

    // ------------------------------------------------------------ persecution ledger

    /**
     * Faith's OWN faith-atrocity ledger (§F11.1). NPCs' internal atrocity
     * events are not visible across the softdepend boundary, so callers
     * (NPCs on a faith-atrocity, Factions on a ledger write) report them
     * here via this public method. Entries persist in faith.yml.
     */
    public void recordPersecution(String religionId, UUID byFaction, double points) {
        if (religionId == null || religionId.isEmpty() || byFaction == null || points <= 0) return;
        data.persecutionLedger.add(religionId + "|" + byFaction + "|" + points + "|" + System.currentTimeMillis());
        save();
    }

    public double persecutionPoints(String religionId, UUID byFaction) {
        if (religionId == null || byFaction == null) return 0;
        long window = cfg().getLong("warfare.persecution-window-days", 30) * 86_400_000L;
        return FaithCoreMath.persecutionWithinWindow(data.persecutionLedger, religionId,
                byFaction.toString(), System.currentTimeMillis(), window);
    }

    // ------------------------------------------------------------ CB evidence (§F11.1)

    /**
     * Religious casus-belli evidence lines for declarer -> target, each
     * prefixed with its CB key. Declarer's faith = state faith, else
     * majority citizen faith; a faithless declarer gets no lines (§F11.2:
     * no borrowing your citizens' religion as a sword beyond majority,
     * and the gate itself is enforced by Factions at declaration).
     */
    public List<String> religiousCBs(UUID declarer, UUID target) {
        List<String> out = new ArrayList<>();
        if (declarer == null || target == null) return out;
        String faith = stateFaithOf(declarer);
        if (faith.isEmpty()) faith = majorityFaithOf(declarer);
        if (faith.isEmpty()) return out;
        Religion rel = data.religions.get(faith);
        if (rel != null && rel.isCult()) return out; // the cult is a target, never a sword
        long now = System.currentTimeMillis();
        double threshold = cfg().getDouble("warfare.persecution-cb-threshold", 100);
        double pts = persecutionPoints(faith, target);
        out.add("PERSECUTION: " + String.format("%.1f", pts) + " points vs threshold " + threshold
                + (pts >= threshold ? " (CB AVAILABLE)" : " (insufficient)"));
        for (Temple t : data.holySitesOf(faith))
            if (t.factionId().equals(target) || t.custodianFactionId().equals(target))
                out.add("HOLY_SITE: " + religionName(faith) + " holy site at " + t.locRef() + " held by target (CB AVAILABLE)");
        FactionSettlement ts = data.settlement(target);
        long apostasyWindow = cfg().getLong("switching.cooldown-days", 30) * 86_400_000L;
        if (ts != null && FaithCoreMath.apostasyActive(ts.previousFaith(), faith, ts.lastSwitchAt(), now, apostasyWindow))
            out.add("APOSTASY: target abandoned " + religionName(faith) + " inside the switching window (CB AVAILABLE)");
        String targetFaith = stateFaithOf(target);
        Religion targetRel = data.religions.get(targetFaith);
        if (targetRel != null && targetRel.isCult())
            out.add("CULT_STATE: target's state cult is heresy to every real faith (STANDING CB)");
        if (targetRel != null && faith.equals(targetRel.parentId())
                && !data.templesOfFactionAndFaith(target, targetFaith).isEmpty())
            out.add("HERESY: target's state faith is a schism branch of " + religionName(faith)
                    + " holding temples (CB AVAILABLE)");
        return out;
    }

    // ------------------------------------------------------------ founding

    public static String slugify(String name) {
        String s = name.toLowerCase().replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return s.isEmpty() ? "faith" : s;
    }

    /** Marriage doctrine (Tyler 2026-11-27): plural where the faith's doctrine says so; default monogamous. */
    public boolean marriageDoctrinePlural(String religionId) {
        if (religionId == null) return false;
        Religion r = data == null ? null : data.religions.get(religionId);
        if (r != null && r.marriagePlural()) return true;
        Boolean b = pluralDoctrines.get(religionId);
        if (b != null) return b;
        return cfg().getBoolean("marriage-doctrines." + religionId, false);
    }

    /**
     * Display name of a founding actor for the §F19 bridge line:
     * the PLAYER founder's Bukkit name, or the NPC citizen founder's
     * name when the Npcs hook can read it. Null when the record
     * offers neither (blank/non-UUID founderId, unavailable hook) -
     * the emitter prints "-" rather than inventing a name.
     */
    private String founderDisplayName(String founderType, String founderId) {
        if (founderId == null || founderId.isBlank()) return null;
        try {
            UUID fid = UUID.fromString(founderId);
            if ("PLAYER".equals(founderType)) {
                return plugin.getServer().getOfflinePlayer(fid).getName();
            }
            if ("NPC".equals(founderType) && npcs.available()) {
                NpcsHook.CitizenInfo c = npcs.citizenById(fid);
                return c == null ? null : c.name();
            }
        } catch (IllegalArgumentException ignored) { /* a non-UUID founderId names nobody */ }
        return null;
    }

    /**
     * Found a religion. When factionId != null and usePrivilege is set by
     * the caller after a MigrationLogic.privilegeUsable check, the caller
     * waives the Vault charge; this method consumes the privilege and
     * sets the state faith (faith and faction born together, §F9).
     * Returns the new religion id, or "FAILED: ...".
     */
    public String foundReligion(String name, List<String> tenets, boolean proselytizing,
                                String founderType, String founderId, UUID factionId, boolean usePrivilege) {
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        if (name == null || name.isBlank()) return "FAILED: name required";
        List<String> up = new ArrayList<>();
        if (tenets != null) for (String t : tenets) up.add(t.toUpperCase());
        if (!Tenets.validPair(up, false)) return "FAILED: choose exactly 2 distinct tenets from the list";
        String id = RegistryMath.foundingId(slugify(name),
                cand -> data.religions.containsKey(cand) || (registryActive && registryStore.loadReligion(cand).status() == RegistryStore.Status.OK),
                random); // JC-5: suffix ONLY on collision
        Religion r = new Religion(id, name.trim(), founderType, founderId, up, proselytizing, System.currentTimeMillis());
        stampAtFounding(r, founderType, founderId);
        if (registryActive) r.setOwnerServer(serverId); // §3.1: the founding server owns the record
        data.religions.put(id, r);
        data.addEvent(System.currentTimeMillis() + "|RELIGION_FOUNDED " + name + " (" + id + ") by " + founderType);
        if (factionId != null) {
            refreshSettlement(factionId); // 1.2.16: founding resolves the SHARD's settlement record
            FactionSettlement s = data.settlementOrCreate(factionId);
            if (usePrivilege) MigrationLogic.consumePrivilege(s, System.currentTimeMillis());
            s.setPreviousFaith(s.stateFaith());
            s.setStateFaith(id);
            s.setLastSwitchAt(System.currentTimeMillis());
            MigrationLogic.resolvePending(s, usePrivilege ? "FOUND_PRIVILEGE" : "FOUND", System.currentTimeMillis());
        }
        save();
        FaithEvents.founded(plugin, r, founderDisplayName(founderType, founderId));
        return id;
    }

    /**
     * Fascist Cult of the State (§F10): fixed [Leader, Nation]
     * tenets, id CULT_OF_STATE:<factionId>. PARITY (1.2.3, audit
     * V-04): the gate is ParityRules.mayFoundCult — Fascist
     * government AND the faction leader — enforced HERE so both
     * legs (the hub button and /faith cult) run it. Pre-1.2.3 the
     * text leg skipped the Fascist check and this method passed a
     * null actor into the switch, which skipped the §F9 leader
     * gate: any member of any government could impose a cult.
     */
    public String foundStateCult(UUID factionId, String factionName, UUID actor) {
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(factionId) : null;
        String gov = fi == null ? "" : fi.governmentId();
        boolean leader = fi != null && fi.leader() != null && fi.leader().equals(actor);
        if (!ParityRules.mayFoundCult(gov, leader)) {
            if (!SwitchGate.isFascist(gov))
                return "FAILED: NOT_FASCIST — the Cult of the State belongs to Fascist states only (§F10).";
            return "FAILED: NOT_LEADER (authority=" + SwitchGate.authorityFor(gov)
                    + ") — only the faction leader may raise the Cult of the State (§F10).";
        }
        String id = "CULT_OF_STATE:" + factionId;
        if (!data.religions.containsKey(id)) {
            Religion r = new Religion(id, "Cult of " + (factionName == null ? "the State" : factionName),
                    "NPC", "", Tenets.CULT_TENETS, false, System.currentTimeMillis());
            if (registryActive) r.setOwnerServer(serverId);
            data.religions.put(id, r);
            // §F19: the record is born here (foundStateCult never
            // funnels through foundReligion) - announce the founding.
            // The cult record carries no founder person (NPC + blank
            // founderId by design), so the bridge line's actor is "-".
            FaithEvents.founded(plugin, r, null);
        }
        return switchStateFaith(factionId, id, actor, "CULT");
    }

    // ------------------------------------------------------------ switching (§F9)

    public boolean isAtWar(UUID factionId) { return factions.available() && factions.isAtWar(factionId); }

    /**
     * The state-faith switching machinery. authority: NORMAL (gate:
     * leader/authority, cooldown, wartime ban, presence, freedom lock,
     * rededication cost) or FORCED (settlement/civil-war imposed: gate
     * waived, consequences IN FULL — §F11.4). Privilege path: a Theocracy
     * with AVAILABLE privilege adopting/founding waives cost+gate and
     * consumes the privilege. Returns "OK: ..." or "FAILED: <code>".
     */
    public String switchStateFaith(UUID factionId, String newFaithId, UUID actor, String authority) {
        if (factionId == null) return "FAILED: no faction";
        String target = newFaithId == null ? "" : newFaithId;
        // PARITY (1.2.3, audit V-03): existence is checked for EVERY
        // id — the pre-1.2.3 CULT_OF_STATE: exemption let any
        // cult-prefixed string through unchecked. And on the NORMAL
        // (chosen) path the target must be CHOOSABLE (ParityRules):
        // the GUI adopt list has always hidden cults and inactive
        // faiths; the text leg could adopt both. The cult itself is
        // raised only via foundStateCult (authority CULT); FORCED
        // settlement switches keep their imposed semantics.
        if (!target.isEmpty() && religion(target) == null)
            return "FAILED: unknown religion " + target;
        boolean cultRaise = "CULT".equalsIgnoreCase(authority);
        if (!target.isEmpty() && !"FORCED".equalsIgnoreCase(authority) && !cultRaise) {
            Religion rel = religion(target);
            if (rel != null && !ParityRules.choosable(rel.isCult(), rel.active()))
                return rel.isCult()
                        ? "FAILED: a Cult of the State cannot be adopted — it is raised by a Fascist leader, never chosen (§F10)."
                        : "FAILED: " + target + " is not an active religion.";
        }
        refreshSettlement(factionId); // 1.2.16: judge + mutate the shard's current record
        FactionSettlement s = data.settlementOrCreate(factionId);
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(factionId) : null;
        String gov = fi == null ? "" : fi.governmentId();
        boolean forced = "FORCED".equalsIgnoreCase(authority);
        boolean privilege = MigrationLogic.privilegeUsable(s, gov);
        long now = System.currentTimeMillis();

        if (!forced) {
            if (actor != null && fi != null && fi.leader() != null && !fi.leader().equals(actor))
                return "FAILED: NOT_LEADER (authority=" + SwitchGate.authorityFor(gov) + ")";
            Map<String, Integer> counts = citizenFaithCounts(factionId);
            double share = target.isEmpty() ? 0 : FaithCoreMath.sharePercent(counts, target);
            boolean hasTemple = !target.isEmpty() && !data.templesOfFactionAndFaith(factionId, target).isEmpty();
            // 1.2.9: the verdict comes from gateVerdict — the ONE
            // GateInput construction, shared with the §F9 reads
            // (switchVerdict/cultVerdict) — so execution and the
            // panels can never drift apart. gateVerdict reads the
            // settlement null-safe; settlementOrCreate above has
            // already guaranteed it exists, so every input it
            // derives (privilege, daysSince, freedom lock) is the
            // same value this path computed inline before 1.2.9.
            String verdict = gateVerdict(factionId, fi, target, share, hasTemple);
            if (!"OK".equals(verdict)) return "FAILED: " + verdict;
        }

        // Consequences snapshot BEFORE the change.
        Map<String, Integer> counts = citizenFaithCounts(factionId);
        String oldFaith = s.stateFaith();
        double oldShare = oldFaith.isEmpty() ? 0 : FaithCoreMath.sharePercent(counts, oldFaith);
        boolean remnant = !oldFaith.isEmpty() && !oldFaith.equals(target) && FaithCoreMath.loyalistRemnantForms(oldShare);

        // Rededication: pay per registered temple or it stays with the old faith as CONTESTED.
        double perTemple = cfg().getDouble("switching.rededication-cost-per-temple", 100);
        int rededicated = 0, contested = 0, occupiedKept = 0;
        for (Temple t : data.templesOfFaction(factionId)) {
            if (t.religionId().equals(target)) { t.setContested(false); continue; }
            // R53 (§F13.9): a HOLY SITE rededicated to a KINDRED faith stays in the
            // ORIGINAL faith's registry as an OCCUPIED site — the road still leads there.
            if (t.holySite() && !target.isEmpty() && similarFaiths(t.religionId(), target)) {
                t.setOccupied(true); t.setContested(false); occupiedKept++;
                data.addEvent(now + "|HOLY_SITE_OCCUPIED " + t.tier() + " of " + t.religionId()
                        + " kept (kindred faith " + target + " holds the roof, §F13.9 R53)");
                continue;
            }
            if (!target.isEmpty() && factions.available() && factions.treasuryWithdraw(factionId, perTemple)) {
                // 1.2.20: rededication money endows the NEW faith, never burned.
                data.creditEndowment(target, perTemple);
                t.setReligionId(target); t.setContested(false); t.setOccupied(false); rededicated++;
            } else if (!t.religionId().isEmpty()) { t.setContested(true); contested++; }
        }

        s.setPreviousFaith(oldFaith);
        s.setStateFaith(target);
        s.setLastSwitchAt(now);
        s.setSwitchShockUntil(now + cfg().getLong("switching.shock-days", 14) * 86_400_000L);
        if (privilege) MigrationLogic.consumePrivilege(s, now);
        MigrationLogic.resolvePending(s, target.isEmpty() ? "NONE" : "ADOPT", now);
        String how = forced ? "FORCED" : (cultRaise ? "CULT (§F10)"
                : (privilege ? "PRIVILEGE" : SwitchGate.authorityFor(gov).name()
                + (SwitchGate.isVoteGovernment(gov) ? " (vote passed — v1 leader-confirmed, §F12)" : "")));
        s.addHistory(now + "|SWITCH " + (oldFaith.isEmpty() ? "<none>" : oldFaith) + " -> "
                + (target.isEmpty() ? "<none>" : target) + " via " + how);
        if (remnant) {
            String line = factionId + "|" + oldFaith + "|" + now;
            data.remnants.add(line);
            s.addHistory(now + "|LOYALIST_REMNANT formed for " + oldFaith + " (" + String.format("%.0f", oldShare) + "% of citizens)");
        }
        data.addEvent(now + "|STATE_FAITH_SWITCH faction=" + factionId + " " + oldFaith + " -> " + target + " via " + how);
        save();
        return "OK: state faith now " + (target.isEmpty() ? "<none>" : religionName(target))
                + "; rededicated=" + rededicated + (rededicated > 0 ? " (rededication paid into the " + religionName(target) + " endowment)" : "") + ", contested=" + contested
                + (occupiedKept > 0 ? ", " + occupiedKept + " holy site(s) kept OCCUPIED for the original faith (R53)" : "")
                + (remnant ? ", LOYALIST_REMNANT formed" : "");
    }

    /** Resolve the pending settlement by declaring NO state faith (§F12). */
    public String declareNoStateFaith(UUID factionId, UUID actor) {
        String r = switchStateFaith(factionId, "", actor, "NORMAL");
        if (r.startsWith("OK")) {
            FactionSettlement s = data.settlement(factionId);
            if (s != null) MigrationLogic.resolvePending(s, "NONE", System.currentTimeMillis());
            save();
        }
        return r;
    }

    // ------------------------------------------------------------ §F9 gate reads (1.2.7, GUI-flow S2)
    // The Settlement panel SIGNPOSTS the switch gate before the
    // click instead of letting the player discover it from a refusal:
    // these are read-only views over gateVerdict — and since 1.2.9
    // switchStateFaith's execution gate calls that same method, so
    // there is exactly one GateInput construction and the panel can
    // never promise what the manager would refuse.

    /** True when the actor leads the faction (the §F9 authority the switch demands). */
    public boolean isFactionLeader(UUID factionId, UUID actor) {
        if (factionId == null || actor == null || !factions.available()) return false;
        var fi = factions.byId(factionId);
        return fi != null && fi.leader() != null && fi.leader().equals(actor);
    }

    /** Percent of the faction's citizens holding the faith (the §F9 presence share). */
    public double presenceShareOf(UUID factionId, String faithId) {
        if (factionId == null || faithId == null || faithId.isEmpty()) return 0;
        return FaithCoreMath.sharePercent(citizenFaithCounts(factionId), faithId);
    }

    /** True when a temple of the faith stands registered to the faction (§F9 presence by temple). */
    public boolean hasTempleOfFaith(UUID factionId, String faithId) {
        return factionId != null && faithId != null && !faithId.isEmpty()
                && !data.templesOfFactionAndFaith(factionId, faithId).isEmpty();
    }

    /**
     * The §F9 verdict for a prospective switch, WITHOUT performing
     * it: "NOT_LEADER" when the actor does not lead, otherwise the
     * SwitchGate verdict ("OK", "COOLDOWN", "WARTIME",
     * "FREEDOM_LOCKED", "NO_PRESENCE") computed on the same inputs
     * switchStateFaith's NORMAL path uses.
     */
    public String switchVerdict(UUID factionId, String targetFaithId, UUID actor) {
        if (factionId == null) return "NO_FACTION";
        String target = targetFaithId == null ? "" : targetFaithId;
        if (!target.isEmpty() && !data.religions.containsKey(target)) return "UNKNOWN_RELIGION";
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(factionId) : null;
        if (actor != null && fi != null && fi.leader() != null && !fi.leader().equals(actor))
            return "NOT_LEADER";
        Map<String, Integer> counts = citizenFaithCounts(factionId);
        double share = target.isEmpty() ? 0 : FaithCoreMath.sharePercent(counts, target);
        boolean hasTemple = !target.isEmpty() && !data.templesOfFactionAndFaith(factionId, target).isEmpty();
        return gateVerdict(factionId, fi, target, share, hasTemple);
    }

    /**
     * The §F9 verdict for raising the Cult of the State, WITHOUT
     * performing it (1.2.8, GUI-flow re-audit NEW-2). foundStateCult
     * is NOT a gate-free path: past its Fascist + leader check
     * (ParityRules.mayFoundCult, mirrored here with the same
     * NOT_FASCIST / NOT_LEADER split) it lands in switchStateFaith
     * with authority CULT — not FORCED — so the §F9 SwitchGate runs
     * in full (cooldown, wartime ban, freedom lock, presence). The
     * 1.2.7 Settlement Confirm screen judged CULT on fascist +
     * leader alone and could print READY for a switch the gate
     * then refused at the confirming click; this read exists so
     * the screen's verdict IS the execution verdict, as ADOPT and
     * DECLARE_NONE already had through switchVerdict.
     */
    public String cultVerdict(UUID factionId, UUID actor) {
        if (factionId == null) return "NO_FACTION";
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(factionId) : null;
        String gov = fi == null ? "" : fi.governmentId();
        boolean leader = fi != null && fi.leader() != null && fi.leader().equals(actor);
        if (!ParityRules.mayFoundCult(gov, leader))
            return SwitchGate.isFascist(gov) ? "NOT_LEADER" : "NOT_FASCIST";
        String cultId = "CULT_OF_STATE:" + factionId;
        if (data.religions.containsKey(cultId)) return switchVerdict(factionId, cultId, actor);
        // foundStateCult creates the cult's record immediately
        // before the switch runs, so a not-yet-raised cult has,
        // exactly, zero citizen adherents and no registered temple
        // — the gate is evaluated on those inputs.
        return gateVerdict(factionId, fi, cultId, 0, false);
    }

    /** One §F9 gate read for a single switch target: presence share, temple presence, verdict. */
    public record GateRead(double share, boolean hasTemple, String verdict) {}

    /**
     * The §F9 gate reads for MANY switch targets of one faction,
     * computed from ONE citizen census and ONE temple pass (1.2.11,
     * code-quality pass). The Settlement panel's adopt row needs
     * the share, the temple presence and the verdict for every
     * faith on the page; the per-row reads (presenceShareOf +
     * hasTempleOfFaith + switchVerdict) each re-ran the full
     * census, so an 18-row page cost 36 censuses. Every verdict
     * here is gateVerdict's own output over the same inputs
     * switchVerdict computes, behind the same NOT_LEADER
     * pre-check — the batch can never promise what the single
     * read would refuse. Unknown / empty targets are simply
     * absent from the result (UNKNOWN_RELIGION stays the single
     * read's business; panel rows are known religions).
     */
    public Map<String, GateRead> gateReads(UUID factionId, UUID actor, Collection<String> targetFaithIds) {
        Map<String, GateRead> out = new LinkedHashMap<>();
        if (factionId == null || targetFaithIds == null) return out;
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(factionId) : null;
        boolean notLeader = actor != null && fi != null && fi.leader() != null && !fi.leader().equals(actor);
        Map<String, Integer> counts = citizenFaithCounts(factionId);
        Set<String> templeFaiths = new HashSet<>();
        for (Temple t : data.templesOfFaction(factionId)) templeFaiths.add(t.religionId());
        for (String target : targetFaithIds) {
            if (target == null || target.isEmpty() || !data.religions.containsKey(target)) continue;
            double share = FaithCoreMath.sharePercent(counts, target);
            boolean hasTemple = templeFaiths.contains(target);
            String verdict = notLeader ? "NOT_LEADER" : gateVerdict(factionId, fi, target, share, hasTemple);
            out.put(target, new GateRead(share, hasTemple, verdict));
        }
        return out;
    }

    /** SwitchGate.evaluate over the settlement's live state — the ONE §F9 gate computation: the verdict reads (switchVerdict/cultVerdict) and, since 1.2.9, switchStateFaith's execution gate all call this. */
    private String gateVerdict(UUID factionId, FactionsHook.FactionInfo fi, String target, double share, boolean hasTemple) {
        FactionSettlement s = settlementOf(factionId); // 1.2.16: the §F9/§F10 gate judges the SHARD's record, never a stale local copy
        String gov = fi == null ? "" : fi.governmentId();
        boolean privilege = s != null && MigrationLogic.privilegeUsable(s, gov);
        long now = System.currentTimeMillis();
        long lastSwitch = s == null ? 0 : s.lastSwitchAt();
        long daysSince = lastSwitch == 0 ? Long.MAX_VALUE / 86_400_000L : (now - lastSwitch) / 86_400_000L;
        return SwitchGate.evaluate(new SwitchGate.GateInput(gov, daysSince,
                cfg().getInt("switching.cooldown-days", 30), cfg().getInt("switching.fascist-cooldown-days", 14),
                isAtWar(factionId), false, privilege, s == null ? 0 : s.freedomLockUntil(), now,
                share, hasTemple, target.isEmpty(), cfg().getDouble("switching.presence-percent", 10)));
    }

    // ------------------------------------------------------------ settlements (§F11.4)

    private final SettlementLogic.Treasury treasuryPort = new SettlementLogic.Treasury() {
        public double balance(UUID f) { return factions.available() ? factions.treasuryBalance(f) : 0; }
        public boolean withdraw(UUID f, double a) { return factions.available() && factions.treasuryWithdraw(f, a); }
        public boolean deposit(UUID f, double a) { return factions.available() && factions.treasuryDeposit(f, a); }
    };

    public String applyReligiousSettlement(String term, UUID winnerFaction, UUID loserFaction, String religionId) {
        refreshSettlement(winnerFaction); refreshSettlement(loserFaction); // 1.2.16: §F11.4 terms land on the shards' records
        String result = SettlementLogic.apply(term, winnerFaction, loserFaction, religionId, data, treasuryPort,
                (f, faith, auth) -> switchStateFaith(f, faith, null, auth),
                new SettlementLogic.Cfg(cfg().getInt("settlement.forced-freedom-days", 30),
                        cfg().getDouble("settlement.reparations-percent", 10)),
                System.currentTimeMillis());
        save();
        return result;
    }

    /** Markers for NPCs to consume (co-religionist prisoners freed first). Non-destructive read. */
    public List<String> pendingPrisonerReleases() { return new ArrayList<>(data.pendingReleases); }

    public void consumePrisonerReleases() { data.pendingReleases.clear(); save(); }

    public List<String> pendingRemnants() { return new ArrayList<>(data.remnants); }

    public List<String> recentEvents() {
        List<String> out = new ArrayList<>(data.events);
        java.util.Collections.reverse(out);
        return out;
    }

    public long switchShockUntil(UUID factionId) {
        FactionSettlement s = settlementOf(factionId);
        return s == null ? 0 : s.switchShockUntil();
    }

    // ------------------------------------------------------------ hierarchy data (§F10)

    public double censurePressure(UUID factionId) {
        FactionSettlement s = settlementOf(factionId);
        return s == null ? 0 : s.censurePressure();
    }

    public boolean priestsAppointedByState(UUID factionId) {
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(factionId) : null;
        return fi != null && SwitchGate.isFascist(fi.governmentId()) && !stateFaithOf(factionId).isEmpty();
    }

    public String compositionBand(UUID factionId) {
        Map<String, Integer> counts = citizenFaithCounts(factionId);
        if (counts.isEmpty()) return "NONE";
        String top = FaithCoreMath.majorityFaith(counts);
        return FaithCoreMath.compositionBand(FaithCoreMath.sharePercent(counts, top)).name();
    }

    public List<String> synergyFlags(UUID factionId) {
        FactionsHook.FactionInfo fi = factions.available() ? factions.byId(factionId) : null;
        String state = stateFaithOf(factionId);
        Religion r = data.religions.get(state);
        if (fi == null || r == null) return List.of();
        return FaithCoreMath.synergyFlags(fi.governmentId(), Set.copyOf(r.tenets()), true,
                fi.compositionStatus(), fi.compositionRace());
    }

    // ------------------------------------------------------------ temples

    /**
     * Register a temple (the faith layer over a physical altar site).
     * First TEMPLE-tier registration of a religion and every CATHEDRAL
     * auto-register as holy sites (§F11.1). Cost is charged by the caller
     * (GUI) — treasury or player — this method is the registry write.
     * PARITY (1.2.3, audit V-06): returns null WITHOUT writing when the
     * tier is not a real tier (ParityRules.validTempleTier) or the
     * religion does not exist — the pre-1.2.3 path registered a temple
     * of a nonexistent faith at the default TEMPLE price. Callers
     * validate before charging (the hub does), so a refusal here is a
     * backstop, never a charge.
     */
    public Temple registerTemple(String religionId, UUID factionId, String locRef, String tier) {
        if (!ParityRules.validTempleTier(tier)) return null;
        if (religionId == null || religion(religionId) == null) return null;
        Temple t = new Temple(UUID.randomUUID(), religionId, factionId, locRef, tier.toUpperCase());
        boolean firstTempleTier = "TEMPLE".equals(t.tier())
                && data.templesOfFaith(religionId).stream().noneMatch(x -> "TEMPLE".equals(x.tier()));
        if (firstTempleTier || "CATHEDRAL".equals(t.tier())) t.setHolySite(true);
        data.temples.put(t.id(), t);
        data.addEvent(System.currentTimeMillis() + "|TEMPLE_REGISTERED " + t.tier() + " of " + religionId
                + " at " + locRef + (t.holySite() ? " (HOLY SITE)" : ""));
        save();
        publishRegistrySummary(); // §3.4: summaries republish on any temple change, not only on cadence
        return t;
    }

    public List<Temple> temples() { return new ArrayList<>(data.temples.values()); }

    public double templeCost(String tier) {
        return switch (tier == null ? "" : tier.toUpperCase()) {
            case "SHRINE" -> cfg().getDouble("temples.cost-shrine", 100);
            case "CATHEDRAL" -> cfg().getDouble("temples.cost-cathedral", 1000);
            default -> cfg().getDouble("temples.cost-temple", 300);
        };
    }

    // ------------------------------------------------------------ cure rite (1.1.0)

    /** A carrier of a curable subrace (VAMPIRE or WEREWOLF, 1.2.18) near a viewer: an online player or an NPC citizen. */
    public record CureCandidate(String displayName, String kind, UUID playerId, UUID citizenId, String race) {}

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.2f", v);
    }

    /** Nearest registered temple to a location within radius blocks (same world), or null. */
    private Temple nearestTemple(Location loc, double radius) {
        if (loc == null || loc.getWorld() == null) return null;
        Temple best = null;
        double bestD = Double.MAX_VALUE;
        for (Temple t : data.temples.values()) {
            if (t.interdicted()) continue; // §F18.2 INTERDICT: services suspended — the temple does not answer rites
            Location tl = NpcsHook.parseLocRef(t.locRef());
            if (tl == null || tl.getWorld() == null || !tl.getWorld().equals(loc.getWorld())) continue;
            double d = tl.distance(loc);
            if (d <= radius && d < bestD) { bestD = d; best = t; }
        }
        return best;
    }

    /** Nearest temple within the configured cure radius of a location (GUI gate). */
    public Temple nearestTempleTo(Location loc) {
        return nearestTemple(loc, cfg().getDouble("cure.temple-radius", 16));
    }

    /**
     * PARITY (1.2.3, audit V-10/V-11): the rite envelope lives HERE,
     * once, so the GUI and text legs cannot drift apart again. The
     * GUI pages used to pre-gate on a temple near the OFFICIANT and
     * enumerate only their own 32-block candidate lists, while the
     * text leg resolved any name server-wide and the manager checked
     * only the recipient's temple. THE RULE (one, both legs): the
     * rite is performed AT a temple — the recipient must be near
     * one (checked in each rite method) AND the officiant must
     * stand near one. Candidate listings in both legs are the same
     * cureCandidates enumeration; eligibility is this envelope.
     * Returns the refusal line, or null when the officiant stands
     * at a temple.
     */
    private String officiantTempleRefusal(Player officiant, double radius) {
        if (officiant == null || nearestTemple(officiant.getLocation(), radius) != null) return null;
        return "FAILED: the officiant must stand at a registered temple to perform the rite (within "
                + (int) radius + " blocks).";
    }

    private double baseCureCost(String requiredTier) {
        // 1.2.7: the tier->base table lives in CureMath.baseCost so
        // the cure QUOTE (confirm screen) and the CHARGE share it.
        return CureMath.baseCost(requiredTier,
                cfg().getDouble("cure.cost.shrine", 25),
                cfg().getDouble("cure.cost.temple", 100),
                cfg().getDouble("cure.cost.cathedral", 400));
    }

    /**
     * Officiant qualification: the officiant's own faction holds the
     * temple's faith as its state faith, OR a PRIEST citizen of that
     * faith is present — within the cure radius of the temple when the
     * citizen's location is known, else a priest owned by the temple's
     * faction with matching faith stands in for presence.
     */
    private boolean priestPresent(Player officiant, Temple temple, Location templeLoc, double radius) {
        if (officiant != null && factions.available()) {
            FactionsHook.FactionInfo f = factions.factionOf(officiant.getUniqueId());
            if (f != null && temple.religionId().equals(stateFaithOf(f.id()))) return true;
        }
        if (npcs.available()) {
            for (NpcsHook.CitizenInfo c : npcs.citizens()) {
                if (!c.alive() || !c.priest()) continue;
                if (!temple.religionId().equals(faithOfNpc(c.id()))) continue;
                Location cl = npcs.citizenLocation(c.id());
                if (cl != null && templeLoc != null) {
                    if (cl.getWorld() != null && cl.getWorld().equals(templeLoc.getWorld())
                            && cl.distance(templeLoc) <= radius) return true;
                } else if (temple.factionId().equals(c.ownerFactionId())) return true;
            }
        }
        return false;
    }

    /** No burned money (Tyler 2026-12-11): offering lands in the temple
     *  faction treasury; if that deposit fails it is refunded to the
     *  payer, never consumed. */
    private String depositOffering(Temple temple, double amount, java.util.UUID payer) {
        if (amount <= 0) return "";
        if (temple != null && factions.available() && factions.treasuryDeposit(temple.factionId(), amount))
            return " The offering was deposited into the temple faction's treasury.";
        if (payer != null) vault.deposit(payer, amount);
        return " The temple treasury could not receive the offering, so it was returned to the payer.";
    }

    /** Theocracy bonus: cure prestige accrues to the temple's faction, once per patient per window. */
    private void grantCurePrestige(Temple temple, UUID patientId, long now) {
        if (!factions.available() || temple.factionId() == null || patientId == null) return;
        FactionsHook.FactionInfo fi = factions.byId(temple.factionId());
        if (fi == null || !"theocracy".equalsIgnoreCase(fi.governmentId())) return;
        long window = cfg().getLong("cure.prestige-window-days", 30) * 86_400_000L;
        if (!CureMath.prestigeAllowed(data.lastCurePrestige.getOrDefault(patientId, 0L), now, window)) return;
        data.pendingCurePrestige.merge(temple.factionId(), cfg().getDouble("cure.prestige-points", 5), Double::sum);
        data.lastCurePrestige.put(patientId, now);
    }

    /** Pending cure prestige for a faction (consumed by the future Crown plugin via ArgutusFaith). */
    public double pendingCurePrestige(UUID factionId) {
        return factionId == null ? 0 : data.pendingCurePrestige.getOrDefault(factionId, 0.0);
    }

    public void consumeCurePrestige(UUID factionId) {
        if (factionId == null) return;
        data.pendingCurePrestige.remove(factionId);
        save();
    }

    /** Players and citizens carrying a curable subrace (vampire or werewolf) within 32 blocks of the viewer (command / GUI listing). */
    public List<CureCandidate> cureCandidates(Player viewer) {
        List<CureCandidate> out = new ArrayList<>();
        if (viewer == null || viewer.getWorld() == null) return out;
        double radius = 32;
        if (races.available()) {
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                if (p.getWorld() == null || !p.getWorld().equals(viewer.getWorld())) continue;
                if (p.getLocation().distance(viewer.getLocation()) > radius) continue;
                if (races.carriesCurableSubrace(p.getUniqueId()))
                    out.add(new CureCandidate(p.getName(), "PLAYER", p.getUniqueId(), null, ""));
            }
        }
        if (npcs.available()) {
            for (NpcsHook.CitizenInfo c : npcs.citizens()) {
                if (!c.alive() || !c.carriesCurableSubrace()) continue;
                Location cl = npcs.citizenLocation(c.id());
                if (cl == null || cl.getWorld() == null || !cl.getWorld().equals(viewer.getWorld())) continue;
                if (cl.distance(viewer.getLocation()) > radius) continue;
                String nm = c.name() == null || c.name().isEmpty() ? c.id().toString() : c.name();
                out.add(new CureCandidate(nm, "CITIZEN", null, c.id(), c.race() == null ? "" : c.race()));
            }
        }
        return out;
    }

    /**
     * The CURE RITE for a player patient (1.2.18: EITHER curable
     * subrace — vampire or werewolf — the rite strips whichever the
     * patient carries and reverts them to their base race),
     * performed by the officiant at the nearest registered temple.
     * Returns a player-facing result ("FAILED: ..." on any
     * refusal/failure). The PATIENT pays the offering; on a
     * CATHEDRAL rite failure the offering is consumed and
     * ArgutusRaces softens the sunlight.
     */
    public String performCure(Player officiant, Player patient) {
        if (officiant == null || patient == null) return "FAILED: an officiant and a patient are required.";
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        if (!races.available()) return "FAILED: the cure rite is unavailable — ArgutusRaces is not present.";
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Temple temple = nearestTemple(patient.getLocation(), radius);
        if (temple == null) return "FAILED: no temple is near " + patient.getName()
                + " — the rite must be performed at a temple (within " + (int) radius + " blocks).";
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return offRefusal;
        String subrace = races.curableSubraceOf(patient.getUniqueId());
        if (subrace.isEmpty())
            return "FAILED: " + patient.getName() + " carries no curable subrace — they are not a vampire or a werewolf.";
        String condition = CureMath.conditionDisplay(subrace);
        long now = System.currentTimeMillis();
        long since = races.curableSubraceSinceMillis(patient.getUniqueId(), subrace);
        long age = since > 0 ? now - since : now; // unknown onset reads as ancient (CATHEDRAL)
        String required = CureMath.tierForAge(age,
                cfg().getLong("cure.fresh-days", 1) * 86_400_000L,
                cfg().getLong("cure.established-days", 30) * 86_400_000L);
        if (CureMath.tierRank(temple.tier()) < CureMath.tierRank(required))
            return "FAILED: this " + condition + " is too old — it requires a " + required
                    + " (this is a " + temple.tier() + ").";
        Religion rel = religion(temple.religionId());
        if (rel == null) return "FAILED: this temple's faith is unknown.";
        // §F14.1 gates (a) + (b), read from the ONE availability
        // composition — before posture, before the offering: a
        // refused rite never touches money.
        VampireChurchMath.RiteStanding standing = cureStanding(temple);
        if (standing == VampireChurchMath.RiteStanding.BESTOWS) {
            data.addEvent(now + "|CURE_REFUSED faith=" + rel.id() + " patient=" + patient.getName() + " reason=FOUNDER_VAMPIRE");
            save();
            return "FAILED: " + rel.name() + " will not cure " + condition + " — it is a vampire's church, founded by one of the blood. Its rite runs the other way.";
        }
        if (standing == VampireChurchMath.RiteStanding.SUSPENDED_LEADER) {
            data.addEvent(now + "|CURE_REFUSED faith=" + rel.id() + " patient=" + patient.getName() + " reason=LEADER_VAMPIRE");
            save();
            return "FAILED: The churches of " + holderFactionLabel(temple) + " do not cure while "
                    + holderLeaderName(temple) + "'s kind rules them.";
        }
        CureMath.Posture posture = CureMath.posture(rel.tenets());
        if (posture == CureMath.Posture.REFUSE) {
            data.addEvent(now + "|CURE_REFUSED faith=" + rel.id() + " patient=" + patient.getName()
                    + " (faith will not cure; the asking was reported)");
            save();
            return "FAILED: " + rel.name() + " will not cure " + condition + " — its tenets embrace death and undeath."
                    + " Its priests may report that you asked.";
        }
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return "FAILED: no priest of this faith is present — the officiant's faction must hold "
                    + rel.name() + " as its state faith, or a priest citizen of the faith must attend.";
        double amount = CureMath.cost(baseCureCost(required), posture,
                cfg().getDouble("cure.mission-multiplier", 0.5));
        if (amount > 0) {
            if (!vault.available()) return "FAILED: the rite's offering cannot be paid — no economy is available.";
            if (!vault.withdraw(patient.getUniqueId(), amount))
                return "FAILED: " + patient.getName() + " cannot pay the offering of " + fmt(amount) + ".";
        }
        double failChance = CureMath.failureChance(required, cfg().getDouble("cure.cathedral-failure-chance", 0.25));
        if (failChance > 0 && random.nextDouble() < failChance) {
            races.noteFailedCure(patient.getUniqueId());
            data.addEvent(now + "|CURE_FAILED faith=" + rel.id() + " patient=" + patient.getName() + " tier=" + required);
            save();
            return "FAILED: the rite fails — but the sun feels weaker on your skin, for a time."
                    + " The offering of " + fmt(amount) + " was given to the temple."
                    + depositOffering(temple, amount, patient.getUniqueId());
        }
        if (!races.cureCurableSubrace(patient.getUniqueId())) {
            if (amount > 0) vault.deposit(patient.getUniqueId(), amount); // refund — the curse would not lift
            return "FAILED: the rite could not lift the curse — the offering was returned.";
        }
        String depositNote = depositOffering(temple, amount, patient.getUniqueId());
        grantCurePrestige(temple, patient.getUniqueId(), now);
        // §F13.7 (R49): the cure is PROVISIONAL — CURED-UNCONFIRMED until the
        // confirmation pilgrimage is walked inside the deadline.
        markCuredUnconfirmed(PilgrimState.playerKey(patient.getUniqueId()), patient.getName(),
                rel.id(), temple.tier() + " of " + rel.name(), now, subrace);
        data.addEvent(now + "|CURE faith=" + rel.id() + " patient=" + patient.getName() + " subrace=" + subrace
                + " tier=" + required + " offering=" + fmt(amount) + " (PROVISIONAL — confirmation pilgrimage owed, §F13.7)");
        save();
        return "The rite is complete — " + patient.getName() + " is cured of " + condition + " at the "
                + temple.tier() + " of " + rel.name() + ". Offering: " + fmt(amount) + "." + depositNote
                + " §6The cure is PROVISIONAL: walk the confirmation pilgrimage to a holy site of "
                + rel.name() + " within " + cfg().getLong("pilgrimage.confirmation-deadline-days", 30)
                + " days, or the " + condition + " returns — in stages (§F13.7).";
    }

    /**
     * THE citizen-aliveness refusal (pre-deploy audit PD-1/PD-2/
     * PD-3): the GUI pickers have always enumerated only LIVING
     * citizens (ParityRules.citizenAlive — state not DEAD/QUIT),
     * but the manager acts never checked, so by text a DEAD or
     * QUIT citizen could be cured, blessed, or dispatched on
     * pilgrimage. The refusal now lives HERE, once, and every
     * citizen act — performCureOnCitizen, performBlessingOnCitizen,
     * citizenSendGate, sendCitizenPilgrimage — refuses through it.
     * Returns null when the citizen may be acted on.
     */
    private String citizenAliveRefusal(NpcsHook.CitizenInfo c, String cname) {
        if (c == null || c.alive()) return null;
        return "DEAD".equals(c.state())
                ? "FAILED: " + cname + " is dead — the dead cannot be cured, blessed, or sent on pilgrimage."
                : "FAILED: " + cname + " has quit the faction — one who has quit cannot be cured, blessed, or sent on pilgrimage.";
    }

    /**
     * The cure rite for an NPC citizen patient (1.2.18: EITHER curable
     * subrace — the citizen record's subrace field names it, and
     * clearing that field strips whichever curse it carried).
     * Design choices (1.1.0):
     * citizens have no recorded vampire-onset, so they are treated as
     * ESTABLISHED — a TEMPLE-tier rite is always required — and there is
     * NO failure roll for citizens. Citizens have no Vault account, so
     * the OFFICIANT pays the offering. A citizen whose own faith
     * embraces UNDEATH/DEATH refuses the rite outright; a faithless
     * citizen adopts the curing faith on success.
     */
    public String performCureOnCitizen(Player officiant, UUID citizenId) {
        if (officiant == null || citizenId == null) return "FAILED: an officiant and a citizen are required.";
        if (!npcs.available()) return "FAILED: citizen cure is unavailable — ArgutusNpcs is not present.";
        NpcsHook.CitizenInfo citizen = npcs.citizenById(citizenId);
        if (citizen == null) return "FAILED: no such citizen.";
        String cname = citizen.name() == null || citizen.name().isEmpty() ? citizenId.toString() : citizen.name();
        String aliveRefusal = citizenAliveRefusal(citizen, cname); // PD-1: the dead/quit cannot be cured (both legs)
        if (aliveRefusal != null) return aliveRefusal;
        String subrace = citizen.curableSubrace();
        if (subrace.isEmpty())
            return "FAILED: " + cname + " is not a vampire or a werewolf (or the citizen record carries no subrace).";
        String condition = CureMath.conditionDisplay(subrace);
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Location patientLoc = npcs.citizenLocation(citizenId);
        if (patientLoc == null) patientLoc = officiant.getLocation(); // unlocated citizen: the officiant's temple stands in
        Temple temple = nearestTemple(patientLoc, radius);
        if (temple == null) return "FAILED: no temple is near " + cname
                + " — the rite must be performed at a temple (within " + (int) radius + " blocks).";
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return offRefusal;
        String required = CureMath.TEMPLE; // citizens: established age, TEMPLE tier (see javadoc)
        if (CureMath.tierRank(temple.tier()) < CureMath.tierRank(required))
            return "FAILED: a citizen's " + condition + " requires a " + required + " (this is a " + temple.tier() + ").";
        Religion rel = religion(temple.religionId());
        if (rel == null) return "FAILED: this temple's faith is unknown.";
        long now = System.currentTimeMillis();
        // §F14.1 gates (a) + (b) — the same composition, the same order as the player rite.
        VampireChurchMath.RiteStanding standing = cureStanding(temple);
        if (standing == VampireChurchMath.RiteStanding.BESTOWS) {
            data.addEvent(now + "|CURE_REFUSED faith=" + rel.id() + " citizen=" + cname + " reason=FOUNDER_VAMPIRE");
            save();
            return "FAILED: " + rel.name() + " will not cure " + condition + " — it is a vampire's church, founded by one of the blood. Its rite runs the other way.";
        }
        if (standing == VampireChurchMath.RiteStanding.SUSPENDED_LEADER) {
            data.addEvent(now + "|CURE_REFUSED faith=" + rel.id() + " citizen=" + cname + " reason=LEADER_VAMPIRE");
            save();
            return "FAILED: The churches of " + holderFactionLabel(temple) + " do not cure while "
                    + holderLeaderName(temple) + "'s kind rules them.";
        }
        CureMath.Posture posture = CureMath.posture(rel.tenets());
        if (posture == CureMath.Posture.REFUSE) {
            data.addEvent(now + "|CURE_REFUSED faith=" + rel.id() + " citizen=" + cname
                    + " (faith will not cure; the asking was reported)");
            save();
            return "FAILED: " + rel.name() + " will not cure " + condition + " — its tenets embrace death and undeath."
                    + " Its priests may report that you asked.";
        }
        // Citizen willingness: a citizen of an UNDEATH/DEATH faith refuses the rite.
        String ownFaith = faithOfNpc(citizenId);
        Religion ownRel = ownFaith.isEmpty() ? null : religion(ownFaith);
        if (ownRel != null && CureMath.posture(ownRel.tenets()) == CureMath.Posture.REFUSE)
            return "FAILED: " + cname + " refuses the rite — their own faith (" + ownRel.name() + ") embraces the condition.";
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return "FAILED: no priest of this faith is present — the officiant's faction must hold "
                    + rel.name() + " as its state faith, or a priest citizen of the faith must attend.";
        double amount = CureMath.cost(baseCureCost(required), posture,
                cfg().getDouble("cure.mission-multiplier", 0.5));
        if (amount > 0) {
            if (!vault.available()) return "FAILED: the rite's offering cannot be paid — no economy is available.";
            if (!vault.withdraw(officiant.getUniqueId(), amount))
                return "FAILED: citizens cannot pay — you, the officiant, must cover the offering of " + fmt(amount) + ".";
        }
        if (!npcs.setCitizenSubrace(citizenId, "")) {
            if (amount > 0) vault.deposit(officiant.getUniqueId(), amount); // refund — record would not update
            return "FAILED: the rite could not lift the curse — the citizen's record could not be updated, and your offering was returned.";
        }
        // §F13.7 split step: HALF the cure's drift step lands at the rite (the
        // remainder waits on the confirmation pilgrimage). This replaces the
        // 1.1.0 instant adoption for faithless citizens — the step IS the road.
        addCureDriftStep(citizenId, temple.religionId(), 50.0);
        markCuredUnconfirmed(PilgrimState.citizenKey(citizenId), cname,
                rel.id(), temple.tier() + " of " + rel.name(), now, subrace);
        String depositNote = depositOffering(temple, amount, officiant.getUniqueId());
        grantCurePrestige(temple, citizenId, now);
        data.addEvent(now + "|CURE_CITIZEN faith=" + rel.id() + " citizen=" + cname + " subrace=" + subrace
                + " tier=" + required + " offering=" + fmt(amount) + " paid-by-officiant"
                + " (PROVISIONAL — confirmation pilgrimage owed, §F13.7)");
        save();
        return "The rite is complete — " + cname + " is cured of " + condition + " at the " + temple.tier()
                + " of " + rel.name() + ". Offering: " + fmt(amount) + " (paid by you, the officiant — citizens hold no coin)."
                + depositNote + " The cure is PROVISIONAL until the confirmation pilgrimage is walked (§F13.7).";
    }

    // ------------------------------------------------------------ cure quotes (1.2.7, GUI-flow L1)
    // The Cure panel and its confirm screen must print the EXACT
    // offering before any money moves. A quote replays the
    // pre-charge gates of performCure / performCureOnCitizen —
    // temple, tier sufficiency, posture, priest presence — and
    // computes the amount through the same CureMath.cost +
    // baseCureCost the rite charges, so the printed figure IS the
    // charged figure. refusal != null means the rite cannot be
    // performed (and why); the balance check itself stays at
    // perform time, where the manager re-runs every gate anyway.

    /** A cure quote: refusal (null when performable), the exact offering, the rite's shape, and who pays. */
    public record CureQuote(String refusal, double amount, String requiredTier, String templeTier,
                            String faithName, boolean officiantPays, String subrace) {
        static CureQuote refused(String why) { return new CureQuote(why, 0, "", "", "", false, ""); }
        /** 1.2.18 convenience for pre-1.2.18 callers/tests: a quote with no named subrace. */
        public CureQuote(String refusal, double amount, String requiredTier, String templeTier,
                         String faithName, boolean officiantPays) {
            this(refusal, amount, requiredTier, templeTier, faithName, officiantPays, "");
        }
    }

    /** Quote for curing a PLAYER patient (the patient pays), mirroring performCure's pre-charge gates. */
    public CureQuote cureQuote(Player officiant, Player patient) {
        if (officiant == null || patient == null) return CureQuote.refused("an officiant and a patient are required.");
        if (!races.available()) return CureQuote.refused("the cure rite is unavailable — ArgutusRaces is not present.");
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Temple temple = nearestTemple(patient.getLocation(), radius);
        if (temple == null) return CureQuote.refused("no temple is near " + patient.getName()
                + " — the rite must be performed at a temple (within " + (int) radius + " blocks).");
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return CureQuote.refused(offRefusal.replaceFirst("^FAILED: ", ""));
        String subrace = races.curableSubraceOf(patient.getUniqueId());
        if (subrace.isEmpty())
            return CureQuote.refused(patient.getName() + " carries no curable subrace — they are not a vampire or a werewolf.");
        String condition = CureMath.conditionDisplay(subrace);
        long now = System.currentTimeMillis();
        long since = races.curableSubraceSinceMillis(patient.getUniqueId(), subrace);
        long age = since > 0 ? now - since : now;
        String required = CureMath.tierForAge(age,
                cfg().getLong("cure.fresh-days", 1) * 86_400_000L,
                cfg().getLong("cure.established-days", 30) * 86_400_000L);
        if (CureMath.tierRank(temple.tier()) < CureMath.tierRank(required))
            return CureQuote.refused("this " + condition + " is too old — it requires a " + required
                    + " (this is a " + temple.tier() + ").");
        Religion rel = religion(temple.religionId());
        if (rel == null) return CureQuote.refused("this temple's faith is unknown.");
        // §F14.1: the quote reads the same standing the rite runs.
        VampireChurchMath.RiteStanding standing = cureStanding(temple);
        if (standing == VampireChurchMath.RiteStanding.BESTOWS)
            return CureQuote.refused(rel.name() + " will not cure " + condition + " — it is a vampire's church, founded by one of the blood. Its rite runs the other way.");
        if (standing == VampireChurchMath.RiteStanding.SUSPENDED_LEADER)
            return CureQuote.refused("The churches of " + holderFactionLabel(temple) + " do not cure while "
                    + holderLeaderName(temple) + "'s kind rules them.");
        CureMath.Posture posture = CureMath.posture(rel.tenets());
        if (posture == CureMath.Posture.REFUSE)
            return CureQuote.refused(rel.name() + " will not cure " + condition + " — its tenets embrace death and undeath.");
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return CureQuote.refused("no priest of this faith is present — the officiant's faction must hold "
                    + rel.name() + " as its state faith, or a priest citizen of the faith must attend.");
        double amount = CureMath.cost(baseCureCost(required), posture,
                cfg().getDouble("cure.mission-multiplier", 0.5));
        return new CureQuote(null, amount, required, temple.tier(), rel.name(), false, subrace);
    }

    /** Quote for curing a CITIZEN patient (the officiant pays), mirroring performCureOnCitizen's pre-charge gates. */
    public CureQuote cureQuoteCitizen(Player officiant, UUID citizenId) {
        if (officiant == null || citizenId == null) return CureQuote.refused("an officiant and a citizen are required.");
        if (!npcs.available()) return CureQuote.refused("citizen cure is unavailable — ArgutusNpcs is not present.");
        NpcsHook.CitizenInfo citizen = npcs.citizenById(citizenId);
        if (citizen == null) return CureQuote.refused("no such citizen.");
        String cname = citizen.name() == null || citizen.name().isEmpty() ? citizenId.toString() : citizen.name();
        String aliveRefusal = citizenAliveRefusal(citizen, cname);
        if (aliveRefusal != null) return CureQuote.refused(aliveRefusal.replaceFirst("^FAILED: ", ""));
        String subrace = citizen.curableSubrace();
        if (subrace.isEmpty())
            return CureQuote.refused(cname + " is not a vampire or a werewolf (or the citizen record carries no subrace).");
        String condition = CureMath.conditionDisplay(subrace);
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Location patientLoc = npcs.citizenLocation(citizenId);
        if (patientLoc == null) patientLoc = officiant.getLocation();
        Temple temple = nearestTemple(patientLoc, radius);
        if (temple == null) return CureQuote.refused("no temple is near " + cname
                + " — the rite must be performed at a temple (within " + (int) radius + " blocks).");
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return CureQuote.refused(offRefusal.replaceFirst("^FAILED: ", ""));
        String required = CureMath.TEMPLE; // citizens: established age, TEMPLE tier (as performCureOnCitizen)
        if (CureMath.tierRank(temple.tier()) < CureMath.tierRank(required))
            return CureQuote.refused("a citizen's " + condition + " requires a " + required + " (this is a " + temple.tier() + ").");
        Religion rel = religion(temple.religionId());
        if (rel == null) return CureQuote.refused("this temple's faith is unknown.");
        // §F14.1: the quote reads the same standing the rite runs.
        VampireChurchMath.RiteStanding standing = cureStanding(temple);
        if (standing == VampireChurchMath.RiteStanding.BESTOWS)
            return CureQuote.refused(rel.name() + " will not cure " + condition + " — it is a vampire's church, founded by one of the blood. Its rite runs the other way.");
        if (standing == VampireChurchMath.RiteStanding.SUSPENDED_LEADER)
            return CureQuote.refused("The churches of " + holderFactionLabel(temple) + " do not cure while "
                    + holderLeaderName(temple) + "'s kind rules them.");
        CureMath.Posture posture = CureMath.posture(rel.tenets());
        if (posture == CureMath.Posture.REFUSE)
            return CureQuote.refused(rel.name() + " will not cure " + condition + " — its tenets embrace death and undeath.");
        String ownFaith = faithOfNpc(citizenId);
        Religion ownRel = ownFaith.isEmpty() ? null : religion(ownFaith);
        if (ownRel != null && CureMath.posture(ownRel.tenets()) == CureMath.Posture.REFUSE)
            return CureQuote.refused(cname + " refuses the rite — their own faith (" + ownRel.name() + ") embraces the condition.");
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return CureQuote.refused("no priest of this faith is present — the officiant's faction must hold "
                    + rel.name() + " as its state faith, or a priest citizen of the faith must attend.");
        double amount = CureMath.cost(baseCureCost(required), posture,
                cfg().getDouble("cure.mission-multiplier", 0.5));
        return new CureQuote(null, amount, required, temple.tier(), rel.name(), true, subrace);
    }

    // ------------------------------------------------------------ affiliation (§F6)

    /** A player's declared faith (§F6: voluntary, self-declared), "" when none.
     * Fix wave: in registry mode this is a load-fresh shared read (§3.2). */
    public String playerFaithOf(UUID playerId) {
        if (playerId == null) return "";
        refreshPlayer(playerId);
        return data.playerFaith.getOrDefault(playerId, "");
    }

    /**
     * Declare (or leave) a personal faith. §F13.9: a pilgrimage declared
     * under the old faith lapses at conversion. §F13.7: declaring a
     * DIFFERENT faith before confirming lapses the pending confirmation
     * (the relapse clock keeps running — the cure stays provisional).
     */
    public String setPlayerFaith(Player p, String religionId) {
        if (p == null) return "FAILED: no player";
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        String target = religionId == null ? "" : religionId;
        if (!target.isEmpty() && religion(target) == null) return "FAILED: unknown religion " + target;
        // PARITY (1.2.3, audit V-12): a declared faith must be
        // CHOOSABLE (ParityRules) — the GUI Declare page has always
        // hidden cults and inactive faiths; the text leg could
        // declare either. A cult is a state imposition, not a §F6
        // affiliation; an inactive faith is closed.
        if (!target.isEmpty()) {
            Religion rel = religion(target);
            if (rel != null && !ParityRules.choosable(rel.isCult(), rel.active()))
                return rel.isCult()
                        ? "FAILED: a Cult of the State is a state imposition, not a declared faith (§F6)."
                        : "FAILED: " + target + " is not an active religion.";
        }
        String old = playerFaithOf(p.getUniqueId());
        if (target.equals(old)) return "OK: your faith is already " + (target.isEmpty() ? "<none>" : religionName(target));
        PilgrimState st = data.pilgrimOrCreate(PilgrimState.playerKey(p.getUniqueId()));
        st.setDisplayName(p.getName());
        if (st.active() && !st.faith().equals(target)) {
            st.clearJourney();
            data.addEvent(System.currentTimeMillis() + "|PILGRIMAGE_LAPSED pilgrim=" + p.getName() + " reason=conversion (§F13.9)");
        }
        if ("UNCONFIRMED".equals(st.cureState()) && !target.equals(st.cureFaith())) {
            st.setConfirmationLapsed(true);
            data.addEvent(System.currentTimeMillis() + "|CONFIRMATION_LAPSED pilgrim=" + p.getName()
                    + " (declared " + (target.isEmpty() ? "no faith" : target) + " before confirming, §F13.7)");
        }
        if (target.isEmpty()) data.playerFaith.remove(p.getUniqueId());
        else data.playerFaith.put(p.getUniqueId(), target);
        save();
        return "OK: your declared faith is now " + (target.isEmpty() ? "<none>" : religionName(target));
    }

    // ------------------------------------------------------------ pilgrimage (§F13)

    private long pgLong(String key, long def) { return cfg().getLong("pilgrimage." + key, def); }
    private double pgDouble(String key, double def) { return cfg().getDouble("pilgrimage." + key, def); }
    private int pgInt(String key, int def) { return cfg().getInt("pilgrimage." + key, def); }

    /** The relic fact for a temple (§F13.2): Artifacts hook first, admin registry fallback. */
    public String relicFaithAt(Temple t) {
        if (t == null) return "";
        String fromHook = artifacts.relicFaithAt(t.id(), t.locRef());
        if (!fromHook.isEmpty()) return fromHook;
        return data.relicTemples.getOrDefault(t.id(), "");
    }

    public boolean hasRelic(Temple t) {
        // 1.2.11: relicFaithAt probes the Artifacts hook reflectively —
        // ask ONCE (destinationsFor calls this per temple).
        String relicFaith = relicFaithAt(t);
        return !relicFaith.isEmpty() && relicFaith.equals(t.religionId());
    }

    /** §F13.9 similarity test between two faiths (schism kinship OR tenet overlap of the smaller set). */
    public boolean similarFaiths(String a, String b) {
        Religion ra = religion(a), rb = religion(b);
        if (ra == null || rb == null) return a != null && a.equals(b);
        return PilgrimageMath.similar(ra.id(), ra.parentId(), ra.tenets(), rb.id(), rb.parentId(), rb.tenets(),
                pgDouble("similarity-tenet-overlap", 0.75));
    }

    /** Valid destinations for a faith (§F13.2): holy sites + relic temples of that faith.
     * Fix wave (audit S4 / JC-6): in registry mode the destination set is built from the
     * SHARED holy-site list filtered to THIS server's sites (RegistryMath.destinationsFor
     * over the shared record — the other world's sites are never declare targets here),
     * unioned with this world's relic temples of the faith as before. Local-only mode
     * keeps the exact 1.2.12 local-temple scan. */
    public List<Temple> destinationsFor(String faithId) {
        List<Temple> out = new ArrayList<>();
        if (faithId == null || faithId.isEmpty()) return out;
        if (registryActive) {
            Religion rel = religion(faithId);
            if (rel != null) {
                Set<UUID> seen = new HashSet<>();
                for (HolySiteRef ref : RegistryMath.destinationsFor(rel.holySites(), serverId)) {
                    try {
                        Temple t = data.temples.get(UUID.fromString(ref.templeId()));
                        if (t != null && t.religionId().equals(faithId) && seen.add(t.id())) out.add(t);
                    } catch (IllegalArgumentException ignored) { /* a malformed ref names no local temple */ }
                }
                for (Temple t : data.temples.values())
                    if (t.religionId().equals(faithId) && hasRelic(t) && seen.add(t.id())) out.add(t);
                return out;
            }
        }
        for (Temple t : data.temples.values())
            if (PilgrimageMath.destinationEligible(t.religionId(), faithId, t.tier(), t.holySite(), hasRelic(t)))
                out.add(t);
        return out;
    }

    /** JC-6 display leg (fix wave): the faith's shared holy sites, world-marked — the
     * full list reads identically on both servers; the other world's sites are shown
     * as that world's, never offered as declare targets from here. */
    public List<String> sharedHolySiteLines(String religionId) {
        List<String> out = new ArrayList<>();
        if (!registryActive || religionId == null) return out;
        Religion rel = religion(religionId);
        if (rel == null) return out;
        for (HolySiteRef ref : rel.holySites())
            out.add("Holy site (" + ref.kind() + ") — world: " + ref.server() + (ref.server().equals(serverId) ? " (this world)" : " (another world — display only, not a declare target from here)"));
        return out;
    }

    /** Find a destination by temple UUID string or by a name fragment (tier + faith name / locRef). */
    public Temple findDestination(String faithId, String query) {
        if (query == null) return null;
        String q = query.trim().toLowerCase();
        for (Temple t : destinationsFor(faithId)) {
            if (t.id().toString().equalsIgnoreCase(query)) return t;
            String label = (t.tier() + " of " + religionName(t.religionId()) + " " + t.locRef()).toLowerCase();
            if (label.contains(q)) return t;
        }
        return null;
    }

    /** Fix wave: PLAYER pilgrim records are load-fresh shared reads in registry mode
     * (this is also where the JC-7 hop-lapse judges); citizen records stay local (JC-1). */
    public PilgrimState pilgrimState(String key) {
        if (key != null && key.startsWith("P:")) {
            PilgrimState probe = data.pilgrim(key);
            UUID pid = probe != null ? probe.personId() : parsePlayerKey(key);
            if (pid != null) refreshPlayer(pid);
        }
        return data.pilgrim(key);
    }

    private static UUID parsePlayerKey(String key) {
        try { return UUID.fromString(key.substring(2)); } catch (RuntimeException e) { return null; }
    }

    /**
     * The pilgrim record field set (1.2.6, full audit FA-03): ONE
     * provider for the hub Pilgrimage page's record item and
     * /faith pilgrimage record — RecordFormat.pilgrimRecordLines
     * over this manager's name resolution (declared faith as name
     * AND id; the blessing's faith named), so the cure state, the
     * certainty multiplier and every other field print
     * identically on both legs.
     */
    public List<String> pilgrimRecordLines(UUID playerId) {
        String faith = playerFaithOf(playerId);
        PilgrimState st = pilgrimState(PilgrimState.playerKey(playerId));
        String declared = faith.isEmpty() ? "<none>" : religionName(faith) + " (" + faith + ")";
        String blessingFaithName = st == null ? "" : religionName(st.blessingFaith());
        return RecordFormat.pilgrimRecordLines(st, declared, blessingFaithName, System.currentTimeMillis());
    }

    /** Nearest temple of the given faith to a location within the pilgrimage temple radius (the home altar). */
    public Temple nearestTempleOfFaith(Location loc, String faithId) {
        double radius = pgDouble("temple-radius", 16);
        Temple best = null; double bestD = Double.MAX_VALUE;
        if (loc == null || loc.getWorld() == null) return null;
        for (Temple t : data.temples.values()) {
            if (!t.religionId().equals(faithId)) continue;
            if (t.interdicted()) continue; // §F18.2 INTERDICT: suspended churches host no rites (§F13 home-temple reads included)
            Location tl = NpcsHook.parseLocRef(t.locRef());
            if (tl == null || tl.getWorld() == null || !tl.getWorld().equals(loc.getWorld())) continue;
            double d = tl.distance(loc);
            if (d <= radius && d < bestD) { bestD = d; best = t; }
        }
        return best;
    }

    private static double straightLine(Temple a, Temple b) {
        Location la = NpcsHook.parseLocRef(a.locRef()), lb = NpcsHook.parseLocRef(b.locRef());
        if (la == null || lb == null || la.getWorld() == null || !la.getWorld().equals(lb.getWorld()))
            return -1; // different worlds / unlocated: distance cannot be proven — treated as failing the gate
        return la.distance(lb);
    }

    /**
     * The departure rite (§F13.3): declare at a home temple of the
     * pilgrim's declared faith. dest2 != null = grand circuit (§F13.14,
     * both stops relic temples, per-leg distance). Returns a
     * player-facing result string.
     */
    public String declarePilgrimage(Player p, Temple dest, Temple dest2) {
        if (p == null || dest == null) return "FAILED: a pilgrim and a destination are required.";
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        String faith = playerFaithOf(p.getUniqueId());
        if (faith.isEmpty()) return "FAILED: you have declared no faith (§F6) — the faithless cannot pilgrimage. Declare one with /faith join <id>.";
        PilgrimState st = data.pilgrimOrCreate(PilgrimState.playerKey(p.getUniqueId()));
        st.setDisplayName(p.getName());
        Temple home = nearestTempleOfFaith(p.getLocation(), faith);
        if (home == null) return "FAILED: kneel at a temple of " + religionName(faith)
                + " to declare — the road begins at your local altar (within " + (int) pgDouble("temple-radius", 16) + " blocks).";
        boolean circuit = dest2 != null;
        // Confirmation detection (§F13.7): unconfirmed cure + destination of the CURING faith.
        boolean confirmation = "UNCONFIRMED".equals(st.cureState()) && !st.confirmationLapsed()
                && faith.equals(st.cureFaith()) && dest.religionId().equals(st.cureFaith());
        long now = System.currentTimeMillis();
        boolean firstEver = st.completions() == 0 && st.circuitCompletions() == 0;
        if (!PilgrimageMath.mayDeclare(st.active(), st.cooldownUntil(), now, confirmation && firstEver))
            return st.active() ? "FAILED: you already walk a pilgrimage — one at a time (§F13.1). Abandon it first if the road has changed."
                    : "FAILED: the pilgrimage cooldown runs until " + new java.util.Date(st.cooldownUntil()) + " (§F13.6).";
        String err = validateDestination(home, dest, faith, circuit ? "first" : null);
        if (err != null) return err;
        if (circuit) {
            if (!hasRelic(dest) || !hasRelic(dest2))
                return "FAILED: a grand circuit chains two RELIC temples (§F13.14) — both stops must house a relic of your faith.";
            err = validateDestination(dest, dest2, faith, "second");
            if (err != null) return err;
            if (dest.id().equals(dest2.id())) return "FAILED: a circuit visits TWO relic temples, not the same one twice.";
        }
        var f = factions.available() ? factions.factionOf(p.getUniqueId()) : null;
        st.setStatus("ACTIVE"); st.setFaith(faith); st.setHomeTempleId(home.id());
        st.setDestTempleId(dest.id()); st.setDest2TempleId(circuit ? dest2.id() : null);
        st.setHomeFactionId(f == null ? null : f.id());
        st.setDepartedAt(now); st.setLeg(0); st.setCircuit(circuit); st.setConfirmation(confirmation);
        st.setRiteDoneFirstLeg(false); st.setProtectionVoided(false);
        data.addEvent(now + "|PILGRIMAGE_DECLARED pilgrim=" + p.getName() + " faith=" + faith
                + " dest=" + dest.tier() + "@" + dest.locRef() + (circuit ? " circuit+" + dest2.locRef() : "")
                + (confirmation ? " CONFIRMATION" : ""));
        save();
        return "The road is declared: " + religionName(faith) + " — from this altar to the " + dest.tier()
                + " at " + dest.locRef() + (circuit ? ", then on to the " + dest2.tier() + " at " + dest2.locRef() + " (GRAND CIRCUIT)" : "")
                + ". Walk it honestly — fast travel voids the journey (R50)."
                + (confirmation ? " §6This road CONFIRMS your cure." : "");
    }

    private String validateDestination(Temple from, Temple dest, String faith, String legLabel) {
        if (!PilgrimageMath.destinationEligible(dest.religionId(), faith, dest.tier(), dest.holySite(), hasRelic(dest)))
            return "FAILED: that is not a holy site or relic temple of " + religionName(faith) + " (§F13.2).";
        double d = straightLine(from, dest);
        double min = pgDouble("min-distance", 600);
        if (!PilgrimageMath.distanceOk(d, min, from.id().equals(dest.id())))
            return "FAILED: the " + (legLabel == null ? "" : legLabel + " ") + "road is too short — "
                    + (d < 0 ? "the distance cannot be proven (different worlds)" : (int) d + " blocks")
                    + " of the required " + (int) min + ". The road is the rite (§F13.3).";
        return null;
    }

    /** Abandon: free and unpunished (§F13.1). Also the admin/RCON lapse override (§F13.11). */
    public String abandonPilgrimage(String key, String reason) {
        if (key != null && key.startsWith("P:")) { String refusal = sharedRefusal(); if (refusal != null) return refusal; }
        PilgrimState st = data.pilgrim(key);
        if (st == null || !st.active()) return "FAILED: no active pilgrimage.";
        st.clearJourney();
        data.addEvent(System.currentTimeMillis() + "|PILGRIMAGE_LAPSED pilgrim=" + st.displayName() + " reason=" + reason);
        save();
        return "OK: the pilgrimage has lapsed (" + reason + "). No penalty; the road may be declared again.";
    }

    /** Honest-travel void (R50) / death lapse (§F13.3): no cooldown either way. */
    public void lapsePilgrimage(String key, String reason) {
        if (key != null && key.startsWith("P:") && sharedRefusal() != null) { plugin.getLogger().warning("PILGRIMAGE LAPSE REFUSED key=" + key + " — shared registry unavailable (degraded mode, §F15 §10)."); return; }
        PilgrimState st = data.pilgrim(key);
        if (st == null || !st.active()) return;
        st.clearJourney();
        data.addEvent(System.currentTimeMillis() + "|PILGRIMAGE_LAPSED pilgrim=" + st.displayName() + " reason=" + reason);
        save();
    }

    /**
     * The rite at the current destination's altar (§F13.5). offering < 0
     * = the configured player default. Re-validates the destination
     * (a relic at its CURRENT home; a lost site fails the rite honestly
     * and lapses the pilgrimage with NO cooldown).
     */
    public String performRite(Player p, double offering) {
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        PilgrimState st = data.pilgrim(PilgrimState.playerKey(p.getUniqueId()));
        if (st == null || !"ACTIVE".equals(st.status())) return "FAILED: you walk no pilgrimage awaiting a rite.";
        Temple dest = data.temples.get(st.currentDest());
        long now = System.currentTimeMillis();
        if (dest == null || !PilgrimageMath.destinationEligible(dest.religionId(), st.faith(), dest.tier(), dest.holySite(), hasRelic(dest))) {
            st.clearJourney();
            data.addEvent(now + "|PILGRIMAGE_LAPSED pilgrim=" + p.getName() + " reason=destination-lost (§F13.5, no cooldown)");
            save();
            return "The destination is lost — temple destroyed, rededicated, or its relic gone. The pilgrimage lapses at the door with NO cooldown: the road was walked; the failure was the world's (§F13.5).";
        }
        Location dl = NpcsHook.parseLocRef(dest.locRef());
        if (dl == null || dl.getWorld() == null || !dl.getWorld().equals(p.getWorld())
                || dl.distance(p.getLocation()) > pgDouble("temple-radius", 16))
            return "FAILED: you are not at the destination altar (the " + dest.tier() + " at " + dest.locRef() + ").";
        Temple home = data.temples.get(st.homeTempleId());
        Temple legFrom = st.circuit() && st.leg() == 1 ? data.temples.get(st.destTempleId()) : home;
        if (legFrom != null) {
            String err = validateDestination(legFrom, dest, st.faith(), null);
            if (err != null) return err + " (re-checked at the rite, §F13.3)";
        }
        double amount = offering < 0 ? pgDouble("offering-player-default", 25) : offering;
        if (amount > 0) {
            if (!vault.available()) return "FAILED: the offering cannot be paid — no economy is available.";
            if (!vault.withdraw(p.getUniqueId(), amount))
                return "FAILED: you cannot pay the offering of " + fmt(amount) + " (offer 0 is always allowed — the journey is the cost).";
            depositOffering(dest, amount, p.getUniqueId());
        }
        dest.addPilgrimTraffic(1);
        data.addEvent(now + "|PILGRIMAGE_RITE pilgrim=" + p.getName() + " at " + dest.tier() + "@" + dest.locRef()
                + " offering=" + fmt(amount) + (st.circuit() ? " leg=" + (st.leg() + 1) : ""));
        if (st.circuit() && st.leg() == 0) {
            st.setLeg(1); st.setRiteDoneFirstLeg(true);
            save();
            return "The first rite is done — the saint has been visited. The road again: on to the "
                    + data.temples.get(st.dest2TempleId()).tier() + " at " + data.temples.get(st.dest2TempleId()).locRef()
                    + ", and then HOME — a pilgrimage completes on return (§F13.6).";
        }
        st.setStatus("RITE_DONE"); st.setRiteAt(now);
        save();
        return "The rite is complete at the " + dest.tier() + " of " + religionName(st.faith())
                + ". Now go home and live differently: close the pilgrimage by entering your home faction's land, "
                + "or kneel at a home altar and close it (§F13.6, R48 — both are law).";
    }

    /** R48 auto close-out: called by the movement listener when a RITE_DONE pilgrim enters home-faction land. */
    public void tryHomeLandClose(Player p) {
        PilgrimState st = data.pilgrim(PilgrimState.playerKey(p.getUniqueId()));
        if (st == null || !"RITE_DONE".equals(st.status())) return;
        if (!factions.available()) return;
        var owner = factions.claimOwnerAt(p.getLocation());
        if (owner == null) return;
        if (owner.id().equals(st.homeFactionId())) closePilgrimage(p);
    }

    /** The kneel-at-home close-out (R48): at any temple of the pilgrim's faith after the rite. */
    public String closePilgrimage(Player p) {
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        PilgrimState st = data.pilgrim(PilgrimState.playerKey(p.getUniqueId()));
        if (st == null || !"RITE_DONE".equals(st.status()))
            return "FAILED: no completed rite awaits a close-out — finish the road first (§F13.5).";
        String name = p.getName();
        applyCompletion(st, System.currentTimeMillis());
        save();
        return "The pilgrimage is COMPLETE — " + name + " has come home from the road (§F13.6). "
                + "It is announced to the world (R51) and entered in your pilgrim record.";
    }

    /** Shared completion effects (§F13.6 + §F13.14 + confirmation §F13.7). Mutates state; caller saves. */
    private void applyCompletion(PilgrimState st, long now) {
        Temple dest = data.temples.get(st.destTempleId());
        Temple dest2 = st.dest2TempleId() == null ? null : data.temples.get(st.dest2TempleId());
        boolean circuit = st.circuit();
        boolean confirmation = st.confirmation();
        String faith = st.faith();
        st.setCompletions(st.completions() + 1);
        if (circuit) st.setCircuitCompletions(st.circuitCompletions() + 1);
        if (dest != null) st.visited().add(dest.id().toString());
        if (dest2 != null) st.visited().add(dest2.id().toString());
        // Certainty + inspiration (§F13.6; circuit scales per §F13.14).
        double cMult = circuit ? pgDouble("circuit-certainty-mult", 0.35) : pgDouble("certainty-susceptibility-mult", 0.5);
        long cDays = circuit ? pgLong("circuit-certainty-days", 150) : pgLong("certainty-days", 90);
        st.setCertaintyMult(cMult); st.setCertaintyUntil(now + cDays * 86_400_000L);
        st.setInspirationMult(circuit ? pgDouble("circuit-inspiration-mult", 1.5) : 1.0);
        st.setInspirationUntil(now + pgLong("inspiration-days", 14) * 86_400_000L);
        st.setCooldownUntil(now + pgLong("cooldown-days", 30) * 86_400_000L);
        // Crown ledger seam (§F13.6): ONE event class, counted inside the caps.
        int weight = circuit ? pgInt("circuit-ledger-weight", 2) : 1;
        UUID homeFaction = st.homeFactionId();
        if (homeFaction != null && PilgrimageMath.countsForLedger(st.lastCountedAt(), now,
                pgLong("ledger-window-days", 90) * 86_400_000L,
                countedForFaction(homeFaction, now), pgInt("ledger-faction-cap", 10), weight)) {
            data.pilgrimageLedger.add(homeFaction + "|" + st.key() + "|" + weight + "|" + now);
            st.setLastCountedAt(now);
        }
        // Confirmation (§F13.7): halts any relapse in progress, remainder lands.
        String confirmNote = "";
        if (confirmation && "UNCONFIRMED".equals(st.cureState())) {
            int stage = Math.max(st.relapseStage(),
                    PilgrimageMath.relapseStageAt(st.cureAt(), now, pgLong("confirmation-deadline-days", 30),
                            pgLong("relapse-stage-days", 7), pgInt("relapse-stages", 4)));
            if (PilgrimageMath.confirmationHaltsRelapse(stage, pgInt("relapse-stages", 4))) {
                st.setCureState("CONFIRMED");
                st.setCureSiteName(dest == null ? "" : dest.tier() + " at " + dest.locRef());
                st.setRelapseStage(0); st.setRelapseToldStage(0);
                if (st.citizen()) addCureDriftStep(st.personId(), st.cureFaith(), 50.0); // the remainder lands in full
                confirmNote = " THE CURE IS CONFIRMED — cured at " + st.cureTempleName()
                        + ", confirmed at " + st.cureSiteName() + ".";
                data.addEvent(now + "|CURE_CONFIRMED pilgrim=" + st.displayName() + " " + confirmNote.trim());
            }
        }
        // Theater (R51): bridge post + Gazette entry — Tyler's carve-out.
        String siteNames = (dest == null ? "a holy site" : "the " + dest.tier() + " of " + religionName(faith) + " at " + dest.locRef())
                + (dest2 == null ? "" : " and the " + dest2.tier() + " at " + dest2.locRef());
        String line = "PILGRIMAGE COMPLETE: " + st.displayName() + " returned from " + siteNames
                + " — departed " + new java.util.Date(st.departedAt()) + ", returned " + new java.util.Date(now)
                + (circuit ? " (GRAND CIRCUIT)" : "") + "." + confirmNote;
        data.theater.add(line);
        data.addEvent(now + "|" + line);
        if (st.citizen() && homeFaction != null) data.citizenCompletions.add(homeFaction + "|" + now);
        st.clearJourney();
    }

    private int countedForFaction(UUID factionId, long now) {
        long period = pgLong("ledger-period-days", 30) * 86_400_000L;
        int n = 0;
        for (String e : data.pilgrimageLedger) {
            String[] parts = e.split("\\|", -1);
            if (parts.length != 4 || !parts[0].equals(factionId.toString())) continue;
            try {
                if (now - Long.parseLong(parts[3]) < period) n += Integer.parseInt(parts[2]);
            } catch (NumberFormatException ignored) {}
        }
        return n;
    }

    // ------------------------------------------------------------ citizen pilgrims (§F13.4)

    public String citizenPolicy(UUID factionId) {
        return factionId == null ? "LEADER" : data.citizenPilgrimagePolicy.getOrDefault(factionId, "LEADER");
    }

    public void setCitizenPolicy(UUID factionId, String policy) {
        if (factionId == null || policy == null) return;
        String p = policy.trim().toUpperCase();
        if (!p.equals("OPEN") && !p.equals("LEADER") && !p.equals("CLOSED")) return;
        data.citizenPilgrimagePolicy.put(factionId, p);
        save();
    }

    private int citizenConcurrent(UUID factionId) {
        int n = 0;
        for (PilgrimState s : data.pilgrims.values())
            if (s.citizen() && s.active() && factionId.equals(s.homeFactionId())) n++;
        return n;
    }

    private int citizenCompletionsInPeriod(UUID factionId, long now) {
        long period = pgLong("citizen-period-days", 30) * 86_400_000L;
        int n = 0;
        for (String e : data.citizenCompletions) {
            String[] parts = e.split("\\|", -1);
            if (parts.length == 2 && parts[0].equals(factionId.toString())) {
                try { if (now - Long.parseLong(parts[1]) < period) n++; } catch (NumberFormatException ignored) {}
            }
        }
        return n;
    }

    /**
     * The dispatchable-citizen set (1.2.6, full audit FA-05): a
     * faction's living, faith-holding, not-on-the-road citizens —
     * ParityRules.sendableCitizen over the NPCs census. ONE
     * enumeration for the hub's Send picker and the /faith
     * pilgrimage send tab completion; pre-1.2.6 the picker lived
     * in the hub alone while completion offered every citizen on
     * the server, most of whom the dispatch gate must refuse.
     */
    public List<NpcsHook.CitizenInfo> sendableCitizens(UUID factionId) {
        List<NpcsHook.CitizenInfo> out = new ArrayList<>();
        if (factionId == null || !npcs.available()) return out;
        for (var c : npcs.citizens()) {
            PilgrimState st = pilgrimState(PilgrimState.citizenKey(c.id()));
            if (ParityRules.sendableCitizen(c.alive(), c.ownerFactionId(), factionId,
                    !faithOfNpc(c.id()).isEmpty(), st != null && st.active()))
                out.add(c);
        }
        return out;
    }

    /**
     * The §F13.10 dispatch gate, shared by BOTH caller surfaces —
     * /faith pilgrimage send and the hub's Send-a-Citizen flow call
     * this exact method before sendCitizenPilgrimage (INTERFACE
     * LAW: one gate, both legs; audit V-14 — pre-1.2.3 the text
     * caller enforced nothing, so under the default LEADER policy
     * any player could dispatch any faction's citizens). The rule
     * is ParityRules.maySendCitizen over live state; the manager
     * itself still refuses CLOSED and owns the §F13.4 caps, and
     * the §F13.7 auto-grant path (citizenConfirmationDaily) calls
     * sendCitizenPilgrimage directly — it is the faction's own
     * standing order, not a player surface. Returns null when the
     * dispatch may proceed, else the refusal line.
     */
    public String citizenSendGate(Player sender, UUID citizenId) {
        if (sender == null || citizenId == null) return "FAILED: a sender and a citizen are required.";
        if (!npcs.available()) return "FAILED: ArgutusNpcs is not present.";
        NpcsHook.CitizenInfo c = npcs.citizenById(citizenId);
        if (c == null) return "FAILED: no such citizen.";
        String cname = c.name() == null || c.name().isEmpty() ? citizenId.toString() : c.name();
        String aliveRefusal = citizenAliveRefusal(c, cname); // PD-3: the dead/quit cannot be dispatched (both legs call this gate)
        if (aliveRefusal != null) return aliveRefusal;
        UUID citizenFaction = c.ownerFactionId();
        FactionsHook.FactionInfo f = factions.available() ? factions.factionOf(sender.getUniqueId()) : null;
        boolean sameFaction = citizenFaction != null && f != null && citizenFaction.equals(f.id());
        boolean leader = f != null && f.leader() != null && f.leader().equals(sender.getUniqueId());
        String policy = citizenPolicy(citizenFaction);
        if (ParityRules.maySendCitizen(policy, sameFaction, leader)) return null;
        if (!sameFaction)
            return "FAILED: " + cname + " is not your faction's citizen — a faction sends only its own (§F13.10).";
        if ("CLOSED".equals(policy))
            return "FAILED: your faction's citizen-pilgrimage policy is CLOSED (§F13.10).";
        return "FAILED: your faction's citizen-pilgrimage policy is LEADER — only the faction leader may send a citizen on pilgrimage (§F13.10).";
    }

    /**
     * Send a citizen on pilgrimage (the grant act — §F13.4's request
     * family is granted here until the /npc requests surface carries
     * the Faith request kind; the Director/faction-policy gate is
     * enforced by the caller surface via citizenSendGate — both
     * player surfaces call it, §F13.10). Caps enforced (§F13.4).
     */
    public String sendCitizenPilgrimage(UUID citizenId, Temple dest, Temple dest2) {
        if (!npcs.available()) return "FAILED: ArgutusNpcs is not present.";
        NpcsHook.CitizenInfo c = npcs.citizenById(citizenId);
        if (c == null) return "FAILED: no such citizen.";
        String cname = c.name() == null || c.name().isEmpty() ? citizenId.toString() : c.name();
        String aliveRefusal = citizenAliveRefusal(c, cname); // PD-3: the act itself refuses too — the §F13.7 auto-grant path calls this directly
        if (aliveRefusal != null) return aliveRefusal;
        String faith = faithOfNpc(citizenId);
        if (faith.isEmpty()) return "FAILED: " + cname + " has no faith — the faithless cannot pilgrimage.";
        if (c.ownerFactionId() == null) return "FAILED: " + cname + " belongs to no faction.";
        if ("CLOSED".equals(citizenPolicy(c.ownerFactionId())))
            return "FAILED: the faction's citizen-pilgrimage policy is CLOSED (§F13.10).";
        PilgrimState st = data.pilgrimOrCreate(PilgrimState.citizenKey(citizenId));
        st.setDisplayName(cname);
        if (st.active()) return "FAILED: " + cname + " is already on the road.";
        if (citizenConcurrent(c.ownerFactionId()) >= pgInt("citizen-concurrent-cap", 3))
            return "FAILED: the faction already has " + pgInt("citizen-concurrent-cap", 3) + " citizens on the road (cap, §F13.4).";
        long now = System.currentTimeMillis();
        if (citizenCompletionsInPeriod(c.ownerFactionId(), now) >= pgInt("citizen-period-cap", 6))
            return "FAILED: the faction's citizen completions are capped for this period (§F13.4).";
        // Home temple: the faction's temple of the citizen's faith nearest the citizen.
        Temple home = null;
        Location cl = npcs.citizenLocation(citizenId);
        for (Temple t : data.templesOfFactionAndFaith(c.ownerFactionId(), faith)) if (home == null) home = t;
        if (home == null) return "FAILED: the faction holds no temple of " + religionName(faith) + " for " + cname + " to depart from.";
        String err = validateDestination(home, dest, faith, null);
        if (err != null) return err;
        boolean circuit = dest2 != null;
        if (circuit) {
            if (!hasRelic(dest) || !hasRelic(dest2)) return "FAILED: a grand circuit chains two RELIC temples (§F13.14).";
            err = validateDestination(dest, dest2, faith, "second");
            if (err != null) return err;
        }
        boolean confirmation = "UNCONFIRMED".equals(st.cureState()) && !st.confirmationLapsed()
                && faith.equals(st.cureFaith()) && dest.religionId().equals(st.cureFaith());
        double dist = Math.max(0, straightLine(home, dest));
        int outDays = PilgrimageMath.transitDays(dist, pgDouble("citizen-blocks-per-day", 500));
        int backDays = outDays;
        if (circuit) {
            double leg2 = Math.max(0, straightLine(dest, dest2));
            double homeLeg = Math.max(0, straightLine(dest2, home));
            outDays += PilgrimageMath.transitDays(leg2, pgDouble("citizen-blocks-per-day", 500));
            backDays = PilgrimageMath.transitDays(homeLeg, pgDouble("citizen-blocks-per-day", 500));
        }
        st.setStatus("ACTIVE"); st.setFaith(faith); st.setHomeTempleId(home.id());
        st.setDestTempleId(dest.id()); st.setDest2TempleId(circuit ? dest2.id() : null);
        st.setHomeFactionId(c.ownerFactionId()); st.setDepartedAt(now);
        st.setCircuit(circuit); st.setConfirmation(confirmation); st.setProtectionVoided(false);
        st.setCitizenPhase("OUTBOUND");
        st.setCitizenDepartDay(LocalDate.now(ZoneId.of(cfg().getString("timezone", "America/Detroit"))).toEpochDay());
        st.setCitizenOutboundDays(outDays); st.setCitizenReturnDays(backDays); st.setCitizenRiteDone(false);
        // Theater (R51): a party's departure is NEWS.
        data.theater.add("PILGRIMS DEPART: " + cname + " of " + religionName(faith) + " walks to the "
                + dest.tier() + " at " + dest.locRef() + (circuit ? ", then the " + dest2.tier() + " at " + dest2.locRef() + " (GRAND CIRCUIT)" : "")
                + " — the desk stands empty until they return (§F13.4).");
        data.addEvent(now + "|CITIZEN_PILGRIMAGE_DEPART citizen=" + cname + " faith=" + faith + " dest=" + dest.locRef());
        save();
        return "OK: " + cname + " departs on pilgrimage to the " + dest.tier() + " of " + religionName(faith)
                + " (" + outDays + "d out, " + pgLong("stay-days", 1) + "d stay, " + backDays + "d home).";
    }

    /** Daily advance of citizen journeys (§F13.4/§F13.5): transit → stay (rite) → return → completion on RETURN. */
    private void citizenPilgrimageDaily(long now) {
        long today = LocalDate.now(ZoneId.of(cfg().getString("timezone", "America/Detroit"))).toEpochDay();
        int stayDays = (int) pgLong("stay-days", 1);
        List<PilgrimState> snapshot = new ArrayList<>(data.pilgrims.values());
        for (PilgrimState st : snapshot) {
            if (!st.citizen() || !"ACTIVE".equals(st.status()) || st.citizenPhase().isEmpty()) continue;
            long elapsed = today - st.citizenDepartDay();
            PilgrimageMath.CitizenPhase phase = PilgrimageMath.citizenPhase(elapsed,
                    st.citizenOutboundDays(), stayDays, st.citizenReturnDays());
            if (phase == PilgrimageMath.CitizenPhase.STAY && !st.citizenRiteDone()) {
                Temple dest = data.temples.get(st.currentDest());
                if (dest == null || !PilgrimageMath.destinationEligible(dest.religionId(), st.faith(), dest.tier(), dest.holySite(), hasRelic(dest))) {
                    // Destination lost mid-road (§F13.5): lapses at the door, no cooldown; the citizen walks home uncompleted.
                    data.theater.add("PILGRIM RETURNS UNCOMPLETED: " + st.displayName() + " found the destination lost and came home (§F13.5).");
                    data.addEvent(now + "|CITIZEN_PILGRIMAGE_LAPSED citizen=" + st.displayName() + " reason=destination-lost");
                    st.clearJourney();
                    continue;
                }
                // The rite: offering from the citizen's purse rails — citizens hold no
                // Vault purse in Faith's store, so the offering is recorded as the
                // temple's due under §F13.5's purse rules (never refused for poverty).
                dest.addPilgrimTraffic(1);
                st.setCitizenRiteDone(true);
                if (st.circuit() && st.leg() == 0) { st.setLeg(1); st.setCitizenRiteDone(false); }
                data.addEvent(now + "|CITIZEN_PILGRIMAGE_RITE citizen=" + st.displayName() + " at " + dest.tier() + "@" + dest.locRef()
                        + " offering=" + fmt(pgDouble("offering-citizen", 10)) + " (purse rules, §F13.5)");
            }
            if (phase == PilgrimageMath.CitizenPhase.DONE) {
                String name = st.displayName();
                applyCompletion(st, now);
                data.addEvent(now + "|CITIZEN_PILGRIMAGE_HOME citizen=" + name);
            } else {
                st.setCitizenPhase(phase.name());
            }
        }
    }

    /** §F13.7: a cured citizen's confirmation request is the family's highest priority — auto-granted on the daily cycle unless policy is CLOSED. */
    private void citizenConfirmationDaily(long now) {
        if (!npcs.available()) return;
        // 1.2.11: destinationsFor scans every temple (and probes the
        // relic hook per temple) — resolve it ONCE per curing faith
        // for the whole pass instead of once per unconfirmed citizen.
        // Temple/relic state cannot change during this pass, so the
        // cached lists are the same lists each call would rebuild.
        Map<String, List<Temple>> destinationsByFaith = new HashMap<>();
        for (PilgrimState st : new ArrayList<>(data.pilgrims.values())) {
            if (!st.citizen() || !"UNCONFIRMED".equals(st.cureState()) || st.confirmationLapsed() || st.active()) continue;
            UUID cid = st.personId(); if (cid == null) continue;
            NpcsHook.CitizenInfo c = npcs.citizenById(cid);
            if (c == null || c.ownerFactionId() == null) continue;
            if ("CLOSED".equals(citizenPolicy(c.ownerFactionId()))) continue;
            // Destination: any eligible site of the curing faith meeting the distance rule from a home temple.
            List<Temple> homeTemples = data.templesOfFactionAndFaith(c.ownerFactionId(), st.cureFaith());
            Temple home = homeTemples.isEmpty() ? null : homeTemples.get(0);
            if (home == null) continue;
            for (Temple dest : destinationsByFaith.computeIfAbsent(st.cureFaith(), this::destinationsFor)) {
                if (validateDestination(home, dest, st.cureFaith(), null) == null) {
                    sendCitizenPilgrimage(cid, dest, null);
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------ cure confirmation + R49 relapse (§F13.7)

    /** Set by BOTH cure rites on success: the cure is PROVISIONAL from this instant. 1.2.18: the cured subrace is stamped on the record — the relapse restores THAT subrace. */
    private void markCuredUnconfirmed(String key, String displayName, String cureFaith, String templeName, long now, String curedSubrace) {
        PilgrimState st = data.pilgrimOrCreate(key);
        st.setDisplayName(displayName);
        st.setCuredSubrace(CureMath.normalizeSubrace(curedSubrace));
        st.setCureState("UNCONFIRMED"); st.setCureFaith(cureFaith); st.setCureTempleName(templeName);
        st.setCureSiteName(""); st.setCureAt(now);
        st.setRelapseStage(0); st.setRelapseToldStage(0); st.setConfirmationLapsed(false);
    }

    /** The cure's drift step, delivered in halves (§F13.7): progress points toward the curing faith (100 = conversion, FaithCoreMath). */
    private void addCureDriftStep(UUID citizenId, String cureFaith, double points) {
        if (citizenId == null || cureFaith == null || cureFaith.isEmpty()) return;
        String current = data.citizenFaith.getOrDefault(citizenId, "");
        if (cureFaith.equals(current)) return;
        String prog = data.driftProgress.getOrDefault(citizenId, cureFaith + "|0");
        String[] parts = prog.split("\\|", 2);
        double p = (parts.length == 2 && parts[0].equals(cureFaith)) ? parseD(parts[1]) : 0;
        p += points;
        if (FaithCoreMath.driftConverts(p)) {
            data.citizenFaith.put(citizenId, cureFaith);
            data.driftProgress.remove(citizenId);
        } else {
            data.driftProgress.put(citizenId, cureFaith + "|" + p);
        }
    }

    public String cureStateOf(UUID playerId) {
        PilgrimState st = playerId == null ? null : pilgrimState(PilgrimState.playerKey(playerId));
        return st == null ? "NONE" : st.cureState();
    }

    /**
     * 1.2.18: WHICH curable subrace a player's cure lifted ("" when no
     * cure is recorded): VAMPIRE | WEREWOLF. A cured record stamped
     * before 1.2.18 carries no stamp and reads VAMPIRE — every cure
     * before 1.2.18 was a vampire cure. Additive seam for Races (its
     * relapse traits key on the subrace that is returning).
     */
    public String curedSubraceOf(UUID playerId) {
        PilgrimState st = playerId == null ? null : pilgrimState(PilgrimState.playerKey(playerId));
        if (st == null || "NONE".equals(st.cureState())) return "";
        String n = CureMath.normalizeSubrace(st.curedSubrace());
        return n.isEmpty() ? CureMath.VAMPIRE : n;
    }

    /**
     * The R49 staged relapse, on the daily cycle: deadline → one stage
     * per relapse-stage-days → FULL RELAPSE restores the subrace that
     * was cured (VAMPIRE before 1.2.18; VAMPIRE or WEREWOLF since —
     * the record's cured-subrace stamp decides, blank = VAMPIRE) and
     * lands in the matching *_AGAIN state (players via the Races
     * seam; citizens via the NPCs subrace field).
     * Each stage is recorded and TOLD to the person.
     */
    private void relapseDaily(long now) {
        long deadlineDays = pgLong("confirmation-deadline-days", 30);
        long stageDays = pgLong("relapse-stage-days", 7);
        int maxStages = pgInt("relapse-stages", 4);
        for (PilgrimState st : new ArrayList<>(data.pilgrims.values())) {
            if (!"UNCONFIRMED".equals(st.cureState())) continue;
            int stage = PilgrimageMath.relapseStageAt(st.cureAt(), now, deadlineDays, stageDays, maxStages);
            if (stage <= st.relapseStage()) continue;
            st.setRelapseStage(stage);
            String stageName = PilgrimageMath.relapseStageName(stage);
            data.addEvent(now + "|RELAPSE_STAGE pilgrim=" + st.displayName() + " stage=" + stage + " " + stageName + " (§F13.7 R49)");
            String curedSubrace = CureMath.normalizeSubrace(st.curedSubrace());
            if (curedSubrace.isEmpty()) curedSubrace = CureMath.VAMPIRE; // pre-1.2.18 record: every cure was a vampire cure
            String condition = CureMath.conditionDisplay(curedSubrace);
            tellPilgrim(st, "§c[Faith] The unconfirmed cure fails further: " + stageName
                    + " (stage " + stage + " of " + maxStages + "). "
                    + (stage < maxStages ? "The road is still there — complete the confirmation pilgrimage and the cure re-seals."
                                         : "The " + condition + " has returned in full. Only a fresh cure starts over."));
            st.setRelapseToldStage(stage);
            if (stage >= maxStages) {
                st.setCureState(CureMath.relapseStateFor(curedSubrace));
                UUID id = st.personId();
                if (id != null && st.citizen()) {
                    if (npcs.available()) npcs.setCitizenSubrace(id, curedSubrace);
                } else if (id != null) {
                    boolean restored = races.restoreCurableSubrace(id, curedSubrace);
                    if (!restored) plugin.getLogger().warning("FULL RELAPSE for " + st.displayName()
                            + ": ArgutusRaces does not expose a restore seam for " + curedSubrace + " — the subrace restore is pending the Races seam (§F13.7).");
                    data.addEvent(now + "|FULL_RELAPSE pilgrim=" + st.displayName() + " subrace=" + curedSubrace + " racesRestore=" + restored);
                }
            }
        }
    }

    /** Tell the person (players live; citizens are recorded on their sheet via the event log + record view). */
    private void tellPilgrim(PilgrimState st, String message) {
        if (st.citizen()) return;
        UUID id = st.personId();
        if (id == null) return;
        Player p = plugin.getServer().getPlayer(id);
        if (p != null) p.sendMessage(message);
    }

    // ------------------------------------------------------------ pilgrim protection (§F13.8)

    public boolean isActivePilgrim(UUID playerId) {
        PilgrimState st = playerId == null ? null : pilgrimState(PilgrimState.playerKey(playerId));
        return st != null && st.active();
    }

    /** Protection class for the ledger: PROTECTED / COMBATANT / ORDINARY (PilgrimageMath). */
    public String protectionOf(UUID playerId, boolean escort) {
        PilgrimState st = playerId == null ? null : pilgrimState(PilgrimState.playerKey(playerId));
        return PilgrimageMath.protection(st != null && st.active(),
                st != null && st.protectionVoided(), escort).name();
    }

    /** A pilgrim's own act voids their protection from that act onward (§F13.8). */
    public void notePilgrimAct(UUID playerId, String act, boolean selfDefense) {
        PilgrimState st = playerId == null ? null : data.pilgrim(PilgrimState.playerKey(playerId));
        if (st == null || !st.active()) return;
        Religion rel = religion(st.faith());
        boolean warTenet = rel != null && rel.tenets().stream().anyMatch(t -> "WAR".equalsIgnoreCase(t));
        if (PilgrimageMath.voidsProtection(act, warTenet, selfDefense)) {
            st.setProtectionVoided(true);
            data.addEvent(System.currentTimeMillis() + "|PILGRIM_PROTECTION_VOIDED pilgrim=" + st.displayName() + " act=" + act);
            save();
        }
    }

    /**
     * PILGRIM KILL (§F13.8): ledgered at kill-atrocity-mult × the §13.1
     * civilian-kill value AND fed to Faith's persecution ledger against
     * the victim's faith. Called by Factions/NPCs when an ACTIVE,
     * unvoided pilgrim is killed. Returns the atrocity value applied.
     */
    public double recordPilgrimKill(UUID victimPlayerId, UUID killerFactionId, double civilianKillValue) {
        PilgrimState st = victimPlayerId == null ? null : data.pilgrim(PilgrimState.playerKey(victimPlayerId));
        if (st == null || !st.active() || st.protectionVoided() || killerFactionId == null) return 0;
        double value = PilgrimageMath.pilgrimKillAtrocity(civilianKillValue, pgDouble("kill-atrocity-mult", 2.0));
        recordPersecution(st.faith(), killerFactionId, pgDouble("kill-persecution-points", 25));
        data.addEvent(System.currentTimeMillis() + "|PILGRIM_KILL victim=" + st.displayName() + " faith=" + st.faith()
                + " byFaction=" + killerFactionId + " atrocity=" + fmt(value) + " (2x class, §F13.8)");
        lapsePilgrimage(st.key(), "slain on the road (§F13.8)");
        save();
        return value;
    }

    // ------------------------------------------------------------ blessing (Races SPEC Door 3 — Faith-owned)

    /**
     * The BLESSING rite for a player: officiated at a temple of a willing
     * faith (cure-rite rails — priest present, offering INTO the temple),
     * the recipient pays. While it holds, accidental vampirism cannot
     * take root at all (transmission chance 0 — Races reads
     * blessingActive). Renewal resets the clock.
     */
    public String performBlessing(Player officiant, Player recipient) {
        if (officiant == null || recipient == null) return "FAILED: an officiant and a recipient are required.";
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Temple temple = nearestTemple(recipient.getLocation(), radius);
        if (temple == null) return "FAILED: no temple is near " + recipient.getName() + " — the blessing is given at a temple.";
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return offRefusal;
        Religion rel = religion(temple.religionId());
        if (rel == null) return "FAILED: this temple's faith is unknown.";
        // §F14.4: the blessing under vampire law — founder gate,
        // then leader gate, then posture (the cure's order). A
        // removed/suspended rite never touches money. Blessings
        // already granted are NOT revoked by this law.
        String blessGate = blessingGateRefusal(temple, rel, recipient.getName(), null);
        if (blessGate != null) return blessGate;
        if (CureMath.posture(rel.tenets()) == CureMath.Posture.REFUSE)
            return "FAILED: " + rel.name() + " will not bless against the sickness — its tenets embrace death and undeath.";
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return "FAILED: no priest of this faith is present — the officiant's faction must hold "
                    + rel.name() + " as its state faith, or a priest citizen of the faith must attend.";
        double amount = cfg().getDouble("blessing.offering", 25);
        if (amount > 0) {
            if (!vault.available()) return "FAILED: the rite's offering cannot be paid — no economy is available.";
            if (!vault.withdraw(recipient.getUniqueId(), amount))
                return "FAILED: " + recipient.getName() + " cannot pay the blessing offering of " + fmt(amount) + ".";
        }
        String depositNote = depositOffering(temple, amount, recipient.getUniqueId());
        long now = System.currentTimeMillis();
        long until = PilgrimageMath.blessingUntil(now, cfg().getLong("blessing.days", 30));
        PilgrimState st = data.pilgrimOrCreate(PilgrimState.playerKey(recipient.getUniqueId()));
        st.setDisplayName(recipient.getName());
        st.setBlessingFaith(rel.id()); st.setBlessingUntil(until);
        races.setBlessedUntil(recipient.getUniqueId(), until); // optional Races-side mirror; Faith owns the state
        data.addEvent(now + "|BLESSING faith=" + rel.id() + " recipient=" + recipient.getName() + " until=" + until);
        save();
        return "The blessing of " + rel.name() + " rests on " + recipient.getName() + " — the sickness cannot take root "
                + "while it holds (until " + new java.util.Date(until) + "). The bite still harms; the blessing stops the sickness, not the bite."
                + " Offering: " + fmt(amount) + "." + depositNote;
    }

    /** The blessing rite for a citizen recipient: the OFFICIANT pays (citizens hold no Vault coin — cure rails). */
    public String performBlessingOnCitizen(Player officiant, UUID citizenId) {
        if (officiant == null || citizenId == null) return "FAILED: an officiant and a citizen are required.";
        if (!npcs.available()) return "FAILED: citizen blessing is unavailable — ArgutusNpcs is not present.";
        NpcsHook.CitizenInfo c = npcs.citizenById(citizenId);
        if (c == null) return "FAILED: no such citizen.";
        String cname = c.name() == null || c.name().isEmpty() ? citizenId.toString() : c.name();
        String aliveRefusal = citizenAliveRefusal(c, cname); // PD-2: the dead/quit cannot be blessed (both legs)
        if (aliveRefusal != null) return aliveRefusal;
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Location loc = npcs.citizenLocation(citizenId);
        if (loc == null) loc = officiant.getLocation();
        Temple temple = nearestTemple(loc, radius);
        if (temple == null) return "FAILED: no temple is near " + cname + " — the blessing is given at a temple.";
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return offRefusal;
        Religion rel = religion(temple.religionId());
        if (rel == null) return "FAILED: this temple's faith is unknown.";
        // §F14.4: the blessing under vampire law — the same gates as the player rite.
        String blessGate = blessingGateRefusal(temple, rel, null, cname);
        if (blessGate != null) return blessGate;
        if (CureMath.posture(rel.tenets()) == CureMath.Posture.REFUSE)
            return "FAILED: " + rel.name() + " will not bless against the sickness — its tenets embrace death and undeath.";
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return "FAILED: no priest of this faith is present.";
        double amount = cfg().getDouble("blessing.offering", 25);
        if (amount > 0) {
            if (!vault.available()) return "FAILED: the rite's offering cannot be paid — no economy is available.";
            if (!vault.withdraw(officiant.getUniqueId(), amount))
                return "FAILED: citizens cannot pay — you, the officiant, must cover the offering of " + fmt(amount) + ".";
        }
        String depositNote = depositOffering(temple, amount, officiant.getUniqueId());
        long now = System.currentTimeMillis();
        long until = PilgrimageMath.blessingUntil(now, cfg().getLong("blessing.days", 30));
        PilgrimState st = data.pilgrimOrCreate(PilgrimState.citizenKey(citizenId));
        st.setDisplayName(cname);
        st.setBlessingFaith(rel.id()); st.setBlessingUntil(until);
        data.addEvent(now + "|BLESSING_CITIZEN faith=" + rel.id() + " citizen=" + cname + " until=" + until);
        save();
        return "The blessing of " + rel.name() + " rests on " + cname + " until " + new java.util.Date(until)
                + " — the sickness cannot take root while it holds. Offering: " + fmt(amount) + " (paid by you, the officiant)." + depositNote;
    }

    /** THE transmission-check seam (Races SPEC Door 3): true while a player's blessing holds. */
    public boolean blessingActive(UUID playerId) {
        PilgrimState st = playerId == null ? null : pilgrimState(PilgrimState.playerKey(playerId));
        return st != null && PilgrimageMath.blessingActive(st.blessingUntil(), System.currentTimeMillis());
    }

    public boolean citizenBlessingActive(UUID citizenId) {
        PilgrimState st = citizenId == null ? null : data.pilgrim(PilgrimState.citizenKey(citizenId));
        return st != null && PilgrimageMath.blessingActive(st.blessingUntil(), System.currentTimeMillis());
    }

    public long blessingUntil(UUID playerId) {
        PilgrimState st = playerId == null ? null : pilgrimState(PilgrimState.playerKey(playerId));
        return st == null ? 0 : st.blessingUntil();
    }

    /**
     * The §F14.4 vampire-law gates on the blessing, shared by both
     * blessing methods: founder gate → leader gate, read from the
     * ONE blessing standing. Returns the refusal (and logs
     * BLESSING_REFUSED), or null when the rite may proceed to the
     * posture check. Exactly one of playerName / citizenName is set.
     */
    private String blessingGateRefusal(Temple temple, Religion rel, String playerName, String citizenName) {
        VampireChurchMath.BlessingStanding standing = blessingStanding(temple);
        String who = playerName != null ? "recipient=" + playerName : "citizen=" + citizenName;
        long now = System.currentTimeMillis();
        if (standing == VampireChurchMath.BlessingStanding.REMOVED_FOUNDER) {
            data.addEvent(now + "|BLESSING_REFUSED faith=" + rel.id() + " " + who + " reason=FOUNDER_VAMPIRE");
            save();
            return "FAILED: " + rel.name() + " does not bless against the sickness — it is a vampire's church, founded by one of the blood. Its blessing runs the other way.";
        }
        if (standing == VampireChurchMath.BlessingStanding.SUSPENDED_LEADER) {
            data.addEvent(now + "|BLESSING_REFUSED faith=" + rel.id() + " " + who + " reason=LEADER_VAMPIRE");
            save();
            return "FAILED: The churches of " + holderFactionLabel(temple) + " do not bless against the sickness while "
                    + holderLeaderName(temple) + "'s kind rules them.";
        }
        return null;
    }

    // ------------------------------------------------------------ bestowal (§F14.3, 1.2.12)

    /** A standing bestowal offer (the TurningOffer shape): recipient -> officiant, temple, faith, amount, 60s expiry. Faith-side state; the grant flows through Races' one door at accept. */
    public record PendingBestowal(UUID recipient, UUID officiant, UUID templeId, String faithId, double amount, long expiresAt) {}

    private final Map<UUID, PendingBestowal> pendingBestowals = new HashMap<>();

    /** The live pending offer for a recipient, or null — an expired offer is dropped and reads as none (expiry charges nothing, records nothing). */
    public PendingBestowal pendingBestowalFor(UUID recipientId) {
        if (recipientId == null) return null;
        PendingBestowal pb = pendingBestowals.get(recipientId);
        if (pb != null && !VampireChurchMath.pendingLive(pb.expiresAt(), System.currentTimeMillis())) {
            pendingBestowals.remove(recipientId);
            return null;
        }
        return pb;
    }

    /** The bestowal's offering (the panels print it before any click): the cure table's MISSION row, from the rite's own config block. */
    public double bestowalOffering() { return bestowalAmount(); }

    /** The bestowal's offering: the cure table's MISSION row, priced from the rite's own config block. */
    private double bestowalAmount() {
        return VampireChurchMath.bestowalCost(cfg().getDouble("bestowal.cost", 100),
                cfg().getDouble("bestowal.mission-multiplier", 0.5));
    }

    /** Non-vampire players and citizens within 32 blocks of the viewer (the Bestow panel / text list enumeration — the cure candidates, inverted). */
    public List<CureCandidate> bestowCandidates(Player viewer) {
        List<CureCandidate> out = new ArrayList<>();
        if (viewer == null || viewer.getWorld() == null) return out;
        double radius = 32;
        if (races.available()) {
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                if (p.getUniqueId().equals(viewer.getUniqueId())) continue;
                if (p.getWorld() == null || !p.getWorld().equals(viewer.getWorld())) continue;
                if (p.getLocation().distance(viewer.getLocation()) > radius) continue;
                if (!races.isVampire(p.getUniqueId()))
                    out.add(new CureCandidate(p.getName(), "PLAYER", p.getUniqueId(), null, ""));
            }
        }
        if (npcs.available()) {
            for (NpcsHook.CitizenInfo c : npcs.citizens()) {
                if (!c.alive() || c.carriesCurableSubrace()) continue; // 1.2.18: a werewolf citizen is no bestowal candidate either — one subrace slot
                Location cl = npcs.citizenLocation(c.id());
                if (cl == null || cl.getWorld() == null || !cl.getWorld().equals(viewer.getWorld())) continue;
                if (cl.distance(viewer.getLocation()) > radius) continue;
                String nm = c.name() == null || c.name().isEmpty() ? c.id().toString() : c.name();
                out.add(new CureCandidate(nm, "CITIZEN", null, c.id(), c.race() == null ? "" : c.race()));
            }
        }
        return out;
    }

    /**
     * Offer the gift to a PLAYER recipient (§F14.3 player flow):
     * the pre-checks run in the law's order — seam → temple envelope
     * → religion stamped → priest → officiant is of the blood →
     * recipient not already a vampire → base-race pre-check → no
     * open cure state → not blessed → quote — and a passing offer is
     * recorded as a pending bestowal and PROMPTED to the recipient
     * (hub confirm view + text accept/decline, one record). Nothing
     * is charged until acceptance.
     */
    public String offerBestowal(Player officiant, Player recipient) {
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        if (officiant == null || recipient == null) return "FAILED: an officiant and a recipient are required.";
        if (!races.available() || !races.bestowalSupported())
            return "FAILED: bestowal is unavailable — ArgutusRaces does not expose the bestowal seam (the cure gates and every other rite are unaffected).";
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Temple temple = nearestTemple(recipient.getLocation(), radius);
        if (temple == null) return "FAILED: no temple is near " + recipient.getName()
                + " — the rite must be performed at a temple (within " + (int) radius + " blocks).";
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return offRefusal;
        Religion rel = religion(temple.religionId());
        if (rel == null) return "FAILED: this temple's faith is unknown.";
        if (!vampireChurch(rel))
            return "FAILED: " + rel.name() + " is not a vampire's church — bestowal is offered only at temples of a vampire church.";
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return "FAILED: no priest of this faith is present — the officiant's faction must hold "
                    + rel.name() + " as its state faith, or a priest citizen of the faith must attend.";
        if (!races.isVampire(officiant.getUniqueId()))
            return "FAILED: only one of the blood can bestow — the officiant must be a vampire, standing as sire. A mortal priest of the faith can witness, but has no blood to give.";
        if (races.isVampire(recipient.getUniqueId()))
            return "FAILED: " + recipient.getName() + " is already a vampire.";
        if (races.isWerewolf(recipient.getUniqueId()))
            return "FAILED: " + recipient.getName() + " already carries the Werewolf subrace — the gift cannot take while another curse rides (cure it first).";
        Boolean hasRace = races.hasRace(recipient.getUniqueId());
        if (Boolean.FALSE.equals(hasRace))
            return "FAILED: " + recipient.getName() + " carries no base race — there is nothing for the gift to take root in.";
        PilgrimState st = data.pilgrim(PilgrimState.playerKey(recipient.getUniqueId()));
        if (st != null && VampireChurchMath.openCureState(st.cureState()))
            return "FAILED: " + recipient.getName() + " walks the road of an unconfirmed cure — that road must finish (or fail) before the gift can be offered.";
        if (blessingActive(recipient.getUniqueId()))
            return "FAILED: " + recipient.getName() + " is blessed against the sickness — the gift cannot take root while the blessing holds. It must lapse first.";
        double amount = bestowalAmount();
        long now = System.currentTimeMillis();
        pendingBestowals.put(recipient.getUniqueId(), new PendingBestowal(recipient.getUniqueId(),
                officiant.getUniqueId(), temple.id(), rel.id(), amount, now + 60_000L));
        String raceName = races.raceDisplayName(recipient.getUniqueId());
        String raceLabel = raceName == null || raceName.isEmpty() ? "your base race" : raceName;
        recipient.sendMessage("§5[Faith] The priest of " + rel.name() + " offers you the gift at the TEMPLE of "
                + rel.name() + " — vampirism, bestowed as a temple rite, the officiant standing as your sire.");
        recipient.sendMessage("§5[Faith] Becoming a vampire replaces your " + raceLabel
                + " skill with Summon Thrall for as long as you carry the subrace. The offering is " + fmt(amount)
                + ", paid by you only if you accept. Answer within 60 seconds: /faith bestow accept, or /faith bestow decline"
                + " (or open /faith). Declining costs nothing and is never held against you.");
        return "The offer is made — " + recipient.getName() + " has 60 seconds to accept the gift of " + rel.name()
                + ". Offering on acceptance: " + fmt(amount) + " (paid by " + recipient.getName() + ").";
    }

    /**
     * Accept a standing offer (§F14.3): charge the recipient first
     * (failure = the rite fails before any grant), then the Races
     * seam — seam false → FULL refund; seam true → the offering
     * deposits into the temple treasury and BESTOWAL is logged. A
     * bestowed vampire owes NO confirmation and NO relapse.
     */
    public String acceptBestowal(Player recipient) {
        if (recipient == null) return "FAILED: no player.";
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        PendingBestowal pb = pendingBestowalFor(recipient.getUniqueId());
        if (pb == null) return "FAILED: no bestowal offer stands for you (it may have lapsed — an expired offer charges nothing and records nothing).";
        pendingBestowals.remove(recipient.getUniqueId());
        Temple temple = data.temples.get(pb.templeId());
        Religion rel = religion(pb.faithId());
        String faithName = rel == null ? pb.faithId() : rel.name();
        if (pb.amount() > 0) {
            if (!vault.available()) return "FAILED: the rite's offering cannot be paid — no economy is available.";
            if (!vault.withdraw(recipient.getUniqueId(), pb.amount()))
                return "FAILED: you cannot pay the offering of " + fmt(pb.amount()) + " — the rite fails before any grant, and nothing is taken.";
        }
        if (!races.bestowVampire(recipient.getUniqueId(), pb.officiant())) {
            if (pb.amount() > 0) vault.deposit(recipient.getUniqueId(), pb.amount()); // full refund — the gift would not take root
            return "FAILED: the gift would not take root — the offering was returned in full.";
        }
        String depositNote = depositOffering(temple, pb.amount(), recipient.getUniqueId());
        String sireName = plugin.getServer().getOfflinePlayer(pb.officiant()).getName();
        if (sireName == null || sireName.isEmpty()) sireName = pb.officiant().toString();
        long now = System.currentTimeMillis();
        data.addEvent(now + "|BESTOWAL faith=" + pb.faithId() + " recipient=" + recipient.getName()
                + " sire=" + sireName + " temple=TEMPLE offering=" + fmt(pb.amount()));
        save();
        Player sire = plugin.getServer().getPlayer(pb.officiant());
        if (sire != null) sire.sendMessage("§5[Faith] " + recipient.getName() + " accepted the gift — you stand as their sire in the lineage of " + faithName + ".");
        return "The gift is given — you are a vampire of " + faithName + ", bestowed at its temple, your sire recorded in the lineage. Offering: "
                + fmt(pb.amount()) + "." + depositNote
                + " No road home is owed — a bestowal is a turning, not a cure (§F14.3). If the faith is to be yours, declare it: /faith join " + pb.faithId();
    }

    /** Decline a standing offer: the pending record dies, nothing is charged, nothing is recorded against the recipient — refusal is never punished. */
    public String declineBestowal(Player recipient) {
        if (recipient == null) return "FAILED: no player.";
        PendingBestowal pb = pendingBestowalFor(recipient.getUniqueId());
        if (pb == null) return "FAILED: no bestowal offer stands for you.";
        pendingBestowals.remove(recipient.getUniqueId());
        data.addEvent(System.currentTimeMillis() + "|BESTOWAL_DECLINED faith=" + pb.faithId() + " decliner=" + recipient.getName());
        save();
        return "You decline the gift of " + religionName(pb.faithId()) + ". Nothing is charged, and the refusal is never held against you.";
    }

    /**
     * Citizen bestowal eligibility, shared by the player surface, its
     * quote, and the NPC pass (§F14.3/§F14.7): returns null when the
     * citizen may be bestowed at this temple, else a bar code —
     * OPEN_CURE / BLESSED / MISSION. The willingness axis is the
     * cure's own, mirrored (VampireChurchMath).
     */
    private String citizenBestowalBar(UUID citizenId, Temple temple) {
        PilgrimState st = data.pilgrim(PilgrimState.citizenKey(citizenId));
        if (st != null && VampireChurchMath.openCureState(st.cureState())) return "OPEN_CURE";
        String ownFaith = faithOfNpc(citizenId);
        Religion ownRel = ownFaith.isEmpty() ? null : religion(ownFaith);
        CureMath.Posture ownPosture = ownRel == null ? CureMath.Posture.STANDARD : CureMath.posture(ownRel.tenets());
        return switch (VampireChurchMath.citizenBestowalWillingness(ownPosture,
                temple.religionId().equals(ownFaith), citizenBlessingActive(citizenId))) {
            case ACCEPTS -> null;
            case REFUSES_BLESSED -> "BLESSED";
            case REFUSES_MISSION -> "MISSION";
        };
    }

    /** A bestowal quote for a citizen (the text leg's arm-then-perform figure): refusal, or the exact offering. */
    public record BestowQuote(String refusal, double amount, String faithName) {
        static BestowQuote refused(String why) { return new BestowQuote(why, 0, ""); }
    }

    public BestowQuote bestowQuoteCitizen(Player officiant, UUID citizenId) {
        if (officiant == null || citizenId == null) return BestowQuote.refused("an officiant and a citizen are required.");
        if (!npcs.available()) return BestowQuote.refused("citizen bestowal is unavailable — ArgutusNpcs is not present.");
        NpcsHook.CitizenInfo citizen = npcs.citizenById(citizenId);
        if (citizen == null) return BestowQuote.refused("no such citizen.");
        String cname = citizen.name() == null || citizen.name().isEmpty() ? citizenId.toString() : citizen.name();
        String aliveRefusal = citizenAliveRefusal(citizen, cname);
        if (aliveRefusal != null) return BestowQuote.refused(aliveRefusal.replaceFirst("^FAILED: ", ""));
        if (citizen.vampire()) return BestowQuote.refused(cname + " is already a vampire.");
        if (citizen.werewolf()) return BestowQuote.refused(cname + " already carries the Werewolf subrace — the gift cannot take while another curse rides (cure it first).");
        if (!races.available()) return BestowQuote.refused("bestowal is unavailable — ArgutusRaces is not present (the officiant's blood cannot be read).");
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Location patientLoc = npcs.citizenLocation(citizenId);
        if (patientLoc == null) patientLoc = officiant.getLocation();
        Temple temple = nearestTemple(patientLoc, radius);
        if (temple == null) return BestowQuote.refused("no temple is near " + cname + " — the rite must be performed at a temple.");
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return BestowQuote.refused(offRefusal.replaceFirst("^FAILED: ", ""));
        if (!CureMath.tierAtLeast(temple.tier(), CureMath.TEMPLE))
            return BestowQuote.refused("a bestowal is a TEMPLE rite (this is a " + temple.tier() + ").");
        Religion rel = religion(temple.religionId());
        if (rel == null) return BestowQuote.refused("this temple's faith is unknown.");
        if (!vampireChurch(rel))
            return BestowQuote.refused(rel.name() + " is not a vampire's church — bestowal is offered only at temples of a vampire church.");
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return BestowQuote.refused("no priest of this faith is present.");
        if (!races.isVampire(officiant.getUniqueId()))
            return BestowQuote.refused("only one of the blood can bestow — the officiant must be a vampire, standing as sire.");
        String bar = citizenBestowalBar(citizenId, temple);
        if ("OPEN_CURE".equals(bar)) return BestowQuote.refused(cname + " walks the road of an unconfirmed cure — that road must finish (or fail) before the gift can be offered.");
        if ("BLESSED".equals(bar)) return BestowQuote.refused(cname + " is blessed against the sickness — the gift cannot take root while the blessing holds.");
        if ("MISSION".equals(bar)) return BestowQuote.refused(cname + " refuses the gift — their faith exists to cure this, not to bestow it.");
        return new BestowQuote(null, bestowalAmount(), rel.name());
    }

    /**
     * The bestowal rite for an NPC citizen (§F14.3 citizen flow):
     * performCureOnCitizen mirrored part for part — TEMPLE tier,
     * the OFFICIANT pays, an unlocated citizen stands at the
     * officiant's temple — with willingness inverted along the
     * cure's own axis. On success the citizen takes the FULL drift
     * step toward the bestowing faith at the rite (100 points: a
     * bestowal has no road home and no second delivery point).
     */
    public String performBestowalOnCitizen(Player officiant, UUID citizenId) {
        if (officiant == null || citizenId == null) return "FAILED: an officiant and a citizen are required.";
        if (!npcs.available()) return "FAILED: citizen bestowal is unavailable — ArgutusNpcs is not present.";
        NpcsHook.CitizenInfo citizen = npcs.citizenById(citizenId);
        if (citizen == null) return "FAILED: no such citizen.";
        String cname = citizen.name() == null || citizen.name().isEmpty() ? citizenId.toString() : citizen.name();
        String aliveRefusal = citizenAliveRefusal(citizen, cname);
        if (aliveRefusal != null) return aliveRefusal;
        if (citizen.vampire()) return "FAILED: " + cname + " is already a vampire.";
        if (citizen.werewolf()) return "FAILED: " + cname + " already carries the Werewolf subrace — the gift cannot take while another curse rides (cure it first).";
        if (citizen.werewolf()) return "FAILED: " + cname + " already carries the Werewolf subrace — the gift cannot take while another curse rides (cure it first).";
        if (!races.available()) return "FAILED: bestowal is unavailable — ArgutusRaces is not present (the officiant's blood cannot be read).";
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Location patientLoc = npcs.citizenLocation(citizenId);
        if (patientLoc == null) patientLoc = officiant.getLocation(); // unlocated citizen: the officiant's temple stands in
        Temple temple = nearestTemple(patientLoc, radius);
        if (temple == null) return "FAILED: no temple is near " + cname
                + " — the rite must be performed at a temple (within " + (int) radius + " blocks).";
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return offRefusal;
        if (!CureMath.tierAtLeast(temple.tier(), CureMath.TEMPLE))
            return "FAILED: a bestowal is a TEMPLE rite (this is a " + temple.tier() + ").";
        Religion rel = religion(temple.religionId());
        if (rel == null) return "FAILED: this temple's faith is unknown.";
        if (!vampireChurch(rel))
            return "FAILED: " + rel.name() + " is not a vampire's church — bestowal is offered only at temples of a vampire church.";
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return "FAILED: no priest of this faith is present — the officiant's faction must hold "
                    + rel.name() + " as its state faith, or a priest citizen of the faith must attend.";
        if (!races.isVampire(officiant.getUniqueId()))
            return "FAILED: only one of the blood can bestow — the officiant must be a vampire, standing as sire.";
        String bar = citizenBestowalBar(citizenId, temple);
        if ("OPEN_CURE".equals(bar))
            return "FAILED: " + cname + " walks the road of an unconfirmed cure — that road must finish (or fail) before the gift can be offered.";
        if ("BLESSED".equals(bar))
            return "FAILED: " + cname + " is blessed against the sickness — the gift cannot take root while the blessing holds.";
        if ("MISSION".equals(bar))
            return "FAILED: " + cname + " refuses the gift — their faith exists to cure this, not to bestow it.";
        double amount = bestowalAmount();
        if (amount > 0) {
            if (!vault.available()) return "FAILED: the rite's offering cannot be paid — no economy is available.";
            if (!vault.withdraw(officiant.getUniqueId(), amount))
                return "FAILED: citizens cannot pay — you, the officiant, must cover the offering of " + fmt(amount) + ".";
        }
        if (!npcs.setCitizenSubrace(citizenId, "VAMPIRE")) {
            if (amount > 0) vault.deposit(officiant.getUniqueId(), amount); // refund — record would not update
            return "FAILED: the gift would not take root — the citizen's record could not be updated, and your offering was returned.";
        }
        addCureDriftStep(citizenId, rel.id(), 100.0); // the FULL step at the rite (§F14.3)
        String depositNote = depositOffering(temple, amount, officiant.getUniqueId());
        data.addEvent(System.currentTimeMillis() + "|BESTOWAL_CITIZEN faith=" + rel.id() + " citizen=" + cname
                + " sire=" + officiant.getName() + " temple=TEMPLE offering=" + fmt(amount) + " paid-by=officiant");
        save();
        return "The gift is given — " + cname + " is turned at the " + temple.tier() + " of " + rel.name()
                + ", and you stand as sire in the rite's record. Offering: " + fmt(amount)
                + " (paid by you, the officiant — citizens hold no coin)." + depositNote;
    }

    // ------------------------------------------------------------ the ward (§F14.4, 1.2.12)

    /** True while a player's ward holds. */
    public boolean wardActive(UUID playerId) {
        PilgrimState st = playerId == null ? null : pilgrimState(PilgrimState.playerKey(playerId));
        return st != null && PilgrimageMath.wardActive(st.wardUntil(), System.currentTimeMillis());
    }

    /** True while a citizen's ward holds. */
    public boolean citizenWardActive(UUID citizenId) {
        PilgrimState st = citizenId == null ? null : data.pilgrim(PilgrimState.citizenKey(citizenId));
        return st != null && PilgrimageMath.wardActive(st.wardUntil(), System.currentTimeMillis());
    }

    public long wardUntilMillis(UUID playerId) {
        PilgrimState st = playerId == null ? null : pilgrimState(PilgrimState.playerKey(playerId));
        return st == null ? 0 : st.wardUntil();
    }

    /**
     * The citizen a spawned entity embodies, matched through the
     * census entityRef (the WardEvents lookup): null when no citizen
     * record claims the entity — a blank entityRef is unmatched,
     * never an error.
     */
    public UUID citizenIdByEntity(UUID entityId) {
        if (entityId == null || !npcs.available()) return null;
        for (NpcsHook.CitizenInfo c : npcs.citizens())
            if (VampireChurchMath.entityRefMatches(c.entityRef(), entityId)) return c.id();
        return null;
    }

    /** Grant-time sweep (§F14.4): hostiles already locked onto the recipient within 32 blocks have their target cleared — the ward stops the hunt from the first instant. The box query is only the candidate fetch; each candidate is filtered by its TRUE distance (a box diagonal reaches ~55 blocks, beyond the specced radius). */
    private void wardSweep(Location center, org.bukkit.entity.LivingEntity recipientEntity) {
        if (center == null || center.getWorld() == null || recipientEntity == null) return;
        double r = VampireChurchMath.WARD_SWEEP_RADIUS;
        for (org.bukkit.entity.Entity e : center.getWorld().getNearbyEntities(center, r, r, r))
            if (e instanceof org.bukkit.entity.Enemy && e instanceof org.bukkit.entity.Mob mob
                    && VampireChurchMath.wardSweepInRange(e.getLocation().distance(center))
                    && recipientEntity.equals(mob.getTarget())) mob.setTarget(null);
    }

    /** The citizen's spawned entity, when embodied (the ward sweep's center of effect for citizens). */
    private org.bukkit.entity.LivingEntity citizenEntity(UUID citizenId) {
        NpcsHook.CitizenInfo c = npcs.citizenById(citizenId);
        if (c == null || c.entityRef() == null || c.entityRef().isBlank()) return null;
        try {
            org.bukkit.entity.Entity e = org.bukkit.Bukkit.getEntity(UUID.fromString(c.entityRef().trim()));
            return e instanceof org.bukkit.entity.LivingEntity le ? le : null;
        } catch (IllegalArgumentException ignored) { return null; }
    }

    /**
     * THE WARD for a player (§F14.4): the blessing's envelope
     * verbatim, its own price row, NO tenet-posture refusal and NO
     * vampire-law gate — the ward is against nothing. The FORM is
     * the granting temple's standing, stamped on the record at
     * grant: a vampire church speaks the Mantle of the Dead.
     * Re-warding REFRESHES from now, never stacks. Race-blind: a
     * vampire can be warded.
     */
    public String performWard(Player officiant, Player recipient) {
        String refusal = sharedRefusal(); if (refusal != null) return refusal;
        if (officiant == null || recipient == null) return "FAILED: an officiant and a recipient are required.";
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Temple temple = nearestTemple(recipient.getLocation(), radius);
        if (temple == null) return "FAILED: no temple is near " + recipient.getName() + " — the ward is spoken at a temple.";
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return offRefusal;
        Religion rel = religion(temple.religionId());
        if (rel == null) return "FAILED: this temple's faith is unknown.";
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return "FAILED: no priest of this faith is present — the officiant's faction must hold "
                    + rel.name() + " as its state faith, or a priest citizen of the faith must attend.";
        double amount = cfg().getDouble("blessing.ward-offering", 25);
        if (amount > 0) {
            if (!vault.available()) return "FAILED: the rite's offering cannot be paid — no economy is available.";
            if (!vault.withdraw(recipient.getUniqueId(), amount))
                return "FAILED: " + recipient.getName() + " cannot pay the ward offering of " + fmt(amount) + ".";
        }
        VampireChurchMath.WardForm form = wardFormAt(temple);
        long now = System.currentTimeMillis();
        long until = PilgrimageMath.wardUntil(now, cfg().getLong("blessing.ward-minutes", 30));
        PilgrimState st = data.pilgrimOrCreate(PilgrimState.playerKey(recipient.getUniqueId()));
        st.setDisplayName(recipient.getName());
        st.setWardFaith(rel.id()); st.setWardUntil(until); st.setWardForm(form.name());
        String depositNote = depositOffering(temple, amount, recipient.getUniqueId());
        wardSweep(recipient.getLocation(), recipient);
        data.addEvent(now + "|WARD faith=" + rel.id() + " recipient=" + recipient.getName()
                + " form=" + form.name() + " until=" + until);
        save();
        return form == VampireChurchMath.WardForm.MANTLE
                ? "The Mantle of the Dead settles on " + recipient.getName() + " — spoken by " + rel.name()
                        + ", the vampire's church: the dead do not trouble you, and the hostile world lets you pass until "
                        + new java.util.Date(until) + ". It stops the hunt, not the hit. Offering: " + fmt(amount) + "." + depositNote
                : "The Ward of " + rel.name() + " rests on " + recipient.getName()
                        + " — the hostile world lets you pass until " + new java.util.Date(until)
                        + ". It stops the hunt, not the hit. Offering: " + fmt(amount) + "." + depositNote;
    }

    /** The ward for a citizen recipient: the blessing's citizen path mirrored — aliveness gate, unlocated stands at the officiant's temple, the OFFICIANT pays, no willingness invented. */
    public String performWardOnCitizen(Player officiant, UUID citizenId) {
        if (officiant == null || citizenId == null) return "FAILED: an officiant and a citizen are required.";
        if (!npcs.available()) return "FAILED: citizen ward is unavailable — ArgutusNpcs is not present.";
        NpcsHook.CitizenInfo c = npcs.citizenById(citizenId);
        if (c == null) return "FAILED: no such citizen.";
        String cname = c.name() == null || c.name().isEmpty() ? citizenId.toString() : c.name();
        String aliveRefusal = citizenAliveRefusal(c, cname);
        if (aliveRefusal != null) return aliveRefusal;
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Location loc = npcs.citizenLocation(citizenId);
        if (loc == null) loc = officiant.getLocation();
        Temple temple = nearestTemple(loc, radius);
        if (temple == null) return "FAILED: no temple is near " + cname + " — the ward is spoken at a temple.";
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return offRefusal;
        Religion rel = religion(temple.religionId());
        if (rel == null) return "FAILED: this temple's faith is unknown.";
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return "FAILED: no priest of this faith is present.";
        double amount = cfg().getDouble("blessing.ward-offering", 25);
        if (amount > 0) {
            if (!vault.available()) return "FAILED: the rite's offering cannot be paid — no economy is available.";
            if (!vault.withdraw(officiant.getUniqueId(), amount))
                return "FAILED: citizens cannot pay — you, the officiant, must cover the offering of " + fmt(amount) + ".";
        }
        VampireChurchMath.WardForm form = wardFormAt(temple);
        long now = System.currentTimeMillis();
        long until = PilgrimageMath.wardUntil(now, cfg().getLong("blessing.ward-minutes", 30));
        PilgrimState st = data.pilgrimOrCreate(PilgrimState.citizenKey(citizenId));
        st.setDisplayName(cname);
        st.setWardFaith(rel.id()); st.setWardUntil(until); st.setWardForm(form.name());
        String depositNote = depositOffering(temple, amount, officiant.getUniqueId());
        org.bukkit.entity.LivingEntity embodied = citizenEntity(citizenId);
        if (embodied != null) wardSweep(embodied.getLocation(), embodied);
        data.addEvent(now + "|WARD_CITIZEN faith=" + rel.id() + " citizen=" + cname
                + " form=" + form.name() + " until=" + until);
        save();
        return (form == VampireChurchMath.WardForm.MANTLE
                ? "The Mantle of the Dead settles on " + cname + " — spoken by " + rel.name()
                        + ": the hostile world lets them pass until "
                : "The Ward of " + rel.name() + " rests on " + cname + " — the hostile world lets them pass until ")
                + new java.util.Date(until) + ". Offering: " + fmt(amount) + " (paid by you, the officiant)." + depositNote;
    }

    // ------------------------------------------------------------ NPC officiation (§F14.7, 1.2.12)

    private boolean npcOfficiationNotedOff;

    /** Presence / candidacy at a temple for the NPC pass: located within the rite radius, or unlocated (the shipped convention — the temple stands in for the citizen's location). */
    private boolean npcAtTemple(NpcsHook.CitizenInfo c, Location templeLoc, double radius) {
        Location cl = npcs.citizenLocation(c.id());
        if (cl == null) return true;
        return cl.getWorld() != null && cl.getWorld().equals(templeLoc.getWorld()) && cl.distance(templeLoc) <= radius;
    }

    /**
     * The daily rite pass (§F14.7): when NO PLAYER stands at a
     * temple, an eligible PRIEST citizen of its faith works its
     * CITIZEN rites — bestowal at a vampire church, the cure at a
     * curing church; blessing and ward are NEVER auto-worked (no
     * demand signal; the ward's 30 minutes cannot meet a daily
     * cadence). The offering is drawn from the temple faction's
     * treasury and paid into the officiating priest's purse
     * (1.2.20 route-all-sinks; queued loud if that credit fails). Every willingness
     * axis, standing and consent rule that binds a player officiant
     * binds the priest identically; skipped candidates log nothing.
     * Runs in runDaily AFTER citizenConfirmationDaily (yesterday's
     * cured are dispatched first) and BEFORE citizenPilgrimageDaily
     * — and after driftDaily, so a citizen whose urging crosses 100
     * this morning IS a bestowal candidate this pass.
     */
    private void npcOfficiationDaily(long now) {
        if (!npcs.available()) return;
        if (!npcs.injuryReadExposed()) {
            if (!npcOfficiationNotedOff) {
                npcOfficiationNotedOff = true;
                plugin.getLogger().info("§F14.7 NPC officiation is OFF: the ArgutusNpcs build does not expose the citizen injury read (injured())"
                        + " — Faith will not guess at a priest's fitness. Player officiation is unaffected.");
            }
            return;
        }
        double radius = cfg().getDouble("cure.temple-radius", 16);
        double presenceRadius = cfg().getDouble("npc-officiation.presence-radius", 48);
        long sireCooldownDays = cfg().getLong("npc-officiation.sire-cooldown-days", 7);
        int bestowCap = cfg().getInt("npc-officiation.bestowal-daily-cap", 1);
        int cureCap = cfg().getInt("npc-officiation.cure-daily-cap", 3);
        List<NpcsHook.CitizenInfo> census = npcs.citizens();
        Set<UUID> worked = new HashSet<>();
        for (Temple temple : data.temples.values()) {
            Religion rel = religion(temple.religionId());
            if (rel == null) continue;
            VampireChurchMath.NpcMode mode = VampireChurchMath.npcMode(vampireChurch(rel), cureStanding(temple));
            if (mode == VampireChurchMath.NpcMode.IDLE) continue;
            // Both NPC rites are TEMPLE rites (§F14.3 / §F14.7): the tier gate binds NPC hands
            // exactly as it binds the player bestowal paths — a SHRINE bestows nothing here.
            if (!VampireChurchMath.npcRiteTierOk(mode, temple.tier())) continue;
            Location templeLoc = NpcsHook.parseLocRef(temple.locRef());
            if (templeLoc == null || templeLoc.getWorld() == null) continue;
            // Presence, read at the moment THIS temple is processed.
            List<VampireChurchMath.PresenceSample> samples = new ArrayList<>();
            for (Player pl : plugin.getServer().getOnlinePlayers()) {
                if (pl.getWorld() == null) continue;
                boolean same = pl.getWorld().equals(templeLoc.getWorld());
                samples.add(new VampireChurchMath.PresenceSample(same,
                        same ? pl.getLocation().distance(templeLoc) : Double.MAX_VALUE));
            }
            if (VampireChurchMath.anyPlayerPresent(samples, presenceRadius)) continue; // a player is here who could serve — the temple stands down
            // Officiant: the first eligible PRIEST citizen in census order.
            NpcsHook.CitizenInfo priest = null;
            for (NpcsHook.CitizenInfo c : census) {
                if (!c.priest() || !c.alive() || c.injured()) continue;
                if (!temple.religionId().equals(faithOfNpc(c.id()))) continue;
                if (!temple.factionId().equals(c.ownerFactionId())) continue;
                PilgrimState pst = data.pilgrim(PilgrimState.citizenKey(c.id()));
                if (pst != null && pst.active()) continue; // a priest on the road is not at his altar
                if (!npcAtTemple(c, templeLoc, radius)) continue;
                if (mode == VampireChurchMath.NpcMode.BESTOW) {
                    if (!c.vampire()) continue; // no blood to give
                    if (!VampireChurchMath.sireCooldownElapsed(
                            data.npcSireBestowalAt.getOrDefault(c.id(), 0L), now, sireCooldownDays)) continue;
                }
                priest = c;
                break;
            }
            if (priest == null) continue;
            String priestName = priest.name() == null || priest.name().isEmpty() ? priest.id().toString() : priest.name();
            int cap = mode == VampireChurchMath.NpcMode.BESTOW ? bestowCap : cureCap;
            int done = 0;
            for (NpcsHook.CitizenInfo cand : census) {
                if (done >= cap) break;
                if (!cand.alive() || worked.contains(cand.id())) continue;
                if (!temple.factionId().equals(cand.ownerFactionId())) continue;
                if (!npcAtTemple(cand, templeLoc, radius)) continue;
                String cname = cand.name() == null || cand.name().isEmpty() ? cand.id().toString() : cand.name();
                if (mode == VampireChurchMath.NpcMode.BESTOW) {
                    if (cand.carriesCurableSubrace()) continue; // vampire OR werewolf: one subrace slot (1.2.18)
                    if (citizenBestowalBar(cand.id(), temple) != null) continue; // willingness / blessing / open cure state — read exactly as the player surface reads them
                    double amount = bestowalAmount();
                    if (amount > 0 && (!factions.available() || !factions.treasuryWithdraw(temple.factionId(), amount))) continue;
                    if (!npcs.setCitizenSubrace(cand.id(), "VAMPIRE")) {
                        if (amount > 0 && !factions.treasuryDeposit(temple.factionId(), amount))
                            queuePayout("FACTION", String.valueOf(temple.factionId()), amount, "NPC bestowal write failed, treasury refund failed");
                        continue;
                    }
                    payPriest(priest.id(), amount, "bestowal"); // 1.2.20: offering -> priest purse
                    addCureDriftStep(cand.id(), rel.id(), 100.0);
                    data.npcSireBestowalAt.put(priest.id(), now);
                    data.addEvent(now + "|BESTOWAL_CITIZEN faith=" + rel.id() + " citizen=" + cname
                            + " tier=TEMPLE offering=" + fmt(amount) + " officiant=" + priestName + " (NPC priest) paid-by=temple-treasury paid-to=priest-purse");
                    worked.add(cand.id());
                    done++;
                    break; // the working priest is now on his sire cooldown — this temple's bestowals are done for the pass
                } else {
                    if (!cand.carriesCurableSubrace()) continue; // 1.2.18: NPC priests cure werewolf citizens too
                    String ownFaith = faithOfNpc(cand.id());
                    Religion ownRel = ownFaith.isEmpty() ? null : religion(ownFaith);
                    if (ownRel != null && CureMath.posture(ownRel.tenets()) == CureMath.Posture.REFUSE) continue; // the shipped citizen-cure willingness rule
                    double amount = CureMath.cost(baseCureCost(CureMath.TEMPLE), CureMath.posture(rel.tenets()),
                            cfg().getDouble("cure.mission-multiplier", 0.5));
                    if (amount > 0 && (!factions.available() || !factions.treasuryWithdraw(temple.factionId(), amount))) continue;
                    if (!npcs.setCitizenSubrace(cand.id(), "")) {
                        if (amount > 0 && !factions.treasuryDeposit(temple.factionId(), amount))
                            queuePayout("FACTION", String.valueOf(temple.factionId()), amount, "NPC cure write failed, treasury refund failed");
                        continue;
                    }
                    payPriest(priest.id(), amount, "cure"); // 1.2.20: offering -> priest purse
                    addCureDriftStep(cand.id(), rel.id(), 50.0);
                    markCuredUnconfirmed(PilgrimState.citizenKey(cand.id()), cname,
                            rel.id(), temple.tier() + " of " + rel.name(), now, cand.curableSubrace());
                    grantCurePrestige(temple, cand.id(), now); // prestige keys on temple faction + patient, never the officiant
                    data.addEvent(now + "|CURE_CITIZEN faith=" + rel.id() + " citizen=" + cname
                            + " subrace=" + cand.curableSubrace()
                            + " tier=TEMPLE offering=" + fmt(amount) + " officiant=" + priestName
                            + " (NPC priest) paid-by=temple-treasury paid-to=priest-purse (PROVISIONAL — confirmation pilgrimage owed, §F13.7)");
                    worked.add(cand.id());
                    done++;
                }
            }
        }
    }

    // ------------------------------------------------------------ theater + ledger seams (R51 / §F13.6)

    /** Pending R51 theater posts (bridge → Armada #general-chat + Gazette). Non-destructive read. */
    public List<String> pendingTheater() { return new ArrayList<>(data.theater); }

    public void consumeTheater() { data.theater.clear(); save(); }

    /** Pending Crown PILGRIMAGE_COMPLETION ledger events (§F13.6 — appended by the daily cycle's records, consumed by Crown). */
    public List<String> pendingPilgrimageLedger() { return new ArrayList<>(data.pilgrimageLedger); }

    public void consumePilgrimageLedger() { data.pilgrimageLedger.clear(); save(); }

    /** Admin/RCON status (§F13.11): active pilgrimages + counted completions this period. */
    public List<String> pilgrimageAdminStatus() {
        List<String> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        int active = 0, counted = 0;
        for (PilgrimState st : data.pilgrims.values()) if (st.active()) {
            active++;
            out.add("ACTIVE " + st.key() + " " + st.displayName() + " faith=" + st.faith()
                    + " dest=" + st.currentDest() + (st.circuit() ? " CIRCUIT leg=" + st.leg() : "")
                    + (st.confirmation() ? " CONFIRMATION" : "") + " phase=" + st.citizenPhase());
        }
        long period = pgLong("ledger-period-days", 30) * 86_400_000L;
        for (String e : data.pilgrimageLedger) {
            String[] parts = e.split("\\|", -1);
            if (parts.length == 4) try { if (now - Long.parseLong(parts[3]) < period) counted += Integer.parseInt(parts[2]); }
            catch (NumberFormatException ignored) {}
        }
        out.add(0, "Pilgrimages: active=" + active + ", Crown-counted completions (last "
                + pgLong("ledger-period-days", 30) + "d, weighted)=" + counted
                + ", theater pending=" + data.theater.size());
        for (PilgrimState st : data.pilgrims.values())
            if ("UNCONFIRMED".equals(st.cureState()))
                out.add("UNCONFIRMED " + st.key() + " " + st.displayName() + " cureFaith=" + st.cureFaith()
                        + " relapseStage=" + st.relapseStage() + "/" + pgInt("relapse-stages", 4)
                        + (st.confirmationLapsed() ? " CONFIRMATION-LAPSED" : ""));
        return out;
    }

    /** R53 daily re-read: an OCCUPIED site whose faiths have DIVERGED below the test transfers normally. */
    private void similarityRecheckDaily(long now) {
        for (Temple t : data.temples.values()) {
            if (!t.occupied() || !t.holySite()) continue;
            String holderFaith = stateFaithOf(t.factionId());
            if (holderFaith.isEmpty() || holderFaith.equals(t.religionId())) continue;
            if (!similarFaiths(t.religionId(), holderFaith)) {
                String orig = t.religionId();
                t.setReligionId(holderFaith); t.setOccupied(false);
                data.addEvent(now + "|HOLY_SITE_TRANSFERRED " + t.tier() + " from " + orig + " to " + holderFaith
                        + " (faiths diverged below the R53 similarity test, §F13.9)");
            }
        }
    }

    // ------------------------------------------------------------ heresy / schism

    public Religion spawnHeresy(String parentId, String founderType, String founderId) {
        if (sharedRefusal() != null) { plugin.getLogger().warning("HERESY REFUSED parent=" + parentId + " — shared registry unavailable (degraded mode performs no shared-state mutations, §F15 §10)."); return null; }
        Religion parent = religion(parentId); // fix wave (audit S3): the parent is judged load-fresh, not from the cache
        if (parent == null) return null;
        String epithet = EPITHETS.get(random.nextInt(EPITHETS.size()));
        // Fix wave 2 (re-audit L1c, named collision): heresySeq is a PER-SERVER
        // sequence, so two servers heresying the same parent in the same window
        // would mint the SAME id for different children and one would overwrite
        // the other in the registry. The candidate is made cross-server unique
        // at mint time — checked against the local store AND the registry, with
        // the JC-5 founding pattern (suffix ONLY on collision).
        String id = RegistryMath.foundingId(parentId + "_heresy_" + (++data.heresySeq),
                cand -> data.religions.containsKey(cand) || (registryActive && registryStore.loadReligion(cand).status() == RegistryStore.Status.OK),
                random);
        Religion h = new Religion(id, parent.name() + " " + epithet, founderType, founderId,
                parent.tenets(), parent.proselytizing(), System.currentTimeMillis());
        stampAtFounding(h, founderType, founderId);
        h.setParentId(parentId);
        if (registryActive) h.setOwnerServer(serverId);
        data.religions.put(id, h);
        data.addEvent(System.currentTimeMillis() + "|HERESY " + h.name() + " (" + id + ") split from " + parentId);
        save();
        return h;
    }

    // ------------------------------------------------------------ daily processing

    private void minuteTick() {
        registryTick();
        compliancePlayerTick();
        forcedConversionTick();
        ZoneId tz = ZoneId.of(cfg().getString("timezone", "America/Detroit"));
        ZonedDateTime now = ZonedDateTime.now(tz);
        String today = LocalDate.now(tz).toString();
        if (now.getHour() >= 4 && !today.equals(data.lastDailyDate)) {
            // MED-7 (audit 1.2.2): stamp the watermark ONLY after the
            // daily body succeeds, and wrap the body \u2014 previously the
            // stamp landed first with no try/catch, so an exception
            // mid-cycle silently skipped the rest of the day, already
            // marked done.
            try {
                runDaily(today);
                data.lastDailyDate = today;
                save();
            } catch (RuntimeException e) {
                plugin.getLogger().warning("ArgutusFaith daily processing for " + today
                        + " failed (" + e.getMessage() + ") - day NOT marked done; will retry next tick.");
            }
        }
    }

    public void startScheduler() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::minuteTick, 1200L, 1200L);
    }

    /** Daily 04:00 Detroit processing (house watermark pattern, same as ArgutusNpcs). */
    public void runDaily(String today) {
        plugin.getLogger().info("ArgutusFaith daily processing for " + today);
        retryPendingPayouts(); // 1.2.20: queued credits retry daily, never burned
        publishRegistrySummary();
        runMigration();
        long now = System.currentTimeMillis();
        religionBeatDaily(today);
        currentDailyCycle = today;
        cultCollapseCheck(now);
        censureAndSchismDaily(now);
        driftDaily(now);
        doctrineDaily(now);              // §F18.2 doctrinal compliance beat
        forcedConversionDaily(now);      // §F18.3 forced-conversion intervals judged
        heresyTempleContest();
        prophetDaily(now);
        relapseDaily(now);              // §F13.7 R49 staged relapse
        citizenConfirmationDaily(now);  // §F13.7 citizen confirmation requests (highest priority)
        npcOfficiationDaily(now);       // §F14.7 the priests work the citizen rites when no player is present
        citizenPilgrimageDaily(now);    // §F13.4 citizen transit/stay/return
        similarityRecheckDaily(now);    // §F13.9 R53 occupied-site divergence re-read
        save();
    }

    /** §F15 §6 SINGLE-RUNNER religion beat (fix wave, audit L3): the §F6 fade, judged
     * from BOTH servers' temple summaries (temples + priests summed across worlds —
     * a faith templeless here but cathedral'd there does NOT fade). Only the owner,
     * or the failover leaseholder after a stale owner heartbeat, performs religion-
     * level effects; a non-runner performs NONE. Runs only in registry mode — local-
     * only mode is 1.2.12 bit-for-bit and never had a fade. The transition itself
     * lands through the save() registry sync like every shared mutation. */
    private void religionBeatDaily(String today) {
        if (!registryActive) return;
        String other = "VANILLA".equals(serverId) ? "HYBRID" : "VANILLA";
        Map<String, int[]> mine = registryStore.readSummary(serverId), theirs = registryStore.readSummary(other);
        long fadeDays = cfg().getLong("fade.historical-days", 30);
        for (Religion r : registryStore.loadAllReligions()) {
            if (!r.active()) continue;
            if (!mayRunReligionBeat(r, today)) continue;
            int templesBoth = sumSummary(mine, r.id(), 0) + sumSummary(theirs, r.id(), 0);
            int priestsBoth = sumSummary(mine, r.id(), 3) + sumSummary(theirs, r.id(), 3);
            Religion local = data.religions.get(r.id());
            if (local == null) { local = r; data.religions.put(r.id(), r); }
            if (RegistryMath.fadeDue(templesBoth, priestsBoth)) {
                int days = r.templelessDays() + 1;
                if (days >= fadeDays) {
                    local.setState("HISTORICAL"); local.setTemplelessDays(0);
                    data.addEvent(System.currentTimeMillis() + "|FADED faith=" + r.id() + " (no temples and no priests on either server for " + days + " days, §F6/§F15 beat runner=" + serverId + ")");
                    plugin.getLogger().info("FADED faith=" + r.id() + " — no temples/priests on either server for " + days + " days (§F6).");
                } else local.setTemplelessDays(days);
            } else if (r.templelessDays() != 0) local.setTemplelessDays(0);
        }
    }

    private static int sumSummary(Map<String, int[]> summary, String religionId, int idx) {
        int[] a = summary.get(religionId); return a == null || a.length <= idx ? 0 : a[idx];
    }

    /** The daily cycle string of the pass in flight (the beat-lease key for gated
     * religion-level effects inside the daily steps). */
    private String currentDailyCycle = "";

    private void cultCollapseCheck(long now) {
        if (!factions.available()) return;
        for (FactionsHook.FactionInfo f : factions.allFactions()) {
            String state = stateFaithOf(f.id());
            if (state.startsWith("CULT_OF_STATE:") && !SwitchGate.isFascist(f.governmentId())) {
                Religion cult = data.religions.get(state);
                // Fix wave (audit L1/L3): the ACTIVE->HISTORICAL transition is a
                // religion-level beat effect — in registry mode it runs only for the
                // beat runner (owner or failover leaseholder); the settlement-side
                // clearing below is local state and proceeds either way.
                if (cult != null && (!registryActive || mayRunReligionBeat(cult, currentDailyCycle))) cult.setState("HISTORICAL");
                FactionSettlement s = data.settlementOrCreate(f.id());
                s.setPreviousFaith(state); s.setStateFaith(""); s.setLastSwitchAt(now);
                s.addHistory(now + "|CULT_COLLAPSED (government no longer Fascist)");
                data.addEvent(now + "|CULT_COLLAPSED faction=" + f.id());
            }
        }
    }

    private void censureAndSchismDaily(long now) {
        if (!factions.available()) return;
        double censurePerDay = cfg().getDouble("hierarchy.censure-per-war-day", 5);
        double schismChance = cfg().getDouble("hierarchy.fascist-schism-daily-chance", 0.02);
        for (FactionsHook.FactionInfo f : factions.allFactions()) {
            String state = stateFaithOf(f.id());
            Religion r = religion(state); // fix wave (audit S3): judged load-fresh, not from the cache
            if (r == null) continue;
            boolean atWar = factions.isAtWar(f.id());
            FactionSettlement s = data.settlementOrCreate(f.id());
            double add = FaithCoreMath.censureAccrual(SwitchGate.isTheocracy(f.governmentId()), atWar,
                    Set.copyOf(r.tenets()), censurePerDay);
            if (add > 0) {
                s.setCensurePressure(s.censurePressure() + add);
                data.addEvent(now + "|CENSURE faction=" + f.id() + " pressure=" + String.format("%.1f", s.censurePressure())
                        + " (faith violated by war) — strike/legitimacy wiring is NPCs' (§F10)");
            }
            if (FaithCoreMath.fascistTenetConflict(SwitchGate.isFascist(f.governmentId()), atWar, Set.copyOf(r.tenets()))
                    && random.nextDouble() < schismChance) {
                Religion h = spawnHeresy(state, "NPC", "");
                if (h != null) data.addEvent(now + "|SCHISM fascist state-church reinterpretation split: " + h.id());
            }
        }
    }

    /** Conversion drift: temple presence in the citizen's faction, priest coverage, missionary term. */
    private void driftDaily(long now) {
        if (!npcs.available()) return;
        double templeRate = cfg().getDouble("drift.temple-percent-per-day", 0.15);
        double urgingRate = cfg().getDouble("drift.urging-percent-per-day", 0.5);
        double missionaryRate = cfg().getDouble("drift.missionary-percent-per-day", 0.02);
        double inspRate = pgDouble("inspiration-percent-per-day", 0.05);
        List<NpcsHook.CitizenInfo> citizens = npcs.citizens();
        // Largest proselytizing faith (missionary target).
        Map<String, Integer> global = new HashMap<>();
        for (String f : data.citizenFaith.values()) if (!f.isEmpty()) global.merge(f, 1, Integer::sum);
        String missionaryFaith = "";
        int best = 0;
        for (Map.Entry<String, Integer> e : global.entrySet()) {
            Religion r = data.religions.get(e.getKey());
            if (r != null && r.proselytizing() && r.active() && e.getValue() > best) { best = e.getValue(); missionaryFaith = e.getKey(); }
        }
        // 1.2.11 (code-quality pass): the three per-citizen rescans
        // below are now indexes built ONCE for the whole pass. The
        // pre-1.2.11 loop re-scanned every temple per citizen
        // (templesOfFaction), every citizen per citizen for the
        // priest check, and every pilgrim per citizen for the
        // §F13.6 inspiration term — calling the reflective
        // factions.factionOf() up to twice per pilgrim per citizen.
        // The indexes preserve every judgement exactly: temple
        // lists keep registry order (the drift target is still the
        // faction's FIRST temple), the priest set is built from the
        // same census with the same (unfiltered) membership rule,
        // and inspiration multipliers stay grouped per
        // (faction, faith) in pilgrim-registry order and are
        // applied sequentially, so the dailyDrift arithmetic —
        // rounding included — is bit-identical.
        Map<UUID, List<Temple>> templesByFaction = new HashMap<>();
        for (Temple t : data.temples.values()) {
            // §F18.2 INTERDICT: a suspended church does not project —
            // no drift target, no compliance pressure (§F18.1 rides
            // this same index, so the interdict stills both).
            if (t.interdicted()) continue;
            templesByFaction.computeIfAbsent(t.factionId(), k -> new ArrayList<>()).add(t);
        }
        Map<UUID, Set<String>> priestFaithsByFaction = new HashMap<>();
        for (NpcsHook.CitizenInfo other : citizens) {
            if (!other.priest() || other.ownerFactionId() == null) continue;
            priestFaithsByFaction.computeIfAbsent(other.ownerFactionId(), k -> new HashSet<>())
                    .add(data.citizenFaith.getOrDefault(other.id(), ""));
        }
        // §F13.6 returned-pilgrim term (fifth FaithMath input): a pilgrim of the
        // TARGET faith recently returned to this faction strengthens the drift —
        // household/crew scope approximated by faction scope (NPCs owns households).
        // A pilgrim inspires its home faction AND, for player pilgrims, the
        // faction they currently stand in — the two factions the pre-1.2.11
        // per-citizen test could match — resolved ONCE per pilgrim here.
        Map<UUID, Map<String, List<Double>>> inspirationByFactionAndFaith = new HashMap<>();
        for (PilgrimState ps : data.pilgrims.values()) {
            if (ps.inspirationUntil() <= now) continue;
            Set<UUID> inspiredFactions = new HashSet<>();
            if (ps.homeFactionId() != null) inspiredFactions.add(ps.homeFactionId());
            if (!ps.citizen() && ps.personId() != null && factions.available()) {
                FactionsHook.FactionInfo current = factions.factionOf(ps.personId());
                if (current != null) inspiredFactions.add(current.id());
            }
            for (UUID fid : inspiredFactions)
                inspirationByFactionAndFaith.computeIfAbsent(fid, k -> new HashMap<>())
                        .computeIfAbsent(ps.faith(), k -> new ArrayList<>()).add(ps.inspirationMult());
        }
        // Fix wave (audit S3, brief §5): the urging trigger's stamp + ACTIVE state are
        // loaded FRESH at the daily pass — one fresh read per target faith per pass,
        // never the boot cache (FaithManager drift path, §F14 surface).
        Map<String, Religion> urgingReads = new HashMap<>();
        Map<UUID, ComplianceState> newComplianceStates = new HashMap<>();
        for (NpcsHook.CitizenInfo c : citizens) {
            if (!c.alive() || c.ownerFactionId() == null) continue;
            UUID fid = c.ownerFactionId();
            String current = data.citizenFaith.getOrDefault(c.id(), "");
            List<Temple> temples = templesByFaction.getOrDefault(fid, List.of());
            String targetFaith = null; boolean priest = false;
            if (!temples.isEmpty()) {
                Temple t = temples.get(0);
                targetFaith = t.religionId();
                priest = priestFaithsByFaction.getOrDefault(fid, Set.of()).contains(targetFaith);
            } else if (!missionaryFaith.isEmpty()) {
                targetFaith = missionaryFaith;
            }
            if (targetFaith == null || targetFaith.equals(current)) { data.driftProgress.remove(c.id()); continue; }
            // §F14.6 URGING: when the drift target faith is a
            // vampire church AND active, the temple rate is
            // REPLACED by the urging rate before composing —
            // selected once per citizen-target, never summed per
            // temple. Religion-keyed only: the proselytizing flag
            // is not consulted, and drift never reads blessing
            // state (a blessed citizen drifts and converts on
            // schedule; the RITE still refuses them). §F16: for a
            // state cult the vampire-church read is itself
            // leader-derived, so a leadership flip moves the
            // cult's urging with the crown — that IS the law now.
            Religion targetRel = temples.isEmpty() ? null : urgingReads.computeIfAbsent(targetFaith, this::religion);
            boolean urging = targetRel != null
                    && VampireChurchMath.urgingApplies(vampireChurch(targetRel), targetRel.active());
            double step = temples.isEmpty()
                    ? FaithCoreMath.dailyDrift(0, false, missionaryRate)
                    : FaithCoreMath.dailyDrift(urging ? urgingRate : templeRate, priest, 0);
            Map<String, List<Double>> inspirationByFaith = inspirationByFactionAndFaith.get(fid);
            if (inspirationByFaith != null) {
                List<Double> mults = inspirationByFaith.get(targetFaith);
                if (mults != null) for (double mult : mults)
                    step = FaithCoreMath.dailyDrift(step, false, inspRate * mult);
            }
            // §F13.6 certainty: a completed pilgrim's susceptibility to drift AWAY
            // from their own faith is multiplied down while certainty holds.
            PilgrimState self = data.pilgrim(PilgrimState.citizenKey(c.id()));
            if (self != null)
                step = PilgrimageMath.driftStepWithCertainty(step, current, targetFaith,
                        self.certaintyMult(), self.certaintyUntil() > now);
            // §F18.1 COMPLIANCE PRESSURE: a HELD temple (this pass's
            // drift target — never the missionary-only path) leans on
            // the non-adherents of its parish: the composed step is
            // MULTIPLIED (ComplianceMath) and the citizen's standing
            // is published for NPCs. BIG only where the temple's
            // faith is the faction's state faith under a theocracy.
            if (complianceEnabled() && cfg().getBoolean("compliance.citizen-pressure", true) && !temples.isEmpty()) {
                FactionsHook.FactionInfo fi = factions.available() ? factions.byId(fid) : null;
                ComplianceMath.Tier tier = ComplianceMath.tier(true,
                        targetFaith.equals(stateFaithOf(fid)),
                        fi != null && SwitchGate.isTheocracy(fi.governmentId()));
                double sMult = cfg().getDouble("compliance.slight-pressure-multiplier", 1.5);
                double bMult = cfg().getDouble("compliance.big-pressure-multiplier", 3.0);
                step = ComplianceMath.applyPressure(step, tier, sMult, bMult);
                newComplianceStates.put(c.id(), new ComplianceState(c.id(), targetFaith, tier,
                        ComplianceMath.debuffStrength(tier,
                                cfg().getDouble("compliance.slight-debuff", 0.25),
                                cfg().getDouble("compliance.big-debuff", 0.5)),
                        ComplianceMath.pressureMultiplier(tier, sMult, bMult)));
            }
            String prog = data.driftProgress.getOrDefault(c.id(), targetFaith + "|0");
            String[] parts = prog.split("\\|", 2);
            double p = (parts.length == 2 && parts[0].equals(targetFaith)) ? parseD(parts[1]) : 0;
            p += step;
            if (FaithCoreMath.driftConverts(p)) {
                data.citizenFaith.put(c.id(), targetFaith);
                data.driftProgress.remove(c.id());
                data.addEvent(now + "|CONVERSION citizen=" + c.id() + " -> " + targetFaith);
            } else {
                data.driftProgress.put(c.id(), targetFaith + "|" + p);
            }
        }
        // §F18.1: the published compliance picture is THIS pass's —
        // a citizen who converted, left, or lost their parish temple
        // simply has no entry (no pressure, no debuff).
        complianceStates.clear(); complianceStates.putAll(newComplianceStates);
    }

    private static double parseD(String s) { try { return Double.parseDouble(s); } catch (NumberFormatException e) { return 0; } }

    /** Heresy temple contest (§F4): parent temples in factions whose state faith is the heresy become contested. */
    private void heresyTempleContest() {
        // 1.2.11: walk the settlements ONCE (the pre-1.2.11 shape
        // re-scanned every settlement and every temple per heresy
        // religion). setContested(true) is idempotent, so the set
        // of temples marked is the same either way.
        Map<UUID, List<Temple>> templesByFaction = new HashMap<>();
        for (Temple t : data.temples.values())
            templesByFaction.computeIfAbsent(t.factionId(), k -> new ArrayList<>()).add(t);
        for (FactionSettlement s : data.settlements.values()) {
            Religion r = data.religions.get(s.stateFaith());
            if (r == null || !r.isHeresy()) continue;
            for (Temple t : templesByFaction.getOrDefault(s.factionId(), List.of()))
                if (t.religionId().equals(r.parentId())) t.setContested(true);
        }
    }

    /** Prophet event (§F1): ~1/server/month — daily chance, needs >= min citizens of some faith. */
    private void prophetDaily(long now) {
        if (!npcs.available()) return;
        double chance = cfg().getDouble("prophet.daily-chance", 0.03);
        int min = cfg().getInt("prophet.min-citizens-of-faith", 5);
        if (random.nextDouble() >= chance) return;
        Map<String, List<UUID>> byFaith = new HashMap<>();
        // 1.2.11: ONE census for the whole method — the pre-1.2.11
        // shape fetched npcs.citizens() (a reflective census) again
        // just to find the prophet's record. The old find-loop had
        // no break, so the LAST record per id won; the plain put
        // here keeps exactly that.
        Map<UUID, NpcsHook.CitizenInfo> censusById = new HashMap<>();
        for (NpcsHook.CitizenInfo c : npcs.citizens()) {
            censusById.put(c.id(), c);
            if (!c.alive()) continue;
            String f = data.citizenFaith.getOrDefault(c.id(), "");
            if (!f.isEmpty()) byFaith.computeIfAbsent(f, k -> new ArrayList<>()).add(c.id());
        }
        for (Map.Entry<String, List<UUID>> e : byFaith.entrySet()) {
            if (!FaithCoreMath.prophetEligible(e.getValue().size(), min)) continue;
            UUID prophet = e.getValue().get(random.nextInt(e.getValue().size()));
            // The prophet's own faction: read from the same census.
            NpcsHook.CitizenInfo prophetRecord = censusById.get(prophet);
            UUID homeFaction = prophetRecord == null ? null : prophetRecord.ownerFactionId();
            String stateFaith = homeFaction == null ? "" : stateFaithOf(homeFaction);
            if (!e.getKey().equals(stateFaith)) {
                Religion h = spawnHeresy(e.getKey(), "NPC", prophet.toString());
                if (h != null) {
                    data.citizenFaith.put(prophet, h.id());
                    data.addEvent(now + "|PROPHET citizen=" + prophet + " founded HERESY " + h.id());
                }
            } else {
                data.addEvent(now + "|PROPHET citizen=" + prophet + " strengthened " + e.getKey());
            }
            return; // one prophet event per day at most
        }
    }
}
