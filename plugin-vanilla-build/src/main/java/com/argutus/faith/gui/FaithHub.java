package com.argutus.faith.gui;

import com.argutus.faith.FaithManager;
import com.argutus.faith.hook.FactionsHook;
import com.argutus.faith.logic.Tenets;
import com.argutus.faith.model.FactionSettlement;
import com.argutus.faith.model.Religion;
import com.argutus.faith.model.Temple;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /faith GUI hub (FAITH-SPEC §F8/§F11.7): directory, your faction's
 * settlement panel (pending + theocracy privilege highlighted, §F12),
 * found-a-religion flow (chat name capture -> tenet picker -> stance ->
 * confirm), temples register/list, holy sites, religious wars READ-ONLY.
 * Controller parity: everything is inventory clicks + one chat prompt.
 */
public final class FaithHub implements Listener {
    private static final String T = "§8Argutus Faith";
    private final FaithManager manager;

    private static final class FoundDraft {
        String name; final List<String> tenets = new ArrayList<>(); boolean proselytizing = true; String view;
    }
    private final Map<UUID, FoundDraft> drafts = new HashMap<>();
    private final Map<UUID, Boolean> awaitingName = new HashMap<>();
    private final Map<UUID, String> selectedReligion = new HashMap<>();
    private final Map<UUID, String> viewOf = new HashMap<>();

    public FaithHub(FaithManager manager) { this.manager = manager; }

    private static ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) { meta.setDisplayName(name); if (lore.length > 0) meta.setLore(List.of(lore)); it.setItemMeta(meta); }
        return it;
    }

    private static Inventory inv(String title, int size) { return Bukkit.createInventory(null, size, T + " · " + title); }

    private FactionsHook.FactionInfo factionOf(Player p) {
        return manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
    }

    public void openHub(Player p) {
        viewOf.put(p.getUniqueId(), "HUB");
        Inventory i = inv("Hub", 27);
        i.setItem(10, item(Material.BOOK, "§eReligion Directory", "§7Every faith on the server"));
        i.setItem(12, item(Material.GOLD_BLOCK, "§eYour Faction's Settlement", "§7State faith, pending choice, history"));
        i.setItem(14, item(Material.NETHER_STAR, "§eFound a Religion", "§7Name it, pick 2 tenets, set its stance"));
        i.setItem(16, item(Material.BRICKS, "§eTemples", "§7Register the site you stand at / list temples"));
        i.setItem(19, item(Material.BEACON, "§eHoly Sites", "§7Founding temples + cathedrals, and who holds them"));
        i.setItem(21, item(Material.IRON_SWORD, "§eReligious Wars", "§7Read-only — declarations live in /f diplomacy"));
        i.setItem(23, item(Material.PAPER, "§eRecent Faith Events", "§7Foundings, switches, prophets, schisms"));
        p.openInventory(i);
    }

    public void openDirectory(Player p) {
        viewOf.put(p.getUniqueId(), "DIRECTORY");
        Inventory i = inv("Directory", 54);
        int slot = 0;
        for (Religion r : manager.religions()) {
            if (slot >= 45) break;
            i.setItem(slot++, item(r.isCult() ? Material.TNT : Material.BOOK, "§e" + r.name(),
                    "§7id: " + r.id(), "§7Tenets: " + String.join(", ", r.tenets()),
                    "§7" + (r.proselytizing() ? "Proselytizing" : "Insular") + " · founded by " + r.founderType(),
                    r.isHeresy() ? "§cHeresy of " + r.parentId() : "§7State: " + r.state(),
                    "§aClick: select for temple registration"));
        }
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    public void openSettlement(Player p) {
        viewOf.put(p.getUniqueId(), "SETTLEMENT");
        var f = factionOf(p);
        Inventory i = inv("Settlement", 54);
        if (f == null) {
            i.setItem(22, item(Material.BARRIER, "§cNo faction", "§7Join a faction to manage a settlement."));
            i.setItem(53, item(Material.ARROW, "§eBack"));
            p.openInventory(i);
            return;
        }
        FactionSettlement s = manager.data().settlement(f.id());
        if (s != null && s.settlementPending())
            i.setItem(4, item(Material.BELL, "§6§lSETTLEMENT PENDING — choose your faith",
                    "§7Adopt a faith below, declare none, or found one.",
                    "§7(No nag popups — this panel is the offer, §F12)"));
        if (s != null && "AVAILABLE".equals(s.theocracyPrivilege()))
            i.setItem(13, item(Material.NETHER_STAR, "§6§lTHEOCRACY PRIVILEGE AVAILABLE",
                    "§7Found a religion FREE (or adopt) — faith and faction born together (§F9)"));
        String state = manager.stateFaithOf(f.id());
        i.setItem(22, item(Material.WRITTEN_BOOK, "§e" + f.name(),
                "§7Government: " + f.governmentId(),
                "§7State faith: " + (state.isEmpty() ? "<none>" : manager.religionName(state) + " (" + state + ")"),
                "§7Composition: " + manager.compositionBand(f.id()),
                "§7Synergies: " + String.join(", ", manager.synergyFlags(f.id())),
                "§7Censure pressure: " + String.format("%.1f", manager.censurePressure(f.id()))));
        int slot = 27;
        for (Religion r : manager.religions()) {
            if (slot >= 45 || r.isCult() || !r.active()) continue;
            i.setItem(slot++, item(Material.PAPER, "§aAdopt: " + r.name(), "§7" + String.join(", ", r.tenets()),
                    "§7Switch/adopt as state faith (§F9 gate applies)"));
            selectedReligion.put(p.getUniqueId(), selectedReligion.getOrDefault(p.getUniqueId(), ""));
            adoptSlots.put(slot - 1, r.id());
        }
        i.setItem(45, item(Material.BARRIER, "§eDeclare NO state faith", "§7Secularize / free settlement"));
        i.setItem(46, item(Material.TNT, "§cCult of the State (Fascist only)", "§7Tenets [Leader, Nation] — dies with the regime (§F10)"));
        i.setItem(49, item(Material.CLOCK, "§eSettlement History", s == null ? "§7(no record)" : "§7See chat: /faith history"));
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    private final Map<Integer, String> adoptSlots = new HashMap<>();

    public void openFound(Player p) {
        FoundDraft d = drafts.computeIfAbsent(p.getUniqueId(), k -> new FoundDraft());
        if (d.name == null) {
            awaitingName.put(p.getUniqueId(), Boolean.TRUE);
            p.closeInventory();
            p.sendMessage("§e[Faith] Type the name of your religion in chat (or 'cancel').");
            return;
        }
        viewOf.put(p.getUniqueId(), "FOUND");
        Inventory i = inv("Found: " + d.name, 54);
        Material[] mats = {Material.ROTTEN_FLESH, Material.WHEAT, Material.IRON_SWORD, Material.GOLD_INGOT,
                Material.BOOK, Material.PRISMARINE, Material.GLOWSTONE, Material.OBSIDIAN, Material.ANVIL, Material.SKELETON_SKULL};
        for (int k = 0; k < Tenets.ALL.size(); k++) {
            String tenet = Tenets.ALL.get(k);
            boolean picked = d.tenets.contains(tenet);
            i.setItem(9 + k, item(mats[k], (picked ? "§a✔ " : "§e") + tenet, "§7Click to toggle (" + d.tenets.size() + "/2)"));
        }
        var f = factionOf(p);
        boolean privilege = f != null && manager.data().settlement(f.id()) != null
                && "AVAILABLE".equals(manager.data().settlement(f.id()).theocracyPrivilege());
        double cost = manager.getPluginConfig().getDouble("founding.cost", 500);
        i.setItem(27, item(d.proselytizing ? Material.ENDER_PEARL : Material.IRON_DOOR,
                "§eStance: " + (d.proselytizing ? "Proselytizing" : "Insular"), "§7Click to toggle"));
        i.setItem(31, item(Material.EMERALD, "§aFOUND IT",
                "§7Cost: " + (privilege ? "WAIVED (Theocracy privilege)" : String.valueOf((long) cost) + " from your Vault balance"),
                "§7Needs exactly 2 tenets"));
        i.setItem(35, item(Material.BARRIER, "§cCancel"));
        p.openInventory(i);
    }

    public void openTemples(Player p) {
        viewOf.put(p.getUniqueId(), "TEMPLES");
        Inventory i = inv("Temples", 54);
        String sel = selectedReligion.getOrDefault(p.getUniqueId(), manager.stateFaithOf(
                factionOf(p) == null ? new UUID(0, 0) : factionOf(p).id()));
        i.setItem(4, item(Material.COMPASS, "§eRegister temple HERE",
                "§7Religion: " + (sel.isEmpty() ? "<select one in the Directory>" : sel),
                "§7Uses the block you are looking at (or your feet)",
                "§7Claim owner (Factions) becomes the temple's faction"));
        i.setItem(9, item(Material.STONE_BRICKS, "§eTier: SHRINE", "§7Cost " + (long) manager.templeCost("SHRINE")));
        i.setItem(11, item(Material.BRICKS, "§eTier: TEMPLE", "§7Cost " + (long) manager.templeCost("TEMPLE"), "§7First TEMPLE of a faith = holy site"));
        i.setItem(13, item(Material.BEACON, "§eTier: CATHEDRAL", "§7Cost " + (long) manager.templeCost("CATHEDRAL"), "§7Always a holy site"));
        int slot = 27;
        for (Temple t : manager.temples()) {
            if (slot >= 53) break;
            i.setItem(slot++, item(Material.PAPER, "§e" + t.tier() + " of " + manager.religionName(t.religionId()),
                    "§7" + t.locRef(), "§7Custodian faction: " + t.custodianFactionId(),
                    t.holySite() ? "§6HOLY SITE" : "§7—", t.contested() ? "§cCONTESTED" : "§7At peace"));
        }
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    public void openHolySites(Player p) {
        viewOf.put(p.getUniqueId(), "HOLY");
        Inventory i = inv("Holy Sites", 54);
        int slot = 0;
        for (Temple t : manager.temples()) {
            if (!t.holySite() || slot >= 53) continue;
            i.setItem(slot++, item(Material.BEACON, "§6" + manager.religionName(t.religionId()),
                    "§7" + t.tier() + " at " + t.locRef(), "§7Held by faction: " + t.factionId(),
                    "§7Custodian: " + t.custodianFactionId()));
        }
        if (slot == 0) i.setItem(22, item(Material.PAPER, "§7No holy sites registered yet."));
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    public void openWars(Player p) {
        viewOf.put(p.getUniqueId(), "WARS");
        Inventory i = inv("Religious Wars", 27);
        i.setItem(13, item(Material.PAPER, "§eRead-only in v1",
                "§7Religious war declarations, evidence and peace",
                "§7terms live in the Factions war flow (/f diplomacy).",
                "§7Your available CBs: /faith cbs"));
        i.setItem(26, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    public void openEvents(Player p) {
        viewOf.put(p.getUniqueId(), "EVENTS");
        Inventory i = inv("Recent Events", 54);
        int slot = 0;
        for (String line : manager.recentEvents()) {
            if (slot >= 53) break;
            i.setItem(slot++, item(Material.PAPER, "§7" + (line.length() > 44 ? line.substring(0, 44) : line), "§7" + line));
        }
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    // ------------------------------------------------------------ chat name capture

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        if (!awaitingName.containsKey(p.getUniqueId())) return;
        e.setCancelled(true);
        awaitingName.remove(p.getUniqueId());
        String msg = e.getMessage().trim();
        Bukkit.getScheduler().runTask(manager.plugin(), () -> {
            if (msg.equalsIgnoreCase("cancel")) { drafts.remove(p.getUniqueId()); p.sendMessage("§7[Faith] Founding cancelled."); return; }
            FoundDraft d = drafts.computeIfAbsent(p.getUniqueId(), k -> new FoundDraft());
            d.name = msg;
            openFound(p);
        });
    }

    // ------------------------------------------------------------ clicks

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        String title = e.getView().getTitle();
        if (!title.startsWith(T)) return;
        e.setCancelled(true);
        if (e.getCurrentItem() == null) return;
        String view = viewOf.getOrDefault(p.getUniqueId(), "HUB");
        String name = e.getCurrentItem().getItemMeta() == null ? "" : e.getCurrentItem().getItemMeta().getDisplayName();
        int slot = e.getSlot();
        if (name.contains("Back")) { openHub(p); return; }
        switch (view) {
            case "HUB" -> {
                if (slot == 10) openDirectory(p);
                else if (slot == 12) openSettlement(p);
                else if (slot == 14) openFound(p);
                else if (slot == 16) openTemples(p);
                else if (slot == 19) openHolySites(p);
                else if (slot == 21) openWars(p);
                else if (slot == 23) openEvents(p);
            }
            case "DIRECTORY" -> {
                Religion r = manager.religions().stream()
                        .filter(x -> name.contains(x.name())).findFirst().orElse(null);
                if (r != null) {
                    selectedReligion.put(p.getUniqueId(), r.id());
                    p.sendMessage("§a[Faith] Selected " + r.name() + " for temple registration.");
                    openTemples(p);
                }
            }
            case "SETTLEMENT" -> {
                var f = factionOf(p);
                if (f == null) return;
                if (slot == 45) {
                    p.sendMessage("§e[Faith] " + manager.declareNoStateFaith(f.id(), p.getUniqueId()));
                    openSettlement(p);
                } else if (slot == 46) {
                    if (!"fascist".equalsIgnoreCase(f.governmentId())) { p.sendMessage("§c[Faith] Only a Fascist state may raise the Cult of the State."); return; }
                    p.sendMessage("§e[Faith] " + manager.foundStateCult(f.id(), f.name()));
                    openSettlement(p);
                } else if (adoptSlots.containsKey(slot)) {
                    p.sendMessage("§e[Faith] " + manager.switchStateFaith(f.id(), adoptSlots.get(slot), p.getUniqueId(), "NORMAL"));
                    openSettlement(p);
                } else if (slot == 49) {
                    p.closeInventory();
                    p.performCommand("faith history");
                }
            }
            case "FOUND" -> {
                FoundDraft d = drafts.get(p.getUniqueId());
                if (d == null) return;
                if (slot >= 9 && slot < 19) {
                    String tenet = Tenets.ALL.get(slot - 9);
                    if (d.tenets.contains(tenet)) d.tenets.remove(tenet);
                    else if (d.tenets.size() < 2) d.tenets.add(tenet);
                    openFound(p);
                } else if (slot == 27) { d.proselytizing = !d.proselytizing; openFound(p); }
                else if (slot == 35) { drafts.remove(p.getUniqueId()); openHub(p); }
                else if (slot == 31) confirmFound(p, d);
            }
            case "TEMPLES" -> {
                if (slot == 9 || slot == 11 || slot == 13) registerTempleHere(p, slot == 9 ? "SHRINE" : slot == 11 ? "TEMPLE" : "CATHEDRAL");
            }
            default -> { }
        }
    }

    private void confirmFound(Player p, FoundDraft d) {
        if (d.tenets.size() != 2) { p.sendMessage("§c[Faith] Pick exactly 2 tenets first."); return; }
        var f = factionOf(p);
        FactionSettlement s = f == null ? null : manager.data().settlement(f.id());
        boolean privilege = s != null && f != null && "theocracy".equalsIgnoreCase(f.governmentId())
                && "AVAILABLE".equals(s.theocracyPrivilege()) && s.neverHeldStateFaith();
        double cost = manager.getPluginConfig().getDouble("founding.cost", 500);
        if (!privilege && cost > 0) {
            if (!manager.vault().available()) { p.sendMessage("§c[Faith] Vault economy unavailable — founding cost cannot be charged."); return; }
            if (!manager.vault().withdraw(p.getUniqueId(), cost)) { p.sendMessage("§c[Faith] You need " + (long) cost + " to found a religion."); return; }
        }
        String id = manager.foundReligion(d.name, d.tenets, d.proselytizing, "PLAYER", p.getUniqueId().toString(),
                privilege ? f.id() : null, privilege);
        if (id.startsWith("FAILED")) {
            if (!privilege && cost > 0) manager.vault().deposit(p.getUniqueId(), cost); // refund
            p.sendMessage("§c[Faith] " + id);
        } else {
            p.sendMessage("§a[Faith] Founded " + d.name + " (" + id + ")" + (privilege ? " — FREE via Theocracy privilege; it is now your state faith." : ""));
            drafts.remove(p.getUniqueId());
        }
        openHub(p);
    }

    /** Command-parity entry (INTERFACE LAW): select the religion used by temple registration. */
    public void selectReligion(Player p, String religionId) { selectedReligion.put(p.getUniqueId(), religionId); }

    public void registerTempleHere(Player p, String tier) {
        String religionId = selectedReligion.getOrDefault(p.getUniqueId(), "");
        var f = factionOf(p);
        if (religionId.isEmpty() && f != null) religionId = manager.stateFaithOf(f.id());
        if (religionId.isEmpty()) { p.sendMessage("§c[Faith] Select a religion in the Directory first (or adopt a state faith)."); return; }
        Block target = p.getTargetBlockExact(16);
        Location loc = target != null ? target.getLocation() : p.getLocation();
        UUID factionId;
        if (manager.factions().available()) {
            var owner = manager.factions().claimOwnerAt(loc);
            if (owner != null) factionId = owner.id();
            else if (f != null) factionId = f.id();
            else { p.sendMessage("§c[Faith] This site is in wilderness and you have no faction."); return; }
        } else {
            factionId = f != null ? f.id() : p.getUniqueId(); // no-Factions fallback: player's own registry entry
        }
        double cost = manager.templeCost(tier);
        boolean paid = false;
        if (cost > 0) {
            if (f != null && manager.factions().available() && manager.factions().treasuryWithdraw(factionId, cost)) paid = true;
            else if (manager.vault().available() && manager.vault().withdraw(p.getUniqueId(), cost)) paid = true;
            if (!paid) { p.sendMessage("§c[Faith] Temple cost " + (long) cost + " could not be paid (faction treasury or your balance)."); return; }
        }
        String locRef = loc.getWorld().getName() + ";" + loc.getBlockX() + ";" + loc.getBlockY() + ";" + loc.getBlockZ();
        Temple t = manager.registerTemple(religionId, factionId, locRef, tier);
        p.sendMessage("§a[Faith] Registered " + tier + " of " + manager.religionName(religionId) + " at " + locRef
                + (t.holySite() ? " §6— a HOLY SITE of the faith." : ""));
        openTemples(p);
    }
}
