package com.argutus.faith.store;

import com.argutus.faith.logic.SettlementMerge;
import com.argutus.faith.model.FactionSettlement;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * ONE-TIME pre-shard migration (FAITH-SPEC §F15, 1.2.16): moves this
 * server's LOCAL faith.yml settlements into the shared registry shards.
 * Idempotent by construction — a marker file in the plugin data dir
 * (`settlements-shard-migrated.marker`) records completion and every
 * later boot is a no-op. Runs only in registry mode; a degraded boot
 * leaves the local records untouched and the migration retries on the
 * first registry-active boot.
 *
 * Order of operations, per faction (sorted by faction id so the report
 * is deterministic): the local faith.yml is FIRST copied to
 * `faith.yml.bak-<timestamp>-preshard`; then each local settlement is
 * merged against any existing shard via {@link SettlementMerge} (no
 * shard → the local record is written as revision 1) and the winner is
 * written revision-checked. EVERY decision is appended to
 * `settlement-migration-report.txt` in the plugin data dir AND passed
 * to the caller's log consumer. Only when every faction is written are
 * the local settlements cleared, the sharded flag set (so the caller's
 * next save writes faith.yml with no settlements section), and the
 * marker written. Any failure — a CORRUPT (quarantined) shard, a write
 * that stays STALE — ABORTS the migration with no marker and no local
 * change, so the next boot retries from the backup-safe state.
 */
public final class SettlementMigration {
    private SettlementMigration() {}

    public static final String MARKER = "settlements-shard-migrated.marker";
    public static final String REPORT = "settlement-migration-report.txt";

    public record Result(boolean ran, boolean aborted, List<String> lines, int written, int conflicts) {}

    public static boolean markerPresent(File dataFolder) {
        return dataFolder != null && new File(dataFolder, MARKER).exists();
    }

    public static Result run(File dataFolder, FaithData data, RegistryStore registry, String server,
                             Consumer<String> log, long now) {
        List<String> lines = new ArrayList<>();
        if (dataFolder == null || registry == null) return new Result(false, true, lines, 0, 0);
        if (markerPresent(dataFolder)) return new Result(false, false, lines, 0, 0);
        if (data.settlements.isEmpty()) {
            String line = now + "|SETTLEMENT_SHARD_MIGRATION server=" + server
                    + " no local settlements in faith.yml — nothing to migrate; marker set";
            lines.add(line); emit(dataFolder, lines, log);
            writeMarker(dataFolder, server, now);
            data.settlementsSharded = true;
            return new Result(true, false, lines, 0, 0);
        }
        // (a) backup FIRST — before any shard write or local change.
        File faithYml = new File(dataFolder, "faith.yml");
        String backupName = "";
        try {
            if (faithYml.exists()) {
                File bak = new File(dataFolder, "faith.yml.bak-" + now + "-preshard");
                Files.copy(faithYml.toPath(), bak.toPath(), StandardCopyOption.REPLACE_EXISTING);
                backupName = bak.getName();
            }
        } catch (IOException e) {
            lines.add(now + "|SETTLEMENT_SHARD_MIGRATION ABORTED server=" + server
                    + " — faith.yml backup failed (" + e.getMessage() + "); nothing migrated, will retry next boot");
            emit(dataFolder, lines, log);
            return new Result(true, true, lines, 0, 0);
        }
        lines.add(now + "|SETTLEMENT_SHARD_MIGRATION START server=" + server + " local=" + data.settlements.size()
                + " backup=" + (backupName.isEmpty() ? "<none: no faith.yml>" : backupName));

        List<FactionSettlement> locals = new ArrayList<>(data.settlements.values());
        locals.sort(Comparator.comparing(s -> s.factionId().toString()));
        int written = 0, conflicts = 0;
        for (FactionSettlement local : locals) {
            RegistryStore.Loaded<FactionSettlement> cur = registry.loadSettlement(local.factionId());
            if (cur.status() == RegistryStore.Status.CORRUPT) {
                lines.add(now + "|SETTLEMENT_SHARD_MIGRATION ABORTED faction=" + local.factionId()
                        + " — existing shard is CORRUPT (quarantined, never overwritten); local record NOT migrated, migration will retry next boot");
                emit(dataFolder, lines, log);
                return new Result(true, true, lines, written, conflicts);
            }
            SettlementMerge.Outcome outcome;
            FactionSettlement winner;
            long expectedRevision;
            String shardDesc;
            if (cur.status() == RegistryStore.Status.OK) {
                shardDesc = SettlementMerge.describe(cur.value()) + " rev=" + cur.revision();
                outcome = SettlementMerge.merge(local, cur.value());
                winner = outcome.winner();
                expectedRevision = cur.revision();
            } else {
                shardDesc = "ABSENT";
                outcome = SettlementMerge.merge(local, null);
                winner = outcome.winner();
                expectedRevision = 0;
            }
            RegistryStore.Status st = registry.writeSettlement(
                    FactionSettlement.fromRegistryMap(winner.toRegistryMap()), expectedRevision, server);
            if (st == RegistryStore.Status.STALE) { // reload + re-merge + retry ONCE (spine rule 3)
                RegistryStore.Loaded<FactionSettlement> re = registry.loadSettlement(local.factionId());
                if (re.status() == RegistryStore.Status.OK) {
                    outcome = SettlementMerge.merge(local, re.value());
                    winner = outcome.winner();
                    shardDesc = SettlementMerge.describe(re.value()) + " rev=" + re.revision();
                    st = registry.writeSettlement(
                            FactionSettlement.fromRegistryMap(winner.toRegistryMap()), re.revision(), server);
                }
            }
            if (st != RegistryStore.Status.OK) {
                lines.add(now + "|SETTLEMENT_SHARD_MIGRATION ABORTED faction=" + local.factionId()
                        + " — shard write failed status=" + st + "; migration will retry next boot");
                emit(dataFolder, lines, log);
                return new Result(true, true, lines, written, conflicts);
            }
            written++;
            if (outcome.conflict()) conflicts++;
            lines.add(now + "|SETTLEMENT_SHARD_MIGRATION faction=" + local.factionId()
                    + " local=[" + SettlementMerge.describe(local) + "]"
                    + " shard=[" + shardDesc + "]"
                    + " rule=" + outcome.rule()
                    + (outcome.conflict() ? " CONFLICT" : "")
                    + " winner=" + outcome.winnerSide()
                    + " result=[" + SettlementMerge.describe(winner) + "]"
                    + " historyLines=" + winner.history().size());
        }
        // (c) every faction written: clear local, set the marker.
        data.settlements.clear();
        data.settlementsSharded = true;
        writeMarker(dataFolder, server, now);
        lines.add(now + "|SETTLEMENT_SHARD_MIGRATION DONE server=" + server + " written=" + written
                + " conflicts=" + conflicts + " — settlements section removed from faith.yml on next save; marker set");
        emit(dataFolder, lines, log);
        return new Result(true, false, lines, written, conflicts);
    }

    private static void emit(File dataFolder, List<String> lines, Consumer<String> log) {
        for (String line : lines) if (log != null) log.accept(line);
        try {
            Files.createDirectories(dataFolder.toPath());
            Files.write(new File(dataFolder, REPORT).toPath(),
                    lines.stream().map(l -> l + "\n").toList(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {}
    }

    private static void writeMarker(File dataFolder, String server, long now) {
        try {
            Files.createDirectories(dataFolder.toPath());
            Files.writeString(new File(dataFolder, MARKER).toPath(),
                    "migrated-at=" + now + " server=" + server + "\n");
        } catch (IOException ignored) {}
    }
}
