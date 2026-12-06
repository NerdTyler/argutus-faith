package com.argutus.faith.logic;

import com.argutus.faith.store.RegistryStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.2.16 (§F15 settlement shards) at manager level: two real FaithManager
 * instances over one shared registry — a settlement resolved on one server
 * is the SAME fact on the other (load-fresh state-faith read, pending flag),
 * and faith.yml stops carrying a settlements section.
 */
class SettlementShardManagerTest {

    @Test void settlementCrossesServers_viaShard(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = dir.resolve("shared").toFile();
        Files.createDirectories(shared.toPath());
        Files.writeString(new File(shared, "merge-report.txt").toPath(), "MERGE REPORT (test fixture)\n");
        File aDir = dir.resolve("a").toFile(), bDir = dir.resolve("b").toFile();
        com.argutus.faith.FaithManager a = ManagerHarness.manager(aDir, ManagerHarness.config("VANILLA", shared));
        com.argutus.faith.FaithManager b = ManagerHarness.manager(bDir, ManagerHarness.config("HYBRID", shared));

        UUID factionId = UUID.randomUUID(), founder = UUID.randomUUID();
        // B sees nothing yet.
        assertEquals("", b.stateFaithOf(factionId));
        assertNull(b.data().settlement(factionId));

        // A founds a faith FOR the faction: the settlement resolves on A's side...
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", founder.toString(), factionId, false);
        assertFalse(faith.startsWith("FAILED"), faith);
        assertEquals(faith, a.stateFaithOf(factionId));
        assertFalse(a.data().settlement(factionId).settlementPending());

        // ...and the shard carries it: one file, revision-stamped, in the shared registry.
        RegistryStore store = new RegistryStore(shared, 30, 250);
        var shard = store.loadSettlement(factionId);
        assertEquals(RegistryStore.Status.OK, shard.status());
        assertEquals(faith, shard.value().stateFaith());
        assertFalse(shard.value().settlementPending());
        assertTrue(shard.revision() >= 1);

        // B reads the SAME fact load-fresh — no restart, no local copy.
        assertEquals(faith, b.stateFaithOf(factionId));
        assertNotNull(b.data().settlement(factionId));
        assertFalse(b.data().settlement(factionId).settlementPending(), "the pending flag is the shard's, on both servers");

        // faith.yml on A carries no settlements section any more.
        String yml = Files.readString(new File(aDir, "faith.yml").toPath());
        assertFalse(yml.contains("settlements:"), "settlements live in the shards, not in local faith.yml");
        assertTrue(Files.exists(new File(aDir, "settlements-shard-migrated.marker").toPath()), "migration marker set at first enable");
    }

    @Test void pendingSettlementCreatedOnOneServerSeenOnOther(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = dir.resolve("shared").toFile();
        Files.createDirectories(shared.toPath());
        Files.writeString(new File(shared, "merge-report.txt").toPath(), "MERGE REPORT (test fixture)\n");
        com.argutus.faith.FaithManager a = ManagerHarness.manager(dir.resolve("a").toFile(), ManagerHarness.config("VANILLA", shared));
        com.argutus.faith.FaithManager b = ManagerHarness.manager(dir.resolve("b").toFile(), ManagerHarness.config("HYBRID", shared));

        UUID factionId = UUID.randomUUID();
        // A flags the faction settlement-pending (§F12 first sight) and saves.
        assertTrue(MigrationLogic.ensureRecord(a.data(), factionId, "fascist", System.currentTimeMillis()));
        a.save();
        // B's gate-side read loads the shard fresh: the record exists and is PENDING there too.
        var seen = b.settlementOf(factionId);
        assertNotNull(seen);
        assertTrue(seen.settlementPending());
        assertEquals("", b.stateFaithOf(factionId));
    }
}
