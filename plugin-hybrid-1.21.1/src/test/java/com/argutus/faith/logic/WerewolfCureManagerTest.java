package com.argutus.faith.logic;

import com.argutus.faith.FaithManager;
import com.argutus.faith.model.PilgrimState;
import com.argutus.faith.model.Temple;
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
 * 1.2.18 WEREWOLF cure parity, manager-level: the temple cure rite
 * strips EITHER curable subrace (player + citizen), at the same
 * tiers/costs/prestige as the vampire cure it generalizes, stamps
 * the cured subrace on the record, and a full relapse restores the
 * WEREWOLF (landing in WEREWOLF_AGAIN) — never the vampire.
 */
class WerewolfCureManagerTest {

    private static File sharedWithReport(Path dir) throws Exception {
        File shared = dir.resolve("shared").toFile();
        Files.createDirectories(shared.toPath());
        Files.writeString(new File(shared, "merge-report.txt").toPath(), "MERGE REPORT (test fixture)\n");
        return shared;
    }

    /** A theocracy-held TEMPLE of a curing faith, a priest citizen at its anchor, and the officiant. */
    private record Scene(FaithManager m, UUID factionId, String faith, UUID officiantId) {}

    private Scene scene(Path dir, Object[] fakes) throws Exception {
        var factions = (ManagerHarness.FakeFactionManager) fakes[0];
        File shared = sharedWithReport(dir);
        FaithManager m = ManagerHarness.manager(dir.resolve("a").toFile(), ManagerHarness.config("VANILLA", shared));
        UUID factionId = UUID.randomUUID(), officiantId = UUID.randomUUID();
        factions.factions.put(factionId, new com.argutus.factions.model.Faction(factionId, "Dawnlands", "THEOCRACY", officiantId));
        String faith = m.foundReligion("Church of Dawn", List.of("SUN", "HARVEST"), true, "PLAYER", UUID.randomUUID().toString(), null, false);
        assertFalse(faith.startsWith("FAILED"), faith);
        var npcs = (ManagerHarness.FakeNpcManager) fakes[1];
        UUID priestId = UUID.randomUUID();
        npcs.records.add(ManagerHarness.citizen(priestId, factionId, "PRIEST", "world;0;64;0"));
        m.setFaithOfNpc(priestId, faith);
        Temple temple = m.registerTemple(faith, factionId, "world;0;64;0", "TEMPLE");
        assertNotNull(temple);
        return new Scene(m, factionId, faith, officiantId);
    }

    @Test void werewolfPlayerCureStripsSubraceStampsRecordAndPaysPrestige(@TempDir Path dir) throws Exception {
        Object[] fakes = ManagerHarness.installFakes(dir.toFile());
        var races = (ManagerHarness.FakeRaceManager) fakes[2];
        Scene sc = scene(dir, fakes);
        UUID patientId = UUID.randomUUID();
        races.werewolves.add(patientId);
        races.since.put(patientId, System.currentTimeMillis()); // fresh onset
        Player officiant = ManagerHarness.player(sc.officiantId(), "Officiant");
        Player patient = ManagerHarness.player(patientId, "Patient");

        FaithManager.CureQuote q = sc.m().cureQuote(officiant, patient);
        assertNull(q.refusal(), "werewolf quote must be performable: " + q.refusal());
        assertEquals("WEREWOLF", q.subrace());

        String cured = sc.m().performCure(officiant, patient);
        assertTrue(cured.startsWith("The rite is complete"), cured);
        assertTrue(cured.contains("cured of lycanthropy"), cured);
        assertFalse(races.werewolves.contains(patientId), "the werewolf subrace is stripped");
        assertEquals("UNCONFIRMED", sc.m().cureStateOf(patientId));
        assertEquals("WEREWOLF", sc.m().curedSubraceOf(patientId), "the record stamps WHICH subrace was cured");
        assertEquals("WEREWOLF", sc.m().pilgrimState(PilgrimState.playerKey(patientId)).curedSubrace());
        // Crown-facing prestige: a werewolf cure pays the temple faction exactly like a vampire cure.
        assertEquals(5.0, sc.m().pendingCurePrestige(sc.factionId()), 1e-9);
        sc.m().consumeCurePrestige(sc.factionId());
        assertEquals(0.0, sc.m().pendingCurePrestige(sc.factionId()), 1e-9);
    }

    @Test void werewolfPlayerFullRelapseRestoresWerewolfAndLandsWerewolfAgain(@TempDir Path dir) throws Exception {
        Object[] fakes = ManagerHarness.installFakes(dir.toFile());
        var races = (ManagerHarness.FakeRaceManager) fakes[2];
        Scene sc = scene(dir, fakes);
        UUID patientId = UUID.randomUUID();
        races.werewolves.add(patientId);
        races.since.put(patientId, System.currentTimeMillis());
        Player officiant = ManagerHarness.player(sc.officiantId(), "Officiant");
        Player patient = ManagerHarness.player(patientId, "Patient");
        assertTrue(sc.m().performCure(officiant, patient).startsWith("The rite is complete"));
        assertFalse(races.werewolves.contains(patientId));

        // The confirmation deadline + all relapse stages pass unconfirmed.
        PilgrimState st = sc.m().pilgrimState(PilgrimState.playerKey(patientId));
        st.setCureAt(System.currentTimeMillis() - 90L * 86_400_000L);
        sc.m().runDaily("2026-12-08");
        assertEquals("WEREWOLF_AGAIN", sc.m().cureStateOf(patientId), "a werewolf cure relapses into WEREWOLF_AGAIN, not VAMPIRE_AGAIN");
        assertTrue(races.werewolves.contains(patientId), "the relapse restores the WEREWOLF subrace");
        assertFalse(races.vampires.contains(patientId), "the relapse never restores the wrong curse");
        assertEquals(4, CureMath.relapseStageForCureState(sc.m().cureStateOf(patientId), st.relapseStage()),
                "Races' FaithHook reads any *_AGAIN state as full-relapse stage 4");
    }

    @Test void werewolfCitizenCureAtTempleTierAndRelapse(@TempDir Path dir) throws Exception {
        Object[] fakes = ManagerHarness.installFakes(dir.toFile());
        var npcs = (ManagerHarness.FakeNpcManager) fakes[1];
        Scene sc = scene(dir, fakes);
        UUID citizenId = UUID.randomUUID();
        var rec = ManagerHarness.citizen(citizenId, sc.factionId(), "", "world;0;64;0");
        rec.subrace = "WEREWOLF";
        npcs.records.add(rec);
        Player officiant = ManagerHarness.player(sc.officiantId(), "Officiant");

        // The citizen appears in the shared cure-candidates enumeration.
        assertTrue(sc.m().cureCandidates(officiant).stream().anyMatch(c -> citizenId.equals(c.citizenId())),
                "werewolf citizens are cure candidates");

        FaithManager.CureQuote q = sc.m().cureQuoteCitizen(officiant, citizenId);
        assertNull(q.refusal(), "werewolf citizen quote must be performable at TEMPLE tier: " + q.refusal());
        assertEquals("WEREWOLF", q.subrace());
        assertEquals("TEMPLE", q.requiredTier(), "citizen cures stay TEMPLE-tier (no failure roll) for werewolves too");
        assertTrue(q.officiantPays(), "citizens hold no coin — the officiant pays, as with vampire citizens");

        String cured = sc.m().performCureOnCitizen(officiant, citizenId);
        assertTrue(cured.startsWith("The rite is complete"), cured);
        assertTrue(cured.contains("cured of lycanthropy"), cured);
        assertEquals("", rec.subrace, "the citizen record's subrace field is cleared — reverted to base race");
        PilgrimState st = sc.m().pilgrimState(PilgrimState.citizenKey(citizenId));
        assertEquals("UNCONFIRMED", st.cureState());
        assertEquals("WEREWOLF", st.curedSubrace());
        assertEquals(5.0, sc.m().pendingCurePrestige(sc.factionId()), 1e-9,
                "a citizen werewolf cure pays cure prestige like a citizen vampire cure");

        // Keep the §F14.7 NPC-priest pass out of this assertion: an uninjured priest at the
        // temple would (correctly) re-cure the relapsed citizen later in the same daily
        // cycle — injuring the priest isolates the relapse beat under test.
        npcs.records.forEach(r -> { if ("PRIEST".equals(r.role)) r.injured = true; });
        st.setCureAt(System.currentTimeMillis() - 90L * 86_400_000L);
        sc.m().runDaily("2026-12-08");
        assertEquals("WEREWOLF_AGAIN", st.cureState());
        assertEquals("WEREWOLF", rec.subrace, "the citizen relapse restores WEREWOLF on the NPC record");
    }

    @Test void nonCarrierIsRefusedForBothKinds(@TempDir Path dir) throws Exception {
        Object[] fakes = ManagerHarness.installFakes(dir.toFile());
        var npcs = (ManagerHarness.FakeNpcManager) fakes[1];
        Scene sc = scene(dir, fakes);
        Player officiant = ManagerHarness.player(sc.officiantId(), "Officiant");
        Player mortal = ManagerHarness.player(UUID.randomUUID(), "Mortal");
        assertTrue(sc.m().performCure(officiant, mortal).contains("carries no curable subrace"));
        UUID citizenId = UUID.randomUUID();
        npcs.records.add(ManagerHarness.citizen(citizenId, sc.factionId(), "", "world;0;64;0"));
        assertTrue(sc.m().performCureOnCitizen(officiant, citizenId).contains("not a vampire or a werewolf"));
    }
}
