package com.argutus.faith.logic;

import com.argutus.faith.FaithManager;
import com.argutus.faith.merge.FaithRegistryMerge;
import com.argutus.faith.model.PilgrimState;
import com.argutus.faith.model.PlayerRegistryRecord;
import com.argutus.faith.model.Religion;
import com.argutus.faith.model.Temple;
import com.argutus.faith.store.FaithData;
import com.argutus.faith.store.FaithStore;
import com.argutus.faith.store.RegistryStore;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * §F15 FIX WAVE manager-level pins (audit L1/L2/L3/L5 + JC-7): two real
 * FaithManager instances over one shared registry directory, driven through
 * the production rite/founding/beat paths — no helper-only assertions.
 */
class RegistryFixWaveTest {

    private static File sharedWithReport(Path dir) throws Exception {
        File shared = dir.resolve("shared").toFile();
        Files.createDirectories(shared.toPath());
        Files.writeString(new File(shared, "merge-report.txt").toPath(), "MERGE REPORT (test fixture)\n");
        return shared;
    }

    private static FaithManager server(Path dir, String name, String serverId, File shared) {
        return ManagerHarness.manager(dir.resolve(name).toFile(), ManagerHarness.config(serverId, shared));
    }

    /** L1: a blessing granted on server A bars a turning judged on server B (the
     * blessingActive transmission seam), and a cure worked on A is visible on B. */
    @Test void blessingAndCureCrossServers(@TempDir Path dir) throws Exception {
        Object[] fakes = ManagerHarness.installFakes(dir.toFile());
        var factions = (ManagerHarness.FakeFactionManager) fakes[0];
        var npcs = (ManagerHarness.FakeNpcManager) fakes[1];
        var races = (ManagerHarness.FakeRaceManager) fakes[2];
        File shared = sharedWithReport(dir);
        FaithManager a = server(dir, "a", "VANILLA", shared);
        FaithManager b = server(dir, "b", "HYBRID", shared);
        assertTrue(a.registryActive() && b.registryActive());

        UUID factionId = UUID.randomUUID(), founder = UUID.randomUUID();
        UUID officiantId = UUID.randomUUID(), recipientId = UUID.randomUUID(), patientId = UUID.randomUUID();
        factions.factions.put(factionId, new com.argutus.factions.model.Faction(factionId, "Dawnlands", "REPUBLIC", officiantId));
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", founder.toString(), null, false);
        assertFalse(faith.startsWith("FAILED"), faith);
        // priest citizen of the faith, standing at the temple anchor
        UUID priestId = UUID.randomUUID();
        npcs.records.add(ManagerHarness.citizen(priestId, factionId, "PRIEST", "world;0;64;0"));
        a.setFaithOfNpc(priestId, faith);
        Temple temple = a.registerTemple(faith, factionId, "world;0;64;0", "TEMPLE");
        assertNotNull(temple);

        Player officiant = ManagerHarness.player(officiantId, "Officiant");
        Player recipient = ManagerHarness.player(recipientId, "Recipient");
        String blessed = a.performBlessing(officiant, recipient);
        assertTrue(blessed.startsWith("The blessing of"), blessed);
        assertTrue(b.blessingActive(recipientId), "blessing granted on A must bar a turning judged on B");
        assertTrue(b.blessingUntil(recipientId) > System.currentTimeMillis());

        String warded = a.performWard(officiant, recipient);
        assertTrue(warded.startsWith("The Ward of"), warded);
        assertTrue(b.wardActive(recipientId), "a ward granted on A holds on B");
        assertEquals(faith, b.pilgrimState(PilgrimState.playerKey(recipientId)).wardFaith());

        races.vampires.add(patientId); races.since.put(patientId, System.currentTimeMillis());
        Player patient = ManagerHarness.player(patientId, "Patient");
        String cured = a.performCure(officiant, patient);
        assertTrue(cured.startsWith("The rite is complete"), cured);
        assertEquals("UNCONFIRMED", b.cureStateOf(patientId), "a cure worked on A is visible on B");
        assertEquals(faith, b.pilgrimState(PilgrimState.playerKey(patientId)).cureFaith());

        // join / leave (declared faith) crosses too
        String joined = a.setPlayerFaith(recipient, faith);
        assertTrue(joined.startsWith("OK"), joined);
        assertEquals(faith, b.playerFaithOf(recipientId));
        assertTrue(a.setPlayerFaith(recipient, "").startsWith("OK"));
        assertEquals("", b.playerFaithOf(recipientId));
    }

    /** L2: a mount lost mid-run degrades the manager at the next write; the mount's
     * return re-verifies (§7.5) before registry writes resume. */
    @Test void midRunMountLossDegradesAtWriteTime(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = sharedWithReport(dir);
        FaithManager a = server(dir, "a", "VANILLA", shared);
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        assertTrue(a.setFounderStamp(faith, true).startsWith("OK"));

        Files.delete(new File(shared, "merge-report.txt").toPath()); // the mount is gone
        String refused = a.setFounderStamp(faith, false);
        assertTrue(refused.startsWith("FAILED: REGISTRY UNAVAILABLE"), refused);
        assertFalse(a.registryActive());
        assertTrue(a.registryDegraded());
        RegistryStore fresh = new RegistryStore(shared, 30, 250);
        assertEquals(Boolean.TRUE, fresh.loadReligion(faith).value().founderVampire(), "the refused write persisted nothing");

        Files.writeString(new File(shared, "merge-report.txt").toPath(), "MERGE REPORT (test fixture)\n"); // the mount returns
        assertTrue(a.setFounderStamp(faith, false).startsWith("OK"), "re-verify on mount return resumes registry mode");
        assertTrue(a.registryActive());
        assertEquals(Boolean.FALSE, new RegistryStore(shared, 30, 250).loadReligion(faith).value().founderVampire());
    }

    /** L3 cadence: heartbeats publish every registry tick; summaries republish only
     * on the registry.summary-refresh-minutes cadence (the key is read + honoured). */
    @Test void summaryRefreshCadenceHonoured(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = sharedWithReport(dir);
        FaithManager a = server(dir, "a", "VANILLA", shared);
        File summary = new File(shared, "summaries/VANILLA.yml");
        assertFalse(summary.exists());
        a.registryTick(); // first tick: summary due (never published) + heartbeat
        assertTrue(summary.exists());
        long first = YamlConfiguration.loadConfiguration(summary).getLong("written-at");
        assertTrue(new File(shared, "heartbeats/VANILLA.yml").exists());
        Thread.sleep(5);
        a.registryTick(); // inside the 15-minute cadence: summary NOT republished
        assertEquals(first, YamlConfiguration.loadConfiguration(summary).getLong("written-at"));
        a.getPluginConfig().set("registry.summary-refresh-minutes", 0); // cadence 0: every tick republishes
        Thread.sleep(5);
        a.registryTick();
        assertTrue(YamlConfiguration.loadConfiguration(summary).getLong("written-at") > first);
    }

    /** JC-7: an active pilgrimage declared on A lapses on B — the record crossed,
     * the road did not; the lapse itself is written back through the registry. */
    @Test void pilgrimageLapsesOnServerHop(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = sharedWithReport(dir);
        FaithManager a = server(dir, "a", "VANILLA", shared);
        FaithManager b = server(dir, "b", "HYBRID", shared);
        UUID factionId = UUID.randomUUID(), pilgrimId = UUID.randomUUID();
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        a.registerTemple(faith, factionId, "world;0;64;0", "TEMPLE");
        Temple dest = a.registerTemple(faith, factionId, "world;1000;64;0", "CATHEDRAL");
        assertNotNull(dest); assertTrue(dest.holySite());
        Player pilgrim = ManagerHarness.player(pilgrimId, "Pilgrim");
        assertTrue(a.setPlayerFaith(pilgrim, faith).startsWith("OK"));
        a.getPluginConfig().set("pilgrimage.offering-player-default", 0.0);
        String declared = a.declarePilgrimage(pilgrim, dest, null);
        assertTrue(declared.startsWith("The road is declared"), declared);
        RegistryStore store = new RegistryStore(shared, 30, 250);
        PlayerRegistryRecord rec = store.loadPlayer(pilgrimId).value();
        assertEquals("VANILLA", rec.pilgrimWorld());
        assertTrue(rec.pilgrim().active());

        PilgrimState seenOnB = b.pilgrimState(PilgrimState.playerKey(pilgrimId)); // first read on B judges the hop
        assertNotNull(seenOnB);
        assertEquals("IDLE", seenOnB.status(), "the journey lapses on hop (JC-7)");
        PlayerRegistryRecord after = store.loadPlayer(pilgrimId).value();
        assertEquals("IDLE", after.pilgrim().status());
        assertEquals("", after.pilgrimWorld());
    }

    /** S1: a shared record corrupted on disk reads ABSENT at the manager layer too —
     * the boot cache must not keep serving it (fail-closed). */
    @Test void corruptRecordReadsAbsentAgainstBootCache(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = sharedWithReport(dir);
        FaithManager a = server(dir, "a", "VANILLA", shared);
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        assertNotNull(a.religion(faith)); // boot/sync cache now holds it
        File record = new File(shared, "religions/" + faith + ".yml");
        assertTrue(record.exists());
        Files.writeString(record.toPath(), "religion:\n- id: [unclosed");
        assertNull(a.religion(faith), "corrupt reads ABSENT, never the cached copy");
        assertFalse(record.exists(), "the corrupt file was quarantined by rename");
    }

    /** L5: the merge tool's install PERSISTS the re-id remapped hybrid store (and
     * vanilla's), and the registry carries both records under their ids. */
    @Test void mergeInstallPersistsRemappedLocalStores(@TempDir Path dir) throws Exception {
        FaithData v = new FaithData(), h = new FaithData();
        for (String id : FaithRegistryMerge.SEEDED) {
            v.religions.put(id, new Religion(id, id, "SEEDED", "", List.of("SUN", "HARVEST"), true, 1000L));
            h.religions.put(id, new Religion(id, id, "SEEDED", "", List.of("SUN", "HARVEST"), true, 1000L));
        }
        UUID founderV = UUID.randomUUID(), founderH = UUID.randomUUID(), citizen = UUID.randomUUID(), player = UUID.randomUUID(), faction = UUID.randomUUID();
        v.religions.put("sun_church", new Religion("sun_church", "Sun Church", "PLAYER", founderV.toString(), List.of("SUN", "HARVEST"), true, 2000L));
        h.religions.put("sun_church", new Religion("sun_church", "Sun Church", "PLAYER", founderH.toString(), List.of("SUN", "HARVEST"), true, 2000L));
        UUID templeId = UUID.randomUUID();
        h.temples.put(templeId, new Temple(templeId, "sun_church", faction, "world;0;64;0", "TEMPLE"));
        h.citizenFaith.put(citizen, "sun_church");
        h.playerFaith.put(player, "sun_church");
        PilgrimState ps = new PilgrimState(PilgrimState.playerKey(player));
        ps.setFaith("sun_church"); ps.setCureFaith("sun_church"); ps.setBlessingFaith("sun_church"); ps.setWardFaith("sun_church");
        h.pilgrims.put(ps.key(), ps);
        var settlement = h.settlementOrCreate(faction); settlement.setStateFaith("sun_church");
        h.driftProgress.put(citizen, "sun_church|3");
        h.remnants.add(faction + "|sun_church|123");
        File vDir = dir.resolve("vdata").toFile(), hDir = dir.resolve("hdata").toFile();
        new FaithStore(vDir).save(v); new FaithStore(hDir).save(h);
        File shared = dir.resolve("shared").toFile();

        FaithRegistryMerge.main(new String[]{vDir.getAbsolutePath(), hDir.getAbsolutePath(), shared.getAbsolutePath()});

        assertTrue(new File(shared, "merged.marker").exists(), "install completes (marker written)");
        RegistryStore store = new RegistryStore(shared, 30, 250);
        assertEquals(RegistryStore.Status.OK, store.loadReligion("sun_church").status(), "vanilla keeps the id");
        FaithData hybridAfter = new FaithStore(hDir).load();
        String newId = hybridAfter.temples.get(templeId).religionId();
        assertTrue(newId.startsWith("sun_church-"), "hybrid store on disk carries the re-id: " + newId);
        assertEquals(newId, hybridAfter.citizenFaith.get(citizen));
        assertEquals(newId, hybridAfter.playerFaith.get(player));
        PilgrimState remapped = hybridAfter.pilgrims.get(ps.key());
        assertEquals(newId, remapped.faith()); assertEquals(newId, remapped.cureFaith());
        assertEquals(newId, remapped.blessingFaith()); assertEquals(newId, remapped.wardFaith());
        assertEquals(newId, hybridAfter.settlement(faction).stateFaith());
        assertTrue(hybridAfter.driftProgress.get(citizen).startsWith(newId + "|"));
        assertTrue(hybridAfter.remnants.get(0).contains("|" + newId + "|"));
        assertEquals(RegistryStore.Status.OK, store.loadReligion(newId).status(), "the re-id record installed too");
        FaithData vanillaAfter = new FaithStore(vDir).load();
        assertEquals(founderV.toString(), vanillaAfter.religions.get("sun_church").founderId(), "vanilla store saved back as merged");
    }
}
