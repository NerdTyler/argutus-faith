package com.argutus.faith.store;

import com.argutus.faith.model.FactionSettlement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.2.16 (§F15 settlement shards): RegistryStore settlement protocol +
 * the one-time SettlementMigration, exercised over the LIVE baseline
 * shape (coordinator, 2026-12-06): five factions across the two servers —
 * hybrid {62a99fa1 PENDING fascist, a0b08600 RESOLVED -> the_church_of_resurection
 * privilege CONSUMED, 75797a1d PENDING monarchy, d9787768 PENDING},
 * vanilla {d9787768 RESOLVED via ADOPT -> CULT_OF_STATE:<faction>, e1320d43 PENDING collective}.
 * Expected union: 5 shards, d9787768 RESOLVED (vanilla wins), the rest carried whole.
 */
class SettlementShardMigrationTest {
    private static final UUID ARGUTUS = UUID.fromString("d9787768-e078-4fbb-bbe0-6082dcfc892f");
    private static final UUID FINCH = UUID.fromString("a0b08600-0000-0000-0000-000000000002");
    private static final UUID FASCIST_PENDING = UUID.fromString("62a99fa1-0000-0000-0000-000000000001");
    private static final UUID MONARCHY_PENDING = UUID.fromString("75797a1d-0000-0000-0000-000000000003");
    private static final UUID COLLECTIVE_PENDING = UUID.fromString("e1320d43-0000-0000-0000-000000000004");
    private static final String CULT = "CULT_OF_STATE:d9787768-e078-4fbb-bbe0-6082dcfc892f";
    private static final long SWITCH_AT = 1796005231061L;

    // ------------------------------------------------------------ RegistryStore protocol

    @Test void shardWriteLoadRevisionDiscipline(@TempDir Path dir) {
        RegistryStore st = new RegistryStore(dir.toFile(), 30, 250);
        FactionSettlement s = new FactionSettlement(ARGUTUS);
        s.setSettlementPending(true);
        assertEquals(RegistryStore.Status.OK, st.writeSettlement(s, 0, "HYBRID"));
        assertEquals(1, st.loadSettlement(ARGUTUS).revision());
        assertEquals("HYBRID", st.loadSettlement(ARGUTUS).value().registryWriter());
        // Revision bump: a second checked write lands at rev 2; a stale writer is refused.
        FactionSettlement a = st.loadSettlement(ARGUTUS).value(); a.setSettlementPending(false);
        FactionSettlement b = st.loadSettlement(ARGUTUS).value(); b.setSettlementPending(false);
        assertEquals(RegistryStore.Status.OK, st.writeSettlement(a, 1, "VANILLA"));
        assertEquals(2, st.loadSettlement(ARGUTUS).revision());
        assertEquals(RegistryStore.Status.STALE, st.writeSettlement(b, 1, "HYBRID"));
        assertEquals(2, st.loadSettlement(ARGUTUS).revision());
    }

    @Test void mutateCreatesAndUpdates(@TempDir Path dir) {
        RegistryStore st = new RegistryStore(dir.toFile(), 30, 250);
        assertEquals(RegistryStore.Status.MISSING, st.loadSettlement(FINCH).status());
        assertEquals(RegistryStore.Status.OK, st.mutateSettlement(FINCH, "HYBRID", s -> { s.setSettlementPending(true); return true; }));
        assertEquals(1, st.loadSettlement(FINCH).revision());
        assertEquals(RegistryStore.Status.OK, st.mutateSettlement(FINCH, "HYBRID", s -> { s.setStateFaith("the_church_of_resurection"); s.setSettlementPending(false); return true; }));
        var loaded = st.loadSettlement(FINCH);
        assertEquals(2, loaded.revision());
        assertEquals("the_church_of_resurection", loaded.value().stateFaith());
        assertEquals(1, st.loadAllSettlements().size());
    }

    @Test void registryCodecRoundTrip(@TempDir Path dir) {
        FactionSettlement s = new FactionSettlement(FINCH);
        s.setSettlementPending(false); s.setStateFaith("the_church_of_resurection");
        s.setTheocracyPrivilege("CONSUMED"); s.setResolvedAt(123456L); s.setCensurePressure(2.5);
        s.addHistory("100|SETTLEMENT_PENDING (first seen)");
        FactionSettlement back = FactionSettlement.fromRegistryMap(s.toRegistryMap());
        assertEquals("the_church_of_resurection", back.stateFaith());
        assertEquals("CONSUMED", back.theocracyPrivilege());
        assertEquals(123456L, back.resolvedAt());
        assertEquals(2.5, back.censurePressure(), 0.001);
        assertEquals(s.history(), back.history());
        assertTrue(back.resolved());
    }

    // ------------------------------------------------------------ migration fixtures

    private static FactionSettlement pending(UUID f, String gov, long at) {
        FactionSettlement s = new FactionSettlement(f);
        s.setSettlementPending(true);
        s.addHistory(at + "|SETTLEMENT_PENDING (first seen; government=" + gov + ")");
        return s;
    }

    private static FaithData hybridLocal() {
        FaithData d = new FaithData();
        d.settlements.put(FASCIST_PENDING, pending(FASCIST_PENDING, "fascist", 100));
        FactionSettlement finch = new FactionSettlement(FINCH);
        finch.setSettlementPending(false);
        finch.setStateFaith("the_church_of_resurection");
        finch.setTheocracyPrivilege("CONSUMED");
        finch.setNeverHeldStateFaith(false);
        finch.addHistory("100|SETTLEMENT_PENDING (first seen; government=theocracy)");
        finch.addHistory("9000|SETTLEMENT_RESOLVED via FOUND_PRIVILEGE");
        d.settlements.put(FINCH, finch);
        d.settlements.put(MONARCHY_PENDING, pending(MONARCHY_PENDING, "monarchy", 100));
        d.settlements.put(ARGUTUS, pending(ARGUTUS, "fascist", 100));
        return d;
    }

    private static FaithData vanillaLocal() {
        FaithData d = new FaithData();
        FactionSettlement argutus = new FactionSettlement(ARGUTUS);
        argutus.setSettlementPending(false);
        argutus.setStateFaith(CULT);
        argutus.setPreviousFaith("");
        argutus.setLastSwitchAt(SWITCH_AT);
        argutus.setSwitchShockUntil(SWITCH_AT + 14 * 86_400_000L);
        argutus.setNeverHeldStateFaith(false);
        argutus.addHistory("100|SETTLEMENT_PENDING (first seen; government=fascist)");
        argutus.addHistory(SWITCH_AT + "|SETTLEMENT_RESOLVED via ADOPT");
        argutus.addHistory(SWITCH_AT + "|SWITCH <none> -> " + CULT + " via ADOPT");
        d.settlements.put(ARGUTUS, argutus);
        d.settlements.put(COLLECTIVE_PENDING, pending(COLLECTIVE_PENDING, "collective", 100));
        return d;
    }

    /** Persist a local faith.yml (pre-shard shape) and return the loaded-back data folder state. */
    private static File writeLocalStore(Path dir, FaithData d) throws Exception {
        File folder = dir.toFile();
        new FaithStore(folder).save(d);
        assertTrue(new File(folder, "faith.yml").exists());
        String yml = Files.readString(new File(folder, "faith.yml").toPath());
        assertTrue(yml.contains("settlements"), "fixture faith.yml carries the pre-shard settlements section");
        return folder;
    }

    // ------------------------------------------------------------ migration

    @Test void migration_liveUnionOutcome_hybridFirstThenVanilla(@TempDir Path dir) throws Exception {
        Path registryDir = dir.resolve("registry");
        RegistryStore registry = new RegistryStore(registryDir.toFile(), 30, 250);

        // HYBRID boots first: four local settlements, no shards yet -> all carried at rev 1.
        File hybridFolder = writeLocalStore(dir.resolve("hybrid"), hybridLocal());
        FaithData hybridData = new FaithStore(hybridFolder).load();
        List<String> hybridLog = new ArrayList<>();
        var r1 = SettlementMigration.run(hybridFolder, hybridData, registry, "HYBRID", hybridLog::add, 10_000L);
        assertTrue(r1.ran()); assertFalse(r1.aborted());
        assertEquals(4, r1.written()); assertEquals(0, r1.conflicts());
        assertEquals(4, registry.loadAllSettlements().size());
        assertTrue(hybridData.settlements.isEmpty(), "local settlements cleared after migration");
        assertTrue(hybridData.settlementsSharded);
        assertTrue(SettlementMigration.markerPresent(hybridFolder));
        assertTrue(Files.list(hybridFolder.toPath()).anyMatch(p -> p.getFileName().toString().startsWith("faith.yml.bak-") && p.getFileName().toString().endsWith("-preshard")),
                "faith.yml backed up before the migration");
        String hybridReport = Files.readString(new File(hybridFolder, SettlementMigration.REPORT).toPath());
        assertTrue(hybridReport.contains("rule=CARRY_LOCAL_ONLY"), hybridReport);

        // VANILLA boots second: its d9787768 RESOLVED record meets hybrid's PENDING shard and wins;
        // e1320d43 has no shard and carries over. Union = 5 shards.
        File vanillaFolder = writeLocalStore(dir.resolve("vanilla"), vanillaLocal());
        FaithData vanillaData = new FaithStore(vanillaFolder).load();
        List<String> vanillaLog = new ArrayList<>();
        var r2 = SettlementMigration.run(vanillaFolder, vanillaData, registry, "VANILLA", vanillaLog::add, 20_000L);
        assertTrue(r2.ran()); assertFalse(r2.aborted());
        assertEquals(2, r2.written());
        assertEquals(5, registry.loadAllSettlements().size());

        var argutus = registry.loadSettlement(ARGUTUS);
        assertEquals(RegistryStore.Status.OK, argutus.status());
        assertFalse(argutus.value().settlementPending(), "Argutus ends RESOLVED");
        assertEquals(CULT, argutus.value().stateFaith(), "vanilla's ADOPT record wins: state faith is the Cult of Argutus record");
        assertEquals(SWITCH_AT, argutus.value().lastSwitchAt());
        // History union: hybrid's pending line + vanilla's resolve/switch lines, timestamp-sorted, deduped.
        assertEquals(List.of(
                "100|SETTLEMENT_PENDING (first seen; government=fascist)",
                SWITCH_AT + "|SETTLEMENT_RESOLVED via ADOPT",
                SWITCH_AT + "|SWITCH <none> -> " + CULT + " via ADOPT"), argutus.value().history());

        var finch = registry.loadSettlement(FINCH);
        assertFalse(finch.value().settlementPending());
        assertEquals("the_church_of_resurection", finch.value().stateFaith(), "Finch's theocracy carried whole from hybrid");
        assertEquals("CONSUMED", finch.value().theocracyPrivilege());

        assertTrue(registry.loadSettlement(FASCIST_PENDING).value().settlementPending());
        assertTrue(registry.loadSettlement(MONARCHY_PENDING).value().settlementPending());
        assertTrue(registry.loadSettlement(COLLECTIVE_PENDING).value().settlementPending());

        String vanillaReport = Files.readString(new File(vanillaFolder, SettlementMigration.REPORT).toPath());
        assertTrue(vanillaReport.contains("faction=" + ARGUTUS), vanillaReport);
        assertTrue(vanillaReport.contains("rule=RESOLVED_BEATS_PENDING"), vanillaReport);
        assertTrue(vanillaReport.contains("winner=LOCAL"), vanillaReport);
        assertTrue(vanillaLog.stream().anyMatch(l -> l.contains("SETTLEMENT_SHARD_MIGRATION")), "decisions also reach the server log");
    }

    @Test void migration_idempotent_secondBootNoOp(@TempDir Path dir) throws Exception {
        RegistryStore registry = new RegistryStore(dir.resolve("registry").toFile(), 30, 250);
        File folder = writeLocalStore(dir.resolve("vanilla"), vanillaLocal());
        FaithData data = new FaithStore(folder).load();
        var r1 = SettlementMigration.run(folder, data, registry, "VANILLA", l -> {}, 10_000L);
        assertTrue(r1.ran());
        long revBefore = registry.loadSettlement(ARGUTUS).revision();
        String reportBefore = Files.readString(new File(folder, SettlementMigration.REPORT).toPath());

        // Second boot: marker present -> no-op even though a (stale) local file reappears.
        FaithData again = new FaithStore(folder).load();
        var r2 = SettlementMigration.run(folder, again, registry, "VANILLA", l -> {}, 30_000L);
        assertFalse(r2.ran()); assertFalse(r2.aborted());
        assertEquals(revBefore, registry.loadSettlement(ARGUTUS).revision(), "no revision bump on the no-op boot");
        assertEquals(reportBefore, Files.readString(new File(folder, SettlementMigration.REPORT).toPath()), "report untouched");
    }

    @Test void migration_removesSettlementsSectionFromFaithYml(@TempDir Path dir) throws Exception {
        RegistryStore registry = new RegistryStore(dir.resolve("registry").toFile(), 30, 250);
        File folder = writeLocalStore(dir.resolve("vanilla"), vanillaLocal());
        FaithData data = new FaithStore(folder).load();
        SettlementMigration.run(folder, data, registry, "VANILLA", l -> {}, 10_000L);
        new FaithStore(folder).save(data); // the manager's post-migration save
        String yml = Files.readString(new File(folder, "faith.yml").toPath());
        assertFalse(yml.contains("settlements"), "post-migration faith.yml carries no settlements section — the shards are the one fact");
        assertTrue(new FaithStore(folder).load().settlements.isEmpty());
    }

    @Test void migration_noLocalSettlements_setsMarkerOnly(@TempDir Path dir) throws Exception {
        RegistryStore registry = new RegistryStore(dir.resolve("registry").toFile(), 30, 250);
        File folder = dir.resolve("fresh").toFile();
        FaithData data = new FaithData();
        var r = SettlementMigration.run(folder, data, registry, "VANILLA", l -> {}, 10_000L);
        assertTrue(r.ran()); assertEquals(0, r.written());
        assertTrue(SettlementMigration.markerPresent(folder));
        assertEquals(0, registry.loadAllSettlements().size());
    }
}
