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
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("help", "list", "history", "cbs", "events", "daily", "adopt", "none", "found", "cult", "temple");
        return List.of();
    }
}
