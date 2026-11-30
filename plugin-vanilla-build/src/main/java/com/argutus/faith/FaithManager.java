package com.argutus.faith;

import com.argutus.faith.hook.ArtifactsHook;
import com.argutus.faith.hook.FactionsHook;
import com.argutus.faith.hook.NpcsHook;
import com.argutus.faith.hook.RacesHook;
import com.argutus.faith.hook.VaultHook;
import com.argutus.faith.logic.CureMath;
import com.argutus.faith.logic.FaithCoreMath;
import com.argutus.faith.logic.MigrationLogic;
import com.argutus.faith.logic.ParityRules;
import com.argutus.faith.logic.PilgrimageMath;
import com.argutus.faith.logic.RecordFormat;
import com.argutus.faith.logic.SettlementLogic;
import com.argutus.faith.logic.SwitchGate;
import com.argutus.faith.logic.Tenets;
import com.argutus.faith.model.FactionSettlement;
import com.argutus.faith.model.PilgrimState;
import com.argutus.faith.model.Religion;
import com.argutus.faith.model.Temple;
import com.argutus.faith.store.FaithData;
import com.argutus.faith.store.FaithStore;
import org.bukkit.Location;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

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
    private final FaithStore store;
    private FaithData data;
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
        this.store = new FaithStore(plugin.getDataFolder());
    }

    public void enable() {
        data = store.load();
        seedReligions();
        runMigration();
        save();
    }

    public void disable() { save(); }

    public void save() {
        try { store.save(data); }
        catch (IOException e) { plugin.getLogger().warning("faith.yml save failed: " + e.getMessage()); }
    }

    public FaithData data() { return data; }
    public JavaPlugin plugin() { return plugin; }
    public org.bukkit.configuration.file.FileConfiguration getPluginConfig() { return plugin.getConfig(); }
    public FactionsHook factions() { return factions; }
    public NpcsHook npcs() { return npcs; }
    public VaultHook vault() { return vault; }
    public RacesHook races() { return races; }
    public ArtifactsHook artifacts() { return artifacts; }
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
        for (FactionsHook.FactionInfo f : factions.allFactions())
            if (MigrationLogic.ensureRecord(data, f.id(), f.governmentId(), System.currentTimeMillis())) created++;
        if (created > 0) {
            plugin.getLogger().info("Faith settlement migration: " + created + " faction(s) flagged settlementPending (§F12).");
            save();
        }
    }

    // ------------------------------------------------------------ registry API

    public String stateFaithOf(UUID factionId) {
        if (factionId == null) return "";
        FactionSettlement s = data.settlement(factionId);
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

    public Religion religion(String id) { return id == null ? null : data.religions.get(id); }
    public List<Religion> religions() { return new ArrayList<>(data.religions.values()); }

    /**
     * The religion-directory field set (1.2.6, full audit FA-01):
     * ONE provider for the hub Directory lore and /faith list —
     * RecordFormat.directoryLines, so stance, founder type and
     * state (a heresy's state included, beside its parentage)
     * print identically on both legs.
     */
    public List<String> directoryLines(Religion r) { return RecordFormat.directoryLines(r); }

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
     * Found a religion. When factionId != null and usePrivilege is set by
     * the caller after a MigrationLogic.privilegeUsable check, the caller
     * waives the Vault charge; this method consumes the privilege and
     * sets the state faith (faith and faction born together, §F9).
     * Returns the new religion id, or "FAILED: ...".
     */
    public String foundReligion(String name, List<String> tenets, boolean proselytizing,
                                String founderType, String founderId, UUID factionId, boolean usePrivilege) {
        if (name == null || name.isBlank()) return "FAILED: name required";
        List<String> up = new ArrayList<>();
        if (tenets != null) for (String t : tenets) up.add(t.toUpperCase());
        if (!Tenets.validPair(up, false)) return "FAILED: choose exactly 2 distinct tenets from the list";
        String id = slugify(name);
        int n = 2;
        while (data.religions.containsKey(id)) id = slugify(name) + "_" + (n++);
        Religion r = new Religion(id, name.trim(), founderType, founderId, up, proselytizing, System.currentTimeMillis());
        data.religions.put(id, r);
        data.addEvent(System.currentTimeMillis() + "|RELIGION_FOUNDED " + name + " (" + id + ") by " + founderType);
        if (factionId != null) {
            FactionSettlement s = data.settlementOrCreate(factionId);
            if (usePrivilege) MigrationLogic.consumePrivilege(s, System.currentTimeMillis());
            s.setPreviousFaith(s.stateFaith());
            s.setStateFaith(id);
            s.setLastSwitchAt(System.currentTimeMillis());
            MigrationLogic.resolvePending(s, usePrivilege ? "FOUND_PRIVILEGE" : "FOUND", System.currentTimeMillis());
        }
        save();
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
            data.religions.put(id, r);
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
        if (!target.isEmpty() && !data.religions.containsKey(target))
            return "FAILED: unknown religion " + target;
        boolean cultRaise = "CULT".equalsIgnoreCase(authority);
        if (!target.isEmpty() && !"FORCED".equalsIgnoreCase(authority) && !cultRaise) {
            Religion rel = data.religions.get(target);
            if (rel != null && !ParityRules.choosable(rel.isCult(), rel.active()))
                return rel.isCult()
                        ? "FAILED: a Cult of the State cannot be adopted — it is raised by a Fascist leader, never chosen (§F10)."
                        : "FAILED: " + target + " is not an active religion.";
        }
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
                + "; rededicated=" + rededicated + ", contested=" + contested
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
        FactionSettlement s = data.settlement(factionId);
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
        FactionSettlement s = data.settlement(factionId);
        return s == null ? 0 : s.switchShockUntil();
    }

    // ------------------------------------------------------------ hierarchy data (§F10)

    public double censurePressure(UUID factionId) {
        FactionSettlement s = data.settlement(factionId);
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
        if (religionId == null || !data.religions.containsKey(religionId)) return null;
        Temple t = new Temple(UUID.randomUUID(), religionId, factionId, locRef, tier.toUpperCase());
        boolean firstTempleTier = "TEMPLE".equals(t.tier())
                && data.templesOfFaith(religionId).stream().noneMatch(x -> "TEMPLE".equals(x.tier()));
        if (firstTempleTier || "CATHEDRAL".equals(t.tier())) t.setHolySite(true);
        data.temples.put(t.id(), t);
        data.addEvent(System.currentTimeMillis() + "|TEMPLE_REGISTERED " + t.tier() + " of " + religionId
                + " at " + locRef + (t.holySite() ? " (HOLY SITE)" : ""));
        save();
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

    /** A curable vampire near a viewer: an online player or an NPC citizen. */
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

    private String depositOffering(Temple temple, double amount) {
        if (amount > 0 && factions.available() && factions.treasuryDeposit(temple.factionId(), amount))
            return " The offering was deposited into the temple faction's treasury.";
        return " The offering was consumed by the rite.";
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

    /** Vampire players and citizens within 32 blocks of the viewer (command / GUI listing). */
    public List<CureCandidate> cureCandidates(Player viewer) {
        List<CureCandidate> out = new ArrayList<>();
        if (viewer == null || viewer.getWorld() == null) return out;
        double radius = 32;
        if (races.available()) {
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                if (p.getWorld() == null || !p.getWorld().equals(viewer.getWorld())) continue;
                if (p.getLocation().distance(viewer.getLocation()) > radius) continue;
                if (races.isVampire(p.getUniqueId()))
                    out.add(new CureCandidate(p.getName(), "PLAYER", p.getUniqueId(), null, ""));
            }
        }
        if (npcs.available()) {
            for (NpcsHook.CitizenInfo c : npcs.citizens()) {
                if (!c.alive() || !c.vampire()) continue;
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
     * The vampire CURE RITE for a player patient, performed by the
     * officiant at the nearest registered temple. Returns a
     * player-facing result ("FAILED: ..." on any refusal/failure).
     * The PATIENT pays the offering; on a CATHEDRAL rite failure the
     * offering is consumed and ArgutusRaces softens the sunlight.
     */
    public String performCure(Player officiant, Player patient) {
        if (officiant == null || patient == null) return "FAILED: an officiant and a patient are required.";
        if (!races.available()) return "FAILED: the cure rite is unavailable — ArgutusRaces is not present.";
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Temple temple = nearestTemple(patient.getLocation(), radius);
        if (temple == null) return "FAILED: no temple is near " + patient.getName()
                + " — the rite must be performed at a temple (within " + (int) radius + " blocks).";
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return offRefusal;
        if (!races.isVampire(patient.getUniqueId()))
            return "FAILED: " + patient.getName() + " is not a vampire.";
        long now = System.currentTimeMillis();
        long since = races.vampireSinceMillis(patient.getUniqueId());
        long age = since > 0 ? now - since : now; // unknown onset reads as ancient (CATHEDRAL)
        String required = CureMath.tierForAge(age,
                cfg().getLong("cure.fresh-days", 1) * 86_400_000L,
                cfg().getLong("cure.established-days", 30) * 86_400_000L);
        if (CureMath.tierRank(temple.tier()) < CureMath.tierRank(required))
            return "FAILED: this vampirism is too old — it requires a " + required
                    + " (this is a " + temple.tier() + ").";
        Religion rel = religion(temple.religionId());
        if (rel == null) return "FAILED: this temple's faith is unknown.";
        CureMath.Posture posture = CureMath.posture(rel.tenets());
        if (posture == CureMath.Posture.REFUSE) {
            data.addEvent(now + "|CURE_REFUSED faith=" + rel.id() + " patient=" + patient.getName()
                    + " (faith will not cure; the asking was reported)");
            save();
            return "FAILED: " + rel.name() + " will not cure vampirism — its tenets embrace death and undeath."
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
                    + " The offering of " + fmt(amount) + " was consumed.";
        }
        if (!races.cureVampire(patient.getUniqueId())) {
            if (amount > 0) vault.deposit(patient.getUniqueId(), amount); // refund — the curse would not lift
            return "FAILED: the rite could not lift the curse — the offering was returned.";
        }
        String depositNote = depositOffering(temple, amount);
        grantCurePrestige(temple, patient.getUniqueId(), now);
        // §F13.7 (R49): the cure is PROVISIONAL — CURED-UNCONFIRMED until the
        // confirmation pilgrimage is walked inside the deadline.
        markCuredUnconfirmed(PilgrimState.playerKey(patient.getUniqueId()), patient.getName(),
                rel.id(), temple.tier() + " of " + rel.name(), now);
        data.addEvent(now + "|CURE faith=" + rel.id() + " patient=" + patient.getName()
                + " tier=" + required + " offering=" + fmt(amount) + " (PROVISIONAL — confirmation pilgrimage owed, §F13.7)");
        save();
        return "The rite is complete — " + patient.getName() + " is cured of vampirism at the "
                + temple.tier() + " of " + rel.name() + ". Offering: " + fmt(amount) + "." + depositNote
                + " §6The cure is PROVISIONAL: walk the confirmation pilgrimage to a holy site of "
                + rel.name() + " within " + cfg().getLong("pilgrimage.confirmation-deadline-days", 30)
                + " days, or the vampirism returns — in stages (§F13.7).";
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
     * The cure rite for an NPC citizen patient. Design choices (1.1.0):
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
        if (!citizen.vampire())
            return "FAILED: " + cname + " is not a vampire (or the citizen record carries no subrace).";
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
            return "FAILED: a citizen's vampirism requires a " + required + " (this is a " + temple.tier() + ").";
        Religion rel = religion(temple.religionId());
        if (rel == null) return "FAILED: this temple's faith is unknown.";
        long now = System.currentTimeMillis();
        CureMath.Posture posture = CureMath.posture(rel.tenets());
        if (posture == CureMath.Posture.REFUSE) {
            data.addEvent(now + "|CURE_REFUSED faith=" + rel.id() + " citizen=" + cname
                    + " (faith will not cure; the asking was reported)");
            save();
            return "FAILED: " + rel.name() + " will not cure vampirism — its tenets embrace death and undeath."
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
                rel.id(), temple.tier() + " of " + rel.name(), now);
        String depositNote = depositOffering(temple, amount);
        grantCurePrestige(temple, citizenId, now);
        data.addEvent(now + "|CURE_CITIZEN faith=" + rel.id() + " citizen=" + cname
                + " tier=" + required + " offering=" + fmt(amount) + " paid-by-officiant"
                + " (PROVISIONAL — confirmation pilgrimage owed, §F13.7)");
        save();
        return "The rite is complete — " + cname + " is cured of vampirism at the " + temple.tier()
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
                            String faithName, boolean officiantPays) {
        static CureQuote refused(String why) { return new CureQuote(why, 0, "", "", "", false); }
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
        if (!races.isVampire(patient.getUniqueId()))
            return CureQuote.refused(patient.getName() + " is not a vampire.");
        long now = System.currentTimeMillis();
        long since = races.vampireSinceMillis(patient.getUniqueId());
        long age = since > 0 ? now - since : now;
        String required = CureMath.tierForAge(age,
                cfg().getLong("cure.fresh-days", 1) * 86_400_000L,
                cfg().getLong("cure.established-days", 30) * 86_400_000L);
        if (CureMath.tierRank(temple.tier()) < CureMath.tierRank(required))
            return CureQuote.refused("this vampirism is too old — it requires a " + required
                    + " (this is a " + temple.tier() + ").");
        Religion rel = religion(temple.religionId());
        if (rel == null) return CureQuote.refused("this temple's faith is unknown.");
        CureMath.Posture posture = CureMath.posture(rel.tenets());
        if (posture == CureMath.Posture.REFUSE)
            return CureQuote.refused(rel.name() + " will not cure vampirism — its tenets embrace death and undeath.");
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return CureQuote.refused("no priest of this faith is present — the officiant's faction must hold "
                    + rel.name() + " as its state faith, or a priest citizen of the faith must attend.");
        double amount = CureMath.cost(baseCureCost(required), posture,
                cfg().getDouble("cure.mission-multiplier", 0.5));
        return new CureQuote(null, amount, required, temple.tier(), rel.name(), false);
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
        if (!citizen.vampire())
            return CureQuote.refused(cname + " is not a vampire (or the citizen record carries no subrace).");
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
            return CureQuote.refused("a citizen's vampirism requires a " + required + " (this is a " + temple.tier() + ").");
        Religion rel = religion(temple.religionId());
        if (rel == null) return CureQuote.refused("this temple's faith is unknown.");
        CureMath.Posture posture = CureMath.posture(rel.tenets());
        if (posture == CureMath.Posture.REFUSE)
            return CureQuote.refused(rel.name() + " will not cure vampirism — its tenets embrace death and undeath.");
        String ownFaith = faithOfNpc(citizenId);
        Religion ownRel = ownFaith.isEmpty() ? null : religion(ownFaith);
        if (ownRel != null && CureMath.posture(ownRel.tenets()) == CureMath.Posture.REFUSE)
            return CureQuote.refused(cname + " refuses the rite — their own faith (" + ownRel.name() + ") embraces the condition.");
        if (!priestPresent(officiant, temple, NpcsHook.parseLocRef(temple.locRef()), radius))
            return CureQuote.refused("no priest of this faith is present — the officiant's faction must hold "
                    + rel.name() + " as its state faith, or a priest citizen of the faith must attend.");
        double amount = CureMath.cost(baseCureCost(required), posture,
                cfg().getDouble("cure.mission-multiplier", 0.5));
        return new CureQuote(null, amount, required, temple.tier(), rel.name(), true);
    }

    // ------------------------------------------------------------ affiliation (§F6)

    /** A player's declared faith (§F6: voluntary, self-declared), "" when none. */
    public String playerFaithOf(UUID playerId) {
        return playerId == null ? "" : data.playerFaith.getOrDefault(playerId, "");
    }

    /**
     * Declare (or leave) a personal faith. §F13.9: a pilgrimage declared
     * under the old faith lapses at conversion. §F13.7: declaring a
     * DIFFERENT faith before confirming lapses the pending confirmation
     * (the relapse clock keeps running — the cure stays provisional).
     */
    public String setPlayerFaith(Player p, String religionId) {
        if (p == null) return "FAILED: no player";
        String target = religionId == null ? "" : religionId;
        if (!target.isEmpty() && !data.religions.containsKey(target)) return "FAILED: unknown religion " + target;
        // PARITY (1.2.3, audit V-12): a declared faith must be
        // CHOOSABLE (ParityRules) — the GUI Declare page has always
        // hidden cults and inactive faiths; the text leg could
        // declare either. A cult is a state imposition, not a §F6
        // affiliation; an inactive faith is closed.
        if (!target.isEmpty()) {
            Religion rel = data.religions.get(target);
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

    /** Valid destinations for a faith (§F13.2): holy sites + relic temples of that faith. */
    public List<Temple> destinationsFor(String faithId) {
        List<Temple> out = new ArrayList<>();
        if (faithId == null || faithId.isEmpty()) return out;
        for (Temple t : data.temples.values())
            if (PilgrimageMath.destinationEligible(t.religionId(), faithId, t.tier(), t.holySite(), hasRelic(t)))
                out.add(t);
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

    public PilgrimState pilgrimState(String key) { return data.pilgrim(key); }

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
        PilgrimState st = data.pilgrim(key);
        if (st == null || !st.active()) return "FAILED: no active pilgrimage.";
        st.clearJourney();
        data.addEvent(System.currentTimeMillis() + "|PILGRIMAGE_LAPSED pilgrim=" + st.displayName() + " reason=" + reason);
        save();
        return "OK: the pilgrimage has lapsed (" + reason + "). No penalty; the road may be declared again.";
    }

    /** Honest-travel void (R50) / death lapse (§F13.3): no cooldown either way. */
    public void lapsePilgrimage(String key, String reason) {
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
            depositOffering(dest, amount);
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

    /** Set by BOTH cure rites on success: the cure is PROVISIONAL from this instant. */
    private void markCuredUnconfirmed(String key, String displayName, String cureFaith, String templeName, long now) {
        PilgrimState st = data.pilgrimOrCreate(key);
        st.setDisplayName(displayName);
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
        PilgrimState st = playerId == null ? null : data.pilgrim(PilgrimState.playerKey(playerId));
        return st == null ? "NONE" : st.cureState();
    }

    /**
     * The R49 staged relapse, on the daily cycle: deadline → one stage
     * per relapse-stage-days → FULL RELAPSE restores the VAMPIRE subrace
     * (players via the Races seam; citizens via the NPCs subrace field).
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
            tellPilgrim(st, "§c[Faith] The unconfirmed cure fails further: " + stageName
                    + " (stage " + stage + " of " + maxStages + "). "
                    + (stage < maxStages ? "The road is still there — complete the confirmation pilgrimage and the cure re-seals."
                                         : "The vampirism has returned in full. Only a fresh cure starts over."));
            st.setRelapseToldStage(stage);
            if (stage >= maxStages) {
                st.setCureState("VAMPIRE_AGAIN");
                UUID id = st.personId();
                if (id != null && st.citizen()) {
                    if (npcs.available()) npcs.setCitizenSubrace(id, "VAMPIRE");
                } else if (id != null) {
                    boolean restored = races.restoreVampire(id);
                    if (!restored) plugin.getLogger().warning("FULL RELAPSE for " + st.displayName()
                            + ": ArgutusRaces does not expose restoreVampire(UUID) — the subrace restore is pending the Races seam (§F13.7).");
                    data.addEvent(now + "|FULL_RELAPSE pilgrim=" + st.displayName() + " racesRestore=" + restored);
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
        PilgrimState st = playerId == null ? null : data.pilgrim(PilgrimState.playerKey(playerId));
        return st != null && st.active();
    }

    /** Protection class for the ledger: PROTECTED / COMBATANT / ORDINARY (PilgrimageMath). */
    public String protectionOf(UUID playerId, boolean escort) {
        PilgrimState st = playerId == null ? null : data.pilgrim(PilgrimState.playerKey(playerId));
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
        double radius = cfg().getDouble("cure.temple-radius", 16);
        Temple temple = nearestTemple(recipient.getLocation(), radius);
        if (temple == null) return "FAILED: no temple is near " + recipient.getName() + " — the blessing is given at a temple.";
        String offRefusal = officiantTempleRefusal(officiant, radius);
        if (offRefusal != null) return offRefusal;
        Religion rel = religion(temple.religionId());
        if (rel == null) return "FAILED: this temple's faith is unknown.";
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
        String depositNote = depositOffering(temple, amount);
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
        String depositNote = depositOffering(temple, amount);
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
        PilgrimState st = playerId == null ? null : data.pilgrim(PilgrimState.playerKey(playerId));
        return st != null && PilgrimageMath.blessingActive(st.blessingUntil(), System.currentTimeMillis());
    }

    public boolean citizenBlessingActive(UUID citizenId) {
        PilgrimState st = citizenId == null ? null : data.pilgrim(PilgrimState.citizenKey(citizenId));
        return st != null && PilgrimageMath.blessingActive(st.blessingUntil(), System.currentTimeMillis());
    }

    public long blessingUntil(UUID playerId) {
        PilgrimState st = playerId == null ? null : data.pilgrim(PilgrimState.playerKey(playerId));
        return st == null ? 0 : st.blessingUntil();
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
        Religion parent = data.religions.get(parentId);
        if (parent == null) return null;
        String epithet = EPITHETS.get(random.nextInt(EPITHETS.size()));
        String id = parentId + "_heresy_" + (++data.heresySeq);
        Religion h = new Religion(id, parent.name() + " " + epithet, founderType, founderId,
                parent.tenets(), parent.proselytizing(), System.currentTimeMillis());
        h.setParentId(parentId);
        data.religions.put(id, h);
        data.addEvent(System.currentTimeMillis() + "|HERESY " + h.name() + " (" + id + ") split from " + parentId);
        save();
        return h;
    }

    // ------------------------------------------------------------ daily processing

    private void minuteTick() {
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
        runMigration();
        long now = System.currentTimeMillis();
        cultCollapseCheck(now);
        censureAndSchismDaily(now);
        driftDaily(now);
        heresyTempleContest();
        prophetDaily(now);
        relapseDaily(now);              // §F13.7 R49 staged relapse
        citizenConfirmationDaily(now);  // §F13.7 citizen confirmation requests (highest priority)
        citizenPilgrimageDaily(now);    // §F13.4 citizen transit/stay/return
        similarityRecheckDaily(now);    // §F13.9 R53 occupied-site divergence re-read
        save();
    }

    private void cultCollapseCheck(long now) {
        if (!factions.available()) return;
        for (FactionsHook.FactionInfo f : factions.allFactions()) {
            String state = stateFaithOf(f.id());
            if (state.startsWith("CULT_OF_STATE:") && !SwitchGate.isFascist(f.governmentId())) {
                Religion cult = data.religions.get(state);
                if (cult != null) cult.setState("HISTORICAL");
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
            Religion r = data.religions.get(state);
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
        for (Temple t : data.temples.values())
            templesByFaction.computeIfAbsent(t.factionId(), k -> new ArrayList<>()).add(t);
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
            double step = temples.isEmpty()
                    ? FaithCoreMath.dailyDrift(0, false, missionaryRate)
                    : FaithCoreMath.dailyDrift(templeRate, priest, 0);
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
