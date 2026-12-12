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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** /faith — GUI hub for players; text surface is console-safe for RCON (house rule). */
public final class FaithCommand implements CommandExecutor, TabCompleter {
    private final FaithHub hub;
    private final FaithManager manager;

    /**
     * Armed rite confirmations: player -> [riteKey, armedAtMillis]
     * (1.2.10, shipped-code audit NEW-2). The text leg's
     * repeat-to-confirm for the cure and blessing rites — the twin
     * of the GUI's cure confirm screen (1.2.7, L1): the first
     * /faith cure <name> only QUOTES the exact offering (the
     * manager's cureQuote / cureQuoteCitizen — the figures the GUI
     * prints) and arms; the identical repeat inside the window
     * performs it, and the manager re-runs every gate at that
     * click. In-memory only, window-bounded
     * (ParityRules.riteRepeatConfirms — the Artifacts text-rite
     * shape). Pre-1.2.10 the text legs charged on the first call
     * with the price first stated in the result string, AFTER the
     * withdrawal.
     */
    private final Map<java.util.UUID, String[]> riteArmed = new HashMap<>();

    public FaithCommand(FaithHub hub, FaithManager manager) { this.hub = hub; this.manager = manager; }

    /** The arming timestamp out of a riteArmed entry; unparseable reads as long-expired. */
    private static long parseArmedAt(String raw) {
        try { return Long.parseLong(raw); } catch (RuntimeException ex) { return 0L; }
    }

    /** True when the player's armed rite is THIS rite on THIS target, still inside its window. */
    private boolean riteConfirms(Player p, String riteKey) {
        String[] armed = riteArmed.get(p.getUniqueId());
        return armed != null && armed.length == 2
                && com.argutus.faith.logic.ParityRules.riteRepeatConfirms(
                        armed[0], parseArmedAt(armed[1]), riteKey, System.currentTimeMillis());
    }

    private void armRite(Player p, String riteKey) {
        riteArmed.put(p.getUniqueId(), new String[]{riteKey, Long.toString(System.currentTimeMillis())});
    }

    /** Money in the manager's own format (whole numbers bare, else two decimals). */
    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.2f", v);
    }

    /** The cure quote for a PLAYER candidate in the no-arg list; null when that player is no longer online to be quoted for. */
    private FaithManager.CureQuote playerCureQuote(Player officiant, java.util.UUID playerId) {
        Player t = org.bukkit.Bukkit.getPlayer(playerId);
        return t == null ? null : manager.cureQuote(officiant, t);
    }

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
                // The actor is passed through (1.2.3, audit V-04): the manager
                // enforces Fascist + leader for BOTH legs — no null-actor bypass.
                p.sendMessage("§e[Faith] " + manager.foundStateCult(f.id(), f.name(), p.getUniqueId()));
                return true;
            }
            case "found" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                // Multi-word names (1.2.3, audit V-05): the tenets are the LAST
                // two tokens (plus an optional trailing "insular"); everything
                // before them is the name — the GUI's free-chat names work here.
                if (args.length < 4) { p.sendMessage("§cUsage: /faith found <name> <tenet1> <tenet2> [insular]"); return true; }
                boolean insular = args[args.length - 1].equalsIgnoreCase("insular");
                int tenetEnd = insular ? args.length - 1 : args.length; // exclusive index after tenet2
                if (tenetEnd < 4) { p.sendMessage("§cUsage: /faith found <name> <tenet1> <tenet2> [insular]"); return true; }
                String relName = String.join(" ", java.util.Arrays.copyOfRange(args, 1, tenetEnd - 2));
                List<String> tenets = List.of(args[tenetEnd - 2], args[tenetEnd - 1]);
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
                String id = manager.foundReligion(relName, tenets, !insular,
                        "PLAYER", p.getUniqueId().toString(), privilege ? f.id() : null, privilege);
                if (id.startsWith("FAILED")) {
                    if (!privilege && cost > 0 && !manager.vault().deposit(p.getUniqueId(), cost))
                        manager.queuePayout("PLAYER", p.getUniqueId().toString(), cost, "founding failed, refund failed");
                    p.sendMessage("§c[Faith] " + id);
                } else {
                    if (!privilege && cost > 0) manager.creditEndowment(id, cost, "founding by " + p.getName());
                    p.sendMessage("§a[Faith] Founded " + relName + " (" + id + ")" + (privilege ? " — FREE via Theocracy privilege; now your state faith."
                            : " — the founding cost endows " + relName + " (faith endowment)."));
                }
                return true;
            }
            case "charter" -> {
                // §F20 (1.2.21): church-founded faction. Leader-only gate,
                // church-friendly governments and the endowment price are
                // judged in the manager (ChurchCharterMath); two-step
                // confirm on the rite-arming rails — first call quotes
                // the exact terms, the identical repeat charters.
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                var parsed = com.argutus.faith.logic.ChurchCharterMath.parse(args);
                if (parsed.error() != null) {
                    p.sendMessage("§c[Faith] " + parsed.error() + " — governments: " + manager.churchCharterGovernments());
                    p.sendMessage("§7[Faith] " + manager.churchCharterStatus(p));
                    return true;
                }
                String quote = manager.churchCharterQuote(p, parsed.town(), parsed.gov(), parsed.secede());
                if (quote.startsWith("FAILED")) {
                    riteArmed.remove(p.getUniqueId());
                    p.sendMessage("§c[Faith] " + quote);
                    return true;
                }
                String key = "charter:" + parsed.town().toLowerCase() + "|" + parsed.gov() + "|" + parsed.secede();
                if (riteConfirms(p, key)) {
                    riteArmed.remove(p.getUniqueId());
                    p.sendMessage("§e[Faith] " + manager.charterChurchFaction(p, parsed.town(), parsed.gov(), parsed.secede()));
                } else {
                    armRite(p, key);
                    p.sendMessage("§e[Faith] " + quote);
                }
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
                    if (cands.isEmpty()) { p.sendMessage("§7[Faith] No vampires or werewolves near you (players or citizens within 32 blocks)."); return true; }
                    // Prices in the list (1.2.10, NEW-2): every row
                    // quotes through the same cureQuote /
                    // cureQuoteCitizen the rite charges by — the
                    // exact offering, or the refusal in its place.
                    p.sendMessage("§e[Faith] The cursed near you — /faith cure <name> quotes the rite at a temple, the repeat performs it:");
                    for (var c : cands) {
                        FaithManager.CureQuote q = c.playerId() != null
                                ? playerCureQuote(p, c.playerId()) : manager.cureQuoteCitizen(p, c.citizenId());
                        p.sendMessage("§7- " + c.displayName() + " (" + c.kind()
                                + (q != null && q.subrace() != null && !q.subrace().isEmpty()
                                        ? ", " + com.argutus.faith.logic.CureMath.subraceDisplay(q.subrace()) : "")
                                + (c.race() == null || c.race().isEmpty() ? "" : ", " + c.race()) + ")"
                                + (q == null ? " — the rite is unavailable here"
                                        : q.refusal() != null ? " — cannot be cured here: " + q.refusal()
                                        : " — offering " + fmt(q.amount())
                                                + (q.officiantPays() ? " (paid by you, the officiant)" : " (paid by the patient)")));
                    }
                    return true;
                }
                String targetName = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                Player target = org.bukkit.Bukkit.getPlayerExact(targetName);
                if (target != null) {
                    // Quote first, confirm by repeat (1.2.10, NEW-2):
                    // a refused quote prints the refusal and arms
                    // nothing; a performable one quotes the exact
                    // offering and arms — only the identical repeat
                    // inside the window performs the rite.
                    FaithManager.CureQuote q = manager.cureQuote(p, target);
                    if (q.refusal() != null) {
                        riteArmed.remove(p.getUniqueId());
                        p.sendMessage("§c[Faith] " + q.refusal());
                        return true;
                    }
                    String key = "cure:player:" + target.getUniqueId();
                    if (riteConfirms(p, key)) {
                        riteArmed.remove(p.getUniqueId());
                        p.sendMessage("§e[Faith] " + manager.performCure(p, target));
                    } else {
                        armRite(p, key);
                        p.sendMessage("§e[Faith] Curing " + target.getName() + " of " + com.argutus.faith.logic.CureMath.conditionDisplay(q.subrace()) + " at the " + q.templeTier()
                                + " of " + q.faithName() + " costs " + fmt(q.amount())
                                + " — paid by " + target.getName() + ", the patient. Nothing is charged yet: repeat /faith cure "
                                + targetName + " within 60 seconds to perform the rite.");
                    }
                    return true;
                }
                if (manager.npcs().available()) {
                    for (var c : manager.npcs().citizens()) {
                        if (c.name() != null && !c.name().isEmpty() && c.name().equalsIgnoreCase(targetName)) {
                            FaithManager.CureQuote q = manager.cureQuoteCitizen(p, c.id());
                            if (q.refusal() != null) {
                                riteArmed.remove(p.getUniqueId());
                                p.sendMessage("§c[Faith] " + q.refusal());
                                return true;
                            }
                            String key = "cure:citizen:" + c.id();
                            if (riteConfirms(p, key)) {
                                riteArmed.remove(p.getUniqueId());
                                p.sendMessage("§e[Faith] " + manager.performCureOnCitizen(p, c.id()));
                            } else {
                                armRite(p, key);
                                p.sendMessage("§e[Faith] Curing " + c.name() + " of " + com.argutus.faith.logic.CureMath.conditionDisplay(q.subrace()) + " at the " + q.templeTier()
                                        + " of " + q.faithName() + " costs " + fmt(q.amount())
                                        + " — paid by you, the officiant (citizens hold no coin). Nothing is charged yet: repeat /faith cure "
                                        + targetName + " within 60 seconds to perform the rite.");
                            }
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
                // Quote first, confirm by repeat (1.2.10, NEW-2) —
                // the same discipline as cure above: the offering
                // (the config figure performBlessing charges) is
                // printed BEFORE anything is committed, and only
                // the identical repeat inside the window performs
                // the rite. The manager re-runs every gate then.
                double offering = manager.getPluginConfig().getDouble("blessing.offering", 25);
                if (args.length < 2) {
                    String key = "bless:player:" + p.getUniqueId();
                    if (riteConfirms(p, key)) {
                        riteArmed.remove(p.getUniqueId());
                        p.sendMessage("§e[Faith] " + manager.performBlessing(p, p));
                    } else {
                        armRite(p, key);
                        p.sendMessage("§e[Faith] Your blessing costs an offering of " + fmt(offering)
                                + " — paid by you. Nothing is charged yet: repeat /faith bless within 60 seconds to receive it at a temple.");
                    }
                    return true;
                }
                String targetName = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                Player target = org.bukkit.Bukkit.getPlayerExact(targetName);
                if (target != null) {
                    String key = "bless:player:" + target.getUniqueId();
                    if (riteConfirms(p, key)) {
                        riteArmed.remove(p.getUniqueId());
                        p.sendMessage("§e[Faith] " + manager.performBlessing(p, target));
                    } else {
                        armRite(p, key);
                        p.sendMessage("§e[Faith] Blessing " + target.getName() + " costs an offering of " + fmt(offering)
                                + " — paid by " + target.getName() + ", the recipient. Nothing is charged yet: repeat /faith bless "
                                + targetName + " within 60 seconds to perform the rite.");
                    }
                    return true;
                }
                if (manager.npcs().available()) {
                    for (var c : manager.npcs().citizens()) {
                        if (c.name() != null && !c.name().isEmpty() && c.name().equalsIgnoreCase(targetName)) {
                            String key = "bless:citizen:" + c.id();
                            if (riteConfirms(p, key)) {
                                riteArmed.remove(p.getUniqueId());
                                p.sendMessage("§e[Faith] " + manager.performBlessingOnCitizen(p, c.id()));
                            } else {
                                armRite(p, key);
                                p.sendMessage("§e[Faith] Blessing " + c.name() + " costs an offering of " + fmt(offering)
                                        + " — paid by you, the officiant (citizens hold no coin). Nothing is charged yet: repeat /faith bless "
                                        + targetName + " within 60 seconds to perform the rite.");
                            }
                            return true;
                        }
                    }
                }
                p.sendMessage("§c[Faith] No player or citizen named '" + targetName + "'.");
                return true;
            }
            case "bestow" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                // §F14.3 (1.2.12): accept/decline answer the SAME
                // pending record the hub confirm view renders.
                if (args.length >= 2 && args[1].equalsIgnoreCase("accept")) {
                    p.sendMessage("§5[Faith] " + manager.acceptBestowal(p));
                    return true;
                }
                if (args.length >= 2 && args[1].equalsIgnoreCase("decline")) {
                    p.sendMessage("§5[Faith] " + manager.declineBestowal(p));
                    return true;
                }
                if (args.length < 2) {
                    var cands = manager.bestowCandidates(p);
                    if (cands.isEmpty()) { p.sendMessage("§7[Faith] No one near you to offer the gift (non-vampire players or citizens within 32 blocks)."); return true; }
                    p.sendMessage("§5[Faith] Near you — /faith bestow <name>: a player is OFFERED the gift (they decide, unpunished); a citizen is bestowed under their own faith's law:");
                    for (var c : cands)
                        p.sendMessage("§7- " + c.displayName() + " (" + c.kind()
                                + (c.race() == null || c.race().isEmpty() ? "" : ", " + c.race()) + ")"
                                + " — offering " + fmt(manager.bestowalOffering())
                                + ("PLAYER".equals(c.kind()) ? " (paid by the recipient, on acceptance)" : " (paid by you, the officiant)"));
                    return true;
                }
                String targetName = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                Player target = org.bukkit.Bukkit.getPlayerExact(targetName);
                if (target != null) {
                    p.sendMessage("§5[Faith] " + manager.offerBestowal(p, target));
                    return true;
                }
                if (manager.npcs().available()) {
                    for (var c : manager.npcs().citizens()) {
                        if (c.name() != null && !c.name().isEmpty() && c.name().equalsIgnoreCase(targetName)) {
                            // Quote first, confirm by repeat — the
                            // cure leg's shape (1.2.10 NEW-2 discipline).
                            FaithManager.BestowQuote q = manager.bestowQuoteCitizen(p, c.id());
                            if (q.refusal() != null) {
                                riteArmed.remove(p.getUniqueId());
                                p.sendMessage("§c[Faith] " + q.refusal());
                                return true;
                            }
                            String key = "bestow:citizen:" + c.id();
                            if (riteConfirms(p, key)) {
                                riteArmed.remove(p.getUniqueId());
                                p.sendMessage("§5[Faith] " + manager.performBestowalOnCitizen(p, c.id()));
                            } else {
                                armRite(p, key);
                                p.sendMessage("§5[Faith] Bestowing on " + c.name() + " at the temple of " + q.faithName()
                                        + " costs " + fmt(q.amount())
                                        + " — paid by you, the officiant (citizens hold no coin). Nothing is charged yet: repeat /faith bestow "
                                        + targetName + " within 60 seconds to perform the rite.");
                            }
                            return true;
                        }
                    }
                }
                p.sendMessage("§c[Faith] No player or citizen named '" + targetName + "'.");
                return true;
            }
            case "ward" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                // §F14.4 (1.2.12): the bless command's exact grammar
                // + its quote-then-repeat discipline.
                double offering = manager.getPluginConfig().getDouble("blessing.ward-offering", 25);
                if (args.length < 2) {
                    String key = "ward:player:" + p.getUniqueId();
                    if (riteConfirms(p, key)) {
                        riteArmed.remove(p.getUniqueId());
                        p.sendMessage("§e[Faith] " + manager.performWard(p, p));
                    } else {
                        armRite(p, key);
                        p.sendMessage("§e[Faith] Your ward costs an offering of " + fmt(offering)
                                + " — paid by you. Nothing is charged yet: repeat /faith ward within 60 seconds to receive it at a temple.");
                    }
                    return true;
                }
                String targetName = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                Player target = org.bukkit.Bukkit.getPlayerExact(targetName);
                if (target != null) {
                    String key = "ward:player:" + target.getUniqueId();
                    if (riteConfirms(p, key)) {
                        riteArmed.remove(p.getUniqueId());
                        p.sendMessage("§e[Faith] " + manager.performWard(p, target));
                    } else {
                        armRite(p, key);
                        p.sendMessage("§e[Faith] Warding " + target.getName() + " costs an offering of " + fmt(offering)
                                + " — paid by " + target.getName() + ", the recipient. Nothing is charged yet: repeat /faith ward "
                                + targetName + " within 60 seconds to perform the rite.");
                    }
                    return true;
                }
                if (manager.npcs().available()) {
                    for (var c : manager.npcs().citizens()) {
                        if (c.name() != null && !c.name().isEmpty() && c.name().equalsIgnoreCase(targetName)) {
                            String key = "ward:citizen:" + c.id();
                            if (riteConfirms(p, key)) {
                                riteArmed.remove(p.getUniqueId());
                                p.sendMessage("§e[Faith] " + manager.performWardOnCitizen(p, c.id()));
                            } else {
                                armRite(p, key);
                                p.sendMessage("§e[Faith] Warding " + c.name() + " costs an offering of " + fmt(offering)
                                        + " — paid by you, the officiant (citizens hold no coin). Nothing is charged yet: repeat /faith ward "
                                        + targetName + " within 60 seconds to perform the rite.");
                            }
                            return true;
                        }
                    }
                }
                p.sendMessage("§c[Faith] No player or citizen named '" + targetName + "'.");
                return true;
            }
            case "registry" -> {
                if (!sender.hasPermission("argutusfaith.admin")) { sender.sendMessage("§cAdmin only."); return true; }
                if (args.length < 2) { sender.sendMessage("§eUsage: /faith registry <status|verify|setowner <religionId> <VANILLA|HYBRID>>"); return true; }
                switch (args[1].toLowerCase()) {
                    case "status" -> sender.sendMessage("§e[Faith] " + manager.registryStatus());
                    case "verify" -> sender.sendMessage("§e[Faith] " + manager.registryVerify());
                    case "setowner" -> { if (args.length < 4) sender.sendMessage("§cUsage: /faith registry setowner <religionId> <VANILLA|HYBRID>"); else sender.sendMessage("§e[Faith] " + manager.registrySetOwner(args[2], args[3].toUpperCase())); }
                    default -> sender.sendMessage("§cUsage: /faith registry <status|verify|setowner>");
                }
                return true;
            }
            case "corruption" -> {
                // §F17 (1.2.15): the corruption-stance set surface, in
                // the founderstamp style — the manager enforces the
                // gate (the faith's founder, or argutusfaith.admin;
                // console/RCON counts as admin, as founderstamp does).
                if (args.length < 3 || com.argutus.faith.logic.CorruptionStance.parse(args[2]) == null) {
                    sender.sendMessage("§cUsage: /faith corruption <religionId> <FORBID|TOLERATE|EMBRACE>"); return true;
                }
                boolean admin = sender.hasPermission("argutusfaith.admin");
                java.util.UUID actor = sender instanceof Player p ? p.getUniqueId() : null;
                sender.sendMessage("§e[Faith] " + manager.setCorruptionStance(args[1], args[2], actor, admin));
                return true;
            }
            case "discipline" -> {
                // §F18.2 (1.2.15): the doctrinal-discipline surface —
                // the manager enforces the faith-authority gate (the
                // temple's faith's founder, or argutusfaith.admin).
                if (args.length < 3) {
                    sender.sendMessage("§cUsage: /faith discipline <templeId> <admonish|interdict|lift|compel>"); return true;
                }
                boolean admin = sender.hasPermission("argutusfaith.admin");
                java.util.UUID actor = sender instanceof Player p ? p.getUniqueId() : null;
                sender.sendMessage("§e[Faith] " + manager.disciplineTemple(args[1], args[2], actor, admin));
                return true;
            }
            case "founderstamp" -> {
                // §F14.2 (1.2.12): the admin correction surface for
                // the backfill's UNRESOLVED list (§F13.11 precedent:
                // admin/RCON text surfaces).
                if (!sender.hasPermission("argutusfaith.admin")) { sender.sendMessage("§cNo permission."); return true; }
                if (args.length < 3 || !(args[2].equalsIgnoreCase("vampire") || args[2].equalsIgnoreCase("mortal"))) {
                    sender.sendMessage("§cUsage: /faith founderstamp <religionId> <vampire|mortal>"); return true;
                }
                sender.sendMessage("§e[Faith] " + manager.setFounderStamp(args[1], args[2].equalsIgnoreCase("vampire")));
                return true;
            }
            case "pilgrimage" -> { return pilgrimage(sender, args); }
            case "help" -> { return help(sender); }
            case "list" -> {
                // FA-01 (1.2.6): the shared directory field set
                // (manager.directoryLines — the same lines the hub
                // Directory lore carries): stance + founder type
                // print here now, as they always did in the GUI.
                sender.sendMessage("§eReligions on this server:");
                for (Religion r : manager.religions())
                    sender.sendMessage("§7- " + r.name() + " — " + String.join(" · ", manager.directoryLines(r)));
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
                // Multi-word faction names (1.2.4, re-audit NEW-3): join
                // every token after "cbs" — the same name-joining cure
                // and bless use. The pre-1.2.4 single-token match could
                // never address a faction whose name contains a space,
                // even though tab completion offered those full names.
                String targetName = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                var target = manager.factions().allFactions().stream()
                        .filter(x -> x.name().equalsIgnoreCase(targetName)).findFirst().orElse(null);
                if (target == null) { sender.sendMessage("§cNo such faction."); return true; }
                // PD-4 (1.2.5): a faction cannot be its own religious-CB
                // target — the GUI Wars picker has never offered the
                // viewer's own faction, while the text leg answered a
                // self-query with a real PERSECUTION readout. One rule
                // (ParityRules.mayQueryCbs): the text leg refuses with
                // the reason, matching the GUI's exclusion.
                if (!com.argutus.faith.logic.ParityRules.mayQueryCbs(f.id(), target.id())) {
                    sender.sendMessage("§c[Faith] A faction cannot hold religious CBs against itself.");
                    return true;
                }
                List<String> cbs = manager.religiousCBs(f.id(), target.id());
                if (cbs.isEmpty()) sender.sendMessage("§7No religious CBs (your faction has no state/majority faith).");
                else cbs.forEach(l -> sender.sendMessage("§e" + l));
                return true;
            }
            case "events" -> { manager.recentEvents().stream().limit(com.argutus.faith.logic.ParityRules.RECENT_EVENTS_LIMIT).forEach(l -> sender.sendMessage("§7" + l)); return true; }
            case "info" -> {
                // Text leg of the GUI Settlement page's status item (1.2.3, audit V-02):
                // same manager reads, same order.
                if (!(sender instanceof Player p)) { sender.sendMessage("Player-only."); return true; }
                var f = manager.factions().available() ? manager.factions().factionOf(p.getUniqueId()) : null;
                if (f == null) { sender.sendMessage("§c[Faith] You are not in a faction."); return true; }
                FactionSettlement s = manager.data().settlement(f.id());
                String state = manager.stateFaithOf(f.id());
                sender.sendMessage("§e[Faith] Settlement — " + f.name() + ":");
                sender.sendMessage("§7Government: " + f.governmentId());
                sender.sendMessage("§7State faith: " + (state.isEmpty() ? "<none>" : manager.religionName(state) + " (" + state + ")"));
                sender.sendMessage("§7Composition: " + manager.compositionBand(f.id()));
                sender.sendMessage("§7Synergies: " + String.join(", ", manager.synergyFlags(f.id())));
                sender.sendMessage("§7Censure pressure: " + String.format("%.1f", manager.censurePressure(f.id())));
                if (s != null && s.settlementPending())
                    sender.sendMessage("§6SETTLEMENT PENDING — adopt a faith, declare none, or found one (§F12).");
                if (s != null && "AVAILABLE".equals(s.theocracyPrivilege()))
                    sender.sendMessage("§6THEOCRACY PRIVILEGE AVAILABLE — found a religion FREE, or adopt (§F9).");
                return true;
            }
            case "temples" -> {
                // Text leg of the GUI Temples list + Holy Sites page (1.2.3, audit V-07):
                // one listing over manager.temples(), holy sites flagged.
                var temples = manager.temples();
                if (temples.isEmpty()) { sender.sendMessage("§7[Faith] No temples registered yet."); return true; }
                sender.sendMessage("§e[Faith] Temples (" + temples.size() + "):");
                for (var t : temples) {
                    // §F14.5 (1.2.12): the holder resolves to name +
                    // government (degrading to the UUID), and the
                    // rite / blessing / ward / urging lines print
                    // from the same manager.templeRiteLines the hub
                    // Temples page carries.
                    sender.sendMessage("§7- " + t.tier() + " of " + manager.religionName(t.religionId())
                            + " at " + t.locRef()
                            + " · held by " + manager.factionLabel(t.factionId())
                            + " · custodian " + manager.factionLabel(t.custodianFactionId())
                            + (t.holySite() ? " · §6HOLY SITE§7" : "")
                            + (t.contested() ? " · §cCONTESTED§7" : "")
                            + (!"COMPLIANT".equals(t.compliance()) ? " · §c" + t.compliance() + "§7 (§F18.2)" : "")
                            + (t.admonished() ? " · ADMONISHED" : "")
                            + (t.interdicted() ? " · §cINTERDICTED§7" : "")
                            + (t.compelledReconsecration() ? " · COMPELLED TO RECONSECRATION" : "")
                            + (t.forcedPending() ? " · §cFORCED CONVERSION PENDING -> " + t.forcedFaith() + "§7 (§F18.3)" : "")
                            + (t.occupied() ? " · OCCUPIED (R53)" : "")
                            + " · pilgrim traffic " + t.pilgrimTraffic());
                    for (String line : manager.templeRiteLines(t))
                        sender.sendMessage("§7    " + line);
                }
                return true;
            }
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
                // FA-03 (1.2.6): the shared pilgrim record field
                // set (manager.pilgrimRecordLines — the same lines
                // the hub Pilgrimage page's record item carries):
                // the certainty line gains the susceptibility
                // multiplier the GUI always printed.
                sender.sendMessage("§e[Faith] Pilgrim record — " + targetName + ":");
                for (String line : manager.pilgrimRecordLines(targetId))
                    sender.sendMessage("§7" + line);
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
                // §F13.10 gate (1.2.3, audit V-14): the shared caller-surface
                // gate — the GUI dispatch flow calls the same method.
                String gate = manager.citizenSendGate(p, cid);
                if (gate != null) { p.sendMessage("§c[Faith] " + gate); return true; }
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
        sender.sendMessage("§7/faith info       your faction's settlement status (state faith, composition, synergies)");
        sender.sendMessage("§7/faith temples    every registered temple + holy sites");
        sender.sendMessage("§7/faith history    your faction's settlement history");
        sender.sendMessage("§7/faith cbs <fac>  your religious CBs against a faction, with evidence");
        sender.sendMessage("§7/faith events     recent faith events");
        sender.sendMessage("§7/faith daily      run daily processing (admin)");
        sender.sendMessage("§7/faith adopt <id> adopt a state faith (same gates as the GUI)");
        sender.sendMessage("§7/faith none       declare no state faith");
        sender.sendMessage("§7/faith found <name...> <tenet1> <tenet2> [insular]   found a religion (multi-word names welcome; tenets come last)");
        sender.sendMessage("§7/faith cult       found the Cult of the State (Fascist)");
        sender.sendMessage("§7/faith charter <town> <government> [secede]   the faith leader charters a sovereign faction for the church (§F20; theocracy/monarchy/feudal; first call quotes the endowment price, repeat confirms)");
        sender.sendMessage("§7/faith temple <SHRINE|TEMPLE|CATHEDRAL> [religionId]   register a temple where you stand");
        sender.sendMessage("§7/faith cure [name]   cure a curable subrace (vampirism or lycanthropy) at a temple (no name: list the cursed near you, with prices; with a name: the first call quotes the offering, the repeat within 60s performs the rite)");
        sender.sendMessage("§7/faith join <id>  declare a personal faith (§F6) · /faith leave   declare none");
        sender.sendMessage("§7/faith bless [name]   the blessing rite at a temple (no name: bless yourself; the first call quotes the offering, the repeat within 60s performs the rite)");
        sender.sendMessage("§7/faith bestow [name]   bestow vampirism at a vampire-founded temple (§F14; no name: list candidates near you; a player is OFFERED the gift — /faith bestow accept|decline answers it; a citizen: quote, repeat to perform)");
        sender.sendMessage("§7/faith ward [name]   the Ward / Mantle of the Dead at a temple (§F14; the bless grammar — no name: ward yourself; quote, repeat to perform)");
        sender.sendMessage("§7/faith founderstamp <religionId> <vampire|mortal>   admin: set a religion's §F14 founder stamp (settles the backfill's UNRESOLVED list)");
        sender.sendMessage("§7/faith corruption <religionId> <FORBID|TOLERATE|EMBRACE>   the faith's founder (or admin): set its §F17 corruption stance — what its churches publish to Sorcery");
        sender.sendMessage("§7/faith discipline <templeId> <admonish|interdict|lift|compel>   the faith's founder (or admin): §F18.2 discipline on one of its churches");
        sender.sendMessage("§7/faith pilgrimage ...   pilgrimage hub — destinations/declare/circuit/rite/close/abandon/record/send/policy (+ admin status/lapse/relic)");
        return true;
    }

    /** Religion ids a player may CHOOSE (adopt/join) — cults and inactive faiths are never offered (1.2.3, V-03/V-12/V-16). */
    private List<String> choosableIds(String prefix) {
        String p = prefix.toLowerCase();
        return manager.religions().stream()
                .filter(r -> com.argutus.faith.logic.ParityRules.choosable(r.isCult(), r.active()))
                .map(Religion::id).filter(id -> id.startsWith(p)).toList();
    }

    /** Temple ids of a faith's destinations, prefix-filtered (site completion). */
    private List<String> siteIds(String faith, String prefix) {
        String p = prefix.toLowerCase();
        return manager.destinationsFor(faith).stream().map(t -> t.id().toString())
                .filter(id -> id.startsWith(p)).toList();
    }

    private List<String> playerNames(String prefix) {
        String p = prefix.toLowerCase();
        java.util.List<String> names = new java.util.ArrayList<>();
        for (Player pl : org.bukkit.Bukkit.getOnlinePlayers())
            if (pl.getName().toLowerCase().startsWith(p)) names.add(pl.getName());
        return names;
    }

    /**
     * FA-05 (1.2.6): send completion offers the sender's OWN
     * sendable set — manager.sendableCitizens, the GUI picker's
     * enumeration (own faction, living, faith-holding, not on the
     * road). Pre-1.2.6 this offered every citizen on the server,
     * most of whom citizenSendGate must refuse.
     */
    private List<String> citizenNames(CommandSender sender, String prefix) {
        String p = prefix.toLowerCase();
        java.util.List<String> names = new java.util.ArrayList<>();
        if (!(sender instanceof Player pl) || !manager.factions().available()) return names;
        var f = manager.factions().factionOf(pl.getUniqueId());
        if (f == null) return names;
        for (var c : manager.sendableCitizens(f.id()))
            if (c.name() != null && !c.name().isEmpty() && c.name().toLowerCase().startsWith(p)) names.add(c.name());
        return names;
    }

    /** The faith of the citizen named by the send branch's citizen arg (site completion for send) — resolved within the sender's sendable set (FA-05), so the site positions inherit the citizen position's scoping. */
    private String citizenFaithByName(CommandSender sender, String citizenName) {
        if (!(sender instanceof Player pl) || !manager.factions().available()) return "";
        var f = manager.factions().factionOf(pl.getUniqueId());
        if (f == null) return "";
        for (var c : manager.sendableCitizens(f.id()))
            if (c.name() != null && c.name().equalsIgnoreCase(citizenName)) return manager.faithOfNpc(c.id());
        return "";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            // FA-06 (1.2.6): "daily" is admin-gated at execution, so
            // completion offers it only to argutusfaith.admin
            // holders (ParityRules.adminSubcommand — the house
            // standard Companies 1.3.7 NEW-4 set).
            java.util.List<String> subs = new java.util.ArrayList<>(List.of(
                    "help", "list", "info", "temples", "history", "cbs", "events",
                    "adopt", "none", "found", "cult", "charter", "temple", "cure", "join", "leave", "bless", "bestow", "ward", "pilgrimage", "corruption", "discipline"));
            if (sender.hasPermission("argutusfaith.admin")) {
                subs.add(7, "daily");
                subs.add("founderstamp"); // §F14.2: admin-gated at execution, so completion is too (FA-06 pattern)
            }
            return subs;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("join"))
            return choosableIds(args[1]);
        if (args.length == 2 && args[0].equalsIgnoreCase("adopt"))
            return choosableIds(args[1]);
        if (args.length == 2 && args[0].equalsIgnoreCase("temple"))
            return List.of("SHRINE", "TEMPLE", "CATHEDRAL").stream()
                    .filter(s -> s.startsWith(args[1].toUpperCase())).toList();
        if (args.length == 3 && args[0].equalsIgnoreCase("temple"))
            return manager.religions().stream().map(Religion::id).filter(id -> id.startsWith(args[2].toLowerCase())).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("cbs")) {
            if (!manager.factions().available()) return List.of();
            String prefix = args[1].toLowerCase();
            // FA-04 (1.2.6): never offer the sender's OWN faction —
            // the act refuses a self-query (ParityRules.mayQueryCbs,
            // PD-4) and the GUI Wars picker excludes it; completion
            // scopes to the same actionable set.
            java.util.UUID ownId = null;
            if (sender instanceof Player pl) {
                var own = manager.factions().factionOf(pl.getUniqueId());
                if (own != null) ownId = own.id();
            }
            final java.util.UUID own = ownId;
            return manager.factions().allFactions().stream()
                    .filter(x -> own == null || com.argutus.faith.logic.ParityRules.mayQueryCbs(own, x.id()))
                    .map(f -> f.name())
                    .filter(n -> n.toLowerCase().startsWith(prefix)).toList();
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("found")) {
            // The name is free-form (multi-word); the completable tail is the
            // tenet pair + the insular flag — offered at every position from
            // the first tenet on (exact positions float with the name).
            String prefix = args[args.length - 1].toUpperCase();
            java.util.List<String> out = new java.util.ArrayList<>();
            for (String t : com.argutus.faith.logic.Tenets.ALL) if (t.startsWith(prefix)) out.add(t);
            if ("INSULAR".startsWith(prefix)) out.add("insular");
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("pilgrimage")) {
            // FA-06 (1.2.6): status/lapse/relic are admin/RCON at
            // execution — completion offers them only to
            // argutusfaith.admin holders (ParityRules.adminSubcommand).
            java.util.List<String> subs = new java.util.ArrayList<>(List.of(
                    "destinations", "declare", "circuit", "rite", "close", "abandon", "record", "send", "policy"));
            if (sender.hasPermission("argutusfaith.admin")) subs.addAll(List.of("status", "lapse", "relic"));
            String subPrefix = args[1].toLowerCase();
            return subs.stream().filter(s -> s.startsWith(subPrefix)).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("pilgrimage")
                && (args[1].equalsIgnoreCase("declare") || args[1].equalsIgnoreCase("circuit"))) {
            // Site names complete from the CALLER's faith registry (§F13.11).
            if (sender instanceof Player p) return siteIds(manager.playerFaithOf(p.getUniqueId()), args[2]);
            return List.of();
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("pilgrimage") && args[1].equalsIgnoreCase("circuit")) {
            // The grand circuit's SECOND site (1.2.3, V-16) — same registry.
            if (sender instanceof Player p) return siteIds(manager.playerFaithOf(p.getUniqueId()), args[3]);
            return List.of();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("pilgrimage") && args[1].equalsIgnoreCase("policy"))
            return List.of("OPEN", "LEADER", "CLOSED").stream().filter(s -> s.startsWith(args[2].toUpperCase())).toList();
        if (args.length == 3 && args[0].equalsIgnoreCase("pilgrimage")
                && (args[1].equalsIgnoreCase("record") || args[1].equalsIgnoreCase("lapse")))
            return playerNames(args[2]);
        if (args.length == 3 && args[0].equalsIgnoreCase("pilgrimage") && args[1].equalsIgnoreCase("send"))
            return citizenNames(sender, args[2]);
        if (args.length == 4 && args[0].equalsIgnoreCase("pilgrimage") && args[1].equalsIgnoreCase("send"))
            return siteIds(citizenFaithByName(sender, args[2]), args[3]);
        if (args.length == 5 && args[0].equalsIgnoreCase("pilgrimage") && args[1].equalsIgnoreCase("send"))
            return siteIds(citizenFaithByName(sender, args[2]), args[4]);
        if (args.length == 2 && (args[0].equalsIgnoreCase("cure") || args[0].equalsIgnoreCase("bless")
                || args[0].equalsIgnoreCase("bestow") || args[0].equalsIgnoreCase("ward"))) {
            // §F14 (1.2.12): bestow's name completion mirrors cure's;
            // ward's mirrors bless's — the same player + citizen set.
            String prefix = args[1].toLowerCase();
            java.util.List<String> names = new java.util.ArrayList<>();
            if (args[0].equalsIgnoreCase("bestow")) {
                if ("accept".startsWith(prefix)) names.add("accept");
                if ("decline".startsWith(prefix)) names.add("decline");
            }
            for (Player pl : org.bukkit.Bukkit.getOnlinePlayers())
                if (pl.getName().toLowerCase().startsWith(prefix)) names.add(pl.getName());
            if (manager.npcs().available())
                for (var c : manager.npcs().citizens())
                    if (c.name() != null && !c.name().isEmpty() && c.name().toLowerCase().startsWith(prefix)) names.add(c.name());
            return names;
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("charter")) {
            // Town is free-form (multi-word); the completable tail is the
            // church-friendly government + the secede flag.
            String prefix = args[args.length - 1].toLowerCase();
            java.util.List<String> out = new java.util.ArrayList<>();
            for (String g : manager.churchCharterGovernments()) if (g.startsWith(prefix)) out.add(g);
            if ("secede".startsWith(prefix)) out.add("secede");
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("founderstamp"))
            return manager.religions().stream().map(Religion::id)
                    .filter(id -> id.startsWith(args[1].toLowerCase())).toList();
        if (args.length == 3 && args[0].equalsIgnoreCase("founderstamp"))
            return List.of("vampire", "mortal").stream()
                    .filter(s -> s.startsWith(args[2].toLowerCase())).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("corruption"))
            return manager.religions().stream().map(Religion::id)
                    .filter(id -> id.startsWith(args[1].toLowerCase())).toList();
        if (args.length == 3 && args[0].equalsIgnoreCase("corruption"))
            return List.of("FORBID", "TOLERATE", "EMBRACE").stream()
                    .filter(s -> s.startsWith(args[2].toUpperCase())).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("discipline"))
            return manager.temples().stream().map(t -> t.id().toString())
                    .filter(id -> id.startsWith(args[1].toLowerCase())).toList();
        if (args.length == 3 && args[0].equalsIgnoreCase("discipline"))
            return List.of("admonish", "interdict", "lift", "compel").stream()
                    .filter(s -> s.startsWith(args[2].toLowerCase())).toList();
        return List.of();
    }
}
