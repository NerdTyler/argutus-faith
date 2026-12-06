package com.argutus.faith.gui;

import com.argutus.faith.FaithManager;
import com.argutus.faith.logic.PilgrimageMath;
import com.argutus.faith.model.PilgrimState;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * §F13.3 honest-travel enforcement (R50) + §F13.6 home-land close-out
 * (R48). The rule is stated against the DISPLACEMENT, not the command:
 * any teleport of an active pilgrim, and any single move sample beyond
 * pilgrimage.teleport-jump-blocks with no transport cause, voids the
 * journey under strict enforcement (config pilgrimage.strict-travel,
 * default true — Tyler's word) or warns under the relaxed setting.
 * Transport causes (port/ship/rail transit state) are not knowable at
 * this layer, so a teleport is treated as unexplained displacement —
 * exactly R50's reading: fast/mod travel is not a transport cause.
 */
public final class PilgrimageEvents implements Listener {
    private final FaithManager manager;
    private final Map<UUID, Location> lastSample = new HashMap<>();
    private final Map<UUID, Long> lastHomeCheck = new HashMap<>();

    public PilgrimageEvents(FaithManager manager) { this.manager = manager; }

    private boolean strict() { return manager.getPluginConfig().getBoolean("pilgrimage.strict-travel", true); }
    private double jumpBlocks() { return manager.getPluginConfig().getDouble("pilgrimage.teleport-jump-blocks", 100); }

    private void displacement(Player p, PilgrimageMath.JumpVerdict verdict, String how) {
        PilgrimState st = manager.pilgrimState(PilgrimState.playerKey(p.getUniqueId()));
        if (st == null || !st.active()) return;
        if (verdict == PilgrimageMath.JumpVerdict.VOID) {
            manager.lapsePilgrimage(st.key(), "honest-travel void — " + how + " (R50)");
            p.sendMessage("§c[Faith] Your pilgrimage is VOID — " + how + " is not walking the road. "
                    + "Fast travel voids the journey (R50: 'not spiritual at all'). No penalty; declare again at a home altar.");
        } else if (verdict == PilgrimageMath.JumpVerdict.WARN) {
            p.sendMessage("§e[Faith] Warning: " + how + " would void your pilgrimage under strict enforcement (R50).");
        }
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        if (!manager.isActivePilgrim(p.getUniqueId())) return;
        // Same-world small hops (chorus fruit / ender pearl throws land as
        // teleports too) are judged by distance like any displacement.
        Location from = e.getFrom(), to = e.getTo();
        if (to != null && from.getWorld() != null && from.getWorld().equals(to.getWorld())) {
            double d = from.distance(to);
            displacement(p, PilgrimageMath.classifyJump(d, jumpBlocks(), false, strict()),
                    "a teleport of " + (int) d + " blocks");
        } else {
            displacement(p, PilgrimageMath.classifyTeleport(strict()), "a teleport");
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (e.getTo() == null) return;
        if (!manager.isActivePilgrim(p.getUniqueId())) { lastSample.remove(p.getUniqueId()); return; }
        Location prev = lastSample.get(p.getUniqueId());
        lastSample.put(p.getUniqueId(), e.getTo().clone());
        if (prev != null && prev.getWorld() != null && prev.getWorld().equals(e.getTo().getWorld())) {
            double d = prev.distance(e.getTo());
            if (d > jumpBlocks())
                displacement(p, PilgrimageMath.classifyJump(d, jumpBlocks(), false, strict()),
                        "an unexplained jump of " + (int) d + " blocks");
        }
        // R48 close-out: first entry into home-faction land after the rite (throttled to 1/s per pilgrim).
        long now = System.currentTimeMillis();
        if (now - lastHomeCheck.getOrDefault(p.getUniqueId(), 0L) >= 1000L) {
            lastHomeCheck.put(p.getUniqueId(), now);
            PilgrimState st = manager.pilgrimState(PilgrimState.playerKey(p.getUniqueId()));
            if (st != null && "RITE_DONE".equals(st.status())) {
                boolean wasActive = st.active();
                manager.tryHomeLandClose(p);
                if (wasActive && !manager.isActivePilgrim(p.getUniqueId()))
                    p.sendMessage("§a[Faith] You have entered your home faction's land — the pilgrimage is COMPLETE (§F13.6, R48).");
            }
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        PilgrimState st = manager.pilgrimState(PilgrimState.playerKey(p.getUniqueId()));
        if (st == null || !st.active()) return;
        manager.lapsePilgrimage(st.key(), "death on the road (§F13.3)");
        p.sendMessage("§7[Faith] Death ends the pilgrimage — the road's dangers are the world's own. No penalty; declare again when you are ready.");
    }
}
