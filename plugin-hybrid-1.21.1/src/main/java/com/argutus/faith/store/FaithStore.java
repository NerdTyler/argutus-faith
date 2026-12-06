package com.argutus.faith.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * YAML persistence for FaithData (faith.yml) — house pattern,
 * mirrors NpcStore. The persisted key set is FROZEN: FaithData's
 * codec owns the keys, this class only moves them between the
 * YAML file and the codec's map shape.
 */
public final class FaithStore {
    private final File file;

    public FaithStore(File dataFolder) { this.file = new File(dataFolder, "faith.yml"); }

    @SuppressWarnings("unchecked")
    public FaithData load() {
        if (!file.exists()) return new FaithData();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("religions", y.getMapList("religions"));
        m.put("settlements", y.getMapList("settlements"));
        m.put("temples", y.getMapList("temples"));
        m.put("citizen-faith", y.getStringList("citizen-faith"));
        m.put("drift", y.getStringList("drift"));
        m.put("persecution", y.getStringList("persecution"));
        m.put("events", y.getStringList("events"));
        m.put("releases", y.getStringList("releases"));
        m.put("remnants", y.getStringList("remnants"));
        m.put("cure-prestige", y.getStringList("cure-prestige"));
        m.put("cure-prestige-last", y.getStringList("cure-prestige-last"));
        m.put("player-faith", y.getStringList("player-faith"));
        m.put("pilgrims", y.getMapList("pilgrims"));
        m.put("theater", y.getStringList("theater"));
        m.put("pilgrimage-ledger", y.getStringList("pilgrimage-ledger"));
        m.put("citizen-policy", y.getStringList("citizen-policy"));
        m.put("relic-temples", y.getStringList("relic-temples"));
        m.put("citizen-completions", y.getStringList("citizen-completions"));
        m.put("last-daily", y.getString("last-daily", ""));
        m.put("heresy-seq", y.getInt("heresy-seq", 0));
        // getMapList returns Map<?,?> views; FaithData.fromMap expects Map<String,Object> leaves,
        // which YamlConfiguration's nested maps already are at runtime.
        return FaithData.fromMap((Map<String, Object>) (Map<?, ?>) m);
    }

    public void save(FaithData d) throws IOException {
        YamlConfiguration y = new YamlConfiguration();
        Map<String, Object> m = d.toMap();
        y.set("religions", m.get("religions"));
        // 1.2.16: once settlements live in the shared registry shards (§F15),
        // faith.yml carries NO settlements section — the shards are the one
        // fact. Local-only mode still writes the section as before.
        if (!d.settlementsSharded) y.set("settlements", m.get("settlements"));
        y.set("temples", m.get("temples"));
        y.set("citizen-faith", m.get("citizen-faith"));
        y.set("drift", m.get("drift"));
        y.set("persecution", m.get("persecution"));
        y.set("events", m.get("events"));
        y.set("releases", m.get("releases"));
        y.set("remnants", m.get("remnants"));
        y.set("cure-prestige", m.get("cure-prestige"));
        y.set("cure-prestige-last", m.get("cure-prestige-last"));
        y.set("player-faith", m.get("player-faith"));
        y.set("pilgrims", m.get("pilgrims"));
        y.set("theater", m.get("theater"));
        y.set("pilgrimage-ledger", m.get("pilgrimage-ledger"));
        y.set("citizen-policy", m.get("citizen-policy"));
        y.set("relic-temples", m.get("relic-temples"));
        y.set("citizen-completions", m.get("citizen-completions"));
        y.set("last-daily", d.lastDailyDate);
        y.set("heresy-seq", d.heresySeq);
        file.getParentFile().mkdirs();
        // MED-8 (audit 1.2.2): temp file + atomic rename \u2014 never save
        // directly onto the live faith.yml (a crash mid-save corrupted
        // the plugin's only copy of its dataset).
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        y.save(tmp);
        try {
            Files.move(tmp.toPath(), file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static List<Map<String, Object>> unused() { return new ArrayList<>(); }
}
