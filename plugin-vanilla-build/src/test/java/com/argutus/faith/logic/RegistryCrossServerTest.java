package com.argutus.faith.logic;

import com.argutus.faith.merge.FaithRegistryMerge;
import com.argutus.faith.model.*;
import com.argutus.faith.store.FaithData;
import com.argutus.faith.store.RegistryStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** §F15 pins 1–16 (CROSS-SERVER-DESIGN §11). */
class RegistryCrossServerTest {
    static Religion rel(String id, String founderType, String founderId, Boolean stamp) {
        Religion r = new Religion(id, id, founderType, founderId, List.of("SUN", "HARVEST"), true, 1000L);
        r.setFounderVampire(stamp); return r;
    }

    @Test void pin1_codecRoundTripAndMissingStamp() { // pin 1
        Religion r = rel("faith_a", "PLAYER", "u1", Boolean.TRUE);
        r.setRegistryRevision(7); r.setRegistryWriter("VANILLA"); r.setOwnerServer("HYBRID");
        r.holySites().add(new HolySiteRef("VANILLA", "t-1", "FOUNDING"));
        Religion back = Religion.fromRegistryMap(r.toRegistryMap());
        assertEquals(7, back.registryRevision()); assertEquals("VANILLA", back.registryWriter());
        assertEquals("HYBRID", back.ownerServer()); assertEquals(Boolean.TRUE, back.founderVampire());
        assertEquals(List.of(new HolySiteRef("VANILLA", "t-1", "FOUNDING")), back.holySites());
        Map<String, Object> noStamp = r.toRegistryMap(); noStamp.remove("founder-vampire");
        assertTrue(RegistryMath.stampMissing(Religion.fromRegistryMap(noStamp).founderVampire()));
        assertFalse(Religion.fromRegistryMap(noStamp).founderStamped()); // gate-absent, never derived
    }

    @Test void pin2_revisionDiscipline(@TempDir Path dir) { // pin 2
        RegistryStore st = new RegistryStore(dir.toFile(), 30, 250);
        Religion r = rel("faith_a", "PLAYER", "u1", false); r.setOwnerServer("VANILLA");
        assertEquals(RegistryStore.Status.OK, st.writeReligion(r, 0, "VANILLA", false));
        Religion a = st.loadReligion("faith_a").value(); a.setName("A2");
        Religion b = st.loadReligion("faith_a").value(); b.setName("B2");
        assertEquals(RegistryStore.Status.OK, st.writeReligion(a, 1, "VANILLA", false));
        assertEquals(RegistryStore.Status.STALE, st.writeReligion(b, 1, "HYBRID", false)); // exactly one success
        assertEquals("A2", st.loadReligion("faith_a").value().name());
        assertFalse(RegistryMath.mayRetry(1)); assertTrue(RegistryMath.mayRetry(0)); // retry once only
    }

    @Test void pin3_lockSteal(@TempDir Path dir) throws Exception { // pin 3
        RegistryStore st = new RegistryStore(dir.toFile(), 30, 250);
        assertTrue(st.tryLock("religion", "faith_a", "VANILLA"));
        assertFalse(new RegistryStore(dir.toFile(), 30, 1).tryLock("religion", "faith_a", "HYBRID")); // young lock not stolen
        Path meta = dir.resolve("locks/religion-faith_a.lock/meta");
        Files.writeString(meta, "VANILLA|" + (System.currentTimeMillis() - 31_000));
        RegistryStore other = new RegistryStore(dir.toFile(), 30, 250);
        assertTrue(other.tryLock("religion", "faith_a", "HYBRID")); // stale lock stolen
        assertTrue(other.stealLog().stream().anyMatch(l -> l.contains("REGISTRY_LOCK_STOLEN")));
        other.unlock("religion", "faith_a"); st.unlock("religion", "faith_a");
    }

    @Test void pin4_atomicityAndCorruption(@TempDir Path dir) throws Exception { // pin 4 + §10
        RegistryStore st = new RegistryStore(dir.toFile(), 30, 250);
        Path tmp = dir.resolve("religions/faith_a.yml.tmp");
        Files.createDirectories(tmp.getParent()); Files.writeString(tmp, "religion: [garbage");
        assertEquals(RegistryStore.Status.MISSING, st.loadReligion("faith_a").status()); // temp invisible
        Path live = dir.resolve("religions/faith_a.yml"); Files.writeString(live, "religion:\n- id: [unclosed");
        assertEquals(RegistryStore.Status.CORRUPT, st.loadReligion("faith_a").status());
        assertFalse(live.toFile().exists()); // quarantined by rename, not deleted/overwritten
        assertTrue(Files.list(dir.resolve("religions")).anyMatch(p -> p.getFileName().toString().contains(".corrupt-")));
    }

    @Test void pin5_ownerLaw(@TempDir Path dir) { // pin 5
        RegistryStore st = new RegistryStore(dir.toFile(), 30, 250);
        Religion r = rel("faith_a", "PLAYER", "u1", false); r.setOwnerServer("VANILLA");
        assertEquals(RegistryStore.Status.OK, st.writeReligion(r, 0, "VANILLA", false));
        Religion x = st.loadReligion("faith_a").value(); x.setName("Nope");
        assertEquals(RegistryStore.Status.REFUSED_OWNER, st.writeReligion(x, 1, "HYBRID", true)); // structural refused
        assertEquals(RegistryStore.Status.OK, st.writeReligion(x, 1, "HYBRID", false)); // transactional ok
        // ownership transfer rides the rite write (player record)
        PlayerRegistryRecord pr = new PlayerRegistryRecord(UUID.randomUUID()); pr.setFaith("faith_a"); pr.setOwnerServer("VANILLA");
        assertEquals(RegistryStore.Status.OK, st.writePlayer(pr, "VANILLA"));
        pr.setOwnerServer("HYBRID");
        assertEquals(RegistryStore.Status.OK, st.writePlayer(pr, "HYBRID"));
        assertEquals("HYBRID", st.loadPlayer(pr.player()).value().ownerServer());
    }

    static FaithData seededStore(boolean hybrid) {
        FaithData d = new FaithData();
        for (String id : FaithRegistryMerge.SEEDED) {
            Religion r = rel(id, "SEEDED", "", null); r.setState(hybrid && id.equals("deep_call") ? "HISTORICAL" : "ACTIVE");
            if (hybrid && id.equals("pale_vigil")) r.setName("Pale Vigil (drifted)");
            d.religions.put(id, r);
        }
        return d;
    }

    @Test void pin6_seededMerge() { // pin 6 + JC-8
        FaithRegistryMerge.Result res = new FaithRegistryMerge().merge(seededStore(false), seededStore(true), null);
        assertEquals(4, res.religions.size());
        for (Religion r : res.religions.values()) {
            assertEquals(Boolean.FALSE, r.founderVampire()); assertTrue(r.toRegistryMap().containsKey("founder-vampire"));
            assertEquals("VANILLA", r.ownerServer());
        }
        assertEquals("ACTIVE", res.religions.get("deep_call").state()); // active on either side
        assertNotEquals("Pale Vigil (drifted)", res.religions.get("pale_vigil").name()); // vanilla canonical
        assertTrue(res.report.stream().anyMatch(l -> l.contains("SEEDED DIVERGENCE pale_vigil")));
    }

    @Test void pin7_stampOnce() { // pin 7: Tyler fixture rung 2; cured-before rung 4; unknowable rung 5; no re-derivation
        FaithData v = new FaithData(), h = new FaithData();
        UUID tyler = UUID.randomUUID();
        Religion t = new Religion("tylers_faith", "tylers_faith", "PLAYER", tyler.toString(), List.of("SUN","HARVEST"), true, 2000L);
        v.religions.put(t.id(), t);
        Religion cured = rel("cured_faith", "PLAYER", UUID.randomUUID().toString(), null);
        v.religions.put(cured.id(), cured);
        Religion unknown = rel("unknown_faith", "PLAYER", UUID.randomUUID().toString(), null);
        v.religions.put(unknown.id(), unknown);
        FaithRegistryMerge.StampOracle oracle = new FaithRegistryMerge.StampOracle() {
            public VampireChurchMath.StampResult judge(Religion r) {
                if (r.id().equals("tylers_faith")) return VampireChurchMath.derivePlayerStamp(true, true, true, 1500L, 2000L, false, 0);
                if (r.id().equals("cured_faith")) return VampireChurchMath.derivePlayerStamp(true, true, false, 0, r.createdAt(), true, 500L);
                return VampireChurchMath.StampResult.UNRESOLVED_FALSE;
            }
            public String rung(Religion r) { return r.id().equals("tylers_faith") ? "2" : r.id().equals("cured_faith") ? "4" : "5"; }
        };
        FaithRegistryMerge.Result res = new FaithRegistryMerge().merge(v, h, oracle);
        assertEquals(Boolean.TRUE, res.religions.get("tylers_faith").founderVampire());
        assertTrue(res.stampDecisions.stream().anyMatch(s -> s.contains("tylers_faith") && s.contains("rung=2")));
        assertEquals(Boolean.TRUE, res.religions.get("cured_faith").founderVampire());
        assertEquals(Boolean.FALSE, res.religions.get("unknown_faith").founderVampire());
        assertTrue(res.report.stream().anyMatch(s -> s.contains("FOUNDER_STAMP_UNRESOLVED") && s.contains("unknown_faith")));
        // stamp-once: the ladder runs EXACTLY ONCE per merge tool — a second run on the same instance is refused
        FaithRegistryMerge tool = new FaithRegistryMerge(); tool.merge(new FaithData(), new FaithData(), oracle);
        assertThrows(IllegalStateException.class, () -> tool.merge(new FaithData(), new FaithData(), oracle));
    }

    @Test void pin8_sameNameMerge() { // pin 8
        FaithData v = new FaithData(), h = new FaithData();
        Religion a = rel("sun_church", "PLAYER", UUID.randomUUID().toString(), false); v.religions.put(a.id(), a);
        Religion b = rel("sun_church", "PLAYER", UUID.randomUUID().toString(), false); h.religions.put(b.id(), b);
        UUID templeId = UUID.randomUUID();
        h.temples.put(templeId, new Temple(templeId, "sun_church", UUID.randomUUID(), "w;0;0;0", "TEMPLE"));
        FaithRegistryMerge.Result res = new FaithRegistryMerge().merge(v, h, null);
        assertTrue(res.religions.containsKey("sun_church"));
        assertEquals(1, res.hybridReIds.size());
        String newId = res.hybridReIds.get("sun_church");
        assertTrue(res.religions.containsKey(newId));
        assertEquals(newId, res.hybridLocalRemapped.temples.get(templeId).religionId()); // local refs remapped
    }

    @Test void pin9_playerMergePrecedence() { // pin 9 + JC-9
        assertEquals("HYBRID", RegistryMath.declarationWinner(100, 200));
        assertEquals("VANILLA", RegistryMath.declarationWinner(200, 100));
        assertEquals("VANILLA", RegistryMath.declarationWinner(100, 100)); // tie -> vanilla
        FaithData v = new FaithData(), h = new FaithData();
        UUID p = UUID.randomUUID();
        v.playerFaith.put(p, "faith_a"); h.playerFaith.put(p, "faith_a");
        PilgrimState hp = new PilgrimState(PilgrimState.playerKey(p));
        hp.setCureState("UNCONFIRMED"); hp.setCureFaith("faith_a"); hp.setCureAt(500); hp.setBlessingUntil(900);
        h.pilgrims.put(hp.key(), hp);
        PilgrimState vp = new PilgrimState(PilgrimState.playerKey(p)); vp.setBlessingUntil(100);
        v.pilgrims.put(vp.key(), vp);
        FaithRegistryMerge.Result res = new FaithRegistryMerge().merge(v, h, null);
        PlayerRegistryRecord pr = res.players.get(p);
        assertEquals("UNCONFIRMED", pr.pilgrim().cureState()); // open cure survives
        assertEquals(900, pr.pilgrim().blessingUntil()); // later until wins
    }

    @Test void pin10_f14IdentityFromSharedRecord() { // pin 10: §F14 standings identical from a shared fixture
        for (boolean stamp : new boolean[]{true, false})
            for (CureMath.Posture post : CureMath.Posture.values())
                for (boolean leader : new boolean[]{true, false}) {
                    var a = VampireChurchMath.cureAvailability(post, stamp, leader);
                    Religion shared = rel("faith_a", "PLAYER", "u", stamp); // one record, both server contexts read it
                    var b = VampireChurchMath.cureAvailability(post, shared.founderStamped(), leader);
                    assertEquals(a, b);
                }
    }

    @Test void pin11_urgingTrigger(@TempDir Path dir) throws Exception { // pin 11 — REWRITTEN (fix wave, audit L4): the urging RATE is asserted through the production drift path, not as a literal
        assertTrue(VampireChurchMath.urgingApplies(true, true));
        assertFalse(VampireChurchMath.urgingApplies(true, false));
        assertFalse(VampireChurchMath.urgingApplies(false, true));
        // The shipped config carries the locked rate (a production artifact read, not a tautology).
        var shipped = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                new java.io.File("src/main/resources/config.yml"));
        assertEquals(0.5, shipped.getDouble("drift.urging-percent-per-day"));
        // Production path: a founder-stamped ACTIVE faith's temple urges a citizen at
        // the urging rate through FaithManager.runDaily -> driftDaily; flipping the
        // SHARED record HISTORICAL externally drops the same citizen to the temple rate.
        Object[] fakes = ManagerHarness.installFakes(dir.toFile());
        var npcs = (ManagerHarness.FakeNpcManager) fakes[1];
        var races = (ManagerHarness.FakeRaceManager) fakes[2];
        File shared = dir.resolve("shared").toFile();
        Files.createDirectories(shared.toPath());
        Files.writeString(new File(shared, "merge-report.txt").toPath(), "MERGE REPORT (test fixture)\n");
        com.argutus.faith.FaithManager a = ManagerHarness.manager(dir.resolve("a").toFile(), ManagerHarness.config("VANILLA", shared));
        UUID factionId = UUID.randomUUID(), founder = UUID.randomUUID(), citizen = UUID.randomUUID();
        races.vampires.add(founder); // the founder IS a vampire -> stamp TRUE at founding
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", founder.toString(), null, false);
        assertEquals(Boolean.TRUE, a.religion(faith).founderVampire());
        npcs.records.add(ManagerHarness.citizen(citizen, factionId, "", ""));
        a.registerTemple(faith, factionId, "world;0;64;0", "TEMPLE");
        a.runDaily("2026-11-30");
        assertEquals(faith + "|0.75", a.data().driftProgress.get(citizen),
                "one daily pass drifts the citizen at the URGING rate 0.5 x the §F18.1 SLIGHT compliance multiplier 1.5 "
                        + "(1.2.15: the held temple's compliance pressure composes on top of urging — the base step is still the urging rate)");
        new RegistryStore(shared, 30, 250).mutateReligion(faith, "HYBRID", false, r -> { r.setState("HISTORICAL"); return true; });
        a.runDaily("2026-12-01");
        assertEquals(faith + "|0.975", a.data().driftProgress.get(citizen),
                "with the shared record HISTORICAL (read load-fresh), urging stops: temple rate 0.15 x §F18.1 SLIGHT 1.5 = 0.225 on top of 0.75");
    }

    @Test void pin12_presenceGatePerWorld() { // pin 12 + JC-2
        assertTrue(RegistryMath.presenceGate(1, 10, false, 10.0)); // 10% local share passes
        assertFalse(RegistryMath.presenceGate(0, 10, false, 10.0)); // other world's citizens never counted here
        assertTrue(RegistryMath.presenceGate(0, 10, true, 10.0)); // local temple arm
    }

    @Test void pin13_fadeSingleRunner(@TempDir Path dir) throws Exception { // pin 13 + JC-12 — REWRITTEN (fix wave, audit L4): exercised through FaithManager.runDaily's religion beat, the production caller
        assertFalse(RegistryMath.fadeDue(1, 0)); // temple on the OTHER server (summaries summed) blocks fade
        assertTrue(RegistryMath.fadeDue(0, 0));
        assertEquals(RegistryMath.BeatRunner.OWNER, RegistryMath.beatRunner("VANILLA", "VANILLA", 0, 26, false));
        assertEquals(RegistryMath.BeatRunner.SKIP, RegistryMath.beatRunner("VANILLA", "HYBRID", 1_000, 26, false));
        assertEquals(RegistryMath.BeatRunner.FAILOVER, RegistryMath.beatRunner("VANILLA", "HYBRID", 27 * 3_600_000L, 26, false));
        assertEquals(RegistryMath.BeatRunner.SKIP, RegistryMath.beatRunner("VANILLA", "HYBRID", 27 * 3_600_000L, 26, true)); // live lease blocks
        // Production: two managers, one shared registry, a faith one day from fading.
        ManagerHarness.installFakes(dir.toFile());
        File shared = dir.resolve("shared").toFile();
        Files.createDirectories(shared.toPath());
        Files.writeString(new File(shared, "merge-report.txt").toPath(), "MERGE REPORT (test fixture)\n");
        RegistryStore store = new RegistryStore(shared, 30, 250);
        Religion fading = rel("fading_faith", "PLAYER", "u1", false);
        fading.setOwnerServer("VANILLA"); fading.setTemplelessDays(29);
        assertEquals(RegistryStore.Status.OK, store.writeReligion(fading, 0, "VANILLA", false));
        store.heartbeat("VANILLA"); store.writeSummary("VANILLA", Map.of()); store.writeSummary("HYBRID", Map.of());
        com.argutus.faith.FaithManager a = ManagerHarness.manager(dir.resolve("a").toFile(), ManagerHarness.config("VANILLA", shared));
        com.argutus.faith.FaithManager b = ManagerHarness.manager(dir.resolve("b").toFile(), ManagerHarness.config("HYBRID", shared));
        // Owner heartbeat FRESH: the peer's daily pass performs NO fade.
        b.runDaily("2026-11-30");
        Religion afterPeer = new RegistryStore(shared, 30, 250).loadReligion("fading_faith").value();
        assertEquals("ACTIVE", afterPeer.state());
        assertEquals(29, afterPeer.templelessDays());
        // Owner heartbeat STALE past 26h: the peer claims the lease (exactly one cycle) and runs the beat.
        Path hb = shared.toPath().resolve("heartbeats/VANILLA.yml");
        var hy = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(hb.toFile());
        hy.set("at", System.currentTimeMillis() - 27 * 3_600_000L); hy.save(hb.toFile());
        b.runDaily("2026-11-30");
        Religion afterFailover = new RegistryStore(shared, 30, 250).loadReligion("fading_faith").value();
        assertEquals("HISTORICAL", afterFailover.state(), "failover runner faded the faith");
        assertEquals("VANILLA", afterFailover.ownerServer(), "failover never takes ownership");
        assertTrue(Files.exists(shared.toPath().resolve("leases/fading_faith.yml")), "the cycle lease was claimed");
        b.runDaily("2026-11-30"); // exactly once: a second pass changes nothing
        assertEquals("HISTORICAL", new RegistryStore(shared, 30, 250).loadReligion("fading_faith").value().state());
        // The OWNER runs its own beat with no lease at all (seeded only now, so the
        // peer's failover passes above could not claim it first).
        Religion owned = rel("owner_fade", "PLAYER", "u1", false);
        owned.setOwnerServer("VANILLA"); owned.setTemplelessDays(29);
        assertEquals(RegistryStore.Status.OK, new RegistryStore(shared, 30, 250).writeReligion(owned, 0, "VANILLA", false));
        a.runDaily("2026-11-30");
        assertEquals("HISTORICAL", new RegistryStore(shared, 30, 250).loadReligion("owner_fade").value().state());
        assertFalse(Files.exists(shared.toPath().resolve("leases/owner_fade.yml")), "owner runs lease-free");
    }

    @Test void pin14_holySiteSplit(@TempDir Path dir) throws Exception { // pin 14 + JC-6 — REWRITTEN (fix wave, audit L4): exercised through FaithManager.registerTemple / religion / destinationsFor, the production callers
        List<HolySiteRef> sites = List.of(new HolySiteRef("VANILLA", "t1", "FOUNDING"), new HolySiteRef("HYBRID", "t2", "CATHEDRAL"));
        assertEquals(List.of(sites.get(0)), RegistryMath.destinationsFor(sites, "VANILLA"));
        assertEquals(List.of(sites.get(1)), RegistryMath.destinationsFor(sites, "HYBRID"));
        ManagerHarness.installFakes(dir.toFile());
        File shared = dir.resolve("shared").toFile();
        Files.createDirectories(shared.toPath());
        Files.writeString(new File(shared, "merge-report.txt").toPath(), "MERGE REPORT (test fixture)\n");
        com.argutus.faith.FaithManager a = ManagerHarness.manager(dir.resolve("a").toFile(), ManagerHarness.config("VANILLA", shared));
        com.argutus.faith.FaithManager b = ManagerHarness.manager(dir.resolve("b").toFile(), ManagerHarness.config("HYBRID", shared));
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        UUID factionId = UUID.randomUUID();
        Temple onA = a.registerTemple(faith, factionId, "world;0;64;0", "TEMPLE");
        assertNotNull(onA); assertTrue(onA.holySite());
        // The shared list reads IDENTICALLY on B (one record, both servers).
        assertEquals(a.religion(faith).holySites(), b.religion(faith).holySites());
        assertEquals(1, b.religion(faith).holySites().size());
        assertEquals("VANILLA", b.religion(faith).holySites().get(0).server());
        // destinationsFor (production) offers only THIS server's sites as declare targets.
        assertTrue(a.destinationsFor(faith).stream().anyMatch(t -> t.id().equals(onA.id())));
        assertTrue(b.destinationsFor(faith).stream().noneMatch(t -> t.id().equals(onA.id())),
                "the other world's site is never a declare target from here (JC-6)");
        assertTrue(b.sharedHolySiteLines(faith).stream().anyMatch(l -> l.contains("VANILLA") && l.contains("another world")),
                "the other world's site still displays, world-marked");
    }

    @Test void pin15_justiceSeamSignatures() throws Exception { // pin 15 + JC-10
        var faith = Class.forName("com.argutus.faith.ArgutusFaith");
        assertNotNull(faith.getMethod("stateFaithOf", UUID.class));
        assertNotNull(faith.getMethod("tenetsOf", String.class)); // ADDED in 1.2.13 (absent in 1.2.12)
        assertNotNull(faith.getMethod("majorityFaithOf", UUID.class));
    }

    @Test void pin16_degradedModeRules(@TempDir Path dir) throws Exception { // pin 16 — REWRITTEN (fix wave, audit L4): a real degraded MANAGER refuses shared-state mutations through its production paths; local citizen function continues
        assertTrue(RegistryMath.pilgrimageLapsesOnHop("VANILLA", "HYBRID", true));
        assertFalse(RegistryMath.pilgrimageLapsesOnHop("VANILLA", "VANILLA", true));
        assertFalse(RegistryMath.pilgrimageLapsesOnHop("VANILLA", "HYBRID", false));
        Object[] fakes = ManagerHarness.installFakes(dir.toFile());
        var npcs = (ManagerHarness.FakeNpcManager) fakes[1];
        File shared = dir.resolve("shared").toFile();
        Files.createDirectories(shared.toPath()); // NO merge-report.txt: the offline merge has not run -> degraded
        var cfg = ManagerHarness.config("VANILLA", shared);
        cfg.set("seeded-religions", List.of(Map.of("id", "old_faith", "name", "Old Faith", "marriage", "monogamous",
                "tenets", List.of("SUN", "HARVEST"), "proselytizing", true)));
        com.argutus.faith.FaithManager d = ManagerHarness.manager(dir.resolve("d").toFile(), cfg);
        assertTrue(d.registryDegraded()); assertFalse(d.registryActive());
        // Founding refused, and nothing shared persists.
        String founded = d.foundReligion("New Church", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        assertTrue(founded.startsWith("FAILED: REGISTRY UNAVAILABLE"), founded);
        assertFalse(Files.exists(shared.toPath().resolve("religions")), "no shared record was written");
        assertNull(d.religion("new_church"));
        // The founder-stamp correction refused; the stamp is untouched (the local
        // backfill's rung-1 FALSE for a seeded faith stands — never flipped by the refused write).
        String stamp = d.setFounderStamp("old_faith", true);
        assertTrue(stamp.startsWith("FAILED: REGISTRY UNAVAILABLE"), stamp);
        assertEquals(Boolean.FALSE, d.religion("old_faith").founderVampire());
        // Join (declared faith) refused; nothing is recorded.
        UUID playerId = UUID.randomUUID();
        org.bukkit.entity.Player player = ManagerHarness.player(playerId, "Seeker");
        String joined = d.setPlayerFaith(player, "old_faith");
        assertTrue(joined.startsWith("FAILED: REGISTRY UNAVAILABLE"), joined);
        assertEquals("", d.playerFaithOf(playerId));
        // A rite refuses before any gate or money leg.
        String rite = d.performBlessing(player, player);
        assertTrue(rite.startsWith("FAILED: REGISTRY UNAVAILABLE"), rite);
        // Local-only state continues per the brief: citizen adherence + the local drift beat run.
        UUID factionId = UUID.randomUUID(), citizen = UUID.randomUUID();
        npcs.records.add(ManagerHarness.citizen(citizen, factionId, "", ""));
        assertNotNull(d.registerTemple("old_faith", factionId, "world;0;64;0", "TEMPLE")); // temples are local facts
        d.data().driftProgress.put(citizen, "old_faith|99.9");
        d.runDaily("2026-11-30");
        assertEquals("old_faith", d.faithOfNpc(citizen), "local citizen drift still runs in degraded mode");
    }

    @Test void foundingSuffixOnlyOnCollision() { // JC-5
        Set<String> taken = Set.of("sun_church");
        assertEquals("sun_church", RegistryMath.foundingId("sun_church", x -> false, new Random(1)));
        String id = RegistryMath.foundingId("sun_church", taken::contains, new Random(1));
        assertTrue(id.startsWith("sun_church-") && id.length() > "sun_church-".length());
    }
}
