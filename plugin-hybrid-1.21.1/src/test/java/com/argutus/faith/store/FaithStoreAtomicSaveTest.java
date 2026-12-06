package com.argutus.faith.store;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Audit 1.2.2 (MED-8): save goes through a temp file + rename; no .tmp is left behind. */
class FaithStoreAtomicSaveTest {

    @Test void saveWritesLiveFileAndLeavesNoTemp(@TempDir Path dir) throws Exception {
        FaithStore store = new FaithStore(dir.toFile());
        FaithData d = new FaithData();
        d.lastDailyDate = "2026-11-28";
        store.save(d);
        File live = new File(dir.toFile(), "faith.yml");
        assertTrue(live.exists());
        assertFalse(new File(dir.toFile(), "faith.yml.tmp").exists());
        assertEquals("2026-11-28", store.load().lastDailyDate);
        // A second save replaces cleanly.
        d.lastDailyDate = "2026-11-29";
        store.save(d);
        assertEquals("2026-11-29", store.load().lastDailyDate);
    }
}
