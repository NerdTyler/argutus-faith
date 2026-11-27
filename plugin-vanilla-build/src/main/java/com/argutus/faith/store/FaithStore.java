package com.argutus.faith.store;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** YAML persistence for FaithData (faith.yml) — house pattern, mirrors NpcStore. */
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
        y.set("settlements", m.get("settlements"));
        y.set("temples", m.get("temples"));
        y.set("citizen-faith", m.get("citizen-faith"));
        y.set("drift", m.get("drift"));
        y.set("persecution", m.get("persecution"));
        y.set("events", m.get("events"));
        y.set("releases", m.get("releases"));
        y.set("remnants", m.get("remnants"));
        y.set("last-daily", d.lastDailyDate);
        y.set("heresy-seq", d.heresySeq);
        file.getParentFile().mkdirs();
        y.save(file);
    }

    static List<Map<String, Object>> unused() { return new ArrayList<>(); }
}
