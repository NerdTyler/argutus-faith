package com.argutus.faith.gui;

import com.argutus.faith.FaithManager;
import com.argutus.faith.hook.FactionsHook;
import com.argutus.faith.hook.NpcsHook;
import com.argutus.faith.logic.ChatCapture;
import com.argutus.faith.logic.HubFlow;
import com.argutus.faith.logic.ParityRules;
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
import org.bukkit.event.player.PlayerQuitEvent;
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
    // The Found name capture, armed-at epoch millis (1.2.10,
    // shipped-code audit NEW-1): an armed capture EXPIRES after
    // ChatCapture.TTL_MILLIS and is cleared on quit — pre-1.2.10
    // this was a Boolean flag with no timestamp and no quit
    // handler anywhere, so the capture survived relogs and ate
    // the player's next chat message whenever it came.
    private final Map<UUID, Long> awaitingName = new HashMap<>();
    private final Map<UUID, String> selectedReligion = new HashMap<>();
    private final Map<UUID, String> viewOf = new HashMap<>();

    // ------------------------------------------------------------ pagination + slot maps (1.2.3)
    // INTERFACE LAW parity (audit V-01/V-15/V-17/V-18): list pages page
    // instead of silently truncating, and clicks resolve through
    // per-player slot->id maps — never a shared map, never a
    // display-name substring match.
    private final Map<UUID, Map<String, Integer>> listPages = new HashMap<>();
    private final Map<UUID, Map<Integer, String>> adoptSlots = new HashMap<>();
    private final Map<UUID, Map<Integer, String>> dirSlots = new HashMap<>();
    private final Map<UUID, Map<Integer, String>> declareSlots = new HashMap<>();
    private final Map<UUID, Map<Integer, UUID>> warSlots = new HashMap<>();
    private final Map<UUID, Map<Integer, UUID>> sendSlots = new HashMap<>();
    private final Map<UUID, Map<Integer, UUID>> sendDestSlots = new HashMap<>();
    private final Map<UUID, UUID> sendCitizen = new HashMap<>();
    private final Map<UUID, UUID> sendFirst = new HashMap<>();
    private final Map<UUID, Boolean> sendCircuit = new HashMap<>();
    private final Map<UUID, UUID[]> sendConfirmSel = new HashMap<>();
    // GUI-flow fix wave (1.2.7): the cure confirm's pending candidate
    // (L1), the settlement confirm's pending act — [kind, religionId]
    // (S1) — and the Wars CB result page's target faction (S5).
    private final Map<UUID, FaithManager.CureCandidate> cureConfirmSel = new HashMap<>();
    private final Map<UUID, String[]> settleConfirmSel = new HashMap<>();
    private final Map<UUID, UUID> warCbTarget = new HashMap<>();

    private int pageOf(Player p, String view) {
        return listPages.getOrDefault(p.getUniqueId(), Map.of()).getOrDefault(view, 0);
    }

    private void setPageOf(Player p, String view, int pg) {
        listPages.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(view, Math.max(0, pg));
    }

    private <T> List<T> pageSlice(List<T> all, Player p, String view, int size) {
        int from = Math.min(pageOf(p, view) * size, all.size());
        return all.subList(from, Math.min(from + size, all.size()));
    }

    private void pageButtons(Inventory i, Player p, String view, int total, int size, int prevSlot, int nextSlot) {
        if (pageOf(p, view) > 0) i.setItem(prevSlot, item(Material.ARROW, "§e← Previous page"));
        if ((pageOf(p, view) + 1) * size < total) i.setItem(nextSlot, item(Material.ARROW, "§eNext page →"));
    }

    private void reopen(Player p, String view) {
        switch (view) {
            case "DIRECTORY" -> openDirectory(p);
            case "SETTLEMENT" -> openSettlement(p);
            case "TEMPLES" -> openTemples(p);
            case "HOLY" -> openHolySites(p);
            case "EVENTS" -> openEvents(p);
            case "DECLARE" -> openDeclare(p);
            case "CURE" -> openCure(p);
            case "CURE_CONFIRM" -> openCureConfirm(p);
            case "BLESS" -> openBless(p);
            case "WARD" -> openWard(p);
            case "BESTOW" -> openBestow(p);
            case "BESTOW_CONFIRM" -> openBestowConfirm(p);
            case "PILGRIMAGE" -> openPilgrimage(p);
            case "WARS" -> openWars(p);
            case "WAR_CBS" -> openWarCbs(p);
            case "HISTORY" -> openHistory(p);
            case "SETTLEMENT_CONFIRM" -> openSettlementConfirm(p);
            case "SEND" -> openSendCitizens(p);
            case "SEND_DEST" -> openSendDest(p);
            default -> openHub(p);
        }
    }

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
        // §F14.3 (1.2.12): a standing bestowal offer is answered
        // BEFORE the hub — the recipient's consent prompt is a hub
        // confirm view over the manager's one pending record (the
        // text /faith bestow accept|decline answers the same record).
        if (manager.pendingBestowalFor(p.getUniqueId()) != null) { openBestowConfirm(p); return; }
        viewOf.put(p.getUniqueId(), "HUB");
        Inventory i = inv("Hub", 27);
        // GUI-flow S10 (1.2.7): one main block — the sibling temple
        // rites (Blessing, Cure) sit side by side at 24/25 and
        // Pilgrimage joins the block at 20, instead of the rites
        // scattered across three clusters of the grid.
        i.setItem(10, item(Material.BOOK, "§eReligion Directory", "§7Every faith on the server —", "§7click one to declare it YOUR faith (§F6)"));
        i.setItem(12, item(Material.GOLD_BLOCK, "§eYour Faction's Settlement", "§7State faith, pending choice, history"));
        i.setItem(14, item(Material.NETHER_STAR, "§eFound a Religion", "§7Name it, pick 2 tenets, set its stance"));
        i.setItem(16, item(Material.BRICKS, "§eTemples", "§7Register the site you stand at / list temples"));
        i.setItem(19, item(Material.BEACON, "§eHoly Sites", "§7Founding temples + cathedrals, and who holds them"));
        i.setItem(20, item(Material.MAP, "§ePilgrimage", "§7The road is the rite — destinations, your record,", "§7declare / rite / close (§F13), declare or leave a faith"));
        i.setItem(21, item(Material.IRON_SWORD, "§eReligious Wars", "§7Read-only — declarations live in /f diplomacy"));
        // §F20 (1.2.21): church charter tile. Towns live in NPCs, so the
        // hub cannot offer a town picker — the tile reads eligibility
        // (leader/endowment/governments) and hands over the exact
        // command; the quote/confirm itself is the command's two-step.
        i.setItem(22, item(Material.WRITABLE_BOOK, "§eCharter a Faction",
                "§7A church founds a sovereign faction (§F20)",
                "§7Faith leader only — theocracy / monarchy / feudal",
                "§7Click: your eligibility + the charter command"));
        i.setItem(23, item(Material.PAPER, "§eRecent Faith Events", "§7Foundings, switches, prophets, schisms"));
        i.setItem(24, item(Material.GOLDEN_APPLE, "§eBlessing", "§7The temple blessing that stops the sickness", "§7from taking root (Races SPEC, Door 3)"));
        i.setItem(25, item(Material.SUNFLOWER, "§eCure the Cursed", "§7Perform the cure rite on a nearby vampire or werewolf", "§7Stand at a temple of a willing faith"));
        i.setItem(26, item(Material.REDSTONE, "§5Bestow Vampirism", "§7The vampire church's mirror rite — turn a", "§7willing recipient at a vampire-founded temple (§F14)"));
        p.openInventory(i);
    }

    /** Amount formatting shared with the manager's own lines (whole numbers bare, else 2dp). */
    private static String money(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.2f", v);
    }

    public void openDirectory(Player p) {
        viewOf.put(p.getUniqueId(), "DIRECTORY");
        Inventory i = inv("Directory", 54);
        List<Religion> all = manager.religions();
        String mine = manager.playerFaithOf(p.getUniqueId());
        Map<Integer, String> slots = new HashMap<>();
        int slot = 0;
        for (Religion r : pageSlice(all, p, "DIRECTORY", 45)) {
            // FA-01 (1.2.6): the lore IS the shared directory field
            // set (manager.directoryLines — the same lines /faith
            // list prints), so a heresy shows its STATE beside its
            // parentage here exactly as it does on the text leg.
            List<String> lore = new ArrayList<>();
            for (String line : manager.directoryLines(r))
                lore.add((line.startsWith("Heresy of") ? "§c" : "§7") + line);
            // GUI-flow L2 (1.2.7): the row's plain click DECLARES
            // the faith — the "I want this one" gesture a new
            // player makes here. Temple-registration selection is
            // the shift-click, labelled as such (HubFlow.directoryClick).
            // Re-audit NEW-1 (1.2.8): the DECLARE promise is made
            // only for CHOOSABLE faiths (ParityRules — the same
            // predicate setPlayerFaith enforces). A cult or an
            // inactive faith cannot be declared; its row says why,
            // in the manager's own words, and its click SELECTS
            // for temple registration instead.
            if (r.id().equals(mine)) lore.add("§aThis is your declared faith (§F6)");
            if (ParityRules.choosable(r.isCult(), r.active())) {
                lore.add("§aClick: DECLARE this faith as yours (§F6)");
                lore.add("§7Shift-click: select for temple registration");
            } else if (r.isCult()) {
                lore.add("§cCannot be declared — a Cult of the State is a state imposition, not a declared faith (§F6)");
                lore.add("§7Click: select for temple registration");
            } else {
                lore.add("§cCannot be declared — this faith is not an active religion (§F6)");
                lore.add("§7Click: select for temple registration");
            }
            i.setItem(slot, item(r.isCult() ? Material.TNT : Material.BOOK, "§e" + r.name(),
                    lore.toArray(new String[0])));
            slots.put(slot, r.id());
            slot++;
        }
        dirSlots.put(p.getUniqueId(), slots);
        pageButtons(i, p, "DIRECTORY", all.size(), 45, 45, 46);
        i.setItem(47, item(Material.PAPER, "§eYour faith: " + (mine.isEmpty() ? "<none declared>" : manager.religionName(mine)),
                "§7Click a faith to declare it yours · Shift-click selects it",
                "§7for temple registration on the Temples page",
                "§7Cults and inactive faiths cannot be declared —",
                "§7clicking one selects it for registration instead"));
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
        // The adopt row pages at 18 (slots 27-44) instead of silently
        // truncating (1.2.4, re-audit NEW-2): the choosable list is
        // built once with the same ParityRules.choosable predicate the
        // manager enforces for /faith adopt, then sliced per page, so
        // every choosable religion is GUI-reachable.
        List<Religion> choosable = new ArrayList<>();
        for (Religion r : manager.religions())
            if (ParityRules.choosable(r.isCult(), r.active())) choosable.add(r);
        int slot = 27;
        Map<Integer, String> slots = new HashMap<>();
        // GUI-flow S2 (1.2.7): every adopt row SIGNPOSTS the §F9
        // gate before the click — leader status, the faction's
        // presence share for THIS faith (or its temple), and the
        // gate's own verdict, all read from the manager's gate
        // reads over the same inputs the switch enforces.
        boolean leader = manager.isFactionLeader(f.id(), p.getUniqueId());
        double presencePct = manager.getPluginConfig().getDouble("switching.presence-percent", 10);
        // 1.2.11: the page's §F9 reads come from the manager's ONE
        // batch read (gateReads — one census + one temple pass for
        // the whole page) instead of three per-row reads that each
        // re-ran the census. A row the batch somehow skipped falls
        // back to the single reads, so the lore can never go blank.
        List<Religion> adoptPage = pageSlice(choosable, p, "SETTLEMENT", 18);
        Map<String, FaithManager.GateRead> gateReads = manager.gateReads(f.id(), p.getUniqueId(),
                adoptPage.stream().map(Religion::id).toList());
        for (Religion r : adoptPage) {
            FaithManager.GateRead read = gateReads.get(r.id());
            double share = read != null ? read.share() : manager.presenceShareOf(f.id(), r.id());
            boolean hasTemple = read != null ? read.hasTemple() : manager.hasTempleOfFaith(f.id(), r.id());
            String verdict = read != null ? read.verdict() : manager.switchVerdict(f.id(), r.id(), p.getUniqueId());
            List<String> lore = new ArrayList<>();
            lore.add("§7" + String.join(", ", r.tenets()));
            lore.add(leader ? "§aYou lead this faction" : "§cLeader only — you are not the leader");
            lore.add(hasTemple ? "§7Presence: a temple of this faith stands in your faction (§F9)"
                    : "§7Presence: " + String.format("%.0f", share) + "% of your citizens hold it (needs "
                            + String.format("%.0f", presencePct) + "%)");
            lore.add("OK".equals(verdict) ? "§a§F9 gate: READY" : "§c§F9 gate refuses: " + verdict);
            lore.add("§aClick: review & confirm the switch");
            i.setItem(slot, item(Material.PAPER, "§aAdopt: " + r.name(), lore.toArray(new String[0])));
            slots.put(slot, r.id());
            slot++;
        }
        // Per-player map, replaced on every render (1.2.3, audit V-15):
        // the pre-1.2.3 shared singleton map leaked stale routes
        // between players and across renders. It now holds only the
        // visible page's slots, rebuilt on each paged render.
        adoptSlots.put(p.getUniqueId(), slots);
        pageButtons(i, p, "SETTLEMENT", choosable.size(), 18, 47, 48);
        i.setItem(45, item(Material.BARRIER, "§eDeclare NO state faith",
                "§7Secularize / free settlement",
                leader ? "§aYou lead this faction" : "§cLeader only — you are not the leader",
                "§7The §F9 switch gate applies (cooldown, war, freedom lock)",
                "§aClick: review & confirm"));
        i.setItem(46, item(Material.TNT, "§cCult of the State (Fascist only)",
                "§7Tenets [Leader, Nation] — dies with the regime (§F10)",
                "§7Fascist government + faction leader only",
                "§aClick: review & confirm"));
        i.setItem(49, item(Material.CLOCK, "§eSettlement History",
                s == null ? "§7(no record)" : "§7Your faction's settlement history — opens here"));
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    /**
     * Settlement confirm (1.2.7, GUI-flow S1): adopt / declare-none /
     * cult NEVER execute from the Settlement panel — the click opens
     * this screen, which restates the act and the §F9 gate's verdict,
     * and only its CONFIRM executes (through the same manager calls
     * the panel used to fire directly). A refused gate renders the
     * refusal ON the confirm item — no live confirm to click.
     */
    public void openSettlementConfirm(Player p) {
        viewOf.put(p.getUniqueId(), "SETTLEMENT_CONFIRM");
        Inventory i = inv("Confirm Settlement", 27);
        String[] sel = settleConfirmSel.get(p.getUniqueId());
        var f = factionOf(p);
        if (sel == null || f == null) {
            i.setItem(13, item(Material.BARRIER, "§cSelection lost", "§7Start again from the Settlement panel."));
            i.setItem(26, item(Material.ARROW, "§eBack"));
            p.openInventory(i);
            return;
        }
        String kind = sel[0];
        String rid = sel[1];
        boolean leader = manager.isFactionLeader(f.id(), p.getUniqueId());
        List<String> lore = new ArrayList<>();
        String verdict;
        String title;
        switch (kind) {
            case "ADOPT" -> {
                title = "§eAdopt " + manager.religionName(rid) + " as " + f.name() + "'s state faith";
                verdict = manager.switchVerdict(f.id(), rid, p.getUniqueId());
                double share = manager.presenceShareOf(f.id(), rid);
                lore.add("§7Presence: " + (manager.hasTempleOfFaith(f.id(), rid)
                        ? "a temple of this faith stands in your faction"
                        : String.format("%.0f", share) + "% of your citizens hold it"));
                lore.add("§7Temples of other faiths: rededicated at "
                        + money(manager.getPluginConfig().getDouble("switching.rededication-cost-per-temple", 100))
                        + " each from the treasury, or left CONTESTED (§F9)");
            }
            case "DECLARE_NONE" -> {
                title = "§eDeclare NO state faith for " + f.name();
                verdict = manager.switchVerdict(f.id(), "", p.getUniqueId());
                lore.add("§7The faction becomes secular — the settlement resolves as NONE (§F12)");
            }
            default -> { // CULT
                title = "§cRaise the Cult of the State for " + f.name();
                // Re-audit NEW-2 (1.2.8): the verdict is the FULL
                // §F9 gate (manager.cultVerdict) — foundStateCult
                // lands in switchStateFaith's non-FORCED path, so
                // cooldown, wartime ban, freedom lock and presence
                // all run at execution. The 1.2.7 screen judged
                // fascist + leader alone and could print READY for
                // a raise the gate then refused at this click.
                verdict = manager.cultVerdict(f.id(), p.getUniqueId());
                String cultId = "CULT_OF_STATE:" + f.id();
                double share = manager.presenceShareOf(f.id(), cultId);
                lore.add("§7Presence: " + (manager.hasTempleOfFaith(f.id(), cultId)
                        ? "a temple of the cult stands in your faction"
                        : String.format("%.0f", share) + "% of your citizens hold it"));
                lore.add("§7Tenets [Leader, Nation] — the cult dies with the regime (§F10)");
            }
        }
        lore.add(leader ? "§aYou lead this faction" : "§cLeader only — you are not the leader");
        lore.add("OK".equals(verdict) ? "§a§F9 gate: READY" : "§c§F9 gate refuses: " + verdict);
        i.setItem(13, item(Material.WRITTEN_BOOK, title, lore.toArray(new String[0])));
        if ("OK".equals(verdict))
            i.setItem(11, item(Material.EMERALD, "§aCONFIRM", "§7This is the click that does it — the panel click only opened this screen"));
        else
            i.setItem(11, item(Material.BARRIER, "§cThe gate refuses: " + verdict, "§7Nothing to confirm — the switch cannot run"));
        i.setItem(15, item(Material.BARRIER, "§cCancel"));
        i.setItem(26, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    /** Settlement History (1.2.7, GUI-flow S6): the /faith history lines, rendered in-GUI like every other read surface. */
    public void openHistory(Player p) {
        viewOf.put(p.getUniqueId(), "HISTORY");
        Inventory i = inv("Settlement History", 54);
        var f = factionOf(p);
        if (f == null) {
            i.setItem(22, item(Material.BARRIER, "§cNo faction", "§7Settlement history belongs to a faction."));
            i.setItem(53, item(Material.ARROW, "§eBack"));
            p.openInventory(i);
            return;
        }
        FactionSettlement s = manager.data().settlement(f.id());
        List<String> all = s == null ? List.of() : s.history();
        int slot = 0;
        for (String line : pageSlice(all, p, "HISTORY", 45)) {
            i.setItem(slot++, item(Material.PAPER, "§7" + (line.length() > 44 ? line.substring(0, 44) : line), "§7" + line));
        }
        if (all.isEmpty()) i.setItem(22, item(Material.PAPER, "§7No settlement history yet."));
        pageButtons(i, p, "HISTORY", all.size(), 45, 45, 46);
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    public void openFound(Player p) {
        FoundDraft d = drafts.computeIfAbsent(p.getUniqueId(), k -> new FoundDraft());
        if (d.name == null) {
            // Armed state, stated in the open (1.2.10, NEW-1): the
            // arming line names the window and the cancel word, and
            // says plainly that the next message is taken as the
            // name instead of posting. The stamp is what onChat
            // judges expiry against (ChatCapture).
            awaitingName.put(p.getUniqueId(), System.currentTimeMillis());
            p.closeInventory();
            p.sendMessage("§e[Faith] Type the name of your religion in chat — you have "
                    + (ChatCapture.TTL_MILLIS / 1000) + " seconds. Until you answer or the prompt lapses, "
                    + "your next chat message is taken as the name and will not post publicly. Type 'cancel' to stop.");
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
        // Display must match the charge (1.2.3, audit #8): the full
        // privilege rule — theocracy + AVAILABLE + never held a state
        // faith — exactly as confirmFound applies it.
        FactionSettlement fs = f == null ? null : manager.data().settlement(f.id());
        boolean privilege = fs != null && f != null && "theocracy".equalsIgnoreCase(f.governmentId())
                && "AVAILABLE".equals(fs.theocracyPrivilege()) && fs.neverHeldStateFaith();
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
                "§7Religion: " + (sel.isEmpty() ? "<shift-click one in the Directory>" : sel),
                "§7Uses the block you are looking at (or your feet)",
                "§7Claim owner (Factions) becomes the temple's faction"));
        i.setItem(9, item(Material.STONE_BRICKS, "§eTier: SHRINE", "§7Cost " + (long) manager.templeCost("SHRINE")));
        i.setItem(11, item(Material.BRICKS, "§eTier: TEMPLE", "§7Cost " + (long) manager.templeCost("TEMPLE"), "§7First TEMPLE of a faith = holy site"));
        i.setItem(13, item(Material.BEACON, "§eTier: CATHEDRAL", "§7Cost " + (long) manager.templeCost("CATHEDRAL"), "§7Always a holy site"));
        List<Temple> allTemples = manager.temples();
        int slot = 27;
        // FA-02 (1.2.6): each row names the HOLDER faction beside
        // the custodian — the field set /faith temples prints.
        for (Temple t : pageSlice(allTemples, p, "TEMPLES", 24)) {
            // §F14.5 (1.2.12): the holder resolves to name +
            // government through the Factions hook (degrading to
            // the UUID), and the row carries the temple's rite /
            // blessing / ward lines + urging readout — the same
            // manager.templeRiteLines the /faith temples leg prints.
            List<String> lore = new ArrayList<>();
            lore.add("§7" + t.locRef());
            lore.add("§7Held by faction: " + manager.factionLabel(t.factionId()));
            lore.add("§7Custodian faction: " + manager.factionLabel(t.custodianFactionId()));
            lore.add(t.holySite() ? "§6HOLY SITE" : "§7—");
            lore.add(t.contested() ? "§cCONTESTED" : "§7At peace");
            lore.add(t.occupied() ? "§7OCCUPIED (R53 — original faith's site)" : "§7—");
            lore.add("§7Pilgrim traffic: " + t.pilgrimTraffic() + " (§F13.5)");
            for (String line : manager.templeRiteLines(t))
                lore.add((line.startsWith("The priests urge") ? "§5" : "§7") + line);
            // GUI-flow S8 (1.2.7): the row says it is a record.
            lore.add("§7(Record only — the tier buttons above register a temple here)");
            i.setItem(slot++, item(Material.PAPER, "§e" + t.tier() + " of " + manager.religionName(t.religionId()),
                    lore.toArray(new String[0])));
        }
        pageButtons(i, p, "TEMPLES", allTemples.size(), 24, 51, 52);
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    public void openHolySites(Player p) {
        viewOf.put(p.getUniqueId(), "HOLY");
        Inventory i = inv("Holy Sites", 54);
        List<Temple> holy = manager.temples().stream().filter(Temple::holySite).toList();
        int slot = 0;
        for (Temple t : pageSlice(holy, p, "HOLY", 45)) {
            i.setItem(slot++, item(Material.BEACON, "§6" + manager.religionName(t.religionId()),
                    "§7" + t.tier() + " at " + t.locRef(), "§7Held by faction: " + t.factionId(),
                    "§7Custodian: " + t.custodianFactionId(),
                    // GUI-flow S8 (1.2.7): the row says it is a record.
                    "§7(Record only)"));
        }
        if (holy.isEmpty()) i.setItem(22, item(Material.PAPER, "§7No holy sites registered yet."));
        pageButtons(i, p, "HOLY", holy.size(), 45, 45, 46);
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    /**
     * Religious Wars page (1.2.3, audit V-08): declarations stay in
     * the Factions war flow, but the CB QUERY gets its GUI leg — a
     * faction picker running the same manager.religiousCBs the text
     * command runs. Pre-1.2.3 this page was a signpost that routed
     * nowhere.
     */
    public void openWars(Player p) {
        viewOf.put(p.getUniqueId(), "WARS");
        Inventory i = inv("Religious Wars", 54);
        i.setItem(4, item(Material.PAPER, "§eDeclarations live in /f diplomacy",
                "§7Religious war declarations, evidence and peace",
                "§7terms live in the Factions war flow.",
                "§7Click a faction below: your religious CBs against it (§F11.1)"));
        var mine = factionOf(p);
        List<FactionsHook.FactionInfo> all = manager.factions().available()
                ? manager.factions().allFactions() : List.of();
        // The viewer's own faction is excluded BEFORE slicing
        // (1.2.10, shipped-code audit NEW-3): pre-1.2.10 the page
        // was sliced first and the own faction skipped inside the
        // render loop, while pageButtons counted it — a page
        // holding the viewer's faction rendered 35 rows against a
        // 36-row count. The exclusion is ParityRules.mayQueryCbs,
        // the same rule the /faith cbs text leg enforces.
        List<FactionsHook.FactionInfo> others = mine == null ? all
                : all.stream().filter(tf -> ParityRules.mayQueryCbs(mine.id(), tf.id())).toList();
        Map<Integer, UUID> slots = new HashMap<>();
        int slot = 9;
        for (FactionsHook.FactionInfo tf : pageSlice(others, p, "WARS", 36)) {
            i.setItem(slot, item(Material.IRON_SWORD, "§e" + tf.name(),
                    "§7Government: " + tf.governmentId(), "§aClick: your religious CBs against them"));
            slots.put(slot, tf.id());
            slot++;
        }
        if (slots.isEmpty() && mine == null)
            i.setItem(22, item(Material.PAPER, "§7Join a faction to hold religious CBs."));
        warSlots.put(p.getUniqueId(), slots);
        pageButtons(i, p, "WARS", others.size(), 36, 45, 46);
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    /**
     * Religious CB results (1.2.7, GUI-flow S5): the same
     * manager.religiousCBs lines the Wars click used to print to
     * chat behind the open inventory, rendered as a page of their
     * own. Back returns to the Wars picker (HubFlow.backTarget).
     */
    public void openWarCbs(Player p) {
        viewOf.put(p.getUniqueId(), "WAR_CBS");
        Inventory i = inv("Religious CBs", 54);
        var f = factionOf(p);
        UUID tid = warCbTarget.get(p.getUniqueId());
        if (f == null || tid == null) {
            i.setItem(22, item(Material.BARRIER, "§cNo target", "§7Pick a faction on the Religious Wars page first."));
            i.setItem(53, item(Material.ARROW, "§eBack"));
            p.openInventory(i);
            return;
        }
        var target = manager.factions().available() ? manager.factions().byId(tid) : null;
        i.setItem(4, item(Material.IRON_SWORD, "§eYour religious CBs against " + (target == null ? tid : target.name()),
                "§7Declarations themselves live in /f diplomacy (§F11.1)"));
        List<String> cbs = manager.religiousCBs(f.id(), tid);
        int slot = 9;
        for (String line : pageSlice(cbs, p, "WAR_CBS", 36)) {
            i.setItem(slot++, item(Material.PAPER, "§7" + (line.length() > 44 ? line.substring(0, 44) : line), "§7" + line));
        }
        if (cbs.isEmpty())
            i.setItem(22, item(Material.PAPER, "§7No religious CBs",
                    "§7Your faction has no state/majority faith — or none apply against them."));
        pageButtons(i, p, "WAR_CBS", cbs.size(), 36, 45, 46);
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    public void openEvents(Player p) {
        viewOf.put(p.getUniqueId(), "EVENTS");
        Inventory i = inv("Recent Events", 54);
        // The shared window (1.2.3, audit V-09): the same
        // ParityRules.RECENT_EVENTS_LIMIT most-recent entries the
        // text leg prints, paged rather than truncated (V-18).
        List<String> all = manager.recentEvents().stream()
                .limit(ParityRules.RECENT_EVENTS_LIMIT).toList();
        int slot = 0;
        for (String line : pageSlice(all, p, "EVENTS", 45)) {
            i.setItem(slot++, item(Material.PAPER, "§7" + (line.length() > 44 ? line.substring(0, 44) : line), "§7" + line));
        }
        pageButtons(i, p, "EVENTS", all.size(), 45, 45, 46);
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    private final Map<UUID, Map<Integer, FaithManager.CureCandidate>> cureSlots = new HashMap<>();

    /** Cure rite panel (1.1.0; 1.2.18 werewolf parity): nearby players + citizens carrying a curable subrace; click an entry to perform the rite. */
    public void openCure(Player p) {
        viewOf.put(p.getUniqueId(), "CURE");
        Inventory i = inv("Cure the Cursed", 54);
        Map<Integer, FaithManager.CureCandidate> slots = new HashMap<>();
        if (!manager.races().available() && !manager.npcs().available()) {
            i.setItem(22, item(Material.BARRIER, "§cCure rite unavailable",
                    "§7ArgutusRaces is not present — the rite is off."));
        } else {
            // PARITY (1.2.3, audit V-10): no GUI-only pre-gate. The
            // rite envelope — officiant AND patient at a temple —
            // is enforced by the manager for both legs; this page
            // lists the same cureCandidates enumeration the text
            // leg lists, and the manager speaks at click time.
            List<FaithManager.CureCandidate> cands = manager.cureCandidates(p);
            if (cands.isEmpty())
                i.setItem(22, item(Material.PAPER, "§7No vampires or werewolves near you",
                        "§7Vampire and werewolf players and citizens within 32 blocks appear here."));
            int slot = 0;
            for (FaithManager.CureCandidate c : pageSlice(cands, p, "CURE", 45)) {
                boolean isPlayer = "PLAYER".equals(c.kind());
                // GUI-flow L1 (1.2.7): the row prints the EXACT
                // offering (manager.cureQuote — the same computation
                // the rite charges) or the reason it cannot run, and
                // the click opens a CONFIRM screen; the rite itself
                // no longer fires from this panel.
                FaithManager.CureQuote q = cureQuoteFor(p, c);
                List<String> lore = new ArrayList<>();
                lore.add("§7" + c.kind() + (q != null && q.subrace() != null && !q.subrace().isEmpty()
                        ? " · " + com.argutus.faith.logic.CureMath.subraceDisplay(q.subrace()) : "")
                        + (c.race() == null || c.race().isEmpty() ? "" : " · race: " + c.race()));
                if (q == null) lore.add("§cCannot be quoted — no longer available");
                else if (q.refusal() != null) lore.add("§cCannot be cured here: " + q.refusal());
                else {
                    lore.add("§7Offering: " + money(q.amount()) + (q.officiantPays()
                            ? " — paid by YOU, the officiant (citizens hold no coin)"
                            : " — paid by the patient"));
                    lore.add("§7At the " + q.templeTier() + " of " + q.faithName()
                            + " (this " + com.argutus.faith.logic.CureMath.conditionDisplay(q.subrace()) + " requires a " + q.requiredTier() + ")");
                    lore.add("§aClick: review the rite & confirm");
                }
                i.setItem(slot, item(isPlayer ? Material.PLAYER_HEAD : Material.VILLAGER_SPAWN_EGG,
                        "§e" + c.displayName(), lore.toArray(new String[0])));
                slots.put(slot, c);
                slot++;
            }
            pageButtons(i, p, "CURE", cands.size(), 45, 45, 46);
            Temple localTemple = manager.nearestTempleTo(p.getLocation());
            if (localTemple == null)
                i.setItem(49, item(Material.PAPER, "§7You stand at no temple",
                        "§7The rite is performed at a temple — the manager refuses elsewhere, on both legs."));
            else if (manager.cureStanding(localTemple) != com.argutus.faith.logic.VampireChurchMath.RiteStanding.CURES) {
                // §F14.5 (1.2.12): the panel header names the local
                // temple's standing when it is not CURES — the
                // refusal never first arrives at click time.
                List<String> lore = new ArrayList<>();
                for (String line : manager.templeRiteLines(localTemple)) lore.add("§7" + line);
                i.setItem(49, item(Material.PAPER, "§eThis temple's standing — "
                        + localTemple.tier() + " of " + manager.religionName(localTemple.religionId()),
                        lore.toArray(new String[0])));
            }
        }
        cureSlots.put(p.getUniqueId(), slots);
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    /** The cure quote for one panel candidate (null when the candidate has vanished mid-render). */
    private FaithManager.CureQuote cureQuoteFor(Player p, FaithManager.CureCandidate c) {
        if ("PLAYER".equals(c.kind())) {
            Player target = c.playerId() == null ? null : Bukkit.getPlayer(c.playerId());
            return target == null ? null : manager.cureQuote(p, target);
        }
        return manager.cureQuoteCitizen(p, c.citizenId());
    }

    /**
     * Cure confirm (1.2.7, GUI-flow L1): the panel click lands here.
     * The screen restates the recipient, the temple, the required
     * tier and the EXACT offering (re-quoted fresh), and only its
     * CONFIRM performs the rite — through the same manager calls
     * the panel used to fire on a single click.
     */
    public void openCureConfirm(Player p) {
        viewOf.put(p.getUniqueId(), "CURE_CONFIRM");
        Inventory i = inv("Confirm the Cure", 27);
        FaithManager.CureCandidate c = cureConfirmSel.get(p.getUniqueId());
        if (c == null) {
            i.setItem(13, item(Material.BARRIER, "§cSelection lost", "§7Start again from the Cure panel."));
            i.setItem(26, item(Material.ARROW, "§eBack"));
            p.openInventory(i);
            return;
        }
        FaithManager.CureQuote q = cureQuoteFor(p, c);
        if (q == null || q.refusal() != null) {
            i.setItem(13, item(Material.BARRIER, "§cThe rite cannot be performed",
                    "§7" + (q == null ? c.displayName() + " is no longer available." : q.refusal())));
            i.setItem(26, item(Material.ARROW, "§eBack"));
            p.openInventory(i);
            return;
        }
        List<String> lore = new ArrayList<>();
        lore.add("§7At the " + q.templeTier() + " of " + q.faithName());
        lore.add("§7This " + com.argutus.faith.logic.CureMath.conditionDisplay(q.subrace()) + " requires a " + q.requiredTier() + " rite");
        lore.add("§eOffering: " + money(q.amount()) + (q.officiantPays()
                ? " — paid by YOU, the officiant (citizens hold no coin)"
                : " — paid by " + c.displayName() + ", the patient"));
        if ("CATHEDRAL".equals(q.requiredTier()))
            lore.add("§cA cathedral rite can FAIL — the offering is consumed either way");
        lore.add("§7On success the cure is PROVISIONAL until the confirmation pilgrimage (§F13.7)");
        i.setItem(13, item("PLAYER".equals(c.kind()) ? Material.PLAYER_HEAD : Material.VILLAGER_SPAWN_EGG,
                "§eCure " + c.displayName(), lore.toArray(new String[0])));
        i.setItem(11, item(Material.EMERALD, "§aCONFIRM — perform the cure",
                "§7This click performs the rite and moves the offering"));
        i.setItem(15, item(Material.BARRIER, "§cCancel"));
        i.setItem(26, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    // ------------------------------------------------------------ pilgrimage (§F13.11)

    private final Map<UUID, Map<Integer, UUID>> pgSlots = new HashMap<>();
    private final Map<UUID, Boolean> circuitMode = new HashMap<>();
    private final Map<UUID, UUID> circuitFirst = new HashMap<>();

    private static String templeLabel(com.argutus.faith.FaithManager m, Temple t) {
        return t.tier() + " of " + m.religionName(t.religionId()) + (t.holySite() ? " §6(HOLY SITE)" : "")
                + (m.hasRelic(t) ? " §d(RELIC)" : "") + (t.occupied() ? " §7(OCCUPIED — R53)" : "");
    }

    /** §F13.11 Pilgrimage page: record, destinations with live distances/eligibility, declare/rite/close, policy. */
    public void openPilgrimage(Player p) {
        viewOf.put(p.getUniqueId(), "PILGRIMAGE");
        Inventory i = inv("Pilgrimage", 54);
        String faith = manager.playerFaithOf(p.getUniqueId());
        var st = manager.pilgrimState(com.argutus.faith.model.PilgrimState.playerKey(p.getUniqueId()));
        // FA-03 (1.2.6): the record item IS the shared pilgrim
        // record field set (manager.pilgrimRecordLines — the same
        // lines /faith pilgrimage record prints): the cure state
        // for every non-NONE state, the blessing's faith named,
        // the declared faith's id beside its name. The blessing
        // line keeps its green; the destinations list below still
        // labels the road's target temple in full.
        List<String> lore = new ArrayList<>();
        for (String line : manager.pilgrimRecordLines(p.getUniqueId()))
            lore.add((line.startsWith("Blessed by") ? "§a" : "§7") + line);
        i.setItem(4, item(Material.WRITTEN_BOOK, "§eYour Pilgrim Record", lore.toArray(new String[0])));
        if (st != null && "UNCONFIRMED".equals(st.cureState())) {
            long deadline = st.cureAt() + manager.getPluginConfig().getLong("pilgrimage.confirmation-deadline-days", 30) * 86_400_000L;
            i.setItem(13, item(Material.BELL, "§6§lTHE OPEN ROAD — CONFIRM YOUR CURE",
                    "§7Cured at " + st.cureTempleName() + "; walk to a holy site of " + manager.religionName(st.cureFaith()),
                    st.confirmationLapsed() ? "§cConfirmation LAPSED (you declared another faith first, §F13.7)"
                            : "§7Deadline: " + new java.util.Date(deadline) + " — then the vampirism returns, in stages (R49)",
                    st.relapseStage() > 0 ? "§cRELAPSE STAGE " + st.relapseStage() + " — the road still re-seals the cure" : "§7(Highlighted, un-nagged — §F13.7)"));
        }
        Map<Integer, UUID> slots = new HashMap<>();
        List<Temple> dests = faith.isEmpty() ? List.of() : manager.destinationsFor(faith);
        if (!faith.isEmpty()) {
            int slot = 18;
            for (Temple t : pageSlice(dests, p, "PILGRIMAGE", 25)) {
                Location tl = com.argutus.faith.hook.NpcsHook.parseLocRef(t.locRef());
                String dist = tl == null || tl.getWorld() == null || !tl.getWorld().equals(p.getWorld())
                        ? "§7distance unknown (other world)" : "§7" + (int) tl.distance(p.getLocation()) + " blocks from you";
                boolean circuitOn = circuitMode.getOrDefault(p.getUniqueId(), false);
                i.setItem(slot, item(t.holySite() ? Material.BEACON : Material.BRICKS, "§e" + templeLabel(manager, t),
                        "§7" + t.locRef(), dist,
                        circuitOn ? "§aClick: pick as a circuit stop" : "§aClick: DECLARE the pilgrimage (kneel at a home temple first)"));
                slots.put(slot, t.id());
                slot++;
            }
            if (dests.isEmpty()) i.setItem(22, item(Material.PAPER, "§7No destinations yet",
                    "§7Your faith has no holy site or relic temple registered."));
            pageButtons(i, p, "PILGRIMAGE", dests.size(), 25, 43, 44);
        }
        pgSlots.put(p.getUniqueId(), slots);
        boolean circuitOn = circuitMode.getOrDefault(p.getUniqueId(), false);
        // GUI-flow S9 (1.2.7): a faithless player gets SIGNPOSTS,
        // not live buttons that can only fail — the pilgrim's tools
        // render greyed with the remedy named, and the click case
        // refuses with the same directions.
        if (faith.isEmpty()) {
            String[] why = {"§7Needs a declared faith first",
                    "§7Declare one below (bottom of this page) or click a faith in the Directory"};
            i.setItem(45, item(Material.GRAY_DYE, "§7Abandon pilgrimage", why));
            i.setItem(47, item(Material.GRAY_DYE, "§7Perform the Rite", why));
            i.setItem(49, item(Material.GRAY_DYE, "§7Close the pilgrimage", why));
            i.setItem(50, item(Material.GRAY_DYE, "§7Grand Circuit", why));
        } else {
            i.setItem(45, item(Material.BARRIER, "§cAbandon pilgrimage", "§7Free and unpunished (§F13.1)"));
            i.setItem(47, item(Material.NETHER_STAR, "§ePerform the Rite", "§7At the destination altar — click: default offering "
                    + (long) manager.getPluginConfig().getDouble("pilgrimage.offering-player-default", 25),
                    "§7Right-click: offer 0 · Shift-click: offer 100 (§F13.5)",
                    "§7(Any exact amount: /faith pilgrimage rite <amount>)"));
            i.setItem(49, item(Material.EMERALD, "§aClose the pilgrimage", "§7After the rite, at a home altar (R48)", "§7Entering home-faction land also closes it"));
            i.setItem(50, item(circuitOn ? Material.ENDER_PEARL : Material.IRON_DOOR, "§eGrand Circuit: " + (circuitOn ? "ON" : "OFF"),
                    "§7One journey, TWO relic temples (§F13.14)", "§7Click to toggle; then pick two stops"));
        }
        var f = factionOf(p);
        if (f != null) {
            boolean leader = f.leader() != null && f.leader().equals(p.getUniqueId());
            i.setItem(51, item(Material.PAPER, "§eCitizen pilgrimage policy: " + manager.citizenPolicy(f.id()),
                    leader ? "§7Click to cycle OPEN → LEADER → CLOSED (§F13.10)" : "§7(Your faction leader sets this)"));
            // §F13.4 dispatch flow (1.2.3, audit V-14 LARGE half):
            // citizen picker → destination → confirm, dispatched
            // through the SAME citizenSendGate + sendCitizenPilgrimage
            // the text leg runs.
            i.setItem(46, item(Material.VILLAGER_SPAWN_EGG, "§eSend a citizen on pilgrimage",
                    "§7Dispatch one of your faction's citizens (§F13.4)",
                    "§7Policy: " + manager.citizenPolicy(f.id()) + " — the same §F13.10 gate as /faith pilgrimage send"));
        }
        i.setItem(52, item(Material.BOOK, "§eDeclare / leave a faith",
                "§7Your §F6 affiliation — pilgrimage needs one",
                "§7(You can also declare by clicking a faith in the Directory)"));
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    /** §F6 declaration page: click a faith to declare it; barrier leaves. */
    public void openDeclare(Player p) {
        viewOf.put(p.getUniqueId(), "DECLARE");
        Inventory i = inv("Declare a Faith", 54);
        List<Religion> all = manager.religions().stream()
                .filter(r -> ParityRules.choosable(r.isCult(), r.active())).toList();
        Map<Integer, String> slots = new HashMap<>();
        int slot = 0;
        for (Religion r : pageSlice(all, p, "DECLARE", 45)) {
            i.setItem(slot, item(Material.BOOK, "§e" + r.name(), "§7id: " + r.id(),
                    "§7Tenets: " + String.join(", ", r.tenets()), "§aClick: declare this faith (§F6)"));
            slots.put(slot, r.id());
            slot++;
        }
        declareSlots.put(p.getUniqueId(), slots);
        pageButtons(i, p, "DECLARE", all.size(), 45, 45, 46);
        i.setItem(49, item(Material.BARRIER, "§eLeave your faith", "§7Declare none"));
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    private final Map<UUID, Map<Integer, FaithManager.CureCandidate>> blessSlots = new HashMap<>();
    private final Map<UUID, Map<Integer, FaithManager.CureCandidate>> wardSlots = new HashMap<>();
    private final Map<UUID, Map<Integer, FaithManager.CureCandidate>> bestowSlots = new HashMap<>();

    /**
     * The blessing-family enumeration (the picker for BOTH the
     * Bless panel and its Ward section, §F14.4): the officiant,
     * nearby players, nearby living citizens. A PICKER, not an
     * eligibility rule — the rite envelopes are the manager's.
     */
    private List<FaithManager.CureCandidate> blessCandidates(Player p) {
        List<FaithManager.CureCandidate> cands = new ArrayList<>();
        cands.add(new FaithManager.CureCandidate(p.getName(), "PLAYER", p.getUniqueId(), null, ""));
        for (Player other : p.getWorld().getPlayers()) {
            if (other.equals(p) || other.getLocation().distance(p.getLocation()) > 32) continue;
            cands.add(new FaithManager.CureCandidate(other.getName(), "PLAYER", other.getUniqueId(), null, ""));
        }
        if (manager.npcs().available()) {
            for (var c : manager.npcs().citizens()) {
                if (!c.alive()) continue;
                Location cl = manager.npcs().citizenLocation(c.id());
                if (cl == null || cl.getWorld() == null || !cl.getWorld().equals(p.getWorld())
                        || cl.distance(p.getLocation()) > 32) continue;
                String nm = c.name() == null || c.name().isEmpty() ? c.id().toString() : c.name();
                cands.add(new FaithManager.CureCandidate(nm, "CITIZEN", null, c.id(), ""));
            }
        }
        return cands;
    }

    /** Blessing panel (Races SPEC Door 3): nearby players + citizens; click to bless at this temple. */
    public void openBless(Player p) {
        viewOf.put(p.getUniqueId(), "BLESS");
        Inventory i = inv("Blessing", 54);
        Map<Integer, FaithManager.CureCandidate> slots = new HashMap<>();
        // PARITY (1.2.3, audit V-11): the enumeration is a PICKER,
        // not an eligibility rule — the rite envelope (officiant
        // AND recipient at a temple, priest present) is the
        // manager's, identical on both legs.
        List<FaithManager.CureCandidate> cands = blessCandidates(p);
        // GUI-flow S3 (1.2.7): the offering amount prints on EVERY
        // row type — the officiant committing someone else's money
        // (or their own, for a citizen) sees the same figure the
        // self row has always shown.
        long offering = (long) manager.getPluginConfig().getDouble("blessing.offering", 25);
        int slot = 0;
        for (FaithManager.CureCandidate c : pageSlice(cands, p, "BLESS", 45)) {
            if ("CITIZEN".equals(c.kind())) {
                i.setItem(slot, item(Material.VILLAGER_SPAWN_EGG, "§e" + c.displayName(), "§7CITIZEN",
                        "§7Offering: " + offering,
                        "§aClick: bless (you pay the offering — citizens hold no coin)"));
            } else if (c.playerId() != null && c.playerId().equals(p.getUniqueId())) {
                i.setItem(slot, item(Material.PLAYER_HEAD, "§e" + c.displayName() + " (you)",
                        "§7Offering: " + offering,
                        "§7Duration: " + manager.getPluginConfig().getLong("blessing.days", 30) + " days",
                        "§aClick: receive the blessing"));
            } else {
                i.setItem(slot, item(Material.PLAYER_HEAD, "§e" + c.displayName(),
                        "§7Offering: " + offering,
                        "§aClick: bless (they pay the offering)"));
            }
            slots.put(slot, c);
            slot++;
        }
        pageButtons(i, p, "BLESS", cands.size(), 45, 45, 46);
        Temple blessTemple = manager.nearestTempleTo(p.getLocation());
        if (blessTemple == null)
            i.setItem(49, item(Material.PAPER, "§7You stand at no temple",
                    "§7The blessing is given at a temple — the manager refuses elsewhere, on both legs."));
        else {
            // §F14.4/§F14.5 (1.2.12): the header names the local
            // temple's blessing standing when it is not BLESSES,
            // and the ward form this temple speaks — one read.
            List<String> lore = new ArrayList<>();
            for (String line : manager.templeRiteLines(blessTemple)) lore.add("§7" + line);
            i.setItem(49, item(Material.PAPER, "§eThis temple's standing — "
                    + blessTemple.tier() + " of " + manager.religionName(blessTemple.religionId()),
                    lore.toArray(new String[0])));
        }
        // §F14.4: the Ward section — the same enumeration, the
        // temple's own form (Ward / Mantle of the Dead).
        i.setItem(48, item(Material.SHIELD, "§eThe Ward — open the ward section",
                "§7The blessing-family rite every church speaks:",
                "§7for a while, the hostile world does not trouble you",
                blessTemple == null ? "§7(Stand at a temple — its form is spoken there)"
                        : "§7This temple speaks: " + (manager.wardFormAt(blessTemple)
                                == com.argutus.faith.logic.VampireChurchMath.WardForm.MANTLE
                                ? "the Mantle of the Dead" : "the Ward")));
        blessSlots.put(p.getUniqueId(), slots);
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    /**
     * The Ward section (§F14.4): the Bless panel's enumeration under
     * the ward's own rows — each row names the form THIS temple
     * speaks and the span; the header carries the form and why
     * (stamped faith / vampire-led holder / plain). Click performs
     * the ward through the manager, both recipient kinds.
     */
    public void openWard(Player p) {
        viewOf.put(p.getUniqueId(), "WARD");
        Inventory i = inv("The Ward", 54);
        Map<Integer, FaithManager.CureCandidate> slots = new HashMap<>();
        Temple temple = manager.nearestTempleTo(p.getLocation());
        long minutes = manager.getPluginConfig().getLong("blessing.ward-minutes", 30);
        long offering = (long) manager.getPluginConfig().getDouble("blessing.ward-offering", 25);
        boolean mantle = temple != null && manager.wardFormAt(temple)
                == com.argutus.faith.logic.VampireChurchMath.WardForm.MANTLE;
        String formName = mantle ? "Mantle of the Dead" : "Ward";
        if (temple == null) {
            i.setItem(4, item(Material.PAPER, "§7You stand at no temple",
                    "§7The ward is spoken at a temple — the manager refuses elsewhere, on both legs."));
        } else {
            Religion rel = manager.religion(temple.religionId());
            boolean stamped = rel != null && manager.vampireChurch(rel);
            i.setItem(4, item(Material.PAPER, "§eThis temple speaks the " + formName,
                    stamped ? "§7" + manager.religionName(temple.religionId()) + " is a vampire's church — where the blessing against the sickness is removed, the Mantle stands in its place"
                            : mantle ? "§7The faction holding this temple is vampire-led — its churches speak the Mantle while that leadership stands"
                            : "§7Every church may speak the Ward — for a while, the hostile world lets the blessed pass",
                    "§7One rite, two forms, one mechanic (§F14.4) — it stops the hunt, not the hit"));
        }
        List<FaithManager.CureCandidate> cands = blessCandidates(p);
        int slot = 9;
        for (FaithManager.CureCandidate c : pageSlice(cands, p, "WARD", 36)) {
            if ("CITIZEN".equals(c.kind())) {
                i.setItem(slot, item(Material.VILLAGER_SPAWN_EGG, "§e" + c.displayName(), "§7CITIZEN",
                        "§7" + formName + " — " + minutes + " minutes",
                        "§7Offering: " + offering,
                        "§aClick: speak the ward (you pay the offering — citizens hold no coin)"));
            } else if (c.playerId() != null && c.playerId().equals(p.getUniqueId())) {
                i.setItem(slot, item(Material.PLAYER_HEAD, "§e" + c.displayName() + " (you)",
                        "§7" + formName + " — " + minutes + " minutes",
                        "§7Offering: " + offering,
                        "§aClick: receive the ward"));
            } else {
                i.setItem(slot, item(Material.PLAYER_HEAD, "§e" + c.displayName(),
                        "§7" + formName + " — " + minutes + " minutes",
                        "§7Offering: " + offering,
                        "§aClick: speak the ward (they pay the offering)"));
            }
            slots.put(slot, c);
            slot++;
        }
        pageButtons(i, p, "WARD", cands.size(), 36, 45, 46);
        wardSlots.put(p.getUniqueId(), slots);
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    /**
     * Bestow panel (§F14.3): nearby non-vampire players + citizens,
     * paged like CURE. Click a player = OFFER the gift (their
     * consent prompt decides — nothing is charged or granted from
     * this panel); click a citizen = perform the citizen bestowal.
     * The header states the local temple's standing: the panel
     * exists wherever the hub opens, and says why when bestowal is
     * not possible here.
     */
    public void openBestow(Player p) {
        viewOf.put(p.getUniqueId(), "BESTOW");
        Inventory i = inv("Bestow Vampirism", 54);
        Map<Integer, FaithManager.CureCandidate> slots = new HashMap<>();
        Temple temple = manager.nearestTempleTo(p.getLocation());
        if (temple == null) {
            i.setItem(49, item(Material.PAPER, "§7You stand at no temple",
                    "§7Bestowal is offered only at a temple of a vampire church — stand at one."));
        } else {
            Religion rel = manager.religion(temple.religionId());
            if (rel != null && manager.vampireChurch(rel))
                i.setItem(49, item(Material.PAPER, "§5This temple BESTOWS — " + rel.name() + " is a vampire's church",
                        "§7Offering: " + money(manager.bestowalOffering()) + " (the cure table's mission row)",
                        "§7You must be of the blood yourself, standing as sire"));
            else
                i.setItem(49, item(Material.PAPER, "§cThis temple does not bestow",
                        "§7" + (rel == null ? "Its faith is unknown." : rel.name() + " is not a vampire church")
                                + " — bestowal lives only at a vampire church (religion-keyed, §F14.3)",
                        "§7A faith bestows when founded in the blood — or as a state cult while its faction is vampire-led (§F16)"));
        }
        List<FaithManager.CureCandidate> cands = manager.bestowCandidates(p);
        if (cands.isEmpty())
            i.setItem(22, item(Material.PAPER, "§7No one near to offer the gift",
                    "§7Non-vampire players and citizens within 32 blocks appear here."));
        int slot = 0;
        for (FaithManager.CureCandidate c : pageSlice(cands, p, "BESTOW", 45)) {
            boolean isPlayer = "PLAYER".equals(c.kind());
            List<String> lore = new ArrayList<>();
            lore.add("§7" + c.kind() + (c.race() == null || c.race().isEmpty() ? "" : " · race: " + c.race()));
            lore.add("§7Offering: " + money(manager.bestowalOffering()) + (isPlayer
                    ? " — paid by the recipient, on acceptance"
                    : " — paid by YOU, the officiant (citizens hold no coin)"));
            lore.add(isPlayer ? "§aClick: OFFER the gift — they decide (60 seconds; refusal is unpunished)"
                    : "§aClick: bestow — a citizen's willingness is their own faith's law");
            i.setItem(slot, item(isPlayer ? Material.PLAYER_HEAD : Material.VILLAGER_SPAWN_EGG,
                    "§e" + c.displayName(), lore.toArray(new String[0])));
            slots.put(slot, c);
            slot++;
        }
        pageButtons(i, p, "BESTOW", cands.size(), 45, 45, 46);
        bestowSlots.put(p.getUniqueId(), slots);
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    /**
     * The recipient's consent prompt (§F14.3): Accept / Decline over
     * the manager's one pending record, the lore carrying the Door 2
     * disclosure in substance — the trait consequences and the
     * signature-slot sentence naming the recipient's base race. The
     * text /faith bestow accept|decline answers the same record.
     */
    public void openBestowConfirm(Player p) {
        viewOf.put(p.getUniqueId(), "BESTOW_CONFIRM");
        Inventory i = inv("The Gift Is Offered", 27);
        FaithManager.PendingBestowal pb = manager.pendingBestowalFor(p.getUniqueId());
        if (pb == null) {
            i.setItem(13, item(Material.BARRIER, "§cThe offer has lapsed", "§7An expired offer charges nothing and records nothing."));
            i.setItem(26, item(Material.ARROW, "§eBack"));
            p.openInventory(i);
            return;
        }
        String sireName = Bukkit.getOfflinePlayer(pb.officiant()).getName();
        String raceName = manager.races().raceDisplayName(p.getUniqueId());
        List<String> lore = new ArrayList<>();
        lore.add("§7Offered by " + (sireName == null ? "a priest of the faith" : sireName) + ", standing as your sire");
        lore.add("§7Becoming a vampire replaces your " + (raceName == null || raceName.isEmpty() ? "base race" : raceName)
                + " skill with Summon Thrall for as long as you carry the subrace");
        lore.add("§7The turning is instant — a temple rite, no turning period");
        lore.add("§eOffering: " + money(pb.amount()) + " — paid by you, only on acceptance");
        lore.add("§7Declining costs nothing and is never held against you");
        lore.add("§7The offer lapses " + new java.util.Date(pb.expiresAt()));
        i.setItem(13, item(Material.REDSTONE, "§5The gift of " + manager.religionName(pb.faithId()), lore.toArray(new String[0])));
        i.setItem(11, item(Material.EMERALD, "§aACCEPT the gift", "§7This click takes the offering and grants the subrace at once"));
        i.setItem(15, item(Material.BARRIER, "§cDecline", "§7Nothing is charged; nothing is recorded against you"));
        i.setItem(26, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    // ------------------------------------------------------------ citizen dispatch (§F13.4, 1.2.3)

    /**
     * Dispatch flow, step 1 — the citizen picker. Only the sender's
     * OWN faction's citizens are listed (the §F13.10 gate forbids
     * sending anyone else's, so they are not offered), and only
     * dispatchable ones: alive, holding a faith, not already on the
     * road. The gate itself is re-checked at confirm time through
     * manager.citizenSendGate — the picker is a convenience, never
     * the authority.
     */
    public void openSendCitizens(Player p) {
        viewOf.put(p.getUniqueId(), "SEND");
        Inventory i = inv("Send a Citizen", 54);
        var f = factionOf(p);
        if (f == null) {
            i.setItem(22, item(Material.BARRIER, "§cNo faction", "§7Citizens belong to factions — join one first."));
            i.setItem(53, item(Material.ARROW, "§eBack"));
            p.openInventory(i);
            return;
        }
        if (!manager.npcs().available()) {
            i.setItem(22, item(Material.BARRIER, "§cCitizens unavailable", "§7ArgutusNpcs is not present."));
            i.setItem(53, item(Material.ARROW, "§eBack"));
            p.openInventory(i);
            return;
        }
        i.setItem(4, item(Material.PAPER, "§eCitizen pilgrimage — " + f.name(),
                "§7Policy: " + manager.citizenPolicy(f.id()) + " (OPEN: any member · LEADER: leader only · CLOSED: none)",
                "§7Pick a citizen of YOUR faction who holds a faith and is not on the road"));
        // FA-05 (1.2.6): the picker's set is the manager's ONE
        // sendableCitizens enumeration — the same set the /faith
        // pilgrimage send tab completion now offers.
        List<NpcsHook.CitizenInfo> eligible = manager.sendableCitizens(f.id());
        Map<Integer, UUID> slots = new HashMap<>();
        int slot = 9;
        for (var c : pageSlice(eligible, p, "SEND", 36)) {
            String nm = c.name() == null || c.name().isEmpty() ? c.id().toString() : c.name();
            i.setItem(slot, item(Material.VILLAGER_SPAWN_EGG, "§e" + nm,
                    "§7Faith: " + manager.religionName(manager.faithOfNpc(c.id())),
                    "§aClick: choose the destination"));
            slots.put(slot, c.id());
            slot++;
        }
        if (eligible.isEmpty())
            i.setItem(22, item(Material.PAPER, "§7No dispatchable citizens",
                    "§7A citizen needs a faith of their own and must not already be on the road."));
        sendSlots.put(p.getUniqueId(), slots);
        pageButtons(i, p, "SEND", eligible.size(), 36, 45, 46);
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    /** Dispatch flow, step 2 — the destination picker for the chosen citizen's faith (grand-circuit toggle, §F13.14). */
    public void openSendDest(Player p) {
        viewOf.put(p.getUniqueId(), "SEND_DEST");
        Inventory i = inv("Choose the Destination", 54);
        UUID cid = sendCitizen.get(p.getUniqueId());
        var c = cid == null || !manager.npcs().available() ? null : manager.npcs().citizenById(cid);
        if (c == null) { openSendCitizens(p); return; }
        String cname = c.name() == null || c.name().isEmpty() ? cid.toString() : c.name();
        String cfaith = manager.faithOfNpc(cid);
        boolean circuitOn = sendCircuit.getOrDefault(p.getUniqueId(), false);
        i.setItem(4, item(Material.WRITTEN_BOOK, "§e" + cname + " — " + manager.religionName(cfaith),
                "§7Pick a holy site or relic temple of their faith (§F13.2)",
                circuitOn ? "§7Grand Circuit ON: pick TWO relic temples" : "§7Grand Circuit OFF: pick one destination"));
        // Paged at 36 like openSendCitizens (1.2.4, re-audit NEW-1):
        // the pre-1.2.4 loop hard-broke at slot 45, so destinations
        // past 36 were GUI-unreachable while text reached them all.
        List<Temple> dests = manager.destinationsFor(cfaith);
        Map<Integer, UUID> slots = new HashMap<>();
        int slot = 9;
        for (Temple t : pageSlice(dests, p, "SEND_DEST", 36)) {
            i.setItem(slot, item(t.holySite() ? Material.BEACON : Material.BRICKS, "§e" + templeLabel(manager, t),
                    "§7" + t.locRef(), "§aClick: " + (circuitOn ? "pick as a circuit stop" : "send them here")));
            slots.put(slot, t.id());
            slot++;
        }
        if (dests.isEmpty()) i.setItem(22, item(Material.PAPER, "§7No destinations",
                "§7Their faith has no holy site or relic temple registered."));
        sendDestSlots.put(p.getUniqueId(), slots);
        pageButtons(i, p, "SEND_DEST", dests.size(), 36, 45, 46);
        i.setItem(49, item(circuitOn ? Material.ENDER_PEARL : Material.IRON_DOOR,
                "§eGrand Circuit: " + (circuitOn ? "ON" : "OFF"),
                "§7One journey, TWO relic temples (§F13.14)", "§7Click to toggle; then pick two stops"));
        i.setItem(53, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    /** Dispatch flow, step 3 — confirm. The DISPATCH click runs manager.citizenSendGate, then the same sendCitizenPilgrimage the text leg runs. */
    public void openSendConfirm(Player p) {
        viewOf.put(p.getUniqueId(), "SEND_CONFIRM");
        Inventory i = inv("Confirm Dispatch", 27);
        UUID[] sel = sendConfirmSel.get(p.getUniqueId());
        var c = sel == null || !manager.npcs().available() ? null : manager.npcs().citizenById(sel[0]);
        Temple d1 = sel == null ? null : manager.data().temples.get(sel[1]);
        Temple d2 = sel == null || sel[2] == null ? null : manager.data().temples.get(sel[2]);
        if (c == null || d1 == null) {
            i.setItem(13, item(Material.BARRIER, "§cSelection lost", "§7Start again from the Pilgrimage page."));
            i.setItem(26, item(Material.ARROW, "§eBack"));
            p.openInventory(i);
            return;
        }
        String cname = c.name() == null || c.name().isEmpty() ? sel[0].toString() : c.name();
        i.setItem(13, item(Material.PAPER, "§eSend " + cname + " on pilgrimage",
                "§7Faith: " + manager.religionName(manager.faithOfNpc(sel[0])),
                "§7To: " + templeLabel(manager, d1),
                d2 == null ? "§7A single journey (§F13.4)" : "§7Then: " + templeLabel(manager, d2) + " (GRAND CIRCUIT, §F13.14)",
                "§7Their desk stands empty until they return — that is the price (§F13.4)"));
        i.setItem(11, item(Material.EMERALD, "§aDISPATCH",
                "§7Checked against the citizen-pilgrimage policy (§F13.10)",
                "§7— the same gate as /faith pilgrimage send"));
        i.setItem(15, item(Material.BARRIER, "§cCancel dispatch"));
        // GUI-flow S4 (1.2.7): a Back that returns to the
        // destination step (HubFlow.backTarget), distinct from
        // Cancel, which aborts the dispatch entirely.
        i.setItem(26, item(Material.ARROW, "§eBack"));
        p.openInventory(i);
    }

    // ------------------------------------------------------------ chat name capture

    /**
     * The Found name capture (1.2.10, shipped-code audit NEW-1 —
     * the house chat-capture discipline, ChatCapture): an armed
     * capture consumes exactly one message inside its window. An
     * EXPIRED capture consumes NOTHING — the stamp is dropped and
     * the event is left alone, so the message posts as ordinary
     * chat. 'cancel' drops the draft and returns the player to
     * the hub, the panel the capture was armed from.
     */
    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        Long armedAt = awaitingName.get(p.getUniqueId());
        if (armedAt == null) return;
        if (ChatCapture.expired(armedAt, System.currentTimeMillis())) {
            awaitingName.remove(p.getUniqueId());
            return; // the window lapsed: this message is just chat again
        }
        e.setCancelled(true);
        awaitingName.remove(p.getUniqueId());
        String msg = e.getMessage().trim();
        Bukkit.getScheduler().runTask(manager.plugin(), () -> {
            if (ChatCapture.isCancel(msg)) {
                drafts.remove(p.getUniqueId());
                p.sendMessage("§7[Faith] Founding cancelled.");
                openHub(p);
                return;
            }
            FoundDraft d = drafts.computeIfAbsent(p.getUniqueId(), k -> new FoundDraft());
            d.name = msg;
            openFound(p);
        });
    }

    /**
     * Nothing armed survives a relog (1.2.10, NEW-1): the name
     * capture and every per-player session map in this hub are
     * session state. Pre-1.2.10 the plugin registered no quit
     * handler at all, so the capture (and the rest) simply
     * lingered in memory across sittings.
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        awaitingName.remove(u);
        drafts.remove(u);
        selectedReligion.remove(u);
        viewOf.remove(u);
        listPages.remove(u);
        adoptSlots.remove(u);
        dirSlots.remove(u);
        declareSlots.remove(u);
        warSlots.remove(u);
        sendSlots.remove(u);
        sendDestSlots.remove(u);
        sendCitizen.remove(u);
        sendFirst.remove(u);
        sendCircuit.remove(u);
        sendConfirmSel.remove(u);
        cureConfirmSel.remove(u);
        settleConfirmSel.remove(u);
        warCbTarget.remove(u);
        wardSlots.remove(u);
        bestowSlots.remove(u);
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
        // GUI-flow S4 (1.2.7): Back returns to the screen's TRUE
        // parent (HubFlow.backTarget) — nested flows (dispatch,
        // confirms, declare, history, war CBs) keep their place
        // instead of dumping the player on the hub.
        if (name.contains("Back")) { reopen(p, HubFlow.backTarget(view)); return; }
        if (name.equals("§e← Previous page") || name.equals("§eNext page →")) {
            setPageOf(p, view, pageOf(p, view) + (name.startsWith("§eNext") ? 1 : -1));
            reopen(p, view);
            return;
        }
        switch (view) {
            case "HUB" -> {
                if (slot == 10) { setPageOf(p, "DIRECTORY", 0); openDirectory(p); }
                else if (slot == 12) { setPageOf(p, "SETTLEMENT", 0); openSettlement(p); }
                else if (slot == 14) openFound(p);
                else if (slot == 16) { setPageOf(p, "TEMPLES", 0); openTemples(p); }
                else if (slot == 19) { setPageOf(p, "HOLY", 0); openHolySites(p); }
                else if (slot == 21) { setPageOf(p, "WARS", 0); openWars(p); }
                else if (slot == 23) { setPageOf(p, "EVENTS", 0); openEvents(p); }
                else if (slot == 22) {
                    p.closeInventory();
                    p.sendMessage("§e[Faith] " + manager.churchCharterStatus(p));
                }
                else if (slot == 25) { setPageOf(p, "CURE", 0); openCure(p); }
                else if (slot == 20) { setPageOf(p, "PILGRIMAGE", 0); openPilgrimage(p); }
                else if (slot == 24) { setPageOf(p, "BLESS", 0); openBless(p); }
                else if (slot == 26) { setPageOf(p, "BESTOW", 0); openBestow(p); }
            }
            case "PILGRIMAGE" -> {
                // GUI-flow S9 (1.2.7): the greyed pilgrim's tools
                // refuse with directions, never a bare rite failure.
                if (manager.playerFaithOf(p.getUniqueId()).isEmpty()
                        && (slot == 45 || slot == 47 || slot == 49 || slot == 50)) {
                    p.sendMessage("§c[Faith] Those are a pilgrim's tools — declare a faith first: the button at the bottom of this page, or click a faith in the Directory.");
                    return;
                }
                if (slot == 45) {
                    var st = manager.pilgrimState(com.argutus.faith.model.PilgrimState.playerKey(p.getUniqueId()));
                    p.sendMessage("§e[Faith] " + (st == null ? "FAILED: no active pilgrimage."
                            : manager.abandonPilgrimage(st.key(), "abandoned by the pilgrim (§F13.1)")));
                    openPilgrimage(p);
                } else if (slot == 46) {
                    setPageOf(p, "SEND", 0);
                    openSendCitizens(p);
                } else if (slot == 47) {
                    // Offering choice (1.2.3, audit V-13): click = the
                    // configured default, right-click = 0, shift-click
                    // = 100 — the amount is no longer text-only.
                    double offering = switch (e.getClick()) {
                        case SHIFT_LEFT, SHIFT_RIGHT -> 100.0;
                        case RIGHT -> 0.0;
                        default -> -1.0;
                    };
                    p.sendMessage("§e[Faith] " + manager.performRite(p, offering));
                    openPilgrimage(p);
                } else if (slot == 49) {
                    // The kneel-at-home close-out requires a home altar (§F13.6/R48).
                    String faith = manager.playerFaithOf(p.getUniqueId());
                    if (manager.nearestTempleOfFaith(p.getLocation(), faith) == null) {
                        p.sendMessage("§c[Faith] Kneel at a temple of your faith to close the pilgrimage — or walk into your home faction's land (R48).");
                    } else {
                        p.sendMessage("§e[Faith] " + manager.closePilgrimage(p));
                    }
                    openPilgrimage(p);
                } else if (slot == 50) {
                    circuitMode.put(p.getUniqueId(), !circuitMode.getOrDefault(p.getUniqueId(), false));
                    circuitFirst.remove(p.getUniqueId());
                    openPilgrimage(p);
                } else if (slot == 51) {
                    var f = factionOf(p);
                    if (f != null && f.leader() != null && f.leader().equals(p.getUniqueId())) {
                        String cur = manager.citizenPolicy(f.id());
                        String next = switch (cur) { case "OPEN" -> "LEADER"; case "LEADER" -> "CLOSED"; default -> "OPEN"; };
                        manager.setCitizenPolicy(f.id(), next);
                        p.sendMessage("§a[Faith] Citizen pilgrimage policy: " + next);
                    }
                    openPilgrimage(p);
                } else if (slot == 52) {
                    openDeclare(p);
                } else {
                    Map<Integer, UUID> slots = pgSlots.get(p.getUniqueId());
                    UUID templeId = slots == null ? null : slots.get(slot);
                    if (templeId == null) return;
                    Temple dest = manager.data().temples.get(templeId);
                    if (dest == null) return;
                    if (circuitMode.getOrDefault(p.getUniqueId(), false)) {
                        UUID first = circuitFirst.get(p.getUniqueId());
                        if (first == null) {
                            circuitFirst.put(p.getUniqueId(), templeId);
                            p.sendMessage("§e[Faith] Circuit stop one: " + templeLabel(manager, dest) + " — now pick the second relic temple.");
                            return;
                        }
                        Temple dest1 = manager.data().temples.get(first);
                        circuitFirst.remove(p.getUniqueId());
                        circuitMode.put(p.getUniqueId(), false);
                        p.sendMessage("§e[Faith] " + manager.declarePilgrimage(p, dest1, dest));
                    } else {
                        p.sendMessage("§e[Faith] " + manager.declarePilgrimage(p, dest, null));
                    }
                    openPilgrimage(p);
                }
            }
            case "DECLARE" -> {
                if (slot == 49) {
                    p.sendMessage("§e[Faith] " + manager.setPlayerFaith(p, ""));
                    // GUI-flow S4 (1.2.7): Declare's parent is the
                    // Pilgrimage page it is entered from.
                    openPilgrimage(p);
                    return;
                }
                // Slot->id map (1.2.3, audit V-17): the pre-1.2.3
                // display-name substring match could declare the
                // WRONG faith when one name was a substring of another.
                String rid = declareSlots.getOrDefault(p.getUniqueId(), Map.of()).get(slot);
                Religion r = rid == null ? null : manager.religion(rid);
                if (r != null) {
                    p.sendMessage("§e[Faith] " + manager.setPlayerFaith(p, r.id()));
                    openPilgrimage(p);
                }
            }
            case "WARS" -> {
                UUID tid = warSlots.getOrDefault(p.getUniqueId(), Map.of()).get(slot);
                if (tid == null) return;
                var f = factionOf(p);
                if (f == null) { p.sendMessage("§c[Faith] You are not in a faction."); return; }
                // GUI-flow S5 (1.2.7): the CB answer renders IN the
                // GUI — the pre-1.2.7 click printed to chat behind
                // the still-open inventory.
                warCbTarget.put(p.getUniqueId(), tid);
                setPageOf(p, "WAR_CBS", 0);
                openWarCbs(p);
            }
            case "SEND" -> {
                UUID cid = sendSlots.getOrDefault(p.getUniqueId(), Map.of()).get(slot);
                if (cid == null) return;
                sendCitizen.put(p.getUniqueId(), cid);
                sendFirst.remove(p.getUniqueId());
                sendCircuit.put(p.getUniqueId(), false);
                setPageOf(p, "SEND_DEST", 0);
                openSendDest(p);
            }
            case "SEND_DEST" -> {
                if (slot == 49) {
                    sendCircuit.put(p.getUniqueId(), !sendCircuit.getOrDefault(p.getUniqueId(), false));
                    sendFirst.remove(p.getUniqueId());
                    openSendDest(p);
                    return;
                }
                UUID tid = sendDestSlots.getOrDefault(p.getUniqueId(), Map.of()).get(slot);
                if (tid == null) return;
                UUID cid = sendCitizen.get(p.getUniqueId());
                Temple dest = manager.data().temples.get(tid);
                if (cid == null || dest == null) return;
                if (sendCircuit.getOrDefault(p.getUniqueId(), false)) {
                    UUID first = sendFirst.get(p.getUniqueId());
                    if (first == null) {
                        sendFirst.put(p.getUniqueId(), tid);
                        p.sendMessage("§e[Faith] Circuit stop one: " + templeLabel(manager, dest)
                                + " — now pick the second relic temple.");
                        return;
                    }
                    sendConfirmSel.put(p.getUniqueId(), new UUID[]{cid, first, tid});
                    sendFirst.remove(p.getUniqueId());
                } else {
                    sendConfirmSel.put(p.getUniqueId(), new UUID[]{cid, tid, null});
                }
                openSendConfirm(p);
            }
            case "SEND_CONFIRM" -> {
                if (slot == 15) {
                    sendConfirmSel.remove(p.getUniqueId());
                    setPageOf(p, "PILGRIMAGE", 0);
                    openPilgrimage(p);
                    return;
                }
                if (slot != 11) return;
                UUID[] sel = sendConfirmSel.get(p.getUniqueId());
                if (sel == null) return;
                // THE GATE (1.2.3, audit V-14): the same
                // citizenSendGate the text leg runs — the GUI flow
                // cannot bypass it, and the manager re-checks CLOSED
                // + caps inside sendCitizenPilgrimage itself.
                String gate = manager.citizenSendGate(p, sel[0]);
                if (gate != null) { p.sendMessage("§c[Faith] " + gate); return; }
                Temple d1 = manager.data().temples.get(sel[1]);
                Temple d2 = sel[2] == null ? null : manager.data().temples.get(sel[2]);
                if (d1 == null) { p.sendMessage("§c[Faith] The destination temple is gone."); return; }
                p.sendMessage("§e[Faith] " + manager.sendCitizenPilgrimage(sel[0], d1, d2));
                sendConfirmSel.remove(p.getUniqueId());
                setPageOf(p, "PILGRIMAGE", 0);
                openPilgrimage(p);
            }
            case "BLESS" -> {
                if (slot == 48) { setPageOf(p, "WARD", 0); openWard(p); return; }
                Map<Integer, FaithManager.CureCandidate> slots = blessSlots.get(p.getUniqueId());
                FaithManager.CureCandidate c = slots == null ? null : slots.get(slot);
                if (c == null) return;
                String result;
                if ("PLAYER".equals(c.kind())) {
                    Player target = Bukkit.getPlayer(c.playerId());
                    result = target == null ? "FAILED: " + c.displayName() + " is no longer online."
                            : manager.performBlessing(p, target);
                } else {
                    result = manager.performBlessingOnCitizen(p, c.citizenId());
                }
                p.sendMessage("§e[Faith] " + result);
                openBless(p);
            }
            case "WARD" -> {
                Map<Integer, FaithManager.CureCandidate> slots = wardSlots.get(p.getUniqueId());
                FaithManager.CureCandidate c = slots == null ? null : slots.get(slot);
                if (c == null) return;
                String result;
                if ("PLAYER".equals(c.kind())) {
                    Player target = Bukkit.getPlayer(c.playerId());
                    result = target == null ? "FAILED: " + c.displayName() + " is no longer online."
                            : manager.performWard(p, target);
                } else {
                    result = manager.performWardOnCitizen(p, c.citizenId());
                }
                p.sendMessage("§e[Faith] " + result);
                openWard(p);
            }
            case "BESTOW" -> {
                Map<Integer, FaithManager.CureCandidate> slots = bestowSlots.get(p.getUniqueId());
                FaithManager.CureCandidate c = slots == null ? null : slots.get(slot);
                if (c == null) return;
                String result;
                if ("PLAYER".equals(c.kind())) {
                    // The panel click OFFERS — the recipient's own
                    // consent (hub prompt or /faith bestow accept)
                    // is the only road to a grant (§F14.3).
                    Player target = Bukkit.getPlayer(c.playerId());
                    result = target == null ? "FAILED: " + c.displayName() + " is no longer online."
                            : manager.offerBestowal(p, target);
                } else {
                    result = manager.performBestowalOnCitizen(p, c.citizenId());
                }
                p.sendMessage("§5[Faith] " + result);
                openBestow(p);
            }
            case "BESTOW_CONFIRM" -> {
                if (slot == 15) {
                    p.sendMessage("§5[Faith] " + manager.declineBestowal(p));
                    openHub(p);
                    return;
                }
                if (slot != 11) return;
                p.sendMessage("§5[Faith] " + manager.acceptBestowal(p));
                openHub(p);
            }
            case "CURE" -> {
                Map<Integer, FaithManager.CureCandidate> slots = cureSlots.get(p.getUniqueId());
                FaithManager.CureCandidate c = slots == null ? null : slots.get(slot);
                if (c == null) return;
                // GUI-flow L1 (1.2.7): the panel click NEVER performs
                // the rite — a refused quote explains itself in chat;
                // a performable one (HubFlow.cureMustConfirm) opens
                // the confirm screen, and only ITS confirm performs.
                FaithManager.CureQuote q = cureQuoteFor(p, c);
                if (q == null) { p.sendMessage("§c[Faith] " + c.displayName() + " is no longer available."); return; }
                if (!HubFlow.cureMustConfirm(q.refusal())) {
                    p.sendMessage("§c[Faith] Cannot cure " + c.displayName() + " here: " + q.refusal());
                    return;
                }
                cureConfirmSel.put(p.getUniqueId(), c);
                openCureConfirm(p);
            }
            case "CURE_CONFIRM" -> {
                if (slot == 15) {
                    cureConfirmSel.remove(p.getUniqueId());
                    openCure(p);
                    return;
                }
                if (slot != 11) return;
                FaithManager.CureCandidate c = cureConfirmSel.get(p.getUniqueId());
                if (c == null) return;
                String result;
                if ("PLAYER".equals(c.kind())) {
                    Player target = Bukkit.getPlayer(c.playerId());
                    result = target == null ? "FAILED: " + c.displayName() + " is no longer online."
                            : manager.performCure(p, target);
                } else {
                    result = manager.performCureOnCitizen(p, c.citizenId());
                }
                p.sendMessage("§e[Faith] " + result);
                cureConfirmSel.remove(p.getUniqueId());
                openCure(p);
            }
            case "DIRECTORY" -> {
                // Slot->id map (1.2.3, audit V-17) — no display-name
                // substring routing.
                String rid = dirSlots.getOrDefault(p.getUniqueId(), Map.of()).get(slot);
                Religion r = rid == null ? null : manager.religion(rid);
                if (r != null) {
                    // GUI-flow L2 (1.2.7): the click's meaning is
                    // HubFlow.directoryClick — plain click DECLARES
                    // (§F6, through the same manager.setPlayerFaith
                    // the Declare page and text leg run), shift-click
                    // keeps the registrar's selection + Temples jump.
                    // Re-audit NEW-1 (1.2.8): a non-choosable row
                    // (cult / inactive) SELECTS on either gesture —
                    // setPlayerFaith would only refuse the declare
                    // the 1.2.7 row lore wrongly promised.
                    if ("SELECT".equals(HubFlow.directoryClick(e.isShiftClick(),
                            ParityRules.choosable(r.isCult(), r.active())))) {
                        selectedReligion.put(p.getUniqueId(), r.id());
                        p.sendMessage("§a[Faith] Selected " + r.name() + " for temple registration.");
                        setPageOf(p, "TEMPLES", 0);
                        openTemples(p);
                    } else {
                        p.sendMessage("§e[Faith] " + manager.setPlayerFaith(p, r.id()));
                        openDirectory(p);
                    }
                }
            }
            case "SETTLEMENT" -> {
                var f = factionOf(p);
                if (f == null) return;
                // GUI-flow S1 (1.2.7): none of the three big moves
                // executes here — each arms the confirm screen
                // (HubFlow.settlementNeedsConfirm kinds). The
                // manager still enforces every gate at confirm time.
                if (slot == 45) {
                    settleConfirmSel.put(p.getUniqueId(), new String[]{"DECLARE_NONE", ""});
                    openSettlementConfirm(p);
                } else if (slot == 46) {
                    settleConfirmSel.put(p.getUniqueId(), new String[]{"CULT", ""});
                    openSettlementConfirm(p);
                } else if (adoptSlots.getOrDefault(p.getUniqueId(), Map.of()).containsKey(slot)) {
                    settleConfirmSel.put(p.getUniqueId(), new String[]{"ADOPT",
                            adoptSlots.getOrDefault(p.getUniqueId(), Map.of()).get(slot)});
                    openSettlementConfirm(p);
                } else if (slot == 49) {
                    // GUI-flow S6 (1.2.7): history renders in-GUI.
                    setPageOf(p, "HISTORY", 0);
                    openHistory(p);
                }
            }
            case "SETTLEMENT_CONFIRM" -> {
                if (slot == 15) {
                    settleConfirmSel.remove(p.getUniqueId());
                    openSettlement(p);
                    return;
                }
                if (slot != 11) return;
                String[] sel = settleConfirmSel.get(p.getUniqueId());
                var f = factionOf(p);
                if (sel == null || f == null) return;
                // A refused gate renders a BARRIER on slot 11 (see
                // openSettlementConfirm) — clicking it explains, it
                // never executes. A live CONFIRM re-verifies through
                // the manager call itself, exactly as before.
                String verdict = switch (sel[0]) {
                    case "ADOPT" -> manager.switchVerdict(f.id(), sel[1], p.getUniqueId());
                    case "DECLARE_NONE" -> manager.switchVerdict(f.id(), "", p.getUniqueId());
                    // Re-audit NEW-2 (1.2.8): the confirming click
                    // re-verifies through the same full-gate read
                    // the screen rendered (manager.cultVerdict).
                    default -> manager.cultVerdict(f.id(), p.getUniqueId());
                };
                if (!"OK".equals(verdict)) {
                    p.sendMessage("§c[Faith] The §F9 gate refuses: " + verdict);
                    return;
                }
                String result = switch (sel[0]) {
                    case "ADOPT" -> manager.switchStateFaith(f.id(), sel[1], p.getUniqueId(), "NORMAL");
                    case "DECLARE_NONE" -> manager.declareNoStateFaith(f.id(), p.getUniqueId());
                    default -> manager.foundStateCult(f.id(), f.name(), p.getUniqueId());
                };
                p.sendMessage("§e[Faith] " + result);
                settleConfirmSel.remove(p.getUniqueId());
                openSettlement(p);
            }
            case "FOUND" -> {
                FoundDraft d = drafts.get(p.getUniqueId());
                if (d == null) return;
                if (slot >= 9 && slot < 19) {
                    String tenet = Tenets.ALL.get(slot - 9);
                    if (d.tenets.contains(tenet)) d.tenets.remove(tenet);
                    else if (d.tenets.size() < 2) d.tenets.add(tenet);
                    // GUI-flow S7 (1.2.7): a third-tenet click is
                    // FEEDBACK, not silence — the picker is capped
                    // at exactly 2 and now says so.
                    else p.sendMessage("§c[Faith] Exactly 2 tenets — unpick one first.");
                    openFound(p);
                } else if (slot == 27) { d.proselytizing = !d.proselytizing; openFound(p); }
                else if (slot == 35) { drafts.remove(p.getUniqueId()); openHub(p); }
                else if (slot == 31) confirmFound(p, d);
            }
            case "TEMPLES" -> {
                if (slot == 9 || slot == 11 || slot == 13) registerTempleHere(p, slot == 9 ? "SHRINE" : slot == 11 ? "TEMPLE" : "CATHEDRAL");
                // GUI-flow S8 (1.2.7): temple rows are records —
                // clicking one says so instead of silence.
                else if (slot >= 27) p.sendMessage("§7[Faith] Temple rows are records — registration uses the tier buttons at the top of this page.");
            }
            case "HOLY" -> {
                // GUI-flow S8 (1.2.7): holy-site rows are records too.
                if (slot < 45) p.sendMessage("§7[Faith] Holy site rows are records — there is nothing to click.");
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
            if (!privilege && cost > 0 && !manager.vault().deposit(p.getUniqueId(), cost))
                manager.queuePayout("PLAYER", p.getUniqueId().toString(), cost, "founding failed, refund failed");
            p.sendMessage("§c[Faith] " + id);
        } else {
            if (!privilege && cost > 0) manager.creditEndowment(id, cost, "founding by " + p.getName());
            p.sendMessage("§a[Faith] Founded " + d.name + " (" + id + ")" + (privilege ? " — FREE via Theocracy privilege; it is now your state faith."
                    : " — the founding cost endows " + d.name + " (faith endowment)."));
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
        if (religionId.isEmpty()) { p.sendMessage("§c[Faith] Shift-click a religion in the Directory to select it for registration (or adopt a state faith)."); return; }
        // Validation BEFORE any charge (1.2.3, audit V-06): this is
        // the shared path for the GUI buttons AND /faith temple —
        // a bogus tier or a nonexistent religion is refused here
        // and costs nothing. The manager backstops the same rule.
        if (!ParityRules.validTempleTier(tier)) {
            p.sendMessage("§c[Faith] Unknown temple tier '" + tier + "' — SHRINE, TEMPLE or CATHEDRAL.");
            return;
        }
        if (manager.religion(religionId) == null) {
            p.sendMessage("§c[Faith] Unknown religion '" + religionId + "' — select a real one in the Directory.");
            return;
        }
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
        boolean paid = false, paidFromTreasury = false;
        if (cost > 0) {
            if (f != null && manager.factions().available() && manager.factions().treasuryWithdraw(factionId, cost)) { paid = true; paidFromTreasury = true; }
            else if (manager.vault().available() && manager.vault().withdraw(p.getUniqueId(), cost)) paid = true;
            if (!paid) { p.sendMessage("§c[Faith] Temple cost " + (long) cost + " could not be paid (faction treasury or your balance)."); return; }
        }
        String locRef = loc.getWorld().getName() + ";" + loc.getBlockX() + ";" + loc.getBlockY() + ";" + loc.getBlockZ();
        Temple t = manager.registerTemple(religionId, factionId, locRef, tier);
        if (t == null) {
            // 1.2.20: registration failed AFTER payment — full refund, queued loud if refund fails.
            if (paid) {
                boolean refunded = paidFromTreasury ? manager.factions().treasuryDeposit(factionId, cost)
                        : manager.vault().deposit(p.getUniqueId(), cost);
                if (!refunded) manager.queuePayout(paidFromTreasury ? "FACTION" : "PLAYER",
                        paidFromTreasury ? factionId.toString() : p.getUniqueId().toString(), cost,
                        "temple registration failed post-pay, refund failed");
            }
            p.sendMessage("§c[Faith] Registration refused by the registry (invalid tier or religion) — " + (long) cost + " refunded.");
            return;
        }
        if (paid) manager.creditEndowment(religionId, cost, tier + " registration at " + locRef);
        p.sendMessage("§a[Faith] Registered " + tier + " of " + manager.religionName(religionId) + " at " + locRef
                + (t.holySite() ? " §6— a HOLY SITE of the faith." : "")
                + (paid ? " §7The registration cost endows " + manager.religionName(religionId) + "." : ""));
        setPageOf(p, "TEMPLES", 0);
        openTemples(p);
    }
}
