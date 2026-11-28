package com.argutus.faith.command;

import com.argutus.faith.FaithManager;
import com.argutus.faith.gui.FaithHub;
import com.argutus.faith.model.FactionSettlement;
import com.argutus.faith.model.Religion;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/** /faith — GUI hub for players; text surface is console-safe for RCON (house rule). */
public final class FaithCommand implements CommandExecutor, TabCompleter {
    private final FaithHub hub;
    private final FaithManager manager;

    public FaithCommand(FaithHub hub, FaithManager manager) { this.hub = hub; this.manager = manager; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) { hub.openHub(p); return true; }
            return help(sender);
        }
        switch (args[0].toLowerCase()) {
            case "adopt" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (args.length < 2) { p.sendMessage("§cUsage: /faith adopt <religionId>"); return true; }
                var f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
                if (f == null) { p.sendMessage("§c[Faith] You are not in a faction."); return true; }
                p.sendMessage("§e[Faith] " + manager.switchStateFaith(f.id(), args[1], p.getUniqueId(), "NORMAL"));
                return true;
            }
            case "none" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                var f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
                if (f == null) { p.sendMessage("§c[Faith] You are not in a faction."); return true; }
                p.sendMessage("§e[Faith] " + manager.declareNoStateFaith(f.id(), p.getUniqueId()));
                return true;
            }
            case "cult" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                var f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
                if (f == null) { p.sendMessage("§c[Faith] You are not in a faction."); return true; }
                p.sendMessage("§e[Faith] " + manager.foundStateCult(f.id(), f.name()));
                return true;
            }
            case "found" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (args.length < 4) { p.sendMessage("§cUsage: /faith found <name> <tenet1> <tenet2> [insular]"); return true; }
                var f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
                FactionSettlement st = f == null ? null : manager.data().settlement(f.id());
                boolean privilege = st != null && f != null && "theocracy".equalsIgnoreCase(f.governmentId())
                        && "AVAILABLE".equals(st.theocracyPrivilege()) && st.neverHeldStateFaith();
                double cost = manager.getPluginConfig().getDouble("founding.cost", 500);
                if (!privilege && cost > 0) {
                    if (!manager.vault().available() || !manager.vault().withdraw(p.getUniqueId(), cost)) {
                        p.sendMessage("§c[Faith] You need " + (long) cost + " to found a religion."); return true;
                    }
                }
                boolean proselytizing = !(args.length > 4 && args[4].equalsIgnoreCase("insular"));
                String id = manager.foundReligion(args[1], List.of(args[2], args[3]), proselytizing,
                        "PLAYER", p.getUniqueId().toString(), privilege ? f.id() : null, privilege);
                if (id.startsWith("FAILED")) {
                    if (!privilege && cost > 0) manager.vault().deposit(p.getUniqueId(), cost);
                    p.sendMessage("§c[Faith] " + id);
                } else p.sendMessage("§a[Faith] Founded " + args[1] + " (" + id + ")" + (privilege ? " — FREE via Theocracy privilege; now your state faith." : ""));
                return true;
            }
            case "temple" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (args.length < 2) { p.sendMessage("§cUsage: /faith temple <SHRINE|TEMPLE|CATHEDRAL> [religionId]"); return true; }
                if (args.length > 2) hub.selectReligion(p, args[2]);
                hub.registerTempleHere(p, args[1].toUpperCase());
                return true;
            }
            case "cure" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (args.length < 2) {
                    var cands = manager.cureCandidates(p);
                    if (cands.isEmpty()) { p.sendMessage("§7[Faith] No vampires near you (players or citizens within 32 blocks)."); return true; }
                    p.sendMessage("§e[Faith] Vampires near you — /faith cure <name> to perform the rite at a temple:");
                    for (var c : cands)
                        p.sendMessage("§7- " + c.displayName() + " (" + c.kind()
                                + (c.race() == null || c.race().isEmpty() ? "" : ", " + c.race()) + ")");
                    return true;
                }
                String targetName = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                Player target = org.bukkit.Bukkit.getPlayerExact(targetName);
                if (target != null) { p.sendMessage("§e[Faith] " + manager.performCure(p, target)); return true; }
                if (manager.npcs().available()) {
                    for (var c : manager.npcs().citizens()) {
                        if (c.name() != null && !c.name().isEmpty() && c.name().equalsIgnoreCase(targetName)) {
                            p.sendMessage("§e[Faith] " + manager.performCureOnCitizen(p, c.id()));
                            return true;
                        }
                    }
                }
                p.sendMessage("§c[Faith] No player or citizen named '" + targetName + "'.");
                return true;
            }
            case "join" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (args.length < 2) { p.sendMessage("§cUsage: /faith join <religionId>"); return true; }
                p.sendMessage("§e[Faith] " + manager.setPlayerFaith(p, args[1]));
                return true;
            }
            case "leave" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                p.sendMessage("§e[Faith] " + manager.setPlayerFaith(p, ""));
                return true;
            }
            case "bless" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (args.length < 2) {
                    p.sendMessage("§e[Faith] " + manager.performBlessing(p, p));
                    return true;
                }
                String targetName = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                Player target = org.bukkit.Bukkit.getPlayerExact(targetName);
                if (target != null) { p.sendMessage("§e[Faith] " + manager.performBlessing(p, target)); return true; }
                if (manager.npcs().available()) {
                    for (var c : manager.npcs().citizens()) {
                        if (c.name() != null && !c.name().isEmpty() && c.name().equalsIgnoreCase(targetName)) {
                            p.sendMessage("§e[Faith] " + manager.performBlessingOnCitizen(p, c.id()));
                            return true;
                        }
                    }
                }
                p.sendMessage("§c[Faith] No player or citizen named '" + targetName + "'.");
                return true;
            }
            case "pilgrimage" -> { return pilgrimage(sender, args); }
            case "help" -> { return help(sender); }
            case "list" -> {
                sender.sendMessage("§eReligions on this server:");
                for (Religion r : manager.religions())
                    sender.sendMessage("§7- " + r.id() + " · " + r.name() + " [" + String.join(", ", r.tenets()) + "] "
                            + r.state() + (r.isHeresy() ? " (heresy of " + r.parentId() + ")" : ""));
                return true;
            }
            case "history" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Player-only."); return true; }
                var f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
                if (f == null) { sender.sendMessage("§cNo faction."); return true; }
                FactionSettlement s = manager.data().settlement(f.id());
                if (s == null || s.history().isEmpty()) { sender.sendMessage("§7No settlement history yet."); return true; }
                sender.sendMessage("§eSettlement history — " + f.name() + ":");
                for (String line : s.history()) sender.sendMessage("§7- " + line);
                return true;
            }
            case "cbs" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Player-only."); return true; }
                var f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
                if (f == null) { sender.sendMessage("§cNo faction."); return true; }
                if (args.length < 2) { sender.sendMessage("Usage: /faith cbs <target faction name>"); return true; }
                var target = manager.factions().allFactions().stream()
                        .filter(x -> x.name().equalsIgnoreCase(args[1])).findFirst().orElse(null);
                if (target == null) { sender.sendMessage("§cNo such faction."); return true; }
                List<String> cbs = manager.religiousCBs(f.id(), target.id());
                if (cbs.isEmpty()) sender.sendMessage("§7No religious CBs (your faction has no state/majority faith).");
                else cbs.forEach(l -> sender.sendMessage("§e" + l));
                return true;
            }
            case "events" -> { manager.recentEvents().stream().limit(20).forEach(l -> sender.sendMessage("§7" + l)); return true; }
            case "daily" -> {
                if (!sender.hasPermission("argutusfaith.admin")) { sender.sendMessage("§cNo permission."); return true; }
                manager.runDaily(LocalDate.now(ZoneId.of("America/Detroit")).toString());
                sender.sendMessage("§aFaith daily processing run.");
                return true;
            }
            default -> { return help(sender); }
        }
    }

    /** /faith pilgrimage — full text parity with the hub's Pilgrimage page (§F13.11) + admin/RCON. */
    private boolean pilgrimage(CommandSender sender, String[] args) {
        String sub = args.length < 2 ? "record" : args[1].toLowerCase();
        switch (sub) {
            case "destinations" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only (distances are read from your position)."); return true; }
                String faith = manager.playerFaithOf(p.getUniqueId());
                if (faith.isEmpty()) { p.sendMessage("§c[Faith] You have declared no faith — /faith join <id> first (§F6)."); return true; }
                var dests = manager.destinationsFor(faith);
                if (dests.isEmpty()) { p.sendMessage("§7[Faith] " + manager.religionName(faith) + " has no holy site or relic temple registered."); return true; }
                p.sendMessage("§e[Faith] Destinations of " + manager.religionName(faith) + " (§F13.2):");
                for (var t : dests) {
                    var tl = com.argutus.faith.hook.NpcsHook.parseLocRef(t.locRef());
                    String dist = tl == null || tl.getWorld() == null || !tl.getWorld().equals(p.getWorld())
                            ? "?" : String.valueOf((int) tl.distance(p.getLocation()));
                    p.sendMessage("§7- " + t.id() + " · " + t.tier() + " at " + t.locRef() + " · " + dist + " blocks"
                            + (t.holySite() ? " · HOLY SITE" : "") + (manager.hasRelic(t) ? " · RELIC" : "")
                            + (t.occupied() ? " · OCCUPIED (R53)" : ""));
                }
                return true;
            }
            case "declare" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only — a Director may never declare for a player (§F13.10)."); return true; }
                if (args.length < 3) { p.sendMessage("§cUsage: /faith pilgrimage declare <site> — site = temple id or a fragment (see destinations)"); return true; }
                String faith = manager.playerFaithOf(p.getUniqueId());
                var dest = manager.findDestination(faith, String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length)));
                if (dest == null) { p.sendMessage("§c[Faith] No destination of your faith matches that."); return true; }
                p.sendMessage("§e[Faith] " + manager.declarePilgrimage(p, dest, null));
                return true;
            }
            case "circuit" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (args.length < 4) { p.sendMessage("§cUsage: /faith pilgrimage circuit <site1> <site2> (temple ids — see destinations)"); return true; }
                String faith = manager.playerFaithOf(p.getUniqueId());
                var d1 = manager.findDestination(faith, args[2]);
                var d2 = manager.findDestination(faith, args[3]);
                if (d1 == null || d2 == null) { p.sendMessage("§c[Faith] Both stops must be destinations of your faith (use temple ids from destinations)."); return true; }
                p.sendMessage("§e[Faith] " + manager.declarePilgrimage(p, d1, d2));
                return true;
            }
            case "abandon" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only (admins: /faith pilgrimage lapse <player>)."); return true; }
                var st = manager.pilgrimState(com.argutus.faith.model.PilgrimState.playerKey(p.getUniqueId()));
                p.sendMessage("§e[Faith] " + (st == null ? "FAILED: no active pilgrimage."
                        : manager.abandonPilgrimage(st.key(), "abandoned by the pilgrim (§F13.1)")));
                return true;
            }
            case "rite" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                double offering = -1;
                if (args.length >= 3) {
                    try { offering = Double.parseDouble(args[2]); }
                    catch (NumberFormatException e) { p.sendMessage("§cUsage: /faith pilgrimage rite [offering]"); return true; }
                }
                p.sendMessage("§e[Faith] " + manager.performRite(p, offering));
                return true;
            }
            case "close" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                var st = manager.pilgrimState(com.argutus.faith.model.PilgrimState.playerKey(p.getUniqueId()));
                if (st == null || !"RITE_DONE".equals(st.status())) { p.sendMessage("§c[Faith] No completed rite awaits a close-out."); return true; }
                if (manager.nearestTempleOfFaith(p.getLocation(), st.faith()) == null) {
                    p.sendMessage("§c[Faith] Kneel at a temple of your faith to close — or enter your home faction's land (R48: both are law).");
                    return true;
                }
                p.sendMessage("§e[Faith] " + manager.closePilgrimage(p));
                return true;
            }
            case "record" -> {
                java.util.UUID targetId;
                String targetName;
                if (args.length >= 3) {
                    Player t = org.bukkit.Bukkit.getPlayerExact(args[2]);
                    if (t == null) { sender.sendMessage("§cNo online player named '" + args[2] + "'."); return true; }
                    targetId = t.getUniqueId(); targetName = t.getName();
                } else if (sender instanceof Player p) { targetId = p.getUniqueId(); targetName = p.getName(); }
                else { sender.sendMessage("Usage: /faith pilgrimage record <player>"); return true; }
                var st = manager.pilgrimState(com.argutus.faith.model.PilgrimState.playerKey(targetId));
                sender.sendMessage("§e[Faith] Pilgrim record — " + targetName + ":");
                sender.sendMessage("§7Declared faith: " + manager.religionName(manager.playerFaithOf(targetId))
                        + " (" + manager.playerFaithOf(targetId) + ")");
                if (st == null) { sender.sendMessage("§7No pilgrimages, no cure state, no blessing."); return true; }
                sender.sendMessage("§7Completions: " + st.completions() + " (grand circuits: " + st.circuitCompletions()
                        + "), sites visited: " + st.visited().size());
                if (st.active()) sender.sendMessage("§7ON THE ROAD: status=" + st.status() + " faith=" + st.faith()
                        + (st.confirmation() ? " CONFIRMATION" : ""));
                if (!"NONE".equals(st.cureState())) sender.sendMessage("§7Cure state: " + st.cureState()
                        + " (faith " + st.cureFaith() + ", relapse stage " + st.relapseStage() + ")");
                if (st.blessingUntil() > System.currentTimeMillis())
                    sender.sendMessage("§7Blessed by " + manager.religionName(st.blessingFaith()) + " until " + new java.util.Date(st.blessingUntil()));
                if (st.certaintyUntil() > System.currentTimeMillis())
                    sender.sendMessage("§7Certainty until " + new java.util.Date(st.certaintyUntil()));
                return true;
            }
            case "send" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (args.length < 4) { p.sendMessage("§cUsage: /faith pilgrimage send <citizen name> <site> [site2]"); return true; }
                if (!manager.npcs().available()) { p.sendMessage("§c[Faith] ArgutusNpcs is not present."); return true; }
                String citizenName = args[2];
                java.util.UUID cid = null;
                for (var c : manager.npcs().citizens())
                    if (c.name() != null && c.name().equalsIgnoreCase(citizenName)) { cid = c.id(); break; }
                if (cid == null) { p.sendMessage("§c[Faith] No citizen named '" + citizenName + "'."); return true; }
                String cfaith = manager.faithOfNpc(cid);
                var d1 = manager.findDestination(cfaith, args[3]);
                var d2 = args.length >= 5 ? manager.findDestination(cfaith, args[4]) : null;
                if (d1 == null) { p.sendMessage("§c[Faith] No destination of the citizen's faith matches '" + args[3] + "'."); return true; }
                p.sendMessage("§e[Faith] " + manager.sendCitizenPilgrimage(cid, d1, d2));
                return true;
            }
            case "policy" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                var f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
                if (f == null) { p.sendMessage("§c[Faith] You are not in a faction."); return true; }
                if (args.length < 3) { p.sendMessage("§e[Faith] Citizen pilgrimage policy: " + manager.citizenPolicy(f.id()) + " — set with /faith pilgrimage policy <OPEN|LEADER|CLOSED> (leader)"); return true; }
                if (f.leader() == null || !f.leader().equals(p.getUniqueId())) { p.sendMessage("§c[Faith] Only the faction leader sets the citizen-pilgrimage policy (§F13.10)."); return true; }
                manager.setCitizenPolicy(f.id(), args[2]);
                p.sendMessage("§e[Faith] Citizen pilgrimage policy: " + manager.citizenPolicy(f.id()));
                return true;
            }
            case "status" -> {
                if (!sender.hasPermission("argutusfaith.admin")) { sender.sendMessage("§cNo permission."); return true; }
                manager.pilgrimageAdminStatus().forEach(l -> sender.sendMessage("§7" + l));
                return true;
            }
            case "lapse" -> {
                if (!sender.hasPermission("argutusfaith.admin")) { sender.sendMessage("§cNo permission."); return true; }
                if (args.length < 3) { sender.sendMessage("Usage: /faith pilgrimage lapse <player>"); return true; }
                Player t = org.bukkit.Bukkit.getPlayerExact(args[2]);
                if (t == null) { sender.sendMessage("§cNo online player named '" + args[2] + "'."); return true; }
                sender.sendMessage("§e[Faith] " + manager.abandonPilgrimage(
                        com.argutus.faith.model.PilgrimState.playerKey(t.getUniqueId()), "admin override — stuck pilgrimage (§F13.11)"));
                return true;
            }
            case "relic" -> {
                if (!sender.hasPermission("argutusfaith.admin")) { sender.sendMessage("§cNo permission."); return true; }
                if (args.length < 4) { sender.sendMessage("Usage: /faith pilgrimage relic <templeUuid> <religionId|none> — admin relic fact (§F13.2 fallback when ArgutusArtifacts is absent)"); return true; }
                try {
                    java.util.UUID tid = java.util.UUID.fromString(args[2]);
                    if (args[3].equalsIgnoreCase("none")) manager.data().relicTemples.remove(tid);
                    else manager.data().relicTemples.put(tid, args[3]);
                    manager.save();
                    sender.sendMessage("§a[Faith] Relic fact for temple " + tid + " set to " + args[3] + ".");
                } catch (IllegalArgumentException e) { sender.sendMessage("§cBad temple UUID."); }
                return true;
            }
            default -> {
                sender.sendMessage("§e/faith pilgrimage — subcommands:");
                sender.sendMessage("§7/faith pilgrimage destinations        your faith's holy sites + relic temples, with distances");
                sender.sendMessage("§7/faith pilgrimage declare <site>      declare at a home temple (site id or fragment)");
                sender.sendMessage("§7/faith pilgrimage circuit <s1> <s2>   the grand circuit — two relic temples, one road (§F13.14)");
                sender.sendMessage("§7/faith pilgrimage rite [offering]     perform the rite at the destination altar");
                sender.sendMessage("§7/faith pilgrimage close               kneel at a home altar to complete (R48)");
                sender.sendMessage("§7/faith pilgrimage abandon             end the road — free, unpunished");
                sender.sendMessage("§7/faith pilgrimage record [player]     the pilgrim record");
                sender.sendMessage("§7/faith pilgrimage send <citizen> <site> [site2]   grant a citizen's pilgrimage (§F13.4)");
                sender.sendMessage("§7/faith pilgrimage policy [OPEN|LEADER|CLOSED]     your faction's citizen policy (leader)");
                sender.sendMessage("§7/faith pilgrimage status              admin/RCON: active pilgrimages + counted completions");
                sender.sendMessage("§7/faith pilgrimage lapse <player>      admin/RCON: lapse a stuck pilgrimage");
                sender.sendMessage("§7/faith pilgrimage relic <temple> <faith|none>   admin: relic fact fallback (§F13.2)");
                return true;
            }
        }
    }

    private boolean help(CommandSender sender) {
        sender.sendMessage("§eArgutusFaith — /faith");
        sender.sendMessage("§7/faith            open the GUI hub (players)");
        sender.sendMessage("§7/faith list       religion directory (console-safe)");
        sender.sendMessage("§7/faith history    your faction's settlement history");
        sender.sendMessage("§7/faith cbs <fac>  your religious CBs against a faction, with evidence");
        sender.sendMessage("§7/faith events     recent faith events");
        sender.sendMessage("§7/faith daily      run daily processing (admin)");
        sender.sendMessage("§7/faith adopt <id> adopt a state faith (same gates as the GUI)");
        sender.sendMessage("§7/faith none       declare no state faith");
        sender.sendMessage("§7/faith found <name> <tenet1> <tenet2> [insular]   found a religion");
        sender.sendMessage("§7/faith cult       found the Cult of the State (Fascist)");
        sender.sendMessage("§7/faith temple <SHRINE|TEMPLE|CATHEDRAL> [religionId]   register a temple where you stand");
        sender.sendMessage("§7/faith cure [name]   cure vampirism at a temple (no name: list vampires near you)");
        sender.sendMessage("§7/faith join <id>  declare a personal faith (§F6) · /faith leave   declare none");
        sender.sendMessage("§7/faith bless [name]   the blessing rite at a temple (no name: bless yourself)");
        sender.sendMessage("§7/faith pilgrimage ...   pilgrimage hub — destinations/declare/circuit/rite/close/abandon/record/send/policy (+ admin status/lapse/relic)");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("help", "list", "history", "cbs", "events", "daily", "adopt", "none", "found", "cult", "temple", "cure", "join", "leave", "bless", "pilgrimage");
        if (args.length == 2 && args[0].equalsIgnoreCase("join"))
            return manager.religions().stream().map(Religion::id).filter(id -> id.startsWith(args[1].toLowerCase())).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("pilgrimage"))
            return List.of("destinations", "declare", "circuit", "rite", "close", "abandon", "record", "send", "policy", "status", "lapse", "relic").stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase())).toList();
        if (args.length == 3 && args[0].equalsIgnoreCase("pilgrimage")
                && (args[1].equalsIgnoreCase("declare") || args[1].equalsIgnoreCase("circuit"))) {
            // Site names complete from the CALLER's faith registry (§F13.11).
            if (sender instanceof Player p) {
                String faith = manager.playerFaithOf(p.getUniqueId());
                String prefix = args[2].toLowerCase();
                return manager.destinationsFor(faith).stream().map(t -> t.id().toString())
                        .filter(id -> id.startsWith(prefix)).toList();
            }
            return List.of();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("pilgrimage") && args[1].equalsIgnoreCase("policy"))
            return List.of("OPEN", "LEADER", "CLOSED").stream().filter(s -> s.startsWith(args[2].toUpperCase())).toList();
        if (args.length == 2 && (args[0].equalsIgnoreCase("cure") || args[0].equalsIgnoreCase("bless"))) {
            String prefix = args[1].toLowerCase();
            java.util.List<String> names = new java.util.ArrayList<>();
            for (Player pl : org.bukkit.Bukkit.getOnlinePlayers())
                if (pl.getName().toLowerCase().startsWith(prefix)) names.add(pl.getName());
            if (manager.npcs().available())
                for (var c : manager.npcs().citizens())
                    if (c.name() != null && !c.name().isEmpty() && c.name().toLowerCase().startsWith(prefix)) names.add(c.name());
            return names;
        }
        return List.of();
    }
}
