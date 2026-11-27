package com.argutus.faith;

import com.argutus.faith.hook.FactionsHook;
import com.argutus.faith.hook.NpcsHook;
import com.argutus.faith.hook.VaultHook;
import com.argutus.faith.logic.FaithCoreMath;
import com.argutus.faith.logic.MigrationLogic;
import com.argutus.faith.logic.SettlementLogic;
import com.argutus.faith.logic.SwitchGate;
import com.argutus.faith.logic.Tenets;
import com.argutus.faith.model.FactionSettlement;
import com.argutus.faith.model.Religion;
import com.argutus.faith.model.Temple;
import com.argutus.faith.store.FaithData;
import com.argutus.faith.store.FaithStore;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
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
    private final FaithStore store;
    private FaithData data;
    private final Random random = new Random();

    private static final List<String> EPITHETS = List.of("of the Open Hand", "of the Second Dawn",
            "of the True Tithe", "of the Unveiled", "of the Ashen Path", "of the Listening");

    public FaithManager(JavaPlugin plugin, FactionsHook factions, NpcsHook npcs, VaultHook vault) {
        this.plugin = plugin; this.factions = factions; this.npcs = npcs; this.vault = vault;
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
    private FileConfiguration cfg() { return plugin.getConfig(); }

    // ------------------------------------------------------------ seeds + migration

    private void seedReligions() {
        if (!data.religions.isEmpty()) return;
        for (Map<?, ?> raw : cfg().getMapList("seeded-religions")) {
            String id = raw.get("id") == null ? "" : String.valueOf(raw.get("id"));
            if (id.isEmpty()) continue;
            List<String> tenets = new ArrayList<>();
            if (raw.get("tenets") instanceof List<?> l) for (Object o : l) tenets.add(String.valueOf(o).toUpperCase());
            pluralDoctrines.put(id, "plural".equalsIgnoreCase(String.valueOf(raw.get("marriage"))));
            Religion r = new Religion(id, raw.get("name") == null ? id : String.valueOf(raw.get("name")), "SEEDED", "",
                    tenets, Boolean.TRUE.equals(raw.get("proselytizing")), System.currentTimeMillis());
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

    /**
     * Found a religion. When factionId != null and usePrivilege is set by
     * the caller after a MigrationLogic.privilegeUsable check, the caller
     * waives the Vault charge; this method consumes the privilege and
     * sets the state faith (faith and faction born together, §F9).
     * Returns the new religion id, or "FAILED: ...".
     */
    /** Marriage doctrine (Tyler 2026-11-27): plural where the faith's doctrine says so; default monogamous. */
    public boolean marriageDoctrinePlural(String religionId) {
        if (religionId == null) return false;
        Boolean b = pluralDoctrines.get(religionId);
        if (b != null) return b;
        return cfg().getBoolean("marriage-doctrines." + religionId, false);
    }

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

    /** Fascist Cult of the State (§F10): fixed [Leader, Nation] tenets, id CULT_OF_STATE:<factionId>. */
    public String foundStateCult(UUID factionId, String factionName) {
        String id = "CULT_OF_STATE:" + factionId;
        if (!data.religions.containsKey(id)) {
            Religion r = new Religion(id, "Cult of " + (factionName == null ? "the State" : factionName),
                    "NPC", "", Tenets.CULT_TENETS, false, System.currentTimeMillis());
            data.religions.put(id, r);
        }
        return switchStateFaith(factionId, id, null, "NORMAL");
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
        if (!target.isEmpty() && !data.religions.containsKey(target) && !target.startsWith("CULT_OF_STATE:"))
            return "FAILED: unknown religion " + target;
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
            long daysSince = s.lastSwitchAt() == 0 ? Long.MAX_VALUE / 86_400_000L : (now - s.lastSwitchAt()) / 86_400_000L;
            String verdict = SwitchGate.evaluate(new SwitchGate.GateInput(gov, daysSince,
                    cfg().getInt("switching.cooldown-days", 30), cfg().getInt("switching.fascist-cooldown-days", 14),
                    isAtWar(factionId), false, privilege, s.freedomLockUntil(), now,
                    share, hasTemple, target.isEmpty(), cfg().getDouble("switching.presence-percent", 10)));
            if (!"OK".equals(verdict)) return "FAILED: " + verdict;
        }

        // Consequences snapshot BEFORE the change.
        Map<String, Integer> counts = citizenFaithCounts(factionId);
        String oldFaith = s.stateFaith();
        double oldShare = oldFaith.isEmpty() ? 0 : FaithCoreMath.sharePercent(counts, oldFaith);
        boolean remnant = !oldFaith.isEmpty() && !oldFaith.equals(target) && FaithCoreMath.loyalistRemnantForms(oldShare);

        // Rededication: pay per registered temple or it stays with the old faith as CONTESTED.
        double perTemple = cfg().getDouble("switching.rededication-cost-per-temple", 100);
        int rededicated = 0, contested = 0;
        for (Temple t : data.templesOfFaction(factionId)) {
            if (t.religionId().equals(target)) { t.setContested(false); continue; }
            if (!target.isEmpty() && factions.available() && factions.treasuryWithdraw(factionId, perTemple)) {
                t.setReligionId(target); t.setContested(false); rededicated++;
            } else if (!t.religionId().isEmpty()) { t.setContested(true); contested++; }
        }

        s.setPreviousFaith(oldFaith);
        s.setStateFaith(target);
        s.setLastSwitchAt(now);
        s.setSwitchShockUntil(now + cfg().getLong("switching.shock-days", 14) * 86_400_000L);
        if (privilege) MigrationLogic.consumePrivilege(s, now);
        MigrationLogic.resolvePending(s, target.isEmpty() ? "NONE" : "ADOPT", now);
        String how = forced ? "FORCED" : (privilege ? "PRIVILEGE" : SwitchGate.authorityFor(gov).name()
                + (SwitchGate.isVoteGovernment(gov) ? " (vote passed — v1 leader-confirmed, §F12)" : ""));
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
     */
    public Temple registerTemple(String religionId, UUID factionId, String locRef, String tier) {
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
            data.lastDailyDate = today;
            runDaily(today);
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
        Map<UUID, Boolean> factionHasPriestOf = new HashMap<>(); // key: faction — priest presence per temple faith checked inline
        for (NpcsHook.CitizenInfo c : citizens) {
            if (!c.alive() || c.ownerFactionId() == null) continue;
            UUID fid = c.ownerFactionId();
            String current = data.citizenFaith.getOrDefault(c.id(), "");
            List<Temple> temples = data.templesOfFaction(fid);
            String targetFaith = null; boolean priest = false;
            if (!temples.isEmpty()) {
                Temple t = temples.get(0);
                targetFaith = t.religionId();
                for (NpcsHook.CitizenInfo other : citizens)
                    if (other.priest() && fid.equals(other.ownerFactionId())
                            && targetFaith.equals(data.citizenFaith.getOrDefault(other.id(), ""))) { priest = true; break; }
            } else if (!missionaryFaith.isEmpty()) {
                targetFaith = missionaryFaith;
            }
            if (targetFaith == null || targetFaith.equals(current)) { data.driftProgress.remove(c.id()); continue; }
            double step = temples.isEmpty()
                    ? FaithCoreMath.dailyDrift(0, false, missionaryRate)
                    : FaithCoreMath.dailyDrift(templeRate, priest, 0);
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
        for (Religion r : data.religions.values()) {
            if (!r.isHeresy()) continue;
            for (FactionSettlement s : data.settlements.values()) {
                if (!r.id().equals(s.stateFaith())) continue;
                for (Temple t : data.templesOfFactionAndFaith(s.factionId(), r.parentId())) t.setContested(true);
            }
        }
    }

    /** Prophet event (§F1): ~1/server/month — daily chance, needs >= min citizens of some faith. */
    private void prophetDaily(long now) {
        if (!npcs.available()) return;
        double chance = cfg().getDouble("prophet.daily-chance", 0.03);
        int min = cfg().getInt("prophet.min-citizens-of-faith", 5);
        if (random.nextDouble() >= chance) return;
        Map<String, List<UUID>> byFaith = new HashMap<>();
        for (NpcsHook.CitizenInfo c : npcs.citizens()) {
            if (!c.alive()) continue;
            String f = data.citizenFaith.getOrDefault(c.id(), "");
            if (!f.isEmpty()) byFaith.computeIfAbsent(f, k -> new ArrayList<>()).add(c.id());
        }
        for (Map.Entry<String, List<UUID>> e : byFaith.entrySet()) {
            if (!FaithCoreMath.prophetEligible(e.getValue().size(), min)) continue;
            UUID prophet = e.getValue().get(random.nextInt(e.getValue().size()));
            // The prophet's own faction: find via census.
            UUID homeFaction = null;
            for (NpcsHook.CitizenInfo c : npcs.citizens()) if (c.id().equals(prophet)) homeFaction = c.ownerFactionId();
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
