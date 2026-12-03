package com.argutus.factions.model;

import java.util.Set;
import java.util.UUID;

/** Test-only stand-in for ArgutusFactions' Faction record — Faith's FactionsHook
 * resolves this EXACT class name reflectively, so the fake lets manager-level
 * tests drive the production hook. Treasury mirrors the ledger shape. */
public final class Faction {
    public static final class Treasury {
        private double balance;
        public double balance() { return balance; }
        public void deposit(double amount) { balance += amount; }
        public boolean withdraw(double amount) { if (balance < amount) return false; balance -= amount; return true; }
    }

    private final UUID id; private final String name, governmentId, doctrineId;
    private final UUID leader; private final Treasury treasury = new Treasury();

    public Faction(UUID id, String name, String governmentId, UUID leader) {
        this.id = id; this.name = name; this.governmentId = governmentId;
        this.doctrineId = ""; this.leader = leader;
    }

    public UUID id() { return id; }
    public String name() { return name; }
    public String governmentId() { return governmentId; }
    public String doctrineId() { return doctrineId; }
    public UUID leader() { return leader; }
    public Set<Object> claims() { return Set.of(); }
    public Treasury treasury() { return treasury; }
}
