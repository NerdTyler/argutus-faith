package com.argutus.faith.gui;

import com.argutus.faith.FaithManager;
import com.argutus.faith.logic.VampireChurchMath;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;

import java.util.UUID;

/**
 * §F14.4 THE WARD — the hunt stops, not the hit. While a person's
 * ward holds (the plain Ward, or the Mantle of the Dead at a vampire
 * church — one rite, two forms, one mechanic), hostile mobs do not
 * ACQUIRE them: the targeting event is cancelled and the target
 * cleared, the Races vampire-rule shape. Retaliation targeting is
 * never suppressed (provocation is not covered), and no damage
 * event is touched — a swing already launched resolves.
 *
 * Citizens are matched through the NPCs census entityRef
 * (manager.citizenIdByEntity): a citizen record with no resolvable
 * embodiment cannot be matched, and is simply never calmed.
 */
public final class WardEvents implements Listener {
    private final FaithManager manager;

    public WardEvents(FaithManager manager) { this.manager = manager; }

    @EventHandler
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (!(e.getEntity() instanceof Enemy)) return; // hostility-driven targeting only
        LivingEntity target = e.getTarget();
        if (target == null) return;
        boolean warded;
        if (target instanceof Player p) {
            warded = manager.wardActive(p.getUniqueId());
        } else {
            UUID citizenId = manager.citizenIdByEntity(target.getUniqueId());
            warded = citizenId != null && manager.citizenWardActive(citizenId);
        }
        String reason = e.getReason() == null ? null : e.getReason().name();
        if (!VampireChurchMath.targetSuppressed(warded, reason)) return;
        e.setCancelled(true);
        if (e.getEntity() instanceof Mob mob) mob.setTarget(null);
    }
}
