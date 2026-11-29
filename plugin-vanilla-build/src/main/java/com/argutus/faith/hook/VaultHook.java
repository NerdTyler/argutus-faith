package com.argutus.faith.hook;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

import java.util.UUID;
import java.util.logging.Logger;

/**
 * Vault economy (softdepend) \u2014 player-balance founding/temple costs.
 *
 * Audit sweep 1.2.2 (HIGH-2): the 1.2.1-and-earlier version latched on
 * the FIRST call (`tried = true` before the lookup), so "Vault present
 * but no economy provider registered yet" \u2014 a normal load-order
 * outcome, since Faith softdepends Vault, not the provider \u2014 was
 * cached forever and every Vault-paid rite failed permanently. Now the
 * transient-never-cached discipline applies (the pattern Faith's own
 * FactionsHook/NpcsHook were fixed with in 1.2.1, and NPCs'
 * RetryableHook): the economy is latched ONLY on successful resolution
 * (economy != null); Vault absent / not enabled / no registration /
 * null provider are all TRANSIENT and retry on the next call. There is
 * no hard-failure state: a provider may register at any time.
 */
public final class VaultHook implements RetryableHook {
    private final Logger logger;
    private Economy economy;
    private boolean absentWarned;

    public VaultHook(Logger logger) { this.logger = logger; }

    private Economy economy() {
        if (economy != null) return economy;
        Plugin vault = Bukkit.getPluginManager().getPlugin("Vault");
        if (vault == null || !vault.isEnabled()) return null; // transient: retry next call
        var rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp == null || rsp.getProvider() == null) {
            // Provider not registered yet \u2014 transient, never cached.
            if (!absentWarned) {
                absentWarned = true;
                logger.info("Vault present but no economy provider registered yet - player-balance costs retry until one registers.");
            }
            return null;
        }
        economy = rsp.getProvider();
        logger.info("Vault economy hooked - player-balance costs live.");
        return economy;
    }

    public boolean available() { return economy() != null; }

    @Override public String hookName() { return "Vault"; }
    @Override public boolean attemptConnect() { return available(); }
    @Override public boolean isConnected() { return economy != null; }
    @Override public boolean isHardFailed() { return false; }

    public double balance(UUID player) {
        Economy e = economy();
        if (e == null) return 0;
        OfflinePlayer p = Bukkit.getOfflinePlayer(player);
        return e.getBalance(p);
    }

    public boolean withdraw(UUID player, double amount) {
        Economy e = economy();
        if (e == null || amount <= 0) return amount <= 0;
        OfflinePlayer p = Bukkit.getOfflinePlayer(player);
        if (e.getBalance(p) < amount) return false;
        return e.withdrawPlayer(p, amount).transactionSuccess();
    }

    public boolean deposit(UUID player, double amount) {
        Economy e = economy();
        if (e == null || amount <= 0) return false;
        return e.depositPlayer(Bukkit.getOfflinePlayer(player), amount).transactionSuccess();
    }
}
