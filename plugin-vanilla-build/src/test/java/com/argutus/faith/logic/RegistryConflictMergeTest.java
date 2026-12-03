package com.argutus.faith.logic;

import com.argutus.faith.FaithManager;
import com.argutus.faith.model.PilgrimState;
import com.argutus.faith.model.PlayerRegistryRecord;
import com.argutus.faith.model.Religion;
import com.argutus.faith.store.RegistryStore;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * §F15 FIX WAVE 2 pins (targeted re-audit L1c): the three-way conflict branch.
 * Two real FaithManager instances over one shared registry directory dirty the
 * SAME record between syncs. Production rite methods call save() synchronously
 * in-method, so a concurrent window is simulated faithfully by dirtying both
 * local pictures BEFORE either save — the code under test is the production
 * save() sync itself. Plus the pure helper's verdict rules and the heresy-id
 * cross-server collision fix.
 */
class RegistryConflictMergeTest {

    private static File sharedWithReport(Path dir) throws Exception {
        File shared = dir.resolve("shared").toFile();
        Files.createDirectories(shared.toPath());
        Files.writeString(new File(shared, "merge-report.txt").toPath(), "MERGE REPORT (test fixture)\n");
        return shared;
    }

    private static FaithManager server(Path dir, String name, String serverId, File shared) {
        return ManagerHarness.manager(dir.resolve(name).toFile(), ManagerHarness.config(serverId, shared));
    }

    private static RegistryStore freshStore(File shared) { return new RegistryStore(shared, 30, 250); }

    // ------------------------------------------------------------ pure helper

    @Test void threeWayVerdictRules() {
        Map<String, Object> baseline = new LinkedHashMap<>();
        baseline.put("same", "x"); baseline.put("local-field", "old"); baseline.put("fresh-field", "old");
        baseline.put("both-same", "old"); baseline.put("clash", "old");
        // "stamp" is ABSENT at baseline (the not-yet-derived state), not a value.
        Map<String, Object> fresh = new LinkedHashMap<>(baseline);
        fresh.put("fresh-field", "new-fresh");
        fresh.put("both-same", "agreed");
        fresh.put("clash", "fresh-wins");
        Map<String, Object> local = new LinkedHashMap<>(baseline);
        local.put("local-field", "new-local");
        local.put("both-same", "agreed");
        local.put("clash", "local-loses");
        local.put("stamp", Boolean.TRUE); // a field APPEARING only locally

        ThreeWayMerge.Result r = ThreeWayMerge.merge(baseline, fresh, local);
        assertEquals(ThreeWayMerge.Verdict.UNCHANGED, r.verdicts().get("same"));
        assertEquals(ThreeWayMerge.Verdict.LOCAL_ONLY, r.verdicts().get("local-field"));
        assertEquals(ThreeWayMerge.Verdict.FRESH_ONLY, r.verdicts().get("fresh-field"));
        assertEquals(ThreeWayMerge.Verdict.BOTH_SAME, r.verdicts().get("both-same"));
        assertEquals(ThreeWayMerge.Verdict.CONFLICT, r.verdicts().get("clash"));
        assertEquals(ThreeWayMerge.Verdict.LOCAL_ONLY, r.verdicts().get("stamp"));
        assertEquals("x", r.merged().get("same"));
        assertEquals("new-local", r.merged().get("local-field"), "local-only change applies onto fresh");
        assertEquals("new-fresh", r.merged().get("fresh-field"), "registry-only change is taken");
        assertEquals("agreed", r.merged().get("both-same"), "identical change on both sides is not a conflict");
        assertEquals("fresh-wins", r.merged().get("clash"), "on conflict the registry version stands");
        assertEquals(Boolean.TRUE, r.merged().get("stamp"));
        assertEquals(1, r.conflicts().size());
        ThreeWayMerge.Conflict c = r.conflicts().get(0);
        assertEquals("clash", c.field());
        assertEquals("old", c.baselineValue());
        assertEquals("fresh-wins", c.freshValue());
        assertEquals("local-loses", c.localValue());
        assertTrue(r.hasConflicts());
        assertTrue(r.differsFromFresh(), "a LOCAL_ONLY winner means a write is needed");
        assertFalse(ThreeWayMerge.merge(baseline, fresh, fresh).differsFromFresh(),
                "local == fresh contributes nothing to write");
    }

    // ------------------------------------------------------------ religion leg

    /** Different fields, same record, both dirty between syncs: BOTH survive. */
    @Test void religionDifferentFieldsBothSurvive(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = sharedWithReport(dir);
        FaithManager a = server(dir, "a", "VANILLA", shared);
        FaithManager b = server(dir, "b", "HYBRID", shared);
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        assertFalse(faith.startsWith("FAILED"), faith);
        assertNotNull(b.religion(faith)); // B baselines the shared record

        a.data().religions.get(faith).setFounderVampire(Boolean.TRUE); // A: the founder stamp
        b.data().religions.get(faith).setHolyText("The B-server creed"); // B: a different field
        a.save(); b.save();

        Religion reg = freshStore(shared).loadReligion(faith).value();
        assertEquals(Boolean.TRUE, reg.founderVampire(), "A's stamp change survives B's sync");
        assertEquals("The B-server creed", reg.holyText(), "B's holy-text change survives A's sync");
        assertEquals(Boolean.TRUE, b.religion(faith).founderVampire(), "B's local picture baselined to the merged result");
        assertEquals("The B-server creed", a.religion(faith).holyText(), "A reads the merged record");
    }

    /** Same field changed differently on both sides: the registry version
     * stands, the displaced change is logged + event-surfaced, and the losing
     * server is NOT wedged — a subsequent legitimate change still syncs. */
    @Test void religionSameFieldConflictRegistryStands(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = sharedWithReport(dir);
        FaithManager a = server(dir, "a", "VANILLA", shared);
        FaithManager b = server(dir, "b", "HYBRID", shared);
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        assertNotNull(b.religion(faith));

        a.data().religions.get(faith).setHolyText("A creed");
        b.data().religions.get(faith).setHolyText("B creed");
        b.save(); // B's version becomes the registry (fresh) version
        a.save(); // A hits the conflict branch

        Religion reg = freshStore(shared).loadReligion(faith).value();
        assertEquals("B creed", reg.holyText(), "on a same-field conflict the registry version stands");
        assertTrue(a.data().events.stream().anyMatch(e -> e.contains("REGISTRY_SYNC_CONFLICT")
                        && e.contains("record=" + faith) && e.contains("field=holy-text")
                        && e.contains("A creed") && e.contains("B creed") && e.contains("VANILLA") && e.contains("HYBRID")),
                "the displaced change is named in A's Faith event log with field + both values + provenance: " + a.data().events);
        assertEquals("B creed", a.data().religions.get(faith).holyText(), "A baselined to the merged result, not its displaced value");

        a.data().religions.get(faith).setName("Church of Dawn Renewed"); // a subsequent legitimate change
        a.save();
        assertEquals("Church of Dawn Renewed", freshStore(shared).loadReligion(faith).value().name(),
                "neither server is wedged: the next change syncs normally");
        long conflicts = a.data().events.stream().filter(e -> e.contains("REGISTRY_SYNC_CONFLICT")).count();
        assertEquals(1, conflicts, "the resolved conflict does not re-log on later saves");
    }

    // ------------------------------------------------------------ player leg

    /** Different fields (declared faith vs cure state), same player record:
     * BOTH survive. */
    @Test void playerDifferentFieldsBothSurvive(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = sharedWithReport(dir);
        FaithManager a = server(dir, "a", "VANILLA", shared);
        FaithManager b = server(dir, "b", "HYBRID", shared);
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        UUID playerId = UUID.randomUUID();
        Player seeker = ManagerHarness.player(playerId, "Seeker");
        assertTrue(a.setPlayerFaith(seeker, faith).startsWith("OK"));
        assertEquals(faith, b.playerFaithOf(playerId)); // B baselines the player record

        PilgrimState aSt = new PilgrimState(PilgrimState.playerKey(playerId));
        aSt.setDisplayName("Seeker"); aSt.setCureState("UNCONFIRMED"); aSt.setCureFaith(faith);
        a.data().pilgrims.put(aSt.key(), aSt);            // A: the cure-state leg
        b.data().playerFaith.put(playerId, "");           // B: the declared-faith leg (a leave)
        a.save(); b.save();

        PlayerRegistryRecord reg = freshStore(shared).loadPlayer(playerId).value();
        assertEquals("", reg.faith(), "B's leave survives A's sync");
        assertEquals("UNCONFIRMED", reg.pilgrim().cureState(), "A's cure state survives B's sync");
        assertEquals(faith, reg.pilgrim().cureFaith());
        assertEquals("UNCONFIRMED", b.pilgrimState(PilgrimState.playerKey(playerId)).cureState(),
                "B's local picture baselined to the merged result");
    }

    /** Same field (declared faith) changed differently: registry stands,
     * conflict logged + surfaced, no wedge. */
    @Test void playerSameFieldConflictRegistryStands(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = sharedWithReport(dir);
        FaithManager a = server(dir, "a", "VANILLA", shared);
        FaithManager b = server(dir, "b", "HYBRID", shared);
        String dawn = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        String dusk = a.foundReligion("Church of Dusk", List.of("DARKNESS", "DEATH"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        String embers = a.foundReligion("Church of Embers", List.of("WAR", "CRAFT"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        UUID playerId = UUID.randomUUID();
        Player seeker = ManagerHarness.player(playerId, "Seeker");
        assertTrue(a.setPlayerFaith(seeker, dawn).startsWith("OK"));
        assertEquals(dawn, b.playerFaithOf(playerId)); // B baselines

        a.data().playerFaith.put(playerId, dusk);   // A moves the player to Dusk
        b.data().playerFaith.put(playerId, embers); // B moves the same player to Embers
        b.save(); // B's version becomes fresh
        a.save(); // A conflicts on field=faith

        PlayerRegistryRecord reg = freshStore(shared).loadPlayer(playerId).value();
        assertEquals(embers, reg.faith(), "on a same-field conflict the registry version stands");
        assertTrue(a.data().events.stream().anyMatch(e -> e.contains("REGISTRY_SYNC_CONFLICT")
                        && e.contains("record=" + playerId) && e.contains("field=faith")),
                "the conflict is named in A's Faith event log: " + a.data().events);
        assertEquals(embers, a.data().playerFaith.get(playerId), "A baselined to the merged result");

        a.data().playerFaith.put(playerId, dusk); // a subsequent legitimate change still syncs
        a.save();
        assertEquals(dusk, freshStore(shared).loadPlayer(playerId).value().faith());
    }

    /** The re-audit's concrete legal-effect loss, as ONE window: A sets the
     * founder stamp (religion record) while B grants a cure state (player
     * record), both dirtied before either server saves. Both legal effects
     * must land in the registry, and neither may raise a conflict — the two
     * changes touch different records, so nothing is displaced. */
    @Test void stampVsCureSameWindowBothLand(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = sharedWithReport(dir);
        FaithManager a = server(dir, "a", "VANILLA", shared);
        FaithManager b = server(dir, "b", "HYBRID", shared);
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        assertFalse(faith.startsWith("FAILED"), faith);
        UUID playerId = UUID.randomUUID();
        Player seeker = ManagerHarness.player(playerId, "Seeker");
        assertTrue(a.setPlayerFaith(seeker, faith).startsWith("OK"));
        assertNotNull(b.religion(faith));              // B baselines the religion record
        assertEquals(faith, b.playerFaithOf(playerId)); // B baselines the player record

        a.data().religions.get(faith).setFounderVampire(Boolean.TRUE); // A: the founder stamp
        PilgrimState bSt = new PilgrimState(PilgrimState.playerKey(playerId));
        bSt.setDisplayName("Seeker"); bSt.setCureState("UNCONFIRMED"); bSt.setCureFaith(faith);
        b.data().pilgrims.put(bSt.key(), bSt);                          // B: the cure-state grant
        a.save(); b.save();

        RegistryStore store = freshStore(shared);
        assertEquals(Boolean.TRUE, store.loadReligion(faith).value().founderVampire(),
                "A's founder stamp is in the registry after B's sync");
        PlayerRegistryRecord reg = store.loadPlayer(playerId).value();
        assertEquals("UNCONFIRMED", reg.pilgrim().cureState(), "B's cure state is in the registry after A's sync");
        assertEquals(faith, reg.pilgrim().cureFaith());
        assertEquals("UNCONFIRMED", a.pilgrimState(PilgrimState.playerKey(playerId)).cureState(),
                "A reads B's cure state");
        assertEquals(Boolean.TRUE, b.religion(faith).founderVampire(), "B reads A's stamp");
        assertTrue(a.data().events.stream().noneMatch(e -> e.contains("REGISTRY_SYNC_CONFLICT"))
                        && b.data().events.stream().noneMatch(e -> e.contains("REGISTRY_SYNC_CONFLICT")),
                "different records in one window displace nothing — no conflict may be logged");
    }

    // ------------------------------------------------------------ heresy ids

    /** Heresy ids mint from a per-server sequence: two servers heresying the
     * same parent must never mint the same id for different children. */
    @Test void heresyIdsUniqueAcrossServers(@TempDir Path dir) throws Exception {
        ManagerHarness.installFakes(dir.toFile());
        File shared = sharedWithReport(dir);
        FaithManager a = server(dir, "a", "VANILLA", shared);
        FaithManager b = server(dir, "b", "HYBRID", shared);
        String faith = a.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        assertNotNull(b.religion(faith)); // B baselines the parent (its heresySeq is still 0)

        Religion h1 = a.spawnHeresy(faith, "PLAYER", UUID.randomUUID().toString());
        assertNotNull(h1);
        Religion h2 = b.spawnHeresy(faith, "PLAYER", UUID.randomUUID().toString());
        assertNotNull(h2);
        assertNotEquals(h1.id(), h2.id(), "two servers must never mint the same heresy id for different children");
        assertTrue(h2.id().startsWith(h1.id() + "-"), "the collision takes the JC-5 suffix, got " + h2.id());
        RegistryStore store = freshStore(shared);
        assertEquals(RegistryStore.Status.OK, store.loadReligion(h1.id()).status(), "A's heresy is in the registry under its id");
        assertEquals(RegistryStore.Status.OK, store.loadReligion(h2.id()).status(), "B's heresy is in the registry under its own id");
        assertEquals(faith, store.loadReligion(h1.id()).value().parentId());
        assertEquals(faith, store.loadReligion(h2.id()).value().parentId());
    }
}
