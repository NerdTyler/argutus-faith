package com.argutus.faith.logic;

import com.argutus.faith.FaithManager;
import com.argutus.faith.hook.FactionsHook;
import com.argutus.faith.hook.NpcsHook;
import com.argutus.faith.hook.RacesHook;
import com.argutus.faith.hook.VaultHook;
import com.argutus.factions.model.Faction;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import sun.misc.Unsafe;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.logging.Logger;

/**
 * Manager-level test harness (fix wave): a proxy Bukkit Server/World/PluginManager,
 * Unsafe-allocated JavaPlugin instances (Paper's JavaPlugin constructor needs a
 * live server), and fake ArgutusFactions/Npcs/Races plugins whose managers satisfy
 * Faith's reflective hooks — so tests drive FaithManager's REAL production paths
 * (founding, rites, daily beats, degraded refusals) across two manager instances
 * sharing one registry directory ("server A" / "server B").
 */
public final class ManagerHarness {
    private ManagerHarness() {}

    public static final Map<String, Plugin> PLUGINS = new HashMap<>();
    public static final UUID WORLD_ID = UUID.randomUUID();
    public static World world;
    public static Server server;
    private static boolean installed;

    // ------------------------------------------------------------------ bukkit fakes

    private static Object defaults(Method m) {
        Class<?> t = m.getReturnType();
        if (t == boolean.class) return false;
        if (t == int.class) return 0;
        if (t == long.class) return 0L;
        if (t == double.class) return 0.0;
        if (t == float.class) return 0f;
        return null;
    }

    private static InvocationHandler handler(Map<String, java.util.function.Function<Object[], Object>> table) {
        return (proxy, method, args) -> {
            switch (method.getName()) {
                case "equals" -> { return proxy == args[0]; }
                case "hashCode" -> { return System.identityHashCode(proxy); }
                case "toString" -> { return "fake-" + method.getDeclaringClass().getSimpleName(); }
            }
            var f = table.get(method.getName());
            return f != null ? f.apply(args == null ? new Object[0] : args) : defaults(method);
        };
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> iface, Map<String, java.util.function.Function<Object[], Object>> table) {
        return (T) Proxy.newProxyInstance(ManagerHarness.class.getClassLoader(), new Class<?>[]{iface}, handler(table));
    }

    public static synchronized void install() {
        if (installed) return;
        installed = true;
        world = proxy(World.class, Map.of(
                "getName", a -> "world",
                "getUID", a -> WORLD_ID,
                "getNearbyEntities", a -> List.of()));
        PluginManager pm = proxy(PluginManager.class, Map.of(
                "getPlugin", a -> PLUGINS.get(String.valueOf(a[0])),
                "getPlugins", a -> PLUGINS.values().toArray(new Plugin[0]),
                "isPluginEnabled", a -> PLUGINS.containsKey(String.valueOf(a[0]))));
        OfflinePlayer sire = proxy(OfflinePlayer.class, Map.of(
                "getName", a -> "Sire",
                "hasPlayedBefore", a -> true));
        server = proxy(Server.class, Map.of(
                "getWorld", a -> world,
                "getWorlds", a -> List.of(world),
                "getPluginManager", a -> pm,
                "getPlayer", a -> null,
                "getPlayerExact", a -> null,
                "getOfflinePlayer", a -> sire,
                "getEntity", a -> null,
                "getOnlinePlayers", a -> List.of(),
                "getName", a -> "harness",
                "getVersion", a -> "test"));
        try { Bukkit.setServer(server); }
        catch (RuntimeException ignored) { /* setServer assigns the field BEFORE its version-message
            logging, which itself fails on the paper-api test classpath (no ServerBuildInfo) —
            and a second call in the same JVM is refused. Either way Bukkit.getServer() is ours. */ }
    }

    public static Player player(UUID id, String name) {
        install();
        Location home = new Location(world, 0, 64, 0);
        return proxy(Player.class, Map.of(
                "getUniqueId", a -> id,
                "getName", a -> name,
                "getDisplayName", a -> name,
                "getLocation", a -> home.clone(),
                "getWorld", a -> world,
                "isOnline", a -> true));
    }

    // ------------------------------------------------------------------ plugin plumbing

    private static Unsafe unsafe() {
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe"); f.setAccessible(true);
            return (Unsafe) f.get(null);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static void setField(Object target, Class<?> owner, String name, Object value) {
        try {
            Field f = owner.getDeclaredField(name); f.setAccessible(true); f.set(target, value);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    private static Object pluginMeta() {
        return Proxy.newProxyInstance(ManagerHarness.class.getClassLoader(),
                new Class<?>[]{io.papermc.paper.plugin.configuration.PluginMeta.class},
                handler(Map.of("getName", a -> "ArgutusFaith", "getVersion", a -> "1.2.13")));
    }

    private static <T extends JavaPlugin> T allocatePlugin(Class<T> type, File dataDir, YamlConfiguration cfg) {
        try {
            T p = (T) unsafe().allocateInstance(type);
            setField(p, JavaPlugin.class, "dataFolder", dataDir);
            setField(p, JavaPlugin.class, "newConfig", cfg != null ? cfg : new YamlConfiguration());
            setField(p, JavaPlugin.class, "configFile", new File(dataDir, "config.yml"));
            setField(p, JavaPlugin.class, "logger", Logger.getLogger("faith-harness"));
            setField(p, JavaPlugin.class, "server", server);
            setField(p, JavaPlugin.class, "description", new PluginDescriptionFile("Fake", "1.0", "fake.Main"));
            setField(p, JavaPlugin.class, "pluginMeta", pluginMeta());
            setField(p, JavaPlugin.class, "isEnabled", true);
            return p;
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    // ------------------------------------------------------------------ fake hook plugins

    public static final class FakeFactionManager {
        public final Map<UUID, Faction> factions = new LinkedHashMap<>();
        public final Map<UUID, Faction> byPlayer = new HashMap<>();
        public Faction factionOf(UUID player) { return byPlayer.get(player); }
        public Faction byId(UUID id) { return factions.get(id); }
        public Faction claimOwnerAt(Location loc) { return null; }
        public Collection<Faction> factions() { return factions.values(); }
        public Map<String, Object> wars() { return Map.of(); }
    }

    public static class FakeFactionsPlugin extends JavaPlugin {
        public FakeFactionManager mgr;
        public Object manager() { return mgr; }
    }

    public static final class FakeNpcRecord {
        public UUID id; public String kind = "CITIZEN", role = "", ownerType = "FACTION", ownerId = "";
        public String anchorRef = "", state = "ACTIVE", name = "", race = "", subrace = "", entityRef = "";
        public boolean injured = false;
        public UUID id() { return id; }
        public String kind() { return kind; }
        public String role() { return role; }
        public String ownerType() { return ownerType; }
        public String ownerId() { return ownerId; }
        public String anchorRef() { return anchorRef; }
        public String state() { return state; }
        public String name() { return name; }
        public String race() { return race; }
        public String subrace() { return subrace; }
        public String entityRef() { return entityRef; }
        public boolean injured() { return injured; }
        public void setSubrace(String s) { subrace = s; }
    }

    public static final class FakeNpcManager {
        public final List<FakeNpcRecord> records = new ArrayList<>();
        public List<FakeNpcRecord> records() { return records; }
        public void save() {}
    }

    public static class FakeNpcsPlugin extends JavaPlugin {
        public FakeNpcManager mgr;
        public Object manager() { return mgr; }
    }

    public static final class FakeRaceManager {
        public final Set<UUID> vampires = new HashSet<>();
        public final Set<UUID> werewolves = new HashSet<>();
        public final Map<UUID, Long> since = new HashMap<>();
        public boolean isVampire(UUID u) { return vampires.contains(u); }
        public boolean cureVampire(UUID u) { return vampires.remove(u); }
        public long vampireSinceMillis(UUID u) { return since.getOrDefault(u, 0L); }
        public boolean restoreVampire(UUID u) { vampires.add(u); return true; }
        // 1.2.18 werewolf seams (mirroring the Races 1.4.23 generic surface Faith probes):
        // getSubrace returns a String here; production Races returns its Subrace enum —
        // Faith reads either via String.valueOf, so the reflective contract is the same.
        public String getSubrace(UUID u) { return vampires.contains(u) ? "VAMPIRE" : werewolves.contains(u) ? "WEREWOLF" : null; }
        public boolean isWerewolf(UUID u) { return werewolves.contains(u); }
        public long werewolfSinceMillis(UUID u) { return werewolves.contains(u) ? since.getOrDefault(u, 0L) : 0L; }
        public long subraceSinceMillis(UUID u) { return getSubrace(u) == null ? 0L : since.getOrDefault(u, 0L); }
        public boolean cureWerewolf(UUID u) { return werewolves.remove(u); }
        public boolean cureSubrace(UUID u) { return vampires.remove(u) | werewolves.remove(u); }
        public boolean restoreWerewolf(UUID u) { werewolves.add(u); return true; }
        public boolean restoreSubrace(UUID u, String subrace) {
            if ("WEREWOLF".equals(subrace)) return restoreWerewolf(u);
            if ("VAMPIRE".equals(subrace)) return restoreVampire(u);
            return false;
        }
        public void setBlessedUntil(UUID u, long until) {}
        public boolean hasVampireHistory(UUID u) { return false; }
        public boolean bestowVampire(UUID recipient, UUID sire) { vampires.add(recipient); return true; }
        public String raceName(UUID u) { return vampires.contains(u) ? "VAMPIRE" : ""; }
        public boolean hasRace(UUID u) { return vampires.contains(u); }
        public long lineageTurningMillis(UUID u) { return 0; }
        public void noteFailedCure(UUID u) {}
    }

    public static class FakeRacesPlugin extends JavaPlugin {
        public FakeRaceManager mgr;
        public Object getRaceManager() { return mgr; }
    }

    /** Register the three fake softdepend plugins (fresh managers) and return them. */
    public static Object[] installFakes(File scratch) {
        install();
        PLUGINS.clear();
        FakeFactionsPlugin fp = allocatePlugin(FakeFactionsPlugin.class, scratch, null);
        fp.mgr = new FakeFactionManager();
        FakeNpcsPlugin np = allocatePlugin(FakeNpcsPlugin.class, scratch, null);
        np.mgr = new FakeNpcManager();
        FakeRacesPlugin rp = allocatePlugin(FakeRacesPlugin.class, scratch, null);
        rp.mgr = new FakeRaceManager();
        PLUGINS.put("ArgutusFactions", fp);
        PLUGINS.put("ArgutusNpcs", np);
        PLUGINS.put("ArgutusRaces", rp);
        return new Object[]{fp.mgr, np.mgr, rp.mgr};
    }

    // ------------------------------------------------------------------ faith managers

    public static class TestPlugin extends JavaPlugin {}

    public static YamlConfiguration config(String serverId, File sharedDir) {
        YamlConfiguration c = new YamlConfiguration();
        c.set("registry.enabled", true);
        c.set("registry.shared-dir", sharedDir.getAbsolutePath());
        c.set("registry.server-id", serverId);
        c.set("registry.lock-stale-seconds", 30);
        c.set("registry.lock-wait-millis", 250);
        c.set("registry.owner-failover-hours", 26);
        c.set("registry.summary-refresh-minutes", 15);
        c.set("timezone", "America/Detroit");
        c.set("seeded-religions", List.of());
        c.set("blessing.offering", 0.0); c.set("blessing.days", 30);
        c.set("blessing.ward-offering", 0.0); c.set("blessing.ward-minutes", 30);
        c.set("cure.cost.shrine", 0.0); c.set("cure.cost.temple", 0.0); c.set("cure.cost.cathedral", 0.0);
        c.set("cure.temple-radius", 16.0); c.set("cure.fresh-days", 1); c.set("cure.established-days", 30);
        c.set("cure.mission-multiplier", 0.5); c.set("cure.cathedral-failure-chance", 0.25);
        c.set("drift.temple-percent-per-day", 0.15);
        c.set("drift.urging-percent-per-day", 0.5);
        c.set("drift.missionary-percent-per-day", 0.02);
        c.set("fade.historical-days", 30);
        c.set("prophet.daily-chance", 0.0);
        c.set("hierarchy.fascist-schism-daily-chance", 0.0);
        return c;
    }

    /** Build + enable a FaithManager ("one server") over the given dirs. */
    public static FaithManager manager(File dataDir, YamlConfiguration cfg) {
        install();
        JavaPlugin plugin = allocatePlugin(TestPlugin.class, dataDir, cfg);
        Logger log = Logger.getLogger("faith-harness");
        FaithManager m = new FaithManager(plugin, new FactionsHook(log), new NpcsHook(log), new VaultHook(log), new RacesHook(log));
        m.enable();
        return m;
    }

    public static FakeNpcRecord citizen(UUID id, UUID factionId, String role, String anchorRef) {
        FakeNpcRecord r = new FakeNpcRecord();
        r.id = id; r.role = role; r.ownerId = factionId == null ? "" : factionId.toString();
        r.ownerType = factionId == null ? "" : "FACTION"; r.anchorRef = anchorRef;
        r.name = "Citizen-" + id.toString().substring(0, 6);
        return r;
    }
}
